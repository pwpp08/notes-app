package io.github.pwpp08.notes.desktop

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.data.stacking
import io.github.pwpp08.notes.sync.run
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Paper size in page units, in the proportions of A4. The same as on the tablet. */
const val SHEET_WIDTH = 840f
const val SHEET_HEIGHT = 1188f

val Page.wide get() = width ?: SHEET_WIDTH
val Page.high get() = height ?: SHEET_HEIGHT

/** Whether a point of the page lies on it, turned as it is. */
fun PlacedItem.holds(at: Offset): Boolean {
    val (dx, dy) = at.x - x - width / 2 to at.y - y - height / 2
    val (c, s) = cos(turn) to sin(turn)
    return abs(dx * c + dy * s) <= width / 2 && abs(dy * c - dx * s) <= height / 2
}

/** The whole paper. Ink is measured from inside the margins. */
val Page.sheet get() = Rect(-(margin ?: 0f), 0f, wide + (margin ?: 0f), high)

/**
 * One document on the screen. A change shows at once and is saved right after, one after another
 * in [scope], which outlives the screen. What sync brings in shows as soon as it is written.
 */
class OpenDoc(private val database: Database, val docId: String, private val scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis) {
    var pages by mutableStateOf<List<Page>>(emptyList())
        private set
    var items by mutableStateOf<List<PlacedItem>>(emptyList())
        private set

    /** By page, in drawing order. */
    var marks by mutableStateOf<Map<String, List<Mark>>>(emptyMap())
        private set
    var ready by mutableStateOf(false)
        private set

    /** Tape and folded notes that were looked under. Not saved, so looking changes nothing. */
    private var opened by mutableStateOf<Set<String>>(emptySet())

    /** As they are to be drawn, lowest first. */
    val shown: List<PlacedItem> by derivedStateOf {
        items.map { i ->
            val note = i.extra as? Sticky
            if (note?.folded != true || i.id !in opened) return@map i
            val by = i.width / Sticky.FOLDED
            // Its upper right corner stays where it is.
            i.copy(x = i.x + i.width - note.width * by, width = note.width * by, height = note.height * by, data = note.copy(folded = false).json())
        }.sortedWith(stacking)
    }

    fun isOpen(item: PlacedItem) = item.id in opened
    fun look(item: PlacedItem) {
        opened = if (item.id in opened) opened - item.id else opened + item.id
    }

    /** What is topmost at a point of the page. */
    fun itemAt(pageId: String, at: Offset): PlacedItem? {
        val away = shown.filter { (it.extra as? Sticky)?.folded == true }.map { it.id }.toSet()
        return shown.lastOrNull { i -> i.pageId == pageId && i.extra?.on !in away && i.holds(at) }
    }

    /** The open sticky note that ink at this point goes on. */
    private fun noteAt(pageId: String, at: Offset) = shown.lastOrNull { i -> i.pageId == pageId && (i.extra as? Sticky)?.folded == false && i.holds(at) }

    /** The marks that can be rubbed out at a point: those on the note there, or else those of the page. */
    fun marksAt(pageId: String, at: Offset): List<Mark> {
        val note = noteAt(pageId, at)?.id
        val notes = items.filter { it.extra is Sticky }.map { it.id }.toSet()
        return marks[pageId].orEmpty().filter { it.row.onItem?.takeIf(notes::contains) == note }
    }

    private class Change(val removed: List<Mark>, val added: List<Mark>)

    private val undone = ArrayDeque<Change>()
    private val done = ArrayDeque<Change>()
    private var steps by mutableIntStateOf(0)
    val canUndo get() = steps >= 0 && done.isNotEmpty()
    val canRedo get() = steps >= 0 && undone.isNotEmpty()

    /** Goes up with every change made here, so that a reading from before it is not shown. */
    private var version = 0
    private var edited = 0L

    private val writing = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val writer = scope.launch { for (write in writing) write() }

    /** Follows the database for as long as this runs. */
    suspend fun follow(): Unit = database.edits.collect {
        do {
            finishWriting()
            val seen = version
            val (newPages, strokes, newItems) = database.read { db ->
                Triple(
                    db.rows("SELECT * FROM pages WHERE docId = ? ORDER BY position, id", docId, make = ::page),
                    db.rows("SELECT * FROM strokes WHERE pageId IN (SELECT id FROM pages WHERE docId = ?)", docId, make = ::stroke),
                    db.rows("SELECT * FROM items WHERE pageId IN (SELECT id FROM pages WHERE docId = ?) ORDER BY z, id", docId, make = ::item),
                )
            }
            val old = marks.values.flatten().associateBy { it.row.id }
            val read = withContext(Dispatchers.Default) {
                // Its shape is what takes long, so whatever did not change keeps it.
                strokes.map { row -> old[row.id]?.takeIf { it.row.same(row) } ?: Mark.of(row) }.sortedWith(Mark.order).groupBy { it.row.pageId }
            }
            val current = seen == version
            if (current) {
                if (newPages != pages) pages = newPages
                if (newItems != items) items = newItems
                if (read != marks) marks = read
                ready = true
            }
        } while (!current)
    }

    /** Takes a line drawn with the mouse, as points on the page and the seconds since the first. */
    fun draw(pageId: String, points: List<Offset>, times: List<Float>, kind: StrokeKind, color: Int, size: Float) {
        if (points.isEmpty()) return
        val start = points[0]
        // From its own first point, so that the numbers stay small and exact far out on a canvas.
        val inputs = Pen.write(FloatArray(points.size) { points[it].x - start.x }, FloatArray(points.size) { points[it].y - start.y }, times.toFloatArray())
        val top = maxOf(marks.values.maxOfOrNull { on -> on.maxOfOrNull { it.row.z } ?: 0 } ?: 0, items.maxOfOrNull { it.z } ?: 0)
        commit(Change(emptyList(), listOf(Mark.of(StrokeRow(newId(), pageId, top + 1, kind, color, size, Affine.move(start.x, start.y), inputs, now(), onItem = noteAt(pageId, start)?.id)))))
    }

    fun erase(gone: List<Mark>) {
        if (gone.isNotEmpty()) commit(Change(gone, emptyList()))
    }

    private fun commit(change: Change) {
        done.addLast(change)
        if (done.size > 200) done.removeFirst()
        undone.clear()
        show(change)
    }

    fun undo() {
        val change = done.removeLastOrNull() ?: return
        undone.addLast(change)
        show(Change(change.added, change.removed))
    }

    fun redo() {
        val change = undone.removeLastOrNull() ?: return
        done.addLast(change)
        show(change)
    }

    private fun show(change: Change) {
        version++
        steps++
        val gone = (change.removed + change.added).map { it.row.id }.toSet()
        marks = (marks.values.flatten().filter { it.row.id !in gone } + change.added).sortedWith(Mark.order).groupBy { it.row.pageId }
        writing.trySend {
            database.write { db ->
                for (m in change.removed) db.run("DELETE FROM strokes WHERE id = ?", m.row.id)
                for (m in change.added) db.putStroke(m.row)
                // "Edited" on the cards needs no better than half a minute.
                if (now() - edited > 30_000) {
                    edited = now()
                    db.run("UPDATE docs SET editedAt = ?, changedAt = ? WHERE id = ?", edited, edited, docId)
                }
            }
        }
    }

    suspend fun finishWriting() {
        val finished = CompletableDeferred<Unit>()
        // Once closed, it ends by itself after the last one.
        if (writing.trySend { finished.complete(Unit) }.isSuccess) finished.await() else writer.join()
    }

    /** Ends the writer once everything is saved. */
    fun close() {
        writing.close()
    }
}
