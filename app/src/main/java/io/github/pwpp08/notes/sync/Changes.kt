package io.github.pwpp08.notes.sync

import androidx.sqlite.SQLiteException
import io.github.pwpp08.notes.sync.ChangeLog.withoutLogging
import org.json.JSONObject

/** Reads what has to be sent and works in what arrived. Knows the tables, but not the network. */
class Changes(private val tables: Tables) {
    /** A row to send, and which change of it this is, in case it changes again on the way. */
    class Waiting(val state: RowState, val changed: Long)

    private suspend fun Db.stateOf(table: Table, id: String): RowState? {
        val (born, dead, rev) = first("SELECT born, dead, rev FROM sync_rows WHERE tbl = ? AND id = ?", table.name, id) {
            Triple(it.getLong(0), it.getLong(1), it.getLong(2))
        } ?: return null
        val data = if (born <= dead) null else first("SELECT * FROM \"${table.name}\" WHERE id = ?", id) { row ->
            (0 until row.getColumnCount()).associate { row.getColumnName(it) to row.value(it) } - "id"
        }
        val at = list("SELECT col, at FROM sync_cols WHERE tbl = ? AND id = ?", table.name, id) { it.getText(0) to it.getLong(1) }.toMap()
        return RowState(table.name, id, born, dead, data.orEmpty(), at, rev)
    }

    /**
     * The oldest changes first. A document is marked as edited after its ink is saved, so its
     * ink goes ahead of it.
     */
    suspend fun waiting(rows: Int = 300, bytes: Int = 1_000_000): List<Waiting> = tables.read { db ->
        val known = db.syncedTables().associateBy { it.name }
        var size = 0
        val batch = mutableListOf<Waiting>()
        val ids = db.list("SELECT tbl, id, changed FROM sync_rows WHERE changed > sent ORDER BY changed LIMIT ?", rows) {
            Triple(it.getText(0), it.getText(1), it.getLong(2))
        }
        for ((name, id, changed) in ids) {
            val state = known[name]?.let { db.stateOf(it, id) } ?: continue
            batch += Waiting(state, changed)
            size += state.data.values.sumOf { v -> (v as? ByteArray)?.size ?: (v as? String)?.length ?: 8 }
            if (size > bytes) break
        }
        batch
    }

    suspend fun anyWaiting() = tables.read { db -> db.first("SELECT 1 FROM sync_rows WHERE changed > sent LIMIT 1") { true } ?: false }

    /** Rows the server took, with the number it gave each. */
    suspend fun sent(rows: List<Pair<Waiting, Long>>) = tables.write { db ->
        for ((row, rev) in rows) {
            db.run("UPDATE sync_rows SET sent = ?, rev = ? WHERE tbl = ? AND id = ?", row.changed, rev, row.state.table, row.state.id)
        }
    }

    suspend fun cursor(): Long = tables.read { it.note("cursor")?.toLong() ?: 0 }
    suspend fun moveCursor(to: Long) = tables.write { it.note("cursor", to.toString()) }

    /** Keeps rows aside until all have come, so an interrupted download never shows half. */
    suspend fun receive(states: List<RowState>, cursor: Long) = tables.write { db ->
        for (state in states) {
            db.run("DELETE FROM sync_inbox WHERE tbl = ? AND id = ?", state.table, state.id)
            db.run("INSERT INTO sync_inbox VALUES (?, ?, ?)", state.table, state.id, state.toJson().toString())
        }
        db.note("cursor", cursor.toString())
    }

    /** Merges everything received. Returns the tables that came out different here. */
    suspend fun apply(batch: Int = 300): Set<String> {
        val altered = mutableSetOf<String>()
        val known = tables.read { it.syncedTables() }.associateBy { it.name }
        val order = tables.read { db -> db.list("SELECT DISTINCT tbl FROM sync_inbox") { it.getText(0) } }
            // Tables of a newer version of the app stay in the inbox until this tablet has them too.
            .mapNotNull { known[it] }.sortedBy { Synced.last.indexOf(it.name) }
        for (table in order) {
            var after = ""
            while (true) {
                val states = tables.read { db ->
                    db.list("SELECT id, state FROM sync_inbox WHERE tbl = ? AND id > ? ORDER BY id LIMIT ?", table.name, after, batch) {
                        it.getText(0) to it.getText(1)
                    }
                }
                if (states.isEmpty()) break
                after = states.last().first
                tables.write { db ->
                    db.withoutLogging {
                        for ((id, json) in states) {
                            val taken = try {
                                db.merge(table, RowState.of(JSONObject(json)))
                            } catch (e: SQLiteException) {
                                // One row that does not fit must not stop the others. It is tried again next time.
                                continue
                            }
                            if (taken) altered += table.name
                            db.run("DELETE FROM sync_inbox WHERE tbl = ? AND id = ? AND state = ?", table.name, id, json)
                        }
                    }
                }
            }
        }
        if (altered.isNotEmpty()) dropOrphans(known.values.toList())
        return altered
    }

