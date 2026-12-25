package io.github.pwpp08.notes.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.sync.Sync
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.NotesType
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.RandomAccessFile
import java.text.DateFormat
import java.util.Date

/** Shortcuts go to whatever is open, wherever the focus is. */
class Keys {
    var page: ((KeyEvent) -> Boolean)? = null
}

fun main() {
    val folder = Notes.folder().also { it.mkdirs() }
    // Two of them on one database would get in each other's way. The system lets go of this when the app ends.
    val lock = RandomAccessFile(File(folder, "lock"), "rw").channel.tryLock() ?: return
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val keys = Keys()
    application {
        val notes by produceState<Notes?>(null) { value = Notes.open(folder, scope) }
        val state = rememberWindowState(size = DpSize(1280.dp, 860.dp))
        Window(
            onCloseRequest = {
                exitApplication()
                notes?.let { runBlocking { it.finish() } }
                lock.release()
            },
            state, title = "Notes", icon = remember { BitmapPainter(Notes::class.java.getResourceAsStream("/notes.png")!!.readBytes().decodeToImageBitmap()) }, onKeyEvent = { keys.page?.invoke(it) == true },
        ) { NotesTheme(isSystemInDarkTheme()) { Box(Modifier.fillMaxSize().background(colors.page)) { notes?.let { App(it, scope, keys) } } } }
    }
}

/** Where the person is. */
sealed interface Place {
    data object Home : Place
    data object Cards : Place
    data class In(val spaceId: String, val folderId: String? = null) : Place
    data class Open(val docId: String) : Place
    data class Review(val deckId: String?) : Place
}

@Composable
fun App(notes: Notes, scope: CoroutineScope, keys: Keys, start: Place = Place.Home) {
    val user by notes.userId.collectAsState()
    val library by notes.library.collectAsState()
    val seen = library ?: return
    if (user == null) return SignIn(notes)
    var trail by remember { mutableStateOf(listOf(Place.Home, start).distinct()) }
    var asking by remember { mutableStateOf<Asking?>(null) }
    val tools = remember { Tools() }
    val place = trail.last()
    fun go(to: Place) {
        if (to != place) trail = trail + to
    }
    fun back() {
        if (trail.size > 1) trail = trail.dropLast(1)
    }
    Row(Modifier.fillMaxSize()) {
        // Reading and writing need the room.
        if (place !is Place.Open) {
            Sidebar(notes, seen, place) { trail = if (it == Place.Home) listOf(it) else listOf(Place.Home, it) }
            Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (place) {
                Place.Home -> Home(seen, ::go)
                is Place.In -> Inside(seen, place, ::go, { asking = it })
                is Place.Open -> seen.doc(place.docId)?.let { doc -> DocScreen(notes, doc, tools, scope, keys, ::back) { go(Place.Open(it.id)) } } ?: LaunchedEffect(place) { back() }
                Place.Cards -> DecksScreen(notes) { go(Place.Review(it)) }
                is Place.Review -> ReviewScreen(notes, place.deckId, keys, ::back)
            }
        }
    }
    when (val a = asking) {
        null -> Unit
        is Asking.New -> NameDialog("New ${a.type.label.lowercase()}", seen.untitled(a.type), "Create", { asking = null }) { name ->
            asking = null
            scope.launch {
                val doc = notes.addDoc(name, a.type, a.at.spaceId, a.at.folderId)
                go(Place.Open(doc.id))
            }
        }
        is Asking.Rename -> NameDialog("Rename", a.doc.name, "Save", { asking = null }) { name ->
            asking = null
            scope.launch { notes.rename(a.doc, name) }
        }
    }
}

sealed interface Asking {
    data class New(val type: DocType, val at: Place.In) : Asking
    data class Rename(val doc: Doc) : Asking
}

@Composable
private fun NameDialog(title: String, start: String, button: String, onClose: () -> Unit, onDone: (String) -> Unit) = NotesDialog(title, onClose) {
    var name by remember { mutableStateOf(start) }
    Field("Name", name) { name = it }
    Button(button, name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { onDone(name.trim()) }
}

@Composable
private fun SignIn(notes: Notes) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    Column(Modifier.widthIn(max = 380.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon("notebook_pen", size = 36.dp)
        Txt("Your notes on this computer", style = NotesType.greeting, maxLines = 2)
        Txt("Sign in with the account you use in Notes on your tablet. Your notes, PDFs and flashcards are then copied here and stay the same on both.", color = colors.ink2, maxLines = 5)
        Field("Email", email) { email = it }
        Field("Password", password, secret = true) { password = it }
        problem?.let { Txt(it, color = colors.red, maxLines = 4) }
        Button(if (busy) "One moment\u2026" else "Sign in", email.isNotBlank() && password.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
            busy = true
            problem = null
            scope.launch {
                try {
                    notes.account?.signIn(email, password)
                } catch (e: TutorProblem) {
                    problem = e.message
                } finally {
                    busy = false
                }
            }
        }
        Txt("No account yet? Make one in the app on your tablet, in Settings.", style = NotesType.caption, color = colors.ink3, maxLines = 2)
    }
}

@Composable
private fun Sidebar(notes: Notes, library: Library, place: Place, onGo: (Place) -> Unit) = Column(Modifier.width(248.dp).fillMaxHeight().background(colors.app).padding(12.dp)) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Txt("Notes", Modifier.padding(10.dp), NotesType.title)
        Entry("house", "Home", place == Place.Home) { onGo(Place.Home) }
        Entry("gallery_vertical_end", "Flashcards", place == Place.Cards || place is Place.Review) { onGo(Place.Cards) }
        Txt("Spaces", Modifier.padding(start = 10.dp, top = 18.dp, bottom = 6.dp), NotesType.caption, colors.ink3)
        for (space in library.spaces) {
            Entry("square_stack", space.name, place == Place.In(space.id)) { onGo(Place.In(space.id)) }
            for (folder in library.foldersIn(space.id, null)) Entry("folder_filled", folder.name, place == Place.In(space.id, folder.id), 18, folder.color) { onGo(Place.In(space.id, folder.id)) }
        }
    }
    SyncLine(notes)
}

