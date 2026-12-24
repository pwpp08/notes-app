package io.github.pwpp08.notes.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

enum class WidgetKind { Timer, Todo, Calculator, Browser, YouTube, Document, Graph, Flashcards }

enum class WidgetColor { Blue, Green, Orange, Red }

/**
 * A widget that belongs to a document. It floats over the screen rather than on the page, so
 * its place is in dp from the top left of the room for widgets.
 */
@Entity(tableName = "widgets", indices = [Index("docId")])
data class WidgetRow(
    @PrimaryKey val id: String,
    val docId: String,
    val kind: WidgetKind,
    val color: WidgetColor,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    /** Later widgets lie on top of earlier ones. */
    val z: Long,
    /** Off means put away for now; its button on the toolbar brings it back. */
    val shown: Boolean = true,
    /** In the side panel instead of over the page. */
    val docked: Boolean = false,
    /** Browser and YouTube: the page that is open. */
    val url: String? = null,
    /** Document: the file's name in filesDir/widgets, what it was called, and the page that was open. */
    val file: String? = null,
    val title: String? = null,
    val page: Int? = null,
    /** Graph: one formula on each line. */
    val formulas: String? = null,
    /** Calculator: whether the scientific keys show. */
    val scientific: Boolean? = null,
    /** Timer: how many turns of focus and rest have passed, and how long a turn of focus lasts. */
    val turn: Int? = null,
    val focusMinutes: Int? = null,
    /** Timer: when it was last started, null while it stands still, and the milliseconds from before that. */
    val startedAt: Long? = null,
    val spent: Long? = null,
    /** Flashcards: the deck under review, or null for all of them. */
    val deckId: String? = null,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/** One line of a to-do widget. */
@Entity(tableName = "todos", indices = [Index("widgetId")])
data class Todo(
    @PrimaryKey val id: String,
    val widgetId: String,
    val position: Int,
    val text: String,
    val done: Boolean = false,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

@Dao
interface WidgetDao {
    @Query("SELECT * FROM widgets WHERE docId = :docId ORDER BY createdAt, id")
    suspend fun widgets(docId: String): List<WidgetRow>

    @Query("SELECT * FROM todos WHERE widgetId IN (SELECT id FROM widgets WHERE docId = :docId) ORDER BY position, id")
    suspend fun todos(docId: String): List<Todo>

    @Query("SELECT * FROM widgets WHERE id = :id")
    suspend fun widget(id: String): WidgetRow?

    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun todo(id: String): Todo?

    @Query("SELECT file FROM widgets WHERE file IS NOT NULL")
    suspend fun files(): List<String>

    @Upsert suspend fun put(row: WidgetRow)
    @Upsert suspend fun put(row: Todo)
    @Delete suspend fun drop(row: WidgetRow)
    @Delete suspend fun drop(row: Todo)

    @Query("DELETE FROM todos WHERE widgetId = :widgetId")
    suspend fun dropTodosOf(widgetId: String)
}

/** Saves widgets one change after another, in the app's own scope, as [InkStore] does with ink. */
class WidgetStore(
    private val dao: WidgetDao,
    val files: File,
    scope: CoroutineScope,
    val now: () -> Long = System::currentTimeMillis,
) {
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            tidy()
            for (write in queue) write()
        }
    }

    /**
     * Files whose widget went away with its document. New ones are left alone for a day, since
     * a file can be here before its widget is.
     */
    private suspend fun tidy() = withContext(Dispatchers.IO) {
        val used = dao.files().toSet()
        files.listFiles()?.filter { it.name !in used && now() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }
    }

    fun write(change: suspend WidgetDao.() -> Unit) {
        queue.trySend { dao.change() }
    }

    private val _arrived = MutableStateFlow(0)

    /** Goes up when widgets or to-dos came in from another tablet or a backup, as [InkStore.arrived] does for ink. */
    val arrived: StateFlow<Int> = _arrived.asStateFlow()

    fun changedElsewhere() = _arrived.update { it + 1 }

    /** The document's widgets, once everything changed so far is on disk. */
    suspend fun open(docId: String): DocWidgets {
        val (rows, todos) = read(docId)
        return DocWidgets(docId, rows, todos, this)
    }

    internal suspend fun read(docId: String): Pair<List<WidgetRow>, List<Todo>> {
        finishWriting()
        return dao.widgets(docId) to dao.todos(docId)
    }

    suspend fun finishWriting() {
        val done = CompletableDeferred<Unit>()
        queue.trySend { done.complete(Unit) }
        done.await()
    }

    /** Keeps a copy of a chosen file and gives its new name. */
    suspend fun keep(source: InputStream): String = withContext(Dispatchers.IO) {
        files.mkdirs()
        val name = newId()
        val half = File(files, "$name.part")
        try {
            half.outputStream().use { source.copyTo(it) }
            check(half.renameTo(File(files, name)))
        } finally {
            half.delete()
        }
        name
    }
}

