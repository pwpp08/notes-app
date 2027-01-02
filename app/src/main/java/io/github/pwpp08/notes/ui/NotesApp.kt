package io.github.pwpp08.notes.ui

import io.github.pwpp08.notes.style.NoteStyleDialog
import io.github.pwpp08.notes.style.CoverDesign
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ai.AccountDialog
import io.github.pwpp08.notes.ai.NvidiaDialog
import io.github.pwpp08.notes.ai.OutOfQuota
import io.github.pwpp08.notes.ai.OwnKeyDialog
import io.github.pwpp08.notes.ai.AutoCards
import io.github.pwpp08.notes.ai.LocalAutoCards
import io.github.pwpp08.notes.ai.LocalTutor
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.backup.BackupDialog
import io.github.pwpp08.notes.backup.Backups
import io.github.pwpp08.notes.crash.CrashDialog
import io.github.pwpp08.notes.crash.CrashReports
import io.github.pwpp08.notes.cards.CardPlace
import io.github.pwpp08.notes.cards.CardStore
import io.github.pwpp08.notes.cards.HandwritingSheet
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.pdf.ExportDialog
import io.github.pwpp08.notes.pdf.ExportWish
import io.github.pwpp08.notes.pdf.Format
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.PdfRefused
import io.github.pwpp08.notes.pdf.PictureExport
import io.github.pwpp08.notes.pdf.exportNoteText
import io.github.pwpp08.notes.ui.widgets.look
import io.github.pwpp08.notes.reading.LocalReadings
import io.github.pwpp08.notes.reading.Readings
import io.github.pwpp08.notes.reading.WritingTest
import io.github.pwpp08.notes.imports.Imports
import io.github.pwpp08.notes.imports.importFiles
import io.github.pwpp08.notes.imports.nameOf
import kotlinx.coroutines.MainScope
import io.github.pwpp08.notes.scan.LocalPaperScanner
import io.github.pwpp08.notes.scan.ScanDialog
import io.github.pwpp08.notes.scan.addScan
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.settings.SettingsScreen
import io.github.pwpp08.notes.settings.VideoLinks
import io.github.pwpp08.notes.together.Boards
import io.github.pwpp08.notes.together.JoinBoardDialog
import io.github.pwpp08.notes.together.LocalBoards
import io.github.pwpp08.notes.together.ShareBoardDialog
import io.github.pwpp08.notes.ui.page.AttachDialog
import io.github.pwpp08.notes.ui.page.DocChrome
import io.github.pwpp08.notes.ui.page.FolderToolsDialog
import io.github.pwpp08.notes.ui.page.LocalDocChrome
import io.github.pwpp08.notes.ui.page.Goal
import io.github.pwpp08.notes.ui.page.LocalPreviews
import io.github.pwpp08.notes.ui.page.PageScreen
import io.github.pwpp08.notes.ui.page.Previews
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.webAddress
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesTheme
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.update.UpdateDialog
import io.github.pwpp08.notes.update.Updates
import io.github.pwpp08.notes.voice.LocalVoice
import io.github.pwpp08.notes.voice.Voice
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the person is. Kept as text so Android can restore it after the app is closed. */
object Place {
    const val HOME = "home"
    const val TUTORS = "tutors"
    const val FLASHCARDS = CardPlace.HOME
    const val RECENTS = "recents"
    const val SEARCH = "search"
    const val TRASH = "trash"
    const val WRITING_TEST = "writing-test"
    const val TYPEFACE_STUDIO = "typeface-studio"
    const val SETTINGS = "settings"
    fun space(id: String) = "space:$id"
    fun folder(id: String) = "folder:$id"
    fun doc(id: String) = "doc:$id"
}

/**
 * Where the app starts when [chosen] is the page asked for. Home lies under it, so Back leads there and then out, as
 * from the sidebar. A space that is gone, and the tutors on a phone, which has no way to them, leave Home alone.
 */
fun startTrail(chosen: String, library: Library, viewer: Boolean): List<String> {
    val there = when (chosen) {
        Place.TUTORS -> !viewer
        Place.FLASHCARDS -> true
        else -> chosen.startsWith("space:") && library.space(chosen.removePrefix("space:")) != null
    }
    return if (there) listOf(Place.HOME, chosen) else listOf(Place.HOME)
}

fun Item.place() = when (this) {
    is Space -> Place.space(id)
    is Folder -> Place.folder(id)
    is Doc -> Place.doc(id)
}

/** The dialog on screen, if any. */
sealed interface Ask {
    data class NewDocument(val type: DocType, val spaceId: String, val folderId: String?) : Ask
    data class FolderTools(val folder: Folder) : Ask
    data class NewFolder(val spaceId: String, val folderId: String?) : Ask
    data object NewSpace : Ask
    data class Rename(val item: Item) : Ask
    data class Move(val item: Item) : Ask
    data class MoveMany(val docs: List<Doc>) : Ask
    data class OpenUrl(val url: String, val title: String?) : Ask
    /** [page] is the one on the screen, when there are others too. */
    data class Export(val doc: Doc, val page: String? = null) : Ask
    data class Attach(val home: Doc) : Ask
    data class DeleteForever(val items: List<Item>) : Ask
    /** Writing on a document with others. */
    data class Share(val doc: Doc) : Ask
    data class EditCover(val doc: Doc) : Ask
    data object Join : Ask
    data object Account : Ask
    data object OwnKey : Ask
    data object Nvidia : Ask
    data object Backup : Ask
    data object Update : Ask
    data object Crash : Ask
    data object Privacy : Ask
    data class NotYet(val title: String, val text: String) : Ask
}

