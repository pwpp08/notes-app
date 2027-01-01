package io.github.pwpp08.notes.together

import androidx.sqlite.SQLiteException
import io.github.pwpp08.notes.data.Extra
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.style.PaperTint
import io.github.pwpp08.notes.sync.Db
import io.github.pwpp08.notes.sync.Table
import io.github.pwpp08.notes.sync.Tables
import io.github.pwpp08.notes.sync.first
import io.github.pwpp08.notes.sync.isFileName
import io.github.pwpp08.notes.sync.list
import io.github.pwpp08.notes.sync.plain
import io.github.pwpp08.notes.sync.run
import io.github.pwpp08.notes.sync.syncedTables
import io.github.pwpp08.notes.sync.value
import io.github.pwpp08.notes.ui.page.webAddress

/** Which documents are on a board, for this device alone: a restored or deleted note is never shared by surprise. */
class SharedDoc(val doc: String, val board: String, val code: String, val own: Boolean, val rev: Long)

suspend fun Db.forgetBoards() {
    run("DELETE FROM sync_boards")
    run("DELETE FROM sync_shared")
}

/**
 * Finds out what the others do not have yet, and works in what came from them. It goes by when a
 * row last changed here, which the change log of sync notes for every way of changing one, so
 * nothing that draws, moves or undoes has to know about boards.
 */
class SharedRows(private val tables: Tables, private val readable: (ByteArray) -> Boolean) {
    /** A row to send, and which change of it this is, in case it changes again on the way. */
    class Waiting(val row: BoardRow, val changed: Long)

    /** Pages first, since nothing is taken in that lies on a page nobody has. */
    private val scopes = linkedMapOf(
        "pages" to "docId = ?",
        "items" to "pageId IN (SELECT id FROM pages WHERE docId = ?)",
        "strokes" to "pageId IN (SELECT id FROM pages WHERE docId = ?)",
    )

    /** What means nothing to others, or is none of their business: recordings, other documents, own bookmarks, PDF pages and where a snapshot is from. */
    private val private = setOf("recording", "recordedAt", "shownDoc", "sourceDoc", "sourcePage", "sourceArea", "sourceUrl", "bookmark", "bookmarkName", "pdfPage")

    /** A link to a website was put there to be followed, by whoever sees it. */
    private fun shown(row: Map<String, Any?>) = if (Extra.of(row["data"] as? String) is Link) row - (private - "sourceUrl") else row - private

    suspend fun find(doc: String): SharedDoc? = all().find { it.doc == doc }

    suspend fun all(): List<SharedDoc> = tables.read { db ->
        db.list("SELECT doc, board, code, own, rev FROM sync_boards") { SharedDoc(it.getText(0), it.getText(1), it.getText(2), it.getLong(3) == 1L, it.getLong(4)) }
    }

    suspend fun add(board: Board) = tables.write { db ->
        db.drop(board.doc)
        db.run("INSERT INTO sync_boards VALUES (?, ?, ?, ?, 0)", board.doc, board.id, board.code, if (board.own) 1 else 0)
    }

    suspend fun remove(doc: String) = tables.write { it.drop(doc) }

    private suspend fun Db.drop(doc: String) {
        run("DELETE FROM sync_boards WHERE doc = ?", doc)
        run("DELETE FROM sync_shared WHERE doc = ?", doc)
    }

    /** Whether the document is still here, and not in the trash. */
    suspend fun isOpen(doc: String) = tables.read { db -> db.first("SELECT 1 FROM docs WHERE id = ? AND trashedAt IS NULL", doc) { true } ?: false }

    suspend fun waiting(doc: String, rows: Int = 300, bytes: Int = 700_000): List<Waiting> = tables.read { db ->
        val known = db.syncedTables().associateBy { it.name }
        val batch = mutableListOf<Waiting>()
        var size = 0
        for ((name, scope) in scopes) {
            val table = known.getValue(name)
            val changed = db.list(
                "SELECT t.id, r.changed FROM $name t JOIN sync_rows r ON r.tbl = '$name' AND r.id = t.id " +
                    "LEFT JOIN sync_shared s ON s.doc = ? AND s.tbl = '$name' AND s.id = t.id WHERE t.$scope AND s.changed IS NOT r.changed LIMIT ?",
                doc, doc, rows,
            ) { it.getText(0) to it.getLong(1) }
            for ((id, at) in changed) {
                if (batch.size >= rows || size > bytes) return@read batch
                val data = db.row(table, id) ?: continue
                batch += Waiting(BoardRow(name, id, gone = false, shown(data)), at)
                size += data.values.sumOf { v -> (v as? ByteArray)?.let { it.size * 4 / 3 } ?: (v as? String)?.length ?: 8 }
            }
            db.list(
                "SELECT id FROM sync_shared s WHERE doc = ? AND tbl = '$name' AND NOT EXISTS (SELECT 1 FROM $name t WHERE t.id = s.id AND t.$scope) LIMIT ?",
                doc, doc, maxOf(rows - batch.size, 0),
            ) { it.getText(0) }.forEach { batch += Waiting(BoardRow(name, it, gone = true, emptyMap()), 0) }
        }
        batch
    }

    /** A card of another document or a recording shows nothing to anybody else. */
    fun isOurs(row: BoardRow) = !row.gone && row.table == "items" && row.data["image"] == null && row.data["data"] == null

