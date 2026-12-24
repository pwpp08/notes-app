package io.github.pwpp08.notes.sync

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sends and fetches the files that rows mention. Files are never rewritten, so having one by
 * its name is enough. sync_files lists the ones known to be on the server.
 */
class Files(private val tables: Tables, private val server: SyncServer, private val root: File, private val now: () -> Long) {
    suspend fun exchange() {
        val (used, sent) = tables.read { db ->
            db.filesInUse(db.syncedTables()) to
                db.list("SELECT folder, name, unusedSince FROM sync_files") { Triple(it.getText(0), it.getText(1), if (it.isNull(2)) null else it.getLong(2)) }
        }
        val onServer = sent.map { it.first to it.second }.toSet()
        for ((folder, name) in used) {
            val here = File(File(root, folder), name)
            val done = when {
                !here.exists() -> fetch(folder, name, here)
                (folder to name) in onServer -> continue
                here.length() > LIMIT -> false.also { Log.w("Sync", "$folder/$name is too large to sync") }
                else -> send(folder, name, here)
            }
            if (done) remember(folder, name)
        }
        tidy(used, sent)
    }

    /** One file that is refused must not hold up the others. */
    private suspend fun send(folder: String, name: String, file: File): Boolean = try {
        server.upload(folder, name, file)
        true
    } catch (e: RefusedException) {
        if (e.status == 401 || e.status == 403) throw e
        Log.w("Sync", "$folder/$name was refused", e)
        false
    }

    private suspend fun fetch(folder: String, name: String, here: File): Boolean {
        val part = File(root, "$folder/$name.part")
        withContext(Dispatchers.IO) { part.parentFile!!.mkdirs() }
        return try {
            server.download(folder, name, part) && withContext(Dispatchers.IO) { part.renameTo(here) }
        } finally {
            withContext(Dispatchers.IO) { part.delete() }
        }
    }

    private suspend fun remember(folder: String, name: String) = tables.write { db ->
        db.run("DELETE FROM sync_files WHERE folder = ? AND name = ?", folder, name)
        db.run("INSERT INTO sync_files VALUES (?, ?, NULL)", folder, name)
    }

    /** Undo can bring back a picture, so files wait a month after their last use before they go. */
    private suspend fun tidy(used: Set<Pair<String, String>>, sent: List<Triple<String, String, Long?>>) {
        val old = mutableListOf<Pair<String, String>>()
        tables.write { db ->
            for ((folder, name, unusedSince) in sent) {
                val isUsed = (folder to name) in used
                if (!isUsed && unusedSince != null && now() - unusedSince > MONTH) old += folder to name
                if (isUsed == (unusedSince != null)) {
                    db.run("UPDATE sync_files SET unusedSince = ? WHERE folder = ? AND name = ?", if (isUsed) null else now(), folder, name)
                }
            }
        }
        for (some in old.chunked(100)) {
            server.delete(some)
            withContext(Dispatchers.IO) { for ((folder, name) in some) File(File(root, folder), name).delete() }
            tables.write { db -> for ((folder, name) in some) db.run("DELETE FROM sync_files WHERE folder = ? AND name = ?", folder, name) }
        }
    }

    private companion object {
        const val LIMIT = 50L * 1024 * 1024
        const val MONTH = 30L * 24 * 3_600_000
    }
}
