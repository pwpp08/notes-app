package io.github.pwpp08.notes.sync

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement

/**
 * Notes when every row and column last changed, with triggers, so no other code has to know
 * about syncing. Its tables start with sync_ and are not known to Room, which leaves them
 * alone. They are set up each time the database opens, so they need no migration either.
 */
object ChangeLog : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) = setUp(ConnectionDb(connection))

    private const val TICK = "UPDATE sync_clock SET now = MAX(now + 1, CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER))"
    private const val NOW = "(SELECT now FROM sync_clock)"

    suspend fun setUp(db: Db) {
        // Times never go backwards, not even when the tablet's clock does.
        db.run("CREATE TABLE IF NOT EXISTS sync_clock (now INTEGER NOT NULL, applying INTEGER NOT NULL)")
        db.run("INSERT INTO sync_clock SELECT 0, 0 WHERE NOT EXISTS (SELECT 1 FROM sync_clock)")
        // A row is waiting to be sent while changed is later than sent.
        db.run(
            "CREATE TABLE IF NOT EXISTS sync_rows (tbl TEXT NOT NULL, id TEXT NOT NULL, born INTEGER NOT NULL, dead INTEGER NOT NULL, " +
                "changed INTEGER NOT NULL, sent INTEGER NOT NULL, rev INTEGER NOT NULL, PRIMARY KEY (tbl, id)) WITHOUT ROWID",
        )
        db.run("CREATE INDEX IF NOT EXISTS sync_waiting ON sync_rows (changed) WHERE changed > sent")
        db.run("CREATE TABLE IF NOT EXISTS sync_cols (tbl TEXT NOT NULL, id TEXT NOT NULL, col TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (tbl, id, col)) WITHOUT ROWID")
        db.run("CREATE TABLE IF NOT EXISTS sync_inbox (tbl TEXT NOT NULL, id TEXT NOT NULL, state TEXT NOT NULL, PRIMARY KEY (tbl, id))")
        db.run("CREATE TABLE IF NOT EXISTS sync_files (folder TEXT NOT NULL, name TEXT NOT NULL, unusedSince INTEGER, PRIMARY KEY (folder, name))")
        db.run("CREATE TABLE IF NOT EXISTS sync_notes (name TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)")

        // Documents that several people write on, and which change of each row the others already have. See together/Boards.
        db.run("CREATE TABLE IF NOT EXISTS sync_boards (doc TEXT NOT NULL PRIMARY KEY, board TEXT NOT NULL, code TEXT NOT NULL, own INTEGER NOT NULL, rev INTEGER NOT NULL)")
        db.run("CREATE TABLE IF NOT EXISTS sync_shared (doc TEXT NOT NULL, tbl TEXT NOT NULL, id TEXT NOT NULL, changed INTEGER NOT NULL, PRIMARY KEY (doc, tbl, id)) WITHOUT ROWID")

        val present = db.list("SELECT name, sql FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'sync!_%' ESCAPE '!'") {
            it.getText(0) to it.getText(1)
        }.toMap()
        for (table in db.syncedTables()) {
            val wanted = triggers(table)
            if (wanted.all { (name, sql) -> present[name] == sql }) continue
            for ((name, sql) in wanted) {
                db.run("DROP TRIGGER IF EXISTS $name")
                db.run(sql)
            }
            // Rows from before the triggers, such as everything written by earlier versions of the app.
            db.run(TICK)
            db.run(
                "INSERT INTO sync_rows SELECT '${table.name}', id, $NOW, 0, $NOW, 0, 0 FROM \"${table.name}\" " +
                    "WHERE id NOT IN (SELECT id FROM sync_rows WHERE tbl = '${table.name}')",
            )
        }
    }

    /** For changes that come from another tablet and already have their times. Use inside a write. */
    suspend fun <R> Db.withoutLogging(block: suspend () -> R): R {
        run("UPDATE sync_clock SET applying = 1")
        try {
            return block()
        } finally {
            run("UPDATE sync_clock SET applying = 0")
        }
    }

    // No "OR REPLACE" in here: the statement that fires a trigger can override it.
    private fun triggers(table: Table): Map<String, String> {
        val t = table.name
        val columns = table.columns.filter { it != "id" }
        fun differs(column: String) = (Synced.together[t]?.find { column in it }?.filter { it in table.columns } ?: listOf(column))
            .joinToString(" OR ", "(", ")") { "OLD.\"$it\" IS NOT NEW.\"$it\"" }
        fun trigger(name: String, event: String, also: String, vararg steps: String) =
            name to "CREATE TRIGGER $name AFTER $event ON \"$t\" WHEN (SELECT applying FROM sync_clock) = 0$also BEGIN $TICK; ${steps.joinToString("; ")}; END"

        return listOfNotNull(
            trigger(
                "sync_add_$t", "INSERT", "",
                "DELETE FROM sync_cols WHERE tbl = '$t' AND id = NEW.id",
                "UPDATE sync_rows SET born = $NOW, changed = $NOW WHERE tbl = '$t' AND id = NEW.id",
                "INSERT INTO sync_rows SELECT '$t', NEW.id, now, 0, now, 0, 0 FROM sync_clock WHERE NOT EXISTS (SELECT 1 FROM sync_rows WHERE tbl = '$t' AND id = NEW.id)",
            ),
            if (columns.isEmpty()) null else trigger(
                "sync_edit_$t", "UPDATE", columns.joinToString(" OR ", " AND (", ")", transform = ::differs),
                *columns.flatMap { c ->
                    listOf(
                        "DELETE FROM sync_cols WHERE tbl = '$t' AND id = NEW.id AND col = '$c' AND ${differs(c)}",
                        "INSERT INTO sync_cols SELECT '$t', NEW.id, '$c', now FROM sync_clock WHERE ${differs(c)}",
                    )
                }.toTypedArray(),
                "UPDATE sync_rows SET changed = $NOW WHERE tbl = '$t' AND id = NEW.id",
            ),
            trigger(
                "sync_drop_$t", "DELETE", "",
                "DELETE FROM sync_cols WHERE tbl = '$t' AND id = OLD.id",
                "UPDATE sync_rows SET dead = $NOW, changed = $NOW WHERE tbl = '$t' AND id = OLD.id",
            ),
        ).toMap()
    }
}

/** For the one moment Room hands over a bare connection, and for tests. */
class ConnectionDb(private val connection: SQLiteConnection) : Db {
    override suspend fun <R> use(sql: String, vararg args: Any?, block: (SQLiteStatement) -> R): R =
        connection.prepare(sql).use {
            it.bind(args)
            block(it)
        }
}
