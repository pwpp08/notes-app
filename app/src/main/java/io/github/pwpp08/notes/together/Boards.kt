package io.github.pwpp08.notes.together

import android.graphics.BitmapFactory
import android.util.Log
import androidx.ink.storage.decode
import androidx.ink.strokes.StrokeInputBatch
import io.github.pwpp08.notes.ai.webp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.sync.RefusedException
import io.github.pwpp08.notes.sync.RoomTables
import io.github.pwpp08.notes.sync.Session
import io.github.pwpp08.notes.sync.Tables
import io.github.pwpp08.notes.sync.isFileName
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/** Boards for the app's own database and files. */
fun boardsWith(session: Session, database: NotesDatabase, ink: InkStore, root: File, scope: CoroutineScope, server: BoardServer = SupabaseBoards(session)) = Boards(
    RoomTables(database), session, server, root, scope, ink.saved, ink::finishWriting, ink::changedElsewhere,
    readable = { inputs -> runCatching { StrokeInputBatch.decode(ByteArrayInputStream(inputs)).size > 0 }.getOrDefault(false) },
    shrink = { file -> BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.webp() },
)

/** Why sharing did not work. The message is shown to the person. */
class BoardProblem(message: String) : Exception(message)

/**
 * Pages that several people write on at once. Everybody has the whole document on their own device
 * and writes on it as on any other, connection or not. While it is on screen, what changed goes to
 * the server at once and what others did is fetched every second.
 */