    /** True when the row here changed. */
    private suspend fun Db.merge(table: Table, theirs: RowState): Boolean {
        val mine = stateOf(table, theirs.id)
        val merged = mine?.merge(theirs) ?: theirs
        val name = "\"${table.name}\""
        val altered = mine == null && merged.exists || mine != null && !merged.sameAs(mine)
        if (altered) {
            val data = merged.data.filterKeys { it in table.columns && it != "id" }
            val columns = data.keys.toList()
            val values = columns.map { data[it] }.toTypedArray()
            when {
                !merged.exists -> run("DELETE FROM $name WHERE id = ?", theirs.id)
                mine?.exists == true ->
                    if (columns.isNotEmpty()) run("UPDATE $name SET ${columns.joinToString { "\"$it\" = ?" }} WHERE id = ?", *values, theirs.id)
                else -> run("INSERT INTO $name (${(columns + "id").joinToString { "\"$it\"" }}) VALUES (${(columns + "id").joinToString { "?" }})", *values, theirs.id)
            }
            run("DELETE FROM sync_cols WHERE tbl = ? AND id = ?", table.name, theirs.id)
            for ((column, at) in merged.at) run("INSERT INTO sync_cols VALUES (?, ?, ?, ?)", table.name, theirs.id, column, at)
        }
        // From here on, anything done on this tablet counts as later than what it has seen.
        run("UPDATE sync_clock SET now = MAX(now, ?)", merged.latest)
        val now = first("SELECT now FROM sync_clock") { it.getLong(0) }!!
        val sent = if (merged.sameAs(theirs)) now else now - 1
        run("DELETE FROM sync_rows WHERE tbl = ? AND id = ?", table.name, theirs.id)
        run("INSERT INTO sync_rows VALUES (?, ?, ?, ?, ?, ?, ?)", table.name, theirs.id, merged.born, merged.dead, now, sent, theirs.rev)
        return altered
    }

    /** Something may have been added to a document here after it was deleted for good elsewhere. */
    private suspend fun dropOrphans(known: List<Table>) = tables.write { db ->
        for (link in Synced.links) {
            if (known.none { it.name == link.table && link.column in it.columns } || known.none { it.name == link.parent }) continue
            db.run(
                "DELETE FROM \"${link.table}\" WHERE \"${link.column}\" IN (SELECT id FROM sync_rows WHERE tbl = ? AND dead >= born)",
                link.parent,
            )
        }
    }

    suspend fun deletedIds(table: String): Set<String> = tables.read { db ->
        db.list("SELECT id FROM sync_rows WHERE tbl = ? AND dead >= born", table) { it.getText(0) }.toSet()
    }

    /** The id of the empty space every new tablet starts with, or null once anything was done with it. */
    suspend fun untouchedSpace(): String? = tables.read { db ->
        val spaces = db.list("SELECT id, createdAt = changedAt AND picture IS NULL FROM spaces") { it.getText(0) to (it.getLong(1) == 1L) }
        val used = db.first("SELECT 1 FROM folders UNION ALL SELECT 1 FROM docs LIMIT 1") { true } ?: false
        spaces.singleOrNull()?.takeIf { it.second && !used }?.first
    }

    /** Drops [id] when the account brought spaces of its own, so nobody ends up with two called My Space. */
    suspend fun preferOtherSpaces(id: String) = tables.write { db ->
        db.run(
            "DELETE FROM spaces WHERE id = ? AND id NOT IN (SELECT spaceId FROM docs) AND id NOT IN (SELECT spaceId FROM folders) " +
                "AND EXISTS (SELECT 1 FROM spaces WHERE id != ? AND trashedAt IS NULL)",
            id, id,
        )
    }

    /**
     * After an update of the app there may be columns this tablet did not know when their rows
     * came by, so everything is fetched once more. Merging the same thing twice does no harm.
     */
    suspend fun noticeNewTables() = tables.write { db ->
        val now = db.syncedTables().joinToString(";") { it.name + ":" + it.columns.sorted().joinToString(",") }
        if (db.note("tables") != now) {
            db.note("tables", now)
            db.note("cursor", "0")
        }
    }

    suspend fun account(): String? = tables.read { it.note("account") }

    /** Starts over with another account, or with the same one after everything there was deleted. */
    suspend fun startOver(account: String?) = tables.write { db ->
        db.run("DELETE FROM sync_inbox")
        db.run("DELETE FROM sync_files")
        db.run("DELETE FROM sync_rows WHERE dead >= born")
        db.run("UPDATE sync_rows SET sent = 0, rev = 0")
        db.note("cursor", "0")
        if (account == null) db.run("DELETE FROM sync_notes WHERE name = 'account'") else db.note("account", account)
    }
}

suspend fun Db.note(name: String): String? = first("SELECT value FROM sync_notes WHERE name = ?", name) { it.getText(0) }

suspend fun Db.note(name: String, value: String) {
    run("DELETE FROM sync_notes WHERE name = ?", name)
    run("INSERT INTO sync_notes VALUES (?, ?)", name, value)
}
