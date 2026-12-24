package io.github.pwpp08.notes.sync

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/** A tablet without the tablet: a real database with the app's own tables, as last built by Room. */
class Tablet(val root: File, server: SyncServer? = null, val session: TestSession = TestSession("jo")) : Tables {
    private val connection = BundledSQLiteDriver().open(":memory:")
    private val db = ConnectionDb(connection)
    private val lock = Mutex()
    val sync = server?.let { Sync(this, session, it, root) }

    suspend fun prepare() = apply {
        val latest = File("schemas/io.github.pwpp08.notes.data.NotesDatabase").listFiles()!!.maxBy { it.nameWithoutExtension.toInt() }
        val entities = JSONObject(latest.readText()).getJSONObject("database").getJSONArray("entities")
        for (i in 0 until entities.length()) entities.getJSONObject(i).let {
            connection.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", it.getString("tableName")))
        }
        ChangeLog.setUp(db)
    }

    override suspend fun <R> read(block: suspend (Db) -> R): R = lock.withLock { block(db) }

    override suspend fun <R> write(block: suspend (Db) -> R): R = lock.withLock {
        connection.execSQL("BEGIN IMMEDIATE")
        try {
            block(db).also { connection.execSQL("COMMIT") }
        } catch (e: Throwable) {
            connection.execSQL("ROLLBACK")
            throw e
        }
    }

    suspend fun sql(sql: String, vararg args: Any?) = write { it.run(sql, *args) }

    suspend fun setUp() = write { ChangeLog.setUp(it) }

    suspend fun space(id: String, name: String = id, at: Long = 1) =
        sql("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES (?, ?, ?, ?)", id, name, at, at)

    suspend fun doc(id: String, name: String = id, space: String = "s") =
        sql("INSERT INTO docs (id, spaceId, name, type, createdAt, editedAt, changedAt) VALUES (?, ?, ?, 'Notebook', 1, 1, 1)", id, space, name)

    suspend fun page(id: String, doc: String) =
        sql("INSERT INTO pages (id, docId, position, createdAt, changedAt) VALUES (?, ?, 0, 1, 1)", id, doc)

    suspend fun stroke(id: String, page: String, ink: ByteArray = byteArrayOf(1, 2, -3)) = sql(
        "INSERT INTO strokes (id, pageId, z, kind, color, size, place_a, place_b, place_c, place_d, place_e, place_f, inputs, changedAt) " +
            "VALUES (?, ?, 1, 'Pen', -16777216, 2.5, 1, 0, 0, 0, 1, 0.1, ?, 1)",
        id, page, ink,
    )

    /** Every row of every table, to compare tablets by. */
    suspend fun contents(): Map<String, List<String>> = read { db ->
        db.syncedTables().associate { t ->
            t.name to db.list("SELECT * FROM \"${t.name}\" ORDER BY id") { row -> t.columns.indices.joinToString("|") { plain(row.value(it)) } }
        }
    }

    suspend fun one(sql: String): Any? = read { db -> db.first(sql) { it.value(0) } }
    suspend fun waiting() = Changes(this).waiting(rows = 100_000, bytes = Int.MAX_VALUE).size
    fun close() = connection.close()
}