    suspend fun sent(doc: String, rows: List<Waiting>, rev: Long?) = tables.write { db ->
        for (it in rows) db.seen(doc, it.row.table, it.row.id, it.changed.takeIf { _ -> !it.row.gone })
        if (rev != null) db.run("UPDATE sync_boards SET rev = ? WHERE doc = ?", rev, doc)
    }

    private suspend fun Db.seen(doc: String, table: String, id: String, changed: Long?) {
        run("DELETE FROM sync_shared WHERE doc = ? AND tbl = ? AND id = ?", doc, table, id)
        if (changed != null) run("INSERT INTO sync_shared VALUES (?, ?, ?, ?)", doc, table, id, changed)
    }

    private suspend fun Db.row(table: Table, id: String): Map<String, Any?>? = first("SELECT * FROM ${table.name} WHERE id = ?", id) { row ->
        (0 until row.getColumnCount()).associate { row.getColumnName(it) to row.value(it) } - "id"
    }

    private suspend fun Db.changed(table: String, id: String) =
        first("SELECT changed FROM sync_rows WHERE tbl = ? AND id = ?", table, id) { it.getLong(0) }

    /**
     * Works in what others changed. What was changed here since and is not sent yet stays, and goes
     * out next. On [first] contact the board is right about everything it has. True when anything here is different now.
     */
    suspend fun receive(doc: String, rows: List<BoardRow>, first: Boolean): Boolean = tables.write { db ->
        val known = db.syncedTables().associateBy { it.name }
        var altered = false
        for (row in rows.sortedBy { it.table != "pages" }) {
            val scope = scopes[row.table] ?: continue
            val table = known.getValue(row.table)
            val here = db.row(table, row.id)
            // Somebody else's page has no say over the rest of this library.
            if (here != null && db.first("SELECT 1 FROM ${row.table} WHERE id = ? AND $scope", row.id, doc) { true } == null) continue
            val changed = db.changed(row.table, row.id)
            val seen = db.first("SELECT changed FROM sync_shared WHERE doc = ? AND tbl = ? AND id = ?", doc, row.table, row.id) { it.getLong(0) }
            if (!first && if (here != null) changed != seen else seen != null) continue
            if (row.gone) {
                if (here != null) {
                    db.run("DELETE FROM ${row.table} WHERE id = ?", row.id)
                    altered = true
                }
                db.seen(doc, row.table, row.id, null)
                continue
            }
            val data = shown(row.data).filterKeys { it in table.columns && it != "id" } + if (row.table == "pages") mapOf("docId" to doc) else emptyMap()
            if (!fits(row.table, data)) continue
            if (row.table != "pages" && db.first("SELECT 1 FROM pages WHERE id = ? AND docId = ?", data["pageId"], doc) { true } == null) continue
            val new = data.filter { (column, value) -> here == null || plain(value) != plain(here[column]) }
            if (new.isNotEmpty()) try {
                val columns = new.keys.toList()
                val values = columns.map { new[it] }.toTypedArray()
                if (here != null) db.run("UPDATE ${row.table} SET ${columns.joinToString { "\"$it\" = ?" }} WHERE id = ?", *values, row.id)
                else db.run("INSERT INTO ${row.table} (${(columns + "id").joinToString { "\"$it\"" }}) VALUES (${(columns + "id").joinToString { "?" }})", *values, row.id)
                altered = true
            } catch (e: SQLiteException) {
                // One row that does not fit must not stop the others.
                continue
            }
            db.seen(doc, row.table, row.id, db.changed(row.table, row.id))
        }
        rows.maxOfOrNull { it.rev }?.let { db.run("UPDATE sync_boards SET rev = MAX(rev, ?) WHERE doc = ?", it, doc) }
        altered
    }

    /** These come from another person's device, and one bad value would keep the page from opening ever again. */
    private fun fits(table: String, data: Map<String, Any?>): Boolean {
        fun number(column: String, range: ClosedFloatingPointRange<Double>) = data[column].let { it is Number && it.toDouble() in range }
        fun maybe(column: String, range: ClosedFloatingPointRange<Double>) = data[column] == null || number(column, range)
        fun <T : Enum<T>> one(column: String, of: List<T>) = of.any { it.name == data[column] }
        val anywhere = -1e6..1e6
        return when (table) {
            "pages" -> (data["position"] as? Long)?.let { it in 0L..100_000L } == true && data["createdAt"] is Long && data["changedAt"] is Long &&
                maybe("width", 50.0..20_000.0) && maybe("height", 50.0..20_000.0) &&
                maybe("margin", 0.0..5_000.0) && (data["paper"] == null || one("paper", Paper.entries)) &&
                data["paperTint"].let { it == null || it is String && PaperTint.of(it) != null } &&
                data["template"].let { it == null || it is String && it.length <= 40 }
            "strokes" -> one("kind", StrokeKind.entries) && number("size", 0.001..2_000.0) && data["color"] is Long && data["z"] is Long &&
                data["changedAt"] is Long && "abcdef".all { number("place_$it", anywhere) } && (data["inputs"] as? ByteArray)?.let(readable) == true
            "items" -> one("kind", ItemKind.entries) && number("x", anywhere) && number("y", anywhere) && number("width", 0.0..1e6) &&
                number("height", 0.0..1e6) && maybe("turn", anywhere) && data["z"] is Long && data["createdAt"] is Long && data["changedAt"] is Long &&
                data["image"].let { it == null || it is String && isFileName(it) } &&
                data["sourceUrl"].let { it == null || it is String && webAddress(it) != null }
            else -> false
        }
    }
}