@Composable
private fun SyncLine(notes: Notes) {
    val scope = rememberCoroutineScope()
    val state by notes.sync.state.collectAsState()
    val person = notes.account?.person?.collectAsState()?.value
    if (state == Sync.State.OtherAccount) {
        Txt("The notes on this computer are from another account.", style = NotesType.caption, color = colors.red, maxLines = 3)
        Button("Add them to this one", primary = false, modifier = Modifier.fillMaxWidth()) { scope.launch { notes.sync.useThisAccount() } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (person != null) Txt(person.name.ifEmpty { person.email }, style = NotesType.strong)
            val line = when (val s = state) {
                Sync.State.Working -> "Syncing\u2026"
                is Sync.State.Done -> "Synced at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(s.at))}"
                Sync.State.Offline -> "No connection"
                Sync.State.Failed -> "Could not sync"
                else -> ""
            }
            Txt(line, style = NotesType.caption, color = colors.ink3)
            if (notes.account != null) Txt("Sign out", Modifier.clickable {
                scope.launch {
                    notes.finish()
                    notes.account.signOut()
                }
            }.padding(vertical = 4.dp), NotesType.caption, colors.ink2)
        }
        IconButton("rotate_cw", "Sync now") { scope.launch { notes.sync.run() } }
    }
}

@Composable
private fun Entry(icon: String, name: String, on: Boolean, indent: Int = 0, color: FolderColor? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(38.dp).clip(NotesShapes.control).background(if (on) colors.key else colors.app).clickable(onClick = onClick).padding(start = (10 + indent).dp, end = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Icon(icon, color?.let { shade(it) } ?: colors.ink2, 18.dp)
    Txt(name)
}

@Composable
private fun shade(color: FolderColor) = when (color) {
    FolderColor.Blue -> colors.folderBlue
    FolderColor.Green -> colors.folderGreen
    FolderColor.Orange -> colors.folderOrange
}

@Composable
private fun Home(library: Library, go: (Place) -> Unit) {
    var search by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp)) {
        Txt(if (library.userName.isBlank()) "Your notes" else "Hello, ${library.userName}", Modifier.padding(top = 36.dp, bottom = 18.dp), NotesType.greeting)
        Box(Modifier.widthIn(max = 460.dp)) { Field("Search", search) { search = it } }
        Txt(if (search.isBlank()) "Recents" else "Found", Modifier.padding(top = 24.dp, bottom = 10.dp), color = colors.ink2)
        val shown = if (search.isBlank()) library.recents.take(60) else library.search(search)
        if (shown.isEmpty()) Txt(if (search.isBlank()) "Your notes show up here once they are synced." else "Nothing has this name.", color = colors.ink3)
        Items(library, shown, go)
    }
}

@Composable
private fun Inside(library: Library, at: Place.In, go: (Place) -> Unit, onAsk: (Asking) -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 32.dp)) {
    val folder = at.folderId?.let(library::folder)
    Row(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(folder?.name ?: library.space(at.spaceId)?.name ?: "", Modifier.weight(1f), NotesType.greeting)
        Button("New canvas", primary = false) { onAsk(Asking.New(DocType.Canvas, at)) }
        Button("New notebook") { onAsk(Asking.New(DocType.Notebook, at)) }
    }
    val inside = library.foldersIn(at.spaceId, at.folderId) + library.docsIn(at.spaceId, at.folderId).sortedByDescending { it.editedAt }
    if (inside.isEmpty()) Txt("Nothing here yet.", color = colors.ink3)
    Items(library, inside, go) { onAsk(Asking.Rename(it)) }
}

@Composable
private fun Items(library: Library, items: List<Item>, go: (Place) -> Unit, onRename: ((Doc) -> Unit)? = null) = LazyVerticalGrid(
    GridCells.Adaptive(230.dp), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    items(items, { it.id }) { item ->
        Row(
            Modifier.fillMaxWidth().height(76.dp).clip(NotesShapes.card).background(colors.surface).border(1.dp, colors.line, NotesShapes.card)
                .clickable {
                    go(
                        when (item) {
                            is Space -> Place.In(item.id)
                            is Folder -> Place.In(item.spaceId, item.id)
                            is Doc -> Place.Open(item.id)
                        },
                    )
                }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (item) {
                is Space -> Icon("square_stack", colors.ink2, 24.dp)
                is Folder -> Icon("folder_filled", shade(item.color), 24.dp)
                is Doc -> when (item.type) {
                    DocType.Canvas -> Icon("square_pen", colors.blue, 24.dp)
                    DocType.Notebook -> Icon("notebook_pen", colors.green, 24.dp)
                    DocType.Pdf -> Icon("book_open", colors.orange, 24.dp)
                }
            }
            Column(Modifier.weight(1f)) {
                Txt(item.name, style = NotesType.strong)
                Txt(if (item is Folder) library.itemCount(item).let { if (it == 1) "1 item" else "$it items" } else library.where(item), style = NotesType.caption, color = colors.ink3)
            }
            if (item is Doc && onRename != null) IconButton("pencil", "Rename", tint = colors.ink3) { onRename(item) }
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(24.dp)) }
}
