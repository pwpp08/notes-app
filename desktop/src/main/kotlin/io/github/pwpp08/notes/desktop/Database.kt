package io.github.pwpp08.notes.desktop

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.pwpp08.notes.cards.Card
import io.github.pwpp08.notes.cards.Deck
import io.github.pwpp08.notes.cards.Grade
import io.github.pwpp08.notes.cards.Review
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Attachment
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.sync.ChangeLog
import io.github.pwpp08.notes.sync.ConnectionDb
import io.github.pwpp08.notes.sync.Db
import io.github.pwpp08.notes.sync.Tables
import io.github.pwpp08.notes.sync.list
import io.github.pwpp08.notes.sync.run
import io.github.pwpp08.notes.sync.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * The same tables as on the tablet, made from the layout that Room wrote down there, so that sync
 * works unchanged. Room itself is not used: it would bring along everything that needs Android.
 */
class Database private constructor(private val connection: SQLiteConnection) : Tables {
    private val db = ConnectionDb(connection)
    private val lock = Mutex()
    private val _edits = MutableStateFlow(0)

    /** Goes up with every write. */
    val edits: StateFlow<Int> = _edits.asStateFlow()

    override suspend fun <R> read(block: suspend (Db) -> R): R = lock.withLock { withContext(Dispatchers.IO) { block(db) } }

    override suspend fun <R> write(block: suspend (Db) -> R): R = lock.withLock {
        withContext(Dispatchers.IO) {
            connection.execSQL("BEGIN IMMEDIATE")
            try {
                block(db).also { connection.execSQL("COMMIT") }
            } catch (e: Throwable) {
                connection.execSQL("ROLLBACK")
                throw e
            }
        }
    }.also { _edits.update { it + 1 } }

    fun close() = connection.close()

