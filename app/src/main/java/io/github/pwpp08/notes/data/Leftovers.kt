package io.github.pwpp08.notes.data

import android.util.Log
import io.github.pwpp08.notes.sync.Synced
import io.github.pwpp08.notes.sync.Tables
import io.github.pwpp08.notes.sync.filesInUse
import io.github.pwpp08.notes.sync.syncedTables
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Deletes files that no row mentions any more, such as a picture taken off its page. Undo can
 * bring one back and a new file is there before its row, so each waits a month from when it was
 * first found unused. Sync does the same for the copies on the server.
 */
class Leftovers(
    private val tables: Tables,
    /** Holds the folders named in [Synced.files]. */
    private val root: File,
    /** Remembers since when each file is unused. */
    private val record: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun clear() = withContext(Dispatchers.IO) {
        try {
            val since = sinceWhen()
            val still = JSONObject()
            val (known, used) = tables.read { db -> db.syncedTables().let { it to db.filesInUse(it) } }
            // A folder counts only while every column that names its files can be read.
            val folders = Synced.files.groupBy { it.folder }
                .filterValues { all -> all.all { c -> known.any { it.name == c.table && c.column in it.columns } } }.keys
            for (folder in folders) for (file in File(root, folder).listFiles().orEmpty()) {
                if (!file.isFile || (folder to file.name) in used) continue
                val key = "$folder/${file.name}"
                val first = since.optLong(key, now())
                if (now() - first <= MONTH || !file.delete()) still.put(key, first)
            }
            record.writeText(still.toString())
        } catch (e: IOException) {
            Log.w("Leftovers", "Could not clear up", e)
        }
    }

    private fun sinceWhen() = try {
        if (record.exists()) JSONObject(record.readText()) else JSONObject()
    } catch (_: JSONException) {
        JSONObject()
    }

    private companion object {
        const val MONTH = 30L * 24 * 3_600_000
    }
}