/** Opens another [Place], for what is too deep down to be handed [Actions]. */
val LocalGoTo = staticCompositionLocalOf<(String) -> Unit> { {} }

/** What the screens can set in motion. */
interface Actions {
    fun open(place: String)
    /** Jumps straight to a breadcrumb ancestor with a clean back trail. */
    fun openCrumb(place: String) = open(place)
    /** Opens a notebook or canvas in the browser-style multi-notebook tab bar. */
    fun openInTabs(doc: Doc)
    fun show(goal: Goal)
    fun newDocument(type: DocType)
    /** 1-tap notebook in the current space or folder, opened right away. */
    fun quickNote()
    /** 1-tap notebook opened right away with a voice recording started. */
    fun quickRecord()
    /** PDFs and the notes of other apps. */
    fun importFiles()
    /** Takes photos of paper, for new pages of [into] or a new notebook. */
    fun scanPaper(into: Doc? = null)
    /** Goes to another tab over [home]: the notebook itself or one of its PDFs. */
    fun flip(home: Doc, to: Doc)
    /** Picks new files and puts them at hand in [home]. */
    fun attachFiles(home: Doc)
    fun attach(home: Doc, pdf: Doc)
    fun detach(home: Doc, pdf: Doc)
    fun move(item: Item, spaceId: String, folderId: String?)
    fun ask(ask: Ask)
    fun togglePin(folder: Folder)
    fun toggleStar(doc: Doc)
    fun setStyle(doc: Doc, cover: String?, layout: String? = doc.layout)
    fun choosePicture(space: Space)
    fun trash(item: Item)
    /** As [trash], with one notice and one Undo for all. */
    fun trashAll(docs: List<Doc>)
    fun restore(item: Item)
}

/** Opens the document a snapshot was taken from, at the very place. */
val LocalGoToSource = staticCompositionLocalOf<(PlacedItem) -> Unit> { {} }

/** Null leaves the choice to the document, whose own paper is squared for a notebook and dotted for a canvas. */
private fun Settings.paperFor(type: DocType) = paper.takeIf { type == DocType.Notebook && it != Paper.Grid }

/** Asks for a new file of a type, both given at the time. */
private object CreateFile : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>) =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.first).putExtra(Intent.EXTRA_TITLE, input.second)

    override fun parseResult(resultCode: Int, intent: Intent?) = intent?.takeIf { resultCode == Activity.RESULT_OK }?.data
}

/** A line at the bottom of the screen, with a way back when there is one. */
private class Notice(val text: String, val stays: Boolean = false, val full: Boolean = false, val undo: (() -> Unit)? = null)

@Composable
fun NotesApp(
    store: LibraryStore, ink: InkStore, widgets: WidgetStore, cards: CardStore, tools: Tools, tutor: Tutor, autoCards: AutoCards, voice: Voice,
    backups: Backups? = null, readings: Readings? = null, updates: Updates? = null, crashes: CrashReports? = null, boards: Boards? = null,
    imports: Imports? = null,
    incomingFiles: List<Uri> = emptyList(), onConsumeIncomingFiles: () -> Unit = {},
    incomingUrl: Pair<String, String?>? = null, onConsumeIncomingUrl: () -> Unit = {},
) {
    val loaded by store.library.collectAsState()
    val library = loaded
    val dark = when (library?.theme) {
        null, ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val taking = imports ?: remember { Imports(MainScope()) }
    val links = remember(context, browser) { VideoLinks(context, tools.choices, browser) }
    val choices = tools.choices
    LaunchedEffect(choices.speech) { Words.speech = choices.speech }
    NotesTheme(dark, choices.darkness, choices.whitePaper) {
        SystemBars(dark)
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.page)) {
            val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
            val turn = LocalLayoutDirection.current
            val room = Room.of(maxWidth, maxHeight, sides.calculateLeftPadding(turn) + sides.calculateRightPadding(turn)).copy(viewer = tools.phone)
            SideEffect {
                tools.sideways = !room.upright
            }
            CompositionLocalProvider(
                LocalRoom provides room,
                LocalPreviews provides remember(ink, tools, voice) { Previews(ink, tools, voice) },
                LocalPictures provides store.pictures, LocalPdfs provides store.pdfs, LocalCards provides cards, LocalTutor provides tutor,
                LocalVoice provides voice,
                LocalReadings provides readings,
                LocalBoards provides boards,
                LocalAutoCards provides autoCards,
                LocalSettings provides choices, LocalUriHandler provides links,
            ) {
                if (library == null) return@CompositionLocalProvider
                var welcome by rememberSaveable { mutableStateOf(store.isNew(library)) }
                if (welcome) Welcome { name ->
                    store.setYou(name, library.theme)
                    welcome = false
                } else LoadedApp(store, library, ink, backups, updates, crashes, tools, taking, incomingFiles, onConsumeIncomingFiles, widgets, incomingUrl, onConsumeIncomingUrl) { doc, home, actions, onNotice ->
                    PageScreen(
                        doc, home, library, ink, widgets, tools, actions, onNotice,
                        onDesk = { desk -> scope.launch { store.setDesk(doc, desk) } },
                        onPenButton = { button -> scope.launch { store.setPenButton(home ?: doc, button?.name) } },
                        onOpen = { actions.open(Place.doc(it.id)) },
                        onNew = { type -> store.addDoc(library.untitled(type), type, doc.spaceId, doc.folderId, paper = choices.paperFor(type)) },
                    )
                }
                // Over everything, whichever screen asked for it.
                cards.writing?.let { writing -> key(writing.title) { HandwritingSheet(cards, writing, tools) } }
            }
        }
    }
}

