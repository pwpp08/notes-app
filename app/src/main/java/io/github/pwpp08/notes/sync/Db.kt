package io.github.pwpp08.notes.sync

import androidx.room3.PooledConnection
import androidx.room3.RoomDatabase
import androidx.room3.withReadTransaction
import androidx.room3.withWriteTransaction
import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLiteStatement

/** Plain SQL, for work on whatever tables there are. Room's own functions need to know them beforehand. */
interface Db {
    suspend fun <R> use(sql: String, vararg args: Any?, block: (SQLiteStatement) -> R): R
}

suspend fun Db.run(sql: String, vararg args: Any?) {
    use(sql, *args) { it.step() }
}

suspend fun <R> Db.list(sql: String, vararg args: Any?, row: (SQLiteStatement) -> R): List<R> =
    use(sql, *args) { buildList { while (it.step()) add(row(it)) } }

suspend fun <R> Db.first(sql: String, vararg args: Any?, row: (SQLiteStatement) -> R): R? =
    use(sql, *args) { if (it.step()) row(it) else null }

/** Everything inside [read] or [write] sees one moment of the database, and [write] happens fully or not at all. */
interface Tables {
    suspend fun <R> read(block: suspend (Db) -> R): R
    suspend fun <R> write(block: suspend (Db) -> R): R
}

class RoomTables(private val room: RoomDatabase) : Tables {
    override suspend fun <R> read(block: suspend (Db) -> R): R = room.withReadTransaction { block(RoomDb(this)) }
    override suspend fun <R> write(block: suspend (Db) -> R): R = room.withWriteTransaction { block(RoomDb(this)) }
}

private class RoomDb(private val connection: PooledConnection) : Db {
    override suspend fun <R> use(sql: String, vararg args: Any?, block: (SQLiteStatement) -> R): R =
        connection.usePrepared(sql) {
            it.bind(args)
            block(it)
        }
}

fun SQLiteStatement.bind(args: Array<out Any?>) = args.forEachIndexed { i, value ->
    when (value) {
        null -> bindNull(i + 1)
        is String -> bindText(i + 1, value)
        is Int -> bindLong(i + 1, value.toLong())
        is Long -> bindLong(i + 1, value)
        is Double -> bindDouble(i + 1, value)
        is ByteArray -> bindBlob(i + 1, value)
        else -> error("Cannot save a ${value::class}")
    }
}

/** Null, Long, Double, String or ByteArray. */
fun SQLiteStatement.value(column: Int): Any? = when (getColumnType(column)) {
    SQLITE_DATA_NULL -> null
    SQLITE_DATA_INTEGER -> getLong(column)
    SQLITE_DATA_FLOAT -> getDouble(column)
    SQLITE_DATA_BLOB -> getBlob(column)
    else -> getText(column)
}

/** A table whose rows are backed up and synced. */
class Table(val name: String, val columns: List<String>)

private val leftOut = listOf("sqlite_", "android_", "room_", "sync_", "local_")

/**
 * Every table with a single text key called id, so that new ones are included without
 * anyone having to remember. Tables that belong to this device alone start with local_.
 */
suspend fun Db.syncedTables(): List<Table> =
    list("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name") { it.getText(0) }
        .filter { name -> leftOut.none { name.startsWith(it) } }
        .mapNotNull { name ->
            val columns = list("SELECT name, type, pk FROM pragma_table_info(?)", name) {
                Triple(it.getText(0), it.getText(1), it.getLong(2) > 0)
            }
            val key = columns.singleOrNull { it.third }
            if (key?.first == "id" && key.second.equals("TEXT", ignoreCase = true)) Table(name, columns.map { it.first }) else null
        }

/** A column that holds the name of a file in [folder], a folder of the app. */
class FileColumn(val table: String, val column: String, val folder: String)

/** Rows of [table] belong to the row of [parent] whose id is in [column], and go when it does. */
class Link(val table: String, val column: String, val parent: String)

/**
 * What cannot be read from the tables themselves. Add a line here for a new kind of file or
 * child. Lines for tables that do not exist yet are passed over.
 */
object Synced {
    val files = listOf(
        FileColumn("spaces", "picture", "pictures"),
        FileColumn("docs", "pdf", "pdfs"),
        FileColumn("items", "image", "images"),
        FileColumn("widgets", "file", "widgets"),
        FileColumn("cards", "frontPicture", "card-pictures"),
        FileColumn("cards", "backPicture", "card-pictures"),
        FileColumn("context_files", "id", "context"),
        FileColumn("recordings", "file", "recordings"),
    )

    /** From the top down, so that one pass clears everything below. */
    val links = listOf(
        Link("pages", "docId", "docs"),
        Link("strokes", "pageId", "pages"),
        Link("items", "pageId", "pages"),
        Link("widgets", "docId", "docs"),
        Link("todos", "widgetId", "widgets"),
        Link("chats", "docId", "docs"),
        Link("suggestions", "docId", "docs"),
        Link("auto_cards", "id", "docs"),
        Link("chat_messages", "chatId", "chats"),
        Link("tutor_blocks", "tutorId", "tutors"),
        Link("cards", "deckId", "decks"),
        Link("recordings", "docId", "docs"),
        Link("attachments", "docId", "docs"),
        Link("attachments", "pdfId", "docs"),
        Link("transcripts", "recordingId", "recordings"),
    )

    /** Columns that only make sense as a set, so that a move and a turn never mix into neither. */
    val together = mapOf(
        "strokes" to listOf(listOf("place_a", "place_b", "place_c", "place_d", "place_e", "place_f"), listOf("recording", "recordedAt")),
        "pages" to listOf(listOf("width", "height"), listOf("bookmark", "bookmarkName")),
        "recordings" to listOf(listOf("file", "length")),
        "items" to listOf(listOf("x", "y", "width", "height", "turn", "crop", "data")),
        "widgets" to listOf(listOf("x", "y", "width", "height"), listOf("file", "title", "page"), listOf("turn", "startedAt", "spent")),
    )

    /** These arrive after everything else, in this order, so a document shows only once its pages are here. */
    val last = listOf("pages", "docs", "folders", "spaces")
}

/** The files that rows in [tables] mention, as folder and name. */
suspend fun Db.filesInUse(tables: List<Table>, columns: List<FileColumn> = Synced.files): Set<Pair<String, String>> =
    columns.filter { c -> tables.any { it.name == c.table && c.column in it.columns } }.flatMap { c ->
        list("SELECT DISTINCT \"${c.column}\" FROM \"${c.table}\" WHERE \"${c.column}\" IS NOT NULL") { c.folder to it.getText(0) }
    }.filter { isFileName(it.second) }.toSet()

/** Names also come from backups and other tablets, so one that points outside its folder is never followed. */
fun isFileName(name: String) = name.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,199}"))
