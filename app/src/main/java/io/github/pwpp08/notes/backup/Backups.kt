package io.github.pwpp08.notes.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.edit
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.sync.Sync
import io.github.pwpp08.notes.sync.Tables
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** Saves and restores backups in the app's own scope, so turning the tablet does not interrupt one. */
class Backups(
    private val context: Context,
    tables: Tables,
    root: File,
    private val store: LibraryStore,
    private val ink: InkStore,
    private val widgets: WidgetStore,
    private val settings: SharedPreferences,
    private val scope: CoroutineScope,
    /** Null until there are accounts. */
    val sync: Sync? = null,
    /** Whose choices go along in a backup. */
    private val tools: Tools? = null,
) {
    data class State(
        /** What is being done, or null. */
        val busy: String? = null,
        /** Opened and checked, waiting for a yes. */
        val opened: Backup.Opened? = null,
        /** How the last thing went. */
        val message: String? = null,
        val lastSaved: Long? = null,
        val canGoBack: Boolean = false,
        /** Goes up with every restore, so the app can leave what was on screen. */
        val restores: Int = 0,
    )

    private val folder = File(root, "backup")
    private val backup = Backup(tables, root, File(folder, "opened"))

    /** Everything as it was before the last restore. */
    private val before = File(folder, "before-restore.zip")
    private val _state = MutableStateFlow(
        State(lastSaved = settings.getLong(LAST, 0).takeIf { it > 0 }, canGoBack = before.exists()),
    )
    val state: StateFlow<State> = _state.asStateFlow()

    fun saveTo(target: Uri) = work(tr("Saving your notes\u2026")) {
        val made = File(folder, "new.zip")
        try {
            val summary = write(made)
            try {
                val out = context.contentResolver.openOutputStream(target, "wt") ?: throw FileNotFoundException()
                out.use { to -> made.inputStream().use { it.copyTo(to) } }
            } catch (e: Exception) {
                // Half a backup is worse than none.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
                throw e
            }
            settings.edit { putLong(LAST, summary.createdAt) }
            val missing = if (summary.missing == 0) "" else tr(" {0} not on this device yet, so save another backup later.", files(summary.missing))
            it.copy(lastSaved = summary.createdAt, message = tr("Backup saved.{0}", missing))
        } finally {
            made.delete()
        }
    }

    fun open(source: Uri) = work(tr("Checking the backup\u2026")) {
        it.copy(opened = context.read(source).use { input -> backup.open(input) })
    }

    private fun Context.read(source: Uri): InputStream = contentResolver.openInputStream(source) ?: throw FileNotFoundException()

    fun restore() {
        val opened = state.value.opened ?: return
        work(tr("Restoring\u2026")) {
            write(File(folder, "keep.zip")).let { File(folder, "keep.zip").renameTo(before) }
            putBack(opened)
            it.copy(opened = null, canGoBack = true, message = tr("Your notes are back as they were in the backup."))
        }
    }

    fun goBack() = work(tr("Going back\u2026")) {
        putBack(before.inputStream().use { input -> backup.open(input) })
        before.delete()
        it.copy(canGoBack = false, message = tr("Your notes are back as they were before the restore."))
    }

    fun cancel() {
        _state.update { if (it.busy == null) it.copy(opened = null) else it }
    }

    fun forgetMessage() {
        _state.update { it.copy(message = null) }
    }

    private suspend fun write(file: File): Backup.Summary {
        ink.finishWriting()
        widgets.finishWriting()
        folder.mkdirs()
        val library = store.library.filterNotNull().first()
        return file.outputStream().use { backup.save(it, tools?.chosen().orEmpty() + mapOf("userName" to library.userName, "theme" to library.theme.name)) }
    }

    private suspend fun putBack(opened: Backup.Opened) {
        ink.finishWriting()
        widgets.finishWriting()
        backup.restore(opened)
        val theme = ThemeChoice.entries.find { it.name == opened.summary.settings["theme"] } ?: ThemeChoice.System
        store.setYou(opened.summary.settings["userName"].orEmpty(), theme)
        withContext(Dispatchers.Main) { tools?.restore(opened.summary.settings) }
        ink.changedElsewhere()
        widgets.changedElsewhere()
        _state.update { it.copy(restores = it.restores + 1) }
    }

    private fun work(what: String, block: suspend (State) -> State) {
        if (state.value.busy != null) return
        _state.update { it.copy(busy = what, message = null) }
        scope.launch {
            try {
                val done = withContext(Dispatchers.IO) { block(state.value) }
                _state.update { done.copy(busy = null, restores = it.restores) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                Log.w("Backups", "Not a usable backup", e)
                _state.update { it.copy(busy = null, opened = null, message = e.message) }
            } catch (e: Exception) {
                Log.e("Backups", "$what failed", e)
                val why = when (e) {
                    is IOException, is SecurityException -> tr("That file could not be used. Check that there is enough space, or choose another place.")
                    else -> tr("That did not work. Your notes were not changed.")
                }
                _state.update { it.copy(busy = null, opened = null, message = why) }
            }
        }
    }

    private fun files(count: Int) = if (count == 1) tr("One file is") else tr("{0} files are", count)

    private companion object {
        const val LAST = "lastBackup"
    }
}