@Composable
private fun LoadedApp(
    store: LibraryStore,
    library: Library,
    ink: InkStore,
    backups: Backups?,
    updates: Updates?,
    crashes: CrashReports?,
    tools: Tools,
    imports: Imports,
    incomingFiles: List<Uri>,
    onConsumeIncomingFiles: () -> Unit,
    widgetStore: WidgetStore,
    incomingUrl: Pair<String, String?>?,
    onConsumeIncomingUrl: () -> Unit,
    page: @Composable (Doc, home: Doc?, Actions, onNotice: (String) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val readings = LocalReadings.current
    // Only for a fresh start: Android brings back the page a person was on when it had closed the app by itself.
    val viewer = LocalRoom.current.viewer
    var trail by rememberSaveable { mutableStateOf(ArrayList(startTrail(tools.choices.openOn, library, viewer))) }
    var openTabs by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val dragState = remember { LibraryDragState() }
    val selecting = remember { Selecting() }
    var ask by remember { mutableStateOf<Ask?>(null) }
    // A notebook or canvas shows only its toolbar, until this is asked for from its More tools.
    var showDocHeader by rememberSaveable { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Notice?>(null) }
    val place = trail.last()

    // Files from another app, while the person says where they go. Saved, so turning the tablet keeps them.
    var shared by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    LaunchedEffect(incomingFiles) {
        if (incomingFiles.isNotEmpty()) {
            tools.finishWriting()
            ask = null
            shared = incomingFiles.mapTo(ArrayList()) { it.toString() }
            onConsumeIncomingFiles()
        }
    }
    LaunchedEffect(incomingUrl) {
        if (incomingUrl != null) {
            ask = Ask.OpenUrl(incomingUrl.first, incomingUrl.second)
            onConsumeIncomingUrl()
        }
    }

    LaunchedEffect(library) {
        val pruned = TabList.prune(openTabs) { tab ->
            library.doc(tab.removePrefix("doc:"))?.let(TabList::isTabDoc) == true
        }
        if (pruned.size != openTabs.size) openTabs = ArrayList(pruned)
    }

    /** Every way of moving through the app comes past here, so fresh ink is safe before its page goes. */
    fun go(to: List<String>) {
        tools.finishWriting()
        // A PDF starts to be read as it is asked for, not only once its screen is made.
        to.lastOrNull()?.takeIf { it.startsWith("doc:") && it != trail.lastOrNull() }?.let { library.doc(it.removePrefix("doc:")) }?.let { doc ->
            doc.pdf?.let { pdf -> scope.launch { store.pdfs.warm(pdf, (tools.pageNumber(doc.id) ?: 1) - 1) } }
        }
        trail = ArrayList(to)
    }

    /**
     * One step back, and never past the first place. Two Backs can land before the screen is drawn
     * again, such as a double tap on a busy tablet, while the first has already left nothing to leave.
     */
    fun back() {
        if (trail.size > 1) go(trail.dropLast(1))
    }

    /** Sidebar destinations start a fresh trail, so Back always leads Home and then out. */
    fun jump(to: String) {
        go(if (to == Place.HOME) listOf(Place.HOME) else listOf(Place.HOME, to))
    }

    // A restore may take away whatever is open.
    val restores = backups?.state?.collectAsState()?.value?.restores ?: 0
    var seenRestores by rememberSaveable { mutableIntStateOf(restores) }
    LaunchedEffect(restores) {
        if (restores > seenRestores) jump(Place.HOME)
        seenRestores = restores
    }

    var scanTo by rememberSaveable { mutableStateOf<String?>(null) }
    // Photos of paper, one for each sheet. Unlike the other questions this one outlives a turned screen: photographing again is work.
    var scanned by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val scanner = LocalPaperScanner.current.remember { photos -> scanned = photos.mapTo(ArrayList()) { it.toString() } }

    // A new version and a crash report come up on Home only, never while the person writes, studies or records.
    val crash = crashes?.report?.collectAsState()?.value
    val offered = updates?.state?.collectAsState()?.value?.offer == true
    val recording = LocalVoice.current.live != null
    LaunchedEffect(crash, offered, place, ask, recording, scanned, shared) {
        if (recording || scanned.isNotEmpty() || shared.isNotEmpty() || place != Place.HOME || ask != null) return@LaunchedEffect
        if (crash?.offer == true) ask = Ask.Crash else if (offered) ask = Ask.Update
    }

    val full by ink.full.collectAsState()
    LaunchedEffect(full) {
        // Taken down only by itself: what is written while it shows could still be lost.
        if (full) notice = Notice(tr("This device is full. Make some room, or what you write may not be saved."), stays = true, full = true)
        else if (notice?.full == true) notice = null
    }

    BackHandler(trail.size > 1) { back() }

    // New things land where the person is looking, or in the first space from anywhere else.
    val hereDoc = library.doc(place.removePrefix("doc:"))
    val hereFolder = library.folder(place.removePrefix("folder:")) ?: hereDoc?.folderId?.let(library::folder)
    val hereSpace = hereFolder?.spaceId
        ?: hereDoc?.spaceId
        ?: library.space(place.removePrefix("space:"))?.id
        ?: library.spaces.first().id

    var pictureFor by rememberSaveable { mutableStateOf<String?>(null) }
    val pictures = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { chosen ->
        val space = pictureFor?.let(library::space)
        if (chosen != null && space != null) scope.launch {
            if (!store.setPicture(space, chosen)) notice = Notice(tr("That picture could not be opened."))
        }
    }

    val context = LocalContext.current
    fun takeIn(from: List<Uri>, spaceId: String, folderId: String?, pairWith: String? = null) =
        imports.start(spaceId, folderId, pairWith) { onFile -> store.importFiles(context, from, spaceId, folderId, onFile) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { chosen ->
        if (chosen.isNotEmpty()) takeIn(chosen, hereSpace, hereFolder?.id)
    }

    var attachTo by rememberSaveable { mutableStateOf<String?>(null) }
    val attacher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { chosen ->
        val home = attachTo?.let(library::doc)
        if (chosen.isNotEmpty() && home != null) scope.launch {
            notice = Notice(if (chosen.size == 1) tr("Opening the file\u2026") else tr("Opening {0} files\u2026", chosen.size), stays = true)
            val done = store.importFiles(context, chosen, home.spaceId, home.folderId)
            store.attach(home, done.docs.filter { it.type == DocType.Pdf })
            notice = if (done.docs.size < chosen.size) done.summary()?.let { Notice(it) } else null
        }
    }

    // What is being exported, while the person picks a place for it.
    var exporting by rememberSaveable { mutableStateOf<ExportWish?>(null) }
    fun export(to: Uri?, write: suspend (Doc, ExportWish, Uri) -> Unit) {
        val wish = exporting ?: return
        val doc = library.doc(wish.doc)
        if (to != null && doc != null) scope.launch {
            notice = Notice(tr("Exporting\u2026"), stays = true)
            notice = try {
                write(doc, wish, to)
                Notice(tr("\u201C{0}\u201D was exported.", doc.name))
            } catch (e: PdfRefused) {
                Notice(e.message.orEmpty())
            }
        }
    }
    val said = LocalVoice.current
    val pictureExport = remember(library, ink, said) { PictureExport(context, library, ink, tools, store.pdfs, said) }
    val exporter = rememberLauncherForActivityResult(CreateFile) { chosen ->
        export(chosen) { doc, wish, to ->
            when {
                wish.format == Format.TXT || wish.format == Format.MD ->
                    exportNoteText(context, doc, ink, readings, wish.format == Format.MD, to)
                wish.format == Format.PDF && doc.type.paged ->
                    store.pdfs.export(doc, ink.open(doc.id), wish.margins, to)
                else ->
                    pictureExport.one(doc, wish.page, wish.format, wish.margins, to)
            }
        }
    }
    val folderExporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { chosen ->
        export(chosen) { doc, wish, to -> pictureExport.all(doc, wish.format, wish.margins, to) }
    }

    val sites = LocalUriHandler.current
    val goToSource = { item: PlacedItem ->
        // Of a widget's snapshot, the page that was open in it.
        item.sourceUrl?.takeIf { item.sourceDoc == null }?.let { raw ->
            val url = webAddress(raw)
            if (url == null) notice = Notice(tr("Nothing on this device opens that page."))
            else runCatching { sites.openUri(url) }.onFailure { notice = Notice(tr("Nothing on this device opens that page.")) }
        }
        Goal.of(item)?.let { goal ->
            if (library.doc(goal.docId) == null) notice = Notice(tr("The document this came from is no longer in your library."))
            else {
                tools.goal = goal
                Place.doc(goal.docId).let { to -> trail.indexOf(to).let { seen -> go(if (seen >= 0) trail.take(seen + 1) else trail + to) } }
            }
        }
        Unit
    }

    var recordTo by rememberSaveable { mutableStateOf<String?>(null) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        val id = recordTo
        recordTo = null
        if (allowed && id != null) said.start(id)
        else if (!allowed) notice = Notice(tr("Notely may not use the microphone. You can allow it in Android's settings, under Apps."))
    }

    val show = { next: Ask -> ask = next }
    val actions = object : Actions {
        override fun open(place: String) {
            val seen = trail.indexOf(place)
            go(if (seen >= 0) trail.take(seen + 1) else trail + place)
        }

        override fun openCrumb(place: String) {
            val target = when {
                place.startsWith("folder:") -> {
                    val folder = library.folder(place.removePrefix("folder:"))
                    if (folder == null) listOf(Place.HOME, place)
                    else listOf(Place.HOME, Place.space(folder.spaceId)) + library.path(folder.id).map { Place.folder(it.id) }
                }
                place.startsWith("space:") -> listOf(Place.HOME, place)
                else -> {
                    val seen = trail.indexOf(place)
                    if (seen >= 0) trail.take(seen + 1) else trail + place
                }
            }
            go(target)
        }

        override fun openInTabs(doc: Doc) {
            if (!TabList.isTabDoc(doc)) return
            val target = doc.place()
            openTabs = ArrayList(TabList.open(openTabs, target))
            go(listOf(Place.HOME, target))
        }

        override fun show(goal: Goal) {
            tools.goal = goal
            open(Place.doc(goal.docId))
        }

        override fun newDocument(type: DocType) {
            ask = Ask.NewDocument(type, hereSpace, hereFolder?.id)
        }

        override fun quickNote() {
            scope.launch {
                val doc = store.addDoc(library.untitled(DocType.Notebook), DocType.Notebook, hereSpace, hereFolder?.id, paper = tools.choices.paperFor(DocType.Notebook))
                open(Place.doc(doc.id))
            }
        }

        override fun quickRecord() {
            scope.launch {
                val doc = store.addDoc(library.untitled(DocType.Notebook), DocType.Notebook, hereSpace, hereFolder?.id, paper = tools.choices.paperFor(DocType.Notebook))
                open(Place.doc(doc.id))
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    said.start(doc.id)
                } else {
                    recordTo = doc.id
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        // Android does not know the types of other apps' notes, so every file can be picked and the wrong ones are turned down.
        override fun importFiles() = importer.launch(arrayOf("*/*"))

        override fun scanPaper(into: Doc?) {
            scanTo = into?.id
            scanner()
        }

        override fun flip(home: Doc, to: Doc) {
            val at = trail.lastIndexOf(home.place())
            val back = if (at >= 0) trail.take(at + 1) else listOf(Place.HOME, home.place())
            go(if (to.id == home.id) back else back + to.place())
        }

        override fun attachFiles(home: Doc) {
            attachTo = home.id
            attacher.launch(arrayOf("application/pdf"))
        }

        override fun attach(home: Doc, pdf: Doc) {
            scope.launch { store.attach(home, listOf(pdf)) }
        }

        override fun detach(home: Doc, pdf: Doc) {
            // Its page would otherwise stay open without a tab.
            if (trail.last() == pdf.place()) flip(home, home)
            scope.launch { store.detach(home, pdf) }
        }

        override fun move(item: Item, spaceId: String, folderId: String?) {
            val targetName = folderId?.let(library::folder)?.name ?: library.space(spaceId)?.name ?: return
            scope.launch {
                store.move(item, spaceId, folderId)
                notice = Notice(tr("Moved \u201C{0}\u201D to \u201C{1}\u201D.", item.name, targetName))
            }
        }

        override fun ask(ask: Ask) = show(ask)

        override fun togglePin(folder: Folder) {
            scope.launch { store.togglePin(folder) }
        }

        override fun setStyle(doc: Doc, cover: String?, layout: String?) {
            scope.launch { store.setStyle(doc, cover, layout) }
        }

        override fun toggleStar(doc: Doc) {
            scope.launch { store.toggleStar(doc) }
        }

        override fun choosePicture(space: Space) {
            pictureFor = space.id
            pictures.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        override fun trash(item: Item) {
            // Step out of whatever is about to disappear.
            val gone = trail.indexOf(item.place())
            if (gone > 0) go(trail.take(gone))
            scope.launch {
                store.trash(item)
                notice = Notice(tr("\u201C{0}\u201D is in the trash.", item.name)) { restore(item) }
            }
        }

        override fun trashAll(docs: List<Doc>) {
            scope.launch {
                for (doc in docs) store.trash(doc)
                notice = Notice(tr("{0} items are in the trash.", docs.size)) {
                    scope.launch { for (doc in docs) store.restore(doc.id) }
                }
            }
        }

        override fun restore(item: Item) {
            scope.launch {
                store.restore(item.id)
                notice = Notice(tr("\u201C{0}\u201D is back.", item.name))
            }
        }
    }

    val settings = @Composable {
        val ownKey by LocalTutor.current.account.ownKey.isSet.collectAsState()
        SettingsScreen(
            library, tools, store::setYou,
            onAccount = { ask = Ask.Account },
            onBackup = backups?.let { { ask = Ask.Backup } },
            onWritingTest = readings?.let { { actions.open(Place.WRITING_TEST) } },
            onTypefaceStudio = { actions.open(Place.TYPEFACE_STUDIO) },
            onPrivacy = { ask = Ask.Privacy },
            ownKey = ownKey == true,
            onOwnKey = { ask = Ask.OwnKey },
            onNvidia = { ask = Ask.Nvidia },
            onCrash = crash?.let { { ask = Ask.Crash } },
            version = updates?.currentName,
            onUpdate = {
                // Installing ends the app, and with it the recording.
                if (recording) notice = Notice(tr("Finish your recording first."))
                else {
                    updates?.look(asked = true)
                    ask = Ask.Update
                }
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 1000.dp
        val phone = LocalRoom.current.phone
        var drawer by rememberSaveable { mutableStateOf(false) }
        // Writing needs the room, so the sidebar starts folded away inside a document.
        var expanded by rememberSaveable(wide, hereDoc != null) { mutableStateOf(wide && hereDoc == null) }
        /** The sidebar. [leave] runs first whenever something in it is chosen. */
        @Composable
        fun Side(open: Boolean, onToggle: () -> Unit, leave: () -> Unit) = Sidebar(
            library = library,
            place = place,
            currentSpaceId = hereSpace.takeIf { place.startsWith("space:") || place.startsWith("folder:") },
            expanded = open,
            onToggle = onToggle,
            onJump = { leave(); jump(it) },
            onNewDocument = { leave(); actions.newDocument(DocType.Canvas) },
            onNewSpace = { leave(); ask = Ask.NewSpace },
            onYou = { leave(); actions.open(Place.SETTINGS) },
        )
        val bare = !phone && hereDoc != null && !showDocHeader
        // The sidebar's color runs under the status bar; its content does not.
        CompositionLocalProvider(LocalLibraryDrag provides dragState, LocalSelecting provides selecting) {
            Row(Modifier.fillMaxSize()) {
                if (!phone && !bare) {
                    Side(expanded, { expanded = !expanded }) {}
                    Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
                }
                // An open document and a review have a phone's whole screen to themselves, and see to its edges on their own.
                val whole = phone && hereDoc != null
                val back = if (phone && CardPlace.whole(place)) colors.app else Color.Transparent
                Box(Modifier.weight(1f).fillMaxHeight().background(back).then(if (whole) Modifier else Modifier.safeDrawingPadding())) {
                    val from = trail.dropLast(1).lastOrNull()?.takeIf { it.startsWith("doc:") }?.let { library.doc(it.removePrefix("doc:")) }
                    val showTabs = !phone && openTabs.isNotEmpty() && (hereDoc == null || place in openTabs)
                    Column(Modifier.fillMaxSize()) {
                        if (showTabs) {
                            OpenTabBar(
                                library = library,
                                tabs = openTabs,
                                current = place,
                                onSelect = { tab -> go(if (tab == Place.HOME) listOf(Place.HOME) else listOf(Place.HOME, tab)) },
                                onClose = { tab ->
                                    val (remaining, next) = TabList.close(openTabs, tab, place)
                                    openTabs = ArrayList(remaining)
                                    if (next != null) go(if (next == Place.HOME) listOf(Place.HOME) else listOf(Place.HOME, next))
                                },
                                onNewTab = { jump(Place.HOME) },
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            CompositionLocalProvider(LocalGoTo provides actions::open, LocalGoToSource provides goToSource) {
                                Screen(
                                    library, place, from, actions, { drawer = true }.takeIf { phone }, settings,
                                    { readings?.let { WritingTest(it, tools.fingerWrites) { back() } } },
                                    typefaceStudio = { io.github.pwpp08.notes.reading.TypefaceStudioScreen { back() } },
                                    showDocHeader = showDocHeader,
                                    onBack = { back() }.takeIf { trail.size > 1 },
                                ) { doc, home ->
                                    val chrome = DocChrome(
                                        showHeader = showDocHeader,
                                        onToggleHeader = { showDocHeader = !showDocHeader }.takeIf { !phone },
                                        onBack = { back() }.takeIf { trail.size > 1 },
                                        backLabel = from?.takeIf { home == null || home == doc }?.let { tr("Back to {0}", it.name) },
                                        onHome = { jump(Place.HOME) },
                                    )
                                    CompositionLocalProvider(LocalDocChrome provides chrome) { page(doc, home, actions) { notice = Notice(it) } }
                                }
                            }
                        }
                    }
                    // What was chosen is forgotten on another screen, and what is gone is no longer chosen.
                    LaunchedEffect(place) { selecting.clear() }
                    val chosen = selecting.ids.mapNotNull { library.doc(it) }.filter { it.trashedAt == null }
                    if (chosen.isNotEmpty()) {
                        BackHandler { selecting.clear() }
                        SelectionTop(chosen.size, selecting::clear, Modifier.align(Alignment.TopCenter))
                        SelectionBar(chosen, library, actions, selecting::clear, Modifier.align(Alignment.BottomCenter))
                    }
                    // Above the bar of a choice, where both are there.
                    notice?.let { NoticeBar(it, Modifier.align(Alignment.BottomCenter).then(if (whole) Modifier.safeDrawingPadding() else Modifier).padding(bottom = if (chosen.isEmpty()) 0.dp else 88.dp)) { notice = null } }
                }
            }
            if (phone) Drawer(drawer, { drawer = false }) { Side(true, { drawer = false }) { drawer = false } }
        }
        DragGhostOverlay(dragState)
        tools.cover?.let { cover ->
            Box(Modifier.fillMaxSize()) {
                cover()
                // What goes wrong under the cover has to be seen above it.
                notice?.let { NoticeBar(it, Modifier.align(Alignment.BottomCenter).safeDrawingPadding()) { notice = null } }
            }
        }
    }

    if (scanned.isNotEmpty()) {
        val into = scanTo?.let(library::doc)
        val photos = remember(scanned) { scanned.map(String::toUri) }
        ScanDialog(photos, into?.language, { scanned = arrayListOf() }) { scan ->
            if (into != null) {
                // The last of the pen has to be saved first, or the page would be read without it.
                tools.finishWriting()
                actions.show(Goal(into.id, ink.addScan(into.id, scan), null))
            } else {
                val doc = store.addScan(scan, hereSpace, hereFolder?.id)
                go(trail + Place.doc(doc.id))
            }
            scanned = arrayListOf()
        }
    }

    LaunchedEffect(imports.at) {
        val (number, of) = imports.at ?: return@LaunchedEffect
        notice = Notice(if (of == 1) tr("Opening the file\u2026") else tr("Opening file {0} of {1}\u2026", number, of), stays = true)
    }
    LaunchedEffect(imports.finished) {
        val done = imports.finished ?: return@LaunchedEffect
        imports.finished = null
        val only = done.files.docs.singleOrNull()
        val pairWith = done.pairWith?.let(library::doc)
        when {
            only != null && pairWith != null && only.type == DocType.Pdf -> {
                store.attach(pairWith, listOf(only))
                actions.flip(pairWith, only)
            }
            only != null -> actions.open(Place.doc(only.id))
            // A batch shows where it went, but never takes a page from under the pen.
            done.files.docs.isNotEmpty() && place == Place.HOME -> actions.open(done.folderId?.let(Place::folder) ?: Place.space(done.spaceId))
        }
        notice = done.files.summary()?.let { Notice(it) }
    }
    if (shared.isNotEmpty()) {
        val from = remember(shared) { shared.map(Uri::parse) }
        var first by remember(shared) { mutableStateOf<Pair<String, Boolean>?>(null) }
        LaunchedEffect(from) {
            val name = nameOf(context, from.first())
            first = name to (name.endsWith(".pdf", ignoreCase = true) || runCatching { context.contentResolver.getType(from.first()) }.getOrNull() == "application/pdf")
        }
        first?.let { (name, pdf) ->
            ImportSharedDialog(library, name, from.size, pdf, hereSpace, hereFolder?.id, { shared = arrayListOf() }) { spaceId, folderId, pairWith ->
                shared = arrayListOf()
                takeIn(from, spaceId, folderId, pairWith?.id)
            }
        }
    }

    val close = { ask = null }
    when (val a = ask) {
        null -> Unit
        is Ask.NewDocument -> CreateDocumentDialog(library, a, close) { type, way, name, spaceId, folderId, paper, paperTint, cover ->
            close()
            scope.launch {
                val chosenPaper = if (type.paged) paper else tools.choices.paperFor(type)
                actions.open(Place.doc(store.addDoc(name, type, spaceId, folderId, way, chosenPaper, paperTint, cover).id))
            }
        }
        is Ask.FolderTools -> FolderToolsDialog(a.folder, library, tools.choices, close)
        is Ask.NewFolder -> CreateFolderDialog(library, a.spaceId, a.folderId, close) { name, color, spaceId, folderId, colorArgb, icon ->
            close()
            scope.launch { store.addFolder(name, color, spaceId, folderId, colorArgb, icon) }
        }
        Ask.NewSpace -> NameDialog(tr("Create Space"), "", tr("Create"), close) { name ->
            close()
            scope.launch { jump(Place.space(store.addSpace(name).id)) }
        }
        is Ask.Share -> LocalBoards.current?.let { boards -> ShareBoardDialog(a.doc, boards, library.userName.ifBlank { tr("Somebody") }, { ask = Ask.Account }, close) }
        Ask.Join -> LocalBoards.current?.let { boards ->
            JoinBoardDialog(boards, { ask = Ask.Account }, close) { code ->
                val id = boards.join(code, library.userName.ifBlank { tr("Somebody") }) { board -> store.addShared(board.doc, board.name, board.type, hereSpace, hereFolder?.id) }
                close()
                actions.open(Place.doc(id))
            }
        }
        is Ask.EditCover -> NoteStyleDialog(a.doc.name, a.doc.cover ?: CoverDesign().encode(), null, false, null, close) { cover, _, _ ->
            close()
            actions.setStyle(a.doc, cover)
        }
        is Ask.Rename -> NameDialog(tr("Rename"), a.item.name, tr("Save"), close) { name ->
            close()
            scope.launch { store.rename(a.item, name) }
        }
        is Ask.Move -> MoveDialog(library, a.item, close) { spaceId, folderId ->
            close()
            scope.launch { store.move(a.item, spaceId, folderId) }
        }
        is Ask.MoveMany -> MoveDialog(library, a.docs.first(), close, tr("Move {0} items", a.docs.size), anywhere = true) { spaceId, folderId ->
            close()
            scope.launch { for (doc in a.docs) store.move(doc, spaceId, folderId) }
        }
        is Ask.OpenUrl -> {
            val openDoc = place.takeIf { it.startsWith("doc:") }?.let { library.doc(it.removePrefix("doc:")) }
            WebClipperDialog(
                url = a.url,
                initialTitle = a.title,
                library = library,
                openDocName = openDoc?.name,
                onOpenAsWidget = {
                    val target = openDoc ?: return@WebClipperDialog
                    scope.launch {
                        val docWidgets = widgetStore.open(target.id)
                        val kind = io.github.pwpp08.notes.data.WidgetKind.Browser
                        val look = kind.look
                        val created = docWidgets.add(kind, look.color, 40f, 80f, look.width, look.height)
                        docWidgets.change(created.id) { it.copy(url = a.url) }
                        widgetStore.changedElsewhere()
                    }
                },
                onSaveToFolder = { title, spaceId, folderId, type ->
                    scope.launch {
                        val doc = store.addDoc(title, type, spaceId, folderId, paper = tools.choices.paperFor(type))
                        val docWidgets = widgetStore.open(doc.id)
                        val kind = io.github.pwpp08.notes.data.WidgetKind.Browser
                        val look = kind.look
                        val created = docWidgets.add(kind, look.color, 40f, 80f, look.width, look.height)
                        docWidgets.change(created.id) { it.copy(url = a.url) }
                        actions.open(Place.doc(doc.id))
                    }
                },
                onClose = close,
            )
        }
        is Ask.Export -> ExportDialog(a.doc, a.page, ink, close) { wish ->
            close()
            tools.finishWriting()
            exporting = wish
            scope.launch {
                val several = (wish.format == Format.PNG || wish.format == Format.JPEG) && wish.page == null && a.doc.type.paged && ink.open(a.doc.id).pages.size > 1
                if (several) folderExporter.launch(null) else exporter.launch(wish.format.mime to "${a.doc.name}.${wish.format.ending}")
            }
        }
        is Ask.Attach -> AttachDialog(library, a.home, library.attached(a.home), tools, actions, close)
        is Ask.DeleteForever -> DeleteForeverDialog(a.items, close) {
            close()
            scope.launch { store.deleteForever(a.items) }
        }
        Ask.Account -> AccountDialog(LocalTutor.current, close)
        Ask.OwnKey -> OwnKeyDialog(LocalTutor.current, onClose = close)
        Ask.Nvidia -> NvidiaDialog(LocalTutor.current, close)
        Ask.Backup -> backups?.let { BackupDialog(it, close) { ask = Ask.Account } }
        Ask.Update -> updates?.let {
            UpdateDialog(it) {
                it.later()
                close()
            }
        }
        Ask.Crash -> crash?.let {
            CrashDialog(
                it.text,
                onClose = {
                    crashes.markSeen()
                    close()
                },
                onDelete = {
                    crashes.delete()
                    close()
                },
            )
        }
        Ask.Privacy -> PrivacyDialog(close)
        is Ask.NotYet -> NotYetDialog(a, close)
    }
    // Last, so that it lies over the dialog that was asking the AI.
    OutOfQuota(LocalTutor.current)
}

/** Slides in from the left over everything else. A tap beside it or Back closes it. */
@Composable
private fun Drawer(open: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(open, onClose)
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(colors.scrim.copy(alpha = .4f))
                .pointerInput(Unit) { detectTapGestures { onClose() } }
                .semantics { contentDescription = tr("Beside the menu") },
        )
    }
    AnimatedVisibility(open, enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }) {
        Box(Modifier.stopTaps()) { content() }
    }
}

@Composable
private fun NoticeBar(notice: Notice, modifier: Modifier, onDone: () -> Unit) {
    LaunchedEffect(notice) {
        if (notice.stays) return@LaunchedEffect
        delay(6_000)
        onDone()
    }
    Row(
        modifier.padding(24.dp).heightIn(min = 48.dp).background(colors.action, NotesShapes.control)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(notice.text, Modifier.weight(1f, fill = false).padding(vertical = 8.dp), color = colors.onAction, maxLines = 3)
        notice.undo?.let { undo ->
            Box(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) {
                    onDone()
                    undo()
                },
                contentAlignment = Alignment.Center,
            ) { Txt(tr("Undo"), style = NotesType.bodyStrong, color = colors.onAction) }
        }
    }
}