    private suspend fun setUp() {
        val entities = JSONObject(Database::class.java.getResource("/layout.json")!!.readText()).getJSONObject("database").getJSONArray("entities")
        write { db ->
            for (i in 0 until entities.length()) with(entities.getJSONObject(i)) {
                val table = getString("tableName")
                db.run(getString("createSql").replace("\${TABLE_NAME}", table))
                // Made by an earlier version, which did not have all of them.
                val there = db.list("SELECT name FROM pragma_table_info(?)", table) { it.getText(0) }
                val fields = getJSONArray("fields")
                for (j in 0 until fields.length()) with(fields.getJSONObject(j)) {
                    val name = getString("columnName")
                    val standard = optString("defaultValue").ifEmpty { if (getString("affinity") == "TEXT") "''" else "0" }
                    if (name !in there) db.run("ALTER TABLE \"$table\" ADD COLUMN \"$name\" ${getString("affinity")}" + if (optBoolean("notNull")) " NOT NULL DEFAULT $standard" else "")
                }
                val indices = optJSONArray("indices") ?: return@with
                for (j in 0 until indices.length()) db.run(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            ChangeLog.setUp(db)
        }
    }

    companion object {
        /** [file] is null for one in memory. */
        suspend fun open(file: File?): Database {
            file?.absoluteFile?.parentFile?.mkdirs()
            return Database(BundledSQLiteDriver().open(file?.path ?: ":memory:")).also { it.setUp() }
        }
    }
}

/** A row by the names of its columns. */
class Row(private val values: Map<String, Any?>) {
    fun text(name: String) = values[name] as String
    fun textOr(name: String) = values[name] as String?
    fun long(name: String) = (values[name] as Number).toLong()
    fun longOr(name: String) = (values[name] as Number?)?.toLong()
    fun float(name: String) = (values[name] as Number).toFloat()
    fun floatOr(name: String) = (values[name] as Number?)?.toFloat()
    fun bytes(name: String) = values[name] as ByteArray
    fun yes(name: String) = longOr(name) == 1L

    companion object {
        fun of(row: SQLiteStatement) = Row((0 until row.getColumnCount()).associate { row.getColumnName(it) to row.value(it) })
    }
}

suspend fun <R> Db.rows(sql: String, vararg args: Any?, make: (Row) -> R): List<R> = list(sql, *args) { make(Row.of(it)) }

private inline fun <reified T : Enum<T>> of(name: String?): T? = enumValues<T>().find { it.name == name }

fun space(r: Row) = Space(r.text("id"), r.text("name"), r.textOr("picture"), r.long("createdAt"), r.long("changedAt"), r.longOr("trashedAt"))
fun folder(r: Row) = Folder(
    r.text("id"), r.text("spaceId"), r.textOr("parentId"), r.text("name"), of<FolderColor>(r.text("color")) ?: FolderColor.Blue, r.yes("pinned"),
    r.long("createdAt"), r.long("changedAt"), r.longOr("trashedAt"),
)
fun doc(r: Row) = Doc(
    r.text("id"), r.text("spaceId"), r.textOr("folderId"), r.text("name"), of<DocType>(r.text("type")) ?: DocType.Notebook, r.long("createdAt"),
    r.long("editedAt"), r.long("changedAt"), r.longOr("trashedAt"), of<Desk>(r.textOr("desk")), r.textOr("pdf"), r.textOr("language"), r.textOr("penButton"),
)
fun attachment(r: Row) = Attachment(r.text("id"), r.text("docId"), r.text("pdfId"), r.long("createdAt"), r.long("changedAt"))
fun page(r: Row) = Page(
    r.text("id"), r.text("docId"), r.long("position").toInt(), r.long("createdAt"), r.long("changedAt"), of<Paper>(r.textOr("paper")),
    r.floatOr("width"), r.floatOr("height"), r.floatOr("margin"), r.longOr("pdfPage")?.toInt(),
)
fun stroke(r: Row) = StrokeRow(
    r.text("id"), r.text("pageId"), r.long("z"), of<StrokeKind>(r.text("kind")) ?: StrokeKind.Pen, r.long("color").toInt(), r.float("size"),
    Affine(r.float("place_a"), r.float("place_b"), r.float("place_c"), r.float("place_d"), r.float("place_e"), r.float("place_f")),
    r.bytes("inputs"), r.long("changedAt"), r.textOr("recording"), r.longOr("recordedAt"), r.textOr("look"), r.textOr("onItem"),
)
fun item(r: Row) = PlacedItem(
    r.text("id"), r.text("pageId"), r.long("z"), of<ItemKind>(r.text("kind")) ?: ItemKind.Image, r.float("x"), r.float("y"), r.float("width"), r.float("height"),
    r.float("turn"), r.textOr("image"), r.textOr("crop"), r.textOr("shownDoc"), r.textOr("recording"), createdAt = r.long("createdAt"), data = r.textOr("data"),
    sourceDoc = r.textOr("sourceDoc"), sourceUrl = r.textOr("sourceUrl"),
)
fun deck(r: Row) = Deck(r.text("id"), r.text("name"), r.long("newPerDay").toInt(), r.long("createdAt"), r.long("changedAt"))
fun card(r: Row) = Card(
    r.text("id"), r.text("deckId"), r.text("front"), r.text("back"), r.textOr("frontPicture"), r.textOr("backPicture"), r.yes("paused"),
    r.long("createdAt"), r.long("changedAt"), r.longOr("starredAt"), r.textOr("wrong"),
)
fun review(r: Row) = of<Grade>(r.text("grade"))?.let { Review(r.text("id"), r.text("cardId"), it, r.long("reviewedAt")) }

/** Saves a row under its id, changing only the columns given. */
suspend fun Db.put(table: String, id: String, vararg columns: Pair<String, Any?>) {
    val names = columns.joinToString { "\"${it.first}\"" }
    val values = columns.map { (_, v) -> if (v is Float) v.toDouble() else v }.toTypedArray()
    run(
        "INSERT INTO \"$table\" (id, $names) VALUES (?, ${columns.joinToString { "?" }}) ON CONFLICT (id) DO UPDATE SET " +
            columns.joinToString { "\"${it.first}\" = excluded.\"${it.first}\"" },
        id, *values,
    )
}

suspend fun Db.putStroke(s: StrokeRow) = put(
    "strokes", s.id, "pageId" to s.pageId, "z" to s.z, "kind" to s.kind.name, "color" to s.color, "size" to s.size,
    "place_a" to s.place.a, "place_b" to s.place.b, "place_c" to s.place.c, "place_d" to s.place.d, "place_e" to s.place.e, "place_f" to s.place.f,
    "inputs" to s.inputs, "changedAt" to s.changedAt, "recording" to s.recording, "recordedAt" to s.recordedAt,
    "look" to s.look, "onItem" to s.onItem,
)
