package io.github.pwpp08.notes.backup

import io.github.pwpp08.notes.sync.Db
import io.github.pwpp08.notes.sync.Synced
import io.github.pwpp08.notes.sync.Table
import io.github.pwpp08.notes.sync.Tables
import io.github.pwpp08.notes.sync.filesInUse
import io.github.pwpp08.notes.sync.isFileName
import io.github.pwpp08.notes.sync.plain
import io.github.pwpp08.notes.sync.run
import io.github.pwpp08.notes.sync.first
import io.github.pwpp08.notes.sync.list
import io.github.pwpp08.notes.sync.syncedTables
import io.github.pwpp08.notes.together.forgetBoards
import io.github.pwpp08.notes.sync.toJson
import io.github.pwpp08.notes.sync.toValues
import io.github.pwpp08.notes.sync.value
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Why a file cannot be restored. The message is shown to the person. */
class BackupException(message: String, cause: Exception? = null) : Exception(message, cause)

/**
 * Everything in one zip file: manifest.json, one rows/<table>.jsonl for each table with a row
 * on each line, and files/<folder>/<name>. Tables and columns go by name, so a backup can be
 * restored by any later version of the app.
 */
class Backup(
    private val tables: Tables,
    /** Holds the folders named in [Synced.files]. */
    private val root: File,
    /** For unpacking, on the same disk as [root]. */
    private val scratch: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What a backup holds. [missing] counts files that were not on the tablet, such as ones still downloading. */
    class Summary(val createdAt: Long, val docs: Int, val missing: Int, val settings: Map<String, String>)

    /** An unpacked and checked backup, waiting for a yes. */
    class Opened internal constructor(val summary: Summary, internal val folder: File, internal val rows: Map<String, Int>)

    suspend fun save(out: OutputStream, settings: Map<String, String>): Summary = tables.read { db ->
        withZip(out) { zip ->
            val known = db.syncedTables()
            val used = db.filesInUse(known)
            val (here, missing) = used.partition { (folder, name) -> File(File(root, folder), name).isFile }
            val counts = known.associate { it.name to db.count(it.name) }
            val summary = Summary(now(), db.liveDocs(), missing.size, settings)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(
                JSONObject().put("format", FORMAT).put("createdAt", summary.createdAt).put("docs", summary.docs)
                    .put("missing", summary.missing).put("settings", JSONObject(settings)).put("rows", JSONObject(counts))
                    .put("files", here.size).toString(2).toByteArray(),
            )
            for (table in known) {
                zip.putNextEntry(ZipEntry("rows/${table.name}.jsonl"))
                db.use("SELECT * FROM \"${table.name}\" ORDER BY id") { row ->
                    while (row.step()) {
                        val values = (0 until row.getColumnCount()).associate { row.getColumnName(it) to row.value(it) }
                        zip.write((values.toJson().toString() + "\n").toByteArray())
                    }
                }
            }
            for ((folder, name) in here) {
                zip.putNextEntry(ZipEntry("files/$folder/$name"))
                File(File(root, folder), name).inputStream().use { it.copyTo(zip) }
            }
            summary
        }
    }

    private inline fun <R> withZip(out: OutputStream, block: (ZipOutputStream) -> R): R {
        val zip = ZipOutputStream(out.buffered())
        val result = block(zip)
        zip.closeEntry()
        zip.finish()
        zip.flush()
        return result
    }

    /** Unpacks and checks a backup without touching any notes. */
    suspend fun open(input: InputStream): Opened = withContext(Dispatchers.IO) {
        scratch.deleteRecursively()
        scratch.mkdirs()
        try {
            unpack(input)
            check()
        } catch (e: Exception) {
            scratch.deleteRecursively()
            throw when (e) {
                is ZipException, is JSONException, is IllegalArgumentException -> BackupException(DAMAGED, e)
                // A file cut short ends in the middle of an entry.
                is java.io.EOFException -> BackupException(DAMAGED, e)
                else -> e
            }
        }
    }

    private fun unpack(input: InputStream) {
        val folders = Synced.files.map { it.folder }.toSet()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val name = (zip.nextEntry ?: break).name
                val parts = name.split('/')
                val expected = name == MANIFEST ||
                    parts.size == 2 && parts[0] == "rows" && isFileName(parts[1]) ||
                    parts.size == 3 && parts[0] == "files" && parts[1] in folders && isFileName(parts[2])
                if (!expected) continue
                val target = File(scratch, name)
                target.parentFile!!.mkdirs()
                target.outputStream().use { zip.copyTo(it) }
            }
        }
    }

    private suspend fun check(): Opened {
        val file = File(scratch, MANIFEST)
        if (!file.exists()) throw BackupException(tr("This is not a Notely backup."))
        val manifest = JSONObject(file.readText())
        if (manifest.getInt("format") > FORMAT) throw BackupException(NEWER)
        val known = tables.read { it.syncedTables() }.associateBy { it.name }
        val rows = manifest.getJSONObject("rows").let { o -> o.keys().asSequence().associateWith { o.getInt(it) } }
        for ((name, count) in rows) {
            // An empty table that this version does not have holds nothing to lose.
            val table = known[name] ?: if (count == 0) continue else throw BackupException(NEWER)
            var found = 0
            readRows(scratch, name) { row ->
                if (row["id"] !is String) throw BackupException(DAMAGED)
                if (row.keys.any { it !in table.columns && row[it] != null }) throw BackupException(NEWER)
                found++
            }
            if (found != count) throw BackupException(DAMAGED)
        }
        val files = File(scratch, "files").walk().count { it.isFile }
        if (files != manifest.getInt("files")) throw BackupException(DAMAGED)
        val settings = manifest.getJSONObject("settings").let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        val summary = Summary(manifest.getLong("createdAt"), manifest.getInt("docs"), manifest.getInt("missing"), settings)
        return Opened(summary, scratch, rows.filterKeys { it in known })
    }

    private inline fun readRows(folder: File, table: String, use: (Map<String, Any?>) -> Unit) {
        val file = File(folder, "rows/$table.jsonl")
        if (!file.exists()) throw BackupException(DAMAGED)
        file.bufferedReader().use { lines ->
            while (true) use(JSONObject(lines.readLine() ?: break).toValues())
        }
    }

    /**
     * Makes the notes exactly what they were in the backup: fully, or not at all. Only rows
     * that differ are written, so a tablet that syncs sends just those. Tables that did not
     * exist yet when the backup was made are left as they are.
     */
    suspend fun restore(backup: Opened) = withContext(Dispatchers.IO) {
        // Files first, and none are overwritten, so stopping halfway leaves only spare ones.
        for (file in File(backup.folder, "files").walk().filter { it.isFile }) {
            val target = File(root, file.relativeTo(File(backup.folder, "files")).path)
            if (target.exists()) continue
            target.parentFile!!.mkdirs()
            val part = File(target.path + ".part")
            file.copyTo(part, overwrite = true)
            if (!part.renameTo(target)) throw IOException("Could not save ${target.name}")
        }
        tables.write { db ->
            val known = db.syncedTables().associateBy { it.name }
            for (name in backup.rows.keys) db.replace(known.getValue(name), backup.folder)
            // What is missing from an old backup must not be taken away from others who write on the same page.
            db.forgetBoards()
        }
        backup.folder.deleteRecursively()
        Unit
    }

    private suspend fun Db.replace(table: Table, folder: File) {
        val name = "\"${table.name}\""
        val spare = list("SELECT id FROM $name") { it.getText(0) }.toMutableSet()
        readRows(folder, table.name) { all ->
            val row = all.filterKeys { it in table.columns }
            val id = row["id"] as String
            val columns = row.keys.toList()
            val values = columns.map { row[it] }.toTypedArray()
            if (spare.remove(id)) {
                val old = first("SELECT * FROM $name WHERE id = ?", id) { r ->
                    (0 until r.getColumnCount()).associate { r.getColumnName(it) to r.value(it) }
                }!!
                if (row.any { (column, value) -> plain(value) != plain(old[column]) }) {
                    run("UPDATE $name SET ${columns.joinToString { "\"$it\" = ?" }} WHERE id = ?", *values, id)
                }
            } else {
                run("INSERT INTO $name (${columns.joinToString { "\"$it\"" }}) VALUES (${columns.joinToString { "?" }})", *values)
            }
        }
        for (id in spare) run("DELETE FROM $name WHERE id = ?", id)
    }

    private suspend fun Db.count(table: String) = first("SELECT COUNT(*) FROM \"$table\"") { it.getInt(0) }!!
    private suspend fun Db.liveDocs() = first("SELECT COUNT(*) FROM docs WHERE trashedAt IS NULL") { it.getInt(0) }!!

    private companion object {
        const val FORMAT = 1
        const val MANIFEST = "manifest.json"
        val DAMAGED get() = tr("This backup is damaged or incomplete. Your notes were not changed.")
        val NEWER get() = tr("This backup comes from a newer version of the app. Update the app first.")
    }
}
