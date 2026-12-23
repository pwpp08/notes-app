package io.github.pwpp08.notes

import android.app.Application
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.OldLibraryFile
import kotlinx.coroutines.MainScope
import java.io.File

class NotesApplication : Application() {
    /** Lives as long as the app, so turning the tablet never interrupts a save. */
    val store by lazy {
        LibraryStore(
            context = this,
            dao = NotesDatabase.open(this).library(),
            settings = getSharedPreferences("settings", MODE_PRIVATE),
            oldFile = OldLibraryFile(File(filesDir, "library.json")),
            pictures = File(filesDir, "pictures"),
            scope = MainScope(),
        )
    }
}