class Boards(
    tables: Tables,
    private val session: Session,
    private val server: BoardServer,
    /** Holds the folder images. */
    private val root: File,
    private val scope: CoroutineScope,
    /** The document with this id was just written to disk. */
    private val saved: Flow<String>,
    /** Finishes writing what is still in memory. */
    private val settle: suspend () -> Unit = {},
    /** After others' changes were written. */
    private val onArrived: () -> Unit = {},
    /** Whether ink can be read, see StrokeRow.inputs. */
    readable: (ByteArray) -> Boolean = { true },
    /** Makes a picture small enough to send, or gives null when that cannot be done. */
    private val shrink: (File) -> ByteArray? = { null },
) {
    /** How a shared document is doing. [offline] while the others cannot be reached: it is tried again by itself. */
    data class Sharing(val code: String, val own: Boolean, val people: List<String> = emptyList(), val offline: Boolean = false, val full: Boolean = false)

    private val rows = SharedRows(tables, readable)
    private val busy = Mutex()
    private val _shared = MutableStateFlow<Map<String, Sharing>>(emptyMap())

    /** What is known about shared documents, by their id. Filled for one once it is on screen. */
    val shared: StateFlow<Map<String, Sharing>> = _shared.asStateFlow()

    val signedIn: StateFlow<String?> get() = session.userId

    private fun note(doc: String, change: (Sharing) -> Sharing) = _shared.update { all -> all[doc]?.let { all + (doc to change(it)) } ?: all }

    /** Starts sharing a document, under the name [me]. */
    suspend fun start(doc: Doc, me: String) = honest {
        val board = server.start(doc.id, doc.name, doc.type, me)
        add(board)
        exchange(doc.id)
    }

    /**
     * Takes part in somebody's board. [save] gets it once its content is here, to put the document
     * in the library, so it never opens half.
     */
    suspend fun join(code: String, me: String, save: suspend (Board) -> Unit): String = honest {
        val board = server.join(code, me) ?: throw BoardProblem(tr("There is no shared page with this code. It may have ended."))
        busy.withLock {
            settle()
            rows.add(board)
            try {
                pull(rows.find(board.doc)!!)
                save(board)
            } catch (e: Throwable) {
                rows.remove(board.doc)
                throw e
            }
        }
        _shared.update { it + (board.doc to Sharing(board.code, board.own)) }
        board.doc
    }

    /** Ends the board when it is one's own, and otherwise only leaves it. Everybody keeps the page. */
    suspend fun leave(doc: String) = honest {
        busy.withLock {
            val shared = rows.find(doc) ?: return@withLock
            server.leave(shared.board)
            forget(doc)
        }
    }

    private suspend fun add(board: Board) = busy.withLock {
        settle()
        rows.add(board)
        _shared.update { it + (board.doc to Sharing(board.code, board.own)) }
    }

    private suspend fun forget(doc: String) {
        rows.remove(doc)
        _shared.update { it - doc }
    }

    private suspend fun <R> honest(work: suspend () -> R): R = withContext(Dispatchers.IO) {
        try {
            work()
        } catch (e: IOException) {
            throw BoardProblem(tr("There is no connection. Try again later."))
        } catch (e: RefusedException) {
            Log.w("Boards", "Refused", e)
            throw BoardProblem(
                when {
                    "Too many boards" in e.message.orEmpty() -> tr("You share 10 pages already. Stop sharing one of them first.")
                    isFull(e) -> tr("This page is too full to share.")
                    e.status == 401 -> tr("Sign in first.")
                    else -> tr("The server could not do this.")
                },
            )
        }
    }

    private fun isFull(e: RefusedException) = "The board is full" in e.message.orEmpty()

    /** Keeps a document up to date for as long as this runs. [onEnd] when its board was ended by somebody else. */
    suspend fun follow(doc: String, onEnd: () -> Unit) = coroutineScope {
        val poke = Channel<Unit>(Channel.CONFLATED)
        launch { saved.collect { if (it == doc) poke.trySend(Unit) } }
        // Also when sharing starts while the page is open.
        launch { _shared.map { doc in it }.distinctUntilChanged().collect { poke.trySend(Unit) } }
        rows.find(doc)?.let { found -> _shared.update { if (doc in it) it else it + (doc to Sharing(found.code, found.own)) } }
        var quiet = 0
        try {
            while (true) {
                val here = _shared.value[doc]
                if (here == null) {
                    poke.receive()
                    continue
                }
                val went = attempt(doc)
                if (went == Went.Ended) onEnd()
                quiet = if (went == Went.Changed) 0 else quiet + 1
                val pause = if (went == Went.Failed) 5_000L else if (quiet < 60) 1_000L else 3_000L
                withTimeoutOrNull(pause) { poke.receive() }
            }
        } finally {
            // The last stroke may have been drawn on the way out.
            if (doc in _shared.value) scope.launch(Dispatchers.IO) { attempt(doc) }
        }
    }

    private enum class Went { Changed, Same, Failed, Ended }

    private suspend fun attempt(doc: String): Went = withContext(Dispatchers.IO) {
        try {
            val changed = exchange(doc)
            note(doc) { it.copy(offline = false, full = false) }
            if (changed == null) Went.Ended else if (changed) Went.Changed else Went.Same
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            note(doc) { it.copy(offline = true) }
            Went.Failed
        } catch (e: Exception) {
            Log.e("Boards", "Could not share", e)
            note(doc) { if (e is RefusedException && isFull(e)) it.copy(full = true) else it.copy(offline = true) }
            Went.Failed
        }
    }

    /** Sends and fetches once. Whether anything was new, or null when the board is no more. */
    private suspend fun exchange(doc: String): Boolean? = busy.withLock {
        settle()
        var shared = rows.find(doc) ?: return null
        var news = false
        // A document that is on its way out must not take the others' page along.
        if (!rows.isOpen(doc)) return false
        if (shared.rev == 0L) news = pull(shared) ?: return null
        while (true) {
            val batch = rows.waiting(doc)
            if (batch.isEmpty()) break
            val sending = batch.filter { !rows.isOurs(it.row) }
            for (item in sending) (item.row.data["image"] as? String)?.takeIf { !item.row.gone && item.row.table == "items" }?.let { sendPicture(shared.board, it) }
            val answer = if (sending.isEmpty()) null else server.push(shared.board, sending.map { it.row }) ?: return forget(doc).let { null }
            shared = rows.find(doc) ?: return null
            // Nobody else wrote in between, so there is no need to fetch back what was just sent.
            rows.sent(doc, batch, answer?.head?.takeIf { answer.before == shared.rev })
            news = true
        }
        val pulled = pull(rows.find(doc) ?: return null) ?: return null
        news || pulled
    }

    private val sentPictures = mutableSetOf<Pair<String, String>>()

    private suspend fun sendPicture(board: String, name: String) {
        if (board to name in sentPictures) return
        // One that is still on its way to this device goes without its picture, which others then see as an empty frame.
        val file = File(root, "images/$name").takeIf { it.exists() } ?: return
        val content = if (file.length() <= PICTURE) file.readBytes() else shrink(file)?.takeIf { it.size <= PICTURE } ?: return
        server.putFile(board, name, content)
        sentPictures += board to name
    }

    /** Whether anything was new, or null when the board is no more. */
    private suspend fun pull(shared: SharedDoc): Boolean? {
        var after = shared.rev
        var people: List<String>
        // All of it before any is worked in: a page that was changed last comes after the ink on it.
        val all = mutableListOf<BoardRow>()
        while (true) {
            val answer = server.pull(shared.board, after, PULL) ?: return forget(shared.doc).let { null }
            people = answer.people
            all += answer.rows
            if (answer.rows.size < PULL) break
            after = answer.rows.last().rev
        }
        for (row in all) if (row.table == "items") (row.data["image"] as? String)?.let { fetchPicture(shared.board, it) }
        val altered = all.isNotEmpty() && rows.receive(shared.doc, all, first = shared.rev == 0L)
        note(shared.doc) { it.copy(people = people) }
        if (altered) onArrived()
        return altered
    }

    private suspend fun fetchPicture(board: String, name: String) {
        val file = File(root, "images/$name")
        if (!isFileName(name) || file.exists()) return
        val content = server.getFile(board, name) ?: return
        file.parentFile!!.mkdirs()
        val part = File(file.path + ".part")
        part.writeBytes(content)
        if (!part.renameTo(file)) throw IOException("Could not save a picture")
    }

    private companion object {
        const val PULL = 300
        const val PICTURE = 3_000_000L
    }
}
