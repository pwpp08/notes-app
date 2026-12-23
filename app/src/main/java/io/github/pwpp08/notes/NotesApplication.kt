package io.github.pwpp08.notes

import android.app.Application
import io.github.pwpp08.notes.ai.Account
import io.github.pwpp08.notes.ai.Backend
import io.github.pwpp08.notes.ai.SupabaseTutorServer
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.OldLibraryFile
import io.github.pwpp08.notes.ui.page.Tools
import kotlinx.coroutines.MainScope
import java.io.File

class NotesApplication : Application() {
    /** Lives as long as the app, so turning the tablet or leaving a page never interrupts a save. */
    private val scope = MainScope()
    private val database by lazy { NotesDatabase.open(this) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    val ink by lazy { InkStore(database.ink(), scope) }
    val tools by lazy { Tools(settings) }
    val account by lazy { Account(Backend.Real, File(noBackupFilesDir, "session.json"), scope) }
    val tutor by lazy { Tutor(database.tutors(), SupabaseTutorServer(account), account, File(filesDir, "context"), scope) }
    val store by lazy {
        LibraryStore(
            context = this,
            dao = database.library(),
            settings = settings,
            oldFile = OldLibraryFile(File(filesDir, "library.json")),
            pictures = File(filesDir, "pictures"),
            scope = scope,
            onDeleted = { docs -> tutor.forget(docs.map { it.id }) },
        )
    }
}
