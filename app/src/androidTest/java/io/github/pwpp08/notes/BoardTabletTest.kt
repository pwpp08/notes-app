package io.github.pwpp08.notes

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.sync.TestSession
import io.github.pwpp08.notes.together.BoardRow
import io.github.pwpp08.notes.together.Boards
import io.github.pwpp08.notes.together.FakeBoards
import io.github.pwpp08.notes.together.boardsWith
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import kotlin.math.sin

/** Writing on one page with somebody else, whom the test plays by talking to the server itself. */
@RunWith(AndroidJUnit4::class)
class BoardTabletTest : TabletTest() {
    private val server = FakeBoards()
    private val friend = server.of("friend")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var boards: Boards

    override fun boards() = boardsWith(TestSession("me"), database, ink, files.root, scope, server.of("me")).also { boards = it }

    @After fun stop() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    private fun wave(y: Float): ByteArray {
        val points = MutableStrokeInputBatch()
        for (i in 0..120) points.add(InputToolType.STYLUS, 120f + i * 4, y + 16 * sin(i * 0.3f), i * 8L)
        return ByteArrayOutputStream().also { points.encode(it) }.toByteArray()
    }

    private fun theirs(id: String, page: String, y: Float) = BoardRow(
        "strokes", id, false,
        mapOf(
            "pageId" to page, "z" to 5L, "kind" to "Pen", "color" to 0xFF0088FF.toInt().toLong(), "size" to 4.0, "place_a" to 1.0, "place_b" to 0.0, "place_c" to 0.0,
            "place_d" to 0.0, "place_e" to 1.0, "place_f" to 0.0, "inputs" to wave(y), "changedAt" to 1L,
        ),
    )

    /** The app's screen only moves on while the test waits like this. */
    private fun until(what: String, seen: suspend () -> Boolean) = compose.waitUntil(what, 20_000) { runBlocking { seen() } }

    @Test fun twoPeopleWriteOnOnePage() {
        show(sample())
        tap("Power series")
        press("Write together")
        await("Get a code")
        shot("together-start")
        tap("Get a code")
        await("Send the code")
        val code = boards.shared.value.getValue("a").code
        runBlocking {
            val page = ink.open("a").pages.single().id
            val board = friend.join(code, "Sam")!!
            await("Here now: Sam")
            shot("together-code")
            friend.push(board.id, listOf(theirs("theirs", page, 300f)))
            until("their stroke to come in") { ink.read("a").strokes.any { it.id == "theirs" } }
            ink.save("a", InkChange(added = listOf(StrokeRow(newId(), page, 9, StrokeKind.Pen, StrokeRow.AUTO, 4f, Affine(), wave(420f), 1))))
            until("mine to go out") { friend.pull(board.id, 0, 100)!!.rows.count { it.table == "strokes" } == 2 }
            ink.changedElsewhere()
        }
        press("Close")
        awaitGone("Send the code")
        shot("together-page")
        // Whoever joined can go on when the other stops.
        press("Write together")
        tap("Stop sharing")
        await("Get a code")
        assertEquals(2, runBlocking { ink.read("a").strokes.size })
    }

    @Test fun aCodeOpensSomebodyElsesPage() {
        show(sample())
        val board = runBlocking {
            friend.start("their-doc", "Group work", DocType.Canvas, "Sam").also {
                val page = BoardRow("pages", "their-page", false, mapOf("docId" to "their-doc", "position" to 0L, "createdAt" to 1L, "changedAt" to 1L))
                friend.push(it.id, listOf(theirs("one", "their-page", 200f), page))
            }
        }
        shot("together-home")
        tap("Join a shared page")
        compose.onNode(hasSetTextAction() and hasContentDescription("Code")).performTextInput(board.code.chunked(4).joinToString(" "))
        shot("together-join")
        tap("Join")
        compose.waitUntil("the page", 30_000) { count(hasContentDescription("Write together")) > 0 }
        Thread.sleep(1500)
        shot("together-joined")
        assertEquals(listOf("one"), runBlocking { ink.read("their-doc").strokes.map { it.id } })
        runBlocking { friend.leave(board.id) }
        await("Writing together has ended. The page stays with you.")
    }
}
