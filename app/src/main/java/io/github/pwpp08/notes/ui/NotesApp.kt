package io.github.pwpp08.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.theme.NotesTheme

/** Where the person is. Kept as text so Android can restore it after the app is closed. */
object Place {
    const val HOME = "home"
    const val TUTORS = "tutors"
    const val FLASHCARDS = "flashcards"
    const val RECENTS = "recents"
    fun space(id: String) = "space:$id"
    fun folder(id: String) = "folder:$id"
    fun doc(id: String) = "doc:$id"
}

/** The dialog on screen, if any. */
sealed interface Ask {
    data class NewDocument(val type: DocType, val spaceId: String, val folderId: String?) : Ask
    data class NewFolder(val spaceId: String, val folderId: String?) : Ask
    data object NewSpace : Ask
    data object You : Ask
    data class NotYet(val title: String, val text: String) : Ask
}

@Composable
fun NotesApp(store: LibraryStore) {
    val library = store.library
    val dark = when (library.theme) {
        ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
    }
    var trail by rememberSaveable { mutableStateOf(arrayListOf(Place.HOME)) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val place = trail.last()

    /** Sidebar destinations start a fresh trail, so Back always leads Home and then out. */
    fun jump(to: String) {
        trail = if (to == Place.HOME) arrayListOf(Place.HOME) else arrayListOf(Place.HOME, to)
    }

    fun open(to: String) {
        val seen = trail.indexOf(to)
        trail = ArrayList(if (seen >= 0) trail.take(seen + 1) else trail + to)
    }

    BackHandler(trail.size > 1) { trail = ArrayList(trail.dropLast(1)) }

    // New things land where the person is looking, or in the first space from anywhere else.
    val hereFolder = place.removePrefix("folder:").let(library::folder)
        ?: place.removePrefix("doc:").let(library::doc)?.folderId?.let(library::folder)
    val hereSpace = hereFolder?.spaceId
        ?: place.removePrefix("doc:").let(library::doc)?.spaceId
        ?: place.removePrefix("space:").let(library::space)?.id
        ?: library.spaces.first().id
    fun newDocument(type: DocType) {
        ask = Ask.NewDocument(type, hereSpace, hereFolder?.id)
    }

    NotesTheme(dark) {
        SystemBars(dark)
        Box(Modifier.fillMaxSize().background(colors.page)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 1000.dp
                var expanded by rememberSaveable(wide) { mutableStateOf(wide) }
                // The sidebar's color runs under the status bar; its content does not.
                Row(Modifier.fillMaxSize()) {
                    Sidebar(
                        library = library,
                        place = place,
                        currentSpaceId = hereSpace.takeIf { place.startsWith("space:") || place.startsWith("folder:") },
                        expanded = expanded,
                        onToggle = { expanded = !expanded },
                        onJump = ::jump,
                        onNewDocument = { newDocument(DocType.Canvas) },
                        onNewSpace = { ask = Ask.NewSpace },
                        onYou = { ask = Ask.You },
                    )
                    Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
                    Box(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding()) {
                        Screen(
                            library = library,
                            place = place,
                            onOpen = ::open,
                            onNewDocument = ::newDocument,
                            onNewFolder = { ask = Ask.NewFolder(hereSpace, hereFolder?.id) },
                            onPin = { folder ->
                                store.update { l ->
                                    l.copy(folders = l.folders.map {
                                        if (it.id == folder.id) it.copy(pinned = !it.pinned) else it
                                    })
                                }
                            },
                            onNotYet = { title, text -> ask = Ask.NotYet(title, text) },
                        )
                    }
                }
            }
        }

        val close = { ask = null }
        when (val a = ask) {
            null -> Unit
            is Ask.NewDocument -> CreateDocumentDialog(library, a, close) { type, name, spaceId, folderId ->
                val doc = Doc(newId(), spaceId, folderId, name, type, System.currentTimeMillis())
                store.update { it.copy(docs = it.docs + doc) }
                close()
                open(Place.doc(doc.id))
            }
            is Ask.NewFolder -> CreateFolderDialog(close) { name, color ->
                store.update { it.copy(folders = it.folders + Folder(newId(), a.spaceId, a.folderId, name, color)) }
                close()
            }
            Ask.NewSpace -> CreateSpaceDialog(close) { name ->
                val space = Space(newId(), name)
                store.update { it.copy(spaces = it.spaces + space) }
                close()
                jump(Place.space(space.id))
            }
            Ask.You -> YouDialog(library, close) { name, theme ->
                store.update { it.copy(userName = name, theme = theme) }
            }
            is Ask.NotYet -> NotYetDialog(a, close)
        }
    }
}