/**
 * The widgets of the open document. Changes show at once and are saved right behind. A change is
 * made once more to the row on disk, which another tablet may have altered a moment ago.
 */
class DocWidgets(private val docId: String, rows: List<WidgetRow>, todos: List<Todo>, private val store: WidgetStore) {
    var rows by mutableStateOf(rows)
        private set
    var todos by mutableStateOf(todos)
        private set

    /** How many changes were made here. */
    private var changes = 0

    private fun write(change: suspend WidgetDao.() -> Unit) {
        changes++
        store.write(change)
    }

    /** Takes over what came from elsewhere, and reads again when something was changed here meanwhile. */
    suspend fun reload() {
        do {
            val seen = changes
            val (newRows, newTodos) = store.read(docId)
            if (seen == changes) {
                rows = newRows
                todos = newTodos
            }
        } while (seen != changes)
    }

    val files get() = store.files
    fun now() = store.now()
    operator fun get(id: String) = rows.find { it.id == id }
    private fun topZ() = rows.maxOfOrNull { it.z } ?: 0

    fun add(kind: WidgetKind, color: WidgetColor, x: Float, y: Float, width: Float, height: Float): WidgetRow {
        val row = WidgetRow(newId(), docId, kind, color, x, y, width, height, z = topZ() + 1, createdAt = now())
        rows = rows + row
        write { put(row) }
        return row
    }

    /** [how] may only look at the row it is given, because it runs a second time while saving. */
    fun change(id: String, how: (WidgetRow) -> WidgetRow) {
        val old = get(id) ?: return
        val new = how(old)
        if (new == old) return
        val at = now()
        rows = rows.map { if (it.id == id) new.copy(changedAt = at) else it }
        write { widget(id)?.let { put(how(it).copy(changedAt = at)) } }
    }

    fun toFront(id: String) {
        val top = topZ()
        if (get(id)?.z != top) change(id) { it.copy(z = top + 1) }
    }

    fun remove(id: String) {
        val row = get(id) ?: return
        rows = rows - row
        todos = todos.filter { it.widgetId != id }
        write {
            drop(row)
            dropTodosOf(id)
        }
        row.file?.let { name -> write { withContext(Dispatchers.IO) { File(files, name).delete() } } }
    }

    suspend fun open(id: String, name: String?, source: InputStream) {
        val old = get(id)?.file
        val file = store.keep(source)
        change(id) { it.copy(file = file, title = name, page = 0) }
        if (old != null) write { withContext(Dispatchers.IO) { File(files, old).delete() } }
    }

    // To-do

    fun todosOf(widgetId: String) = todos.filter { it.widgetId == widgetId }

    fun addTodo(widgetId: String): Todo {
        val row = Todo(newId(), widgetId, (todosOf(widgetId).maxOfOrNull { it.position } ?: 0) + 1, "", createdAt = now())
        todos = todos + row
        write { put(row) }
        return row
    }

    fun change(todo: Todo, how: (Todo) -> Todo) {
        val at = now()
        todos = todos.map { if (it.id == todo.id) how(it).copy(changedAt = at) else it }
        write { todo(todo.id)?.let { put(how(it).copy(changedAt = at)) } }
    }

    fun remove(todo: Todo) {
        todos = todos.filter { it.id != todo.id }
        write { drop(todo) }
    }
}
