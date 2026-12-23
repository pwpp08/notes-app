package io.github.pwpp08.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.ui.NotesApp
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NotesApp(remember { LibraryStore(File(filesDir, "library.json")) })
        }
    }
}
