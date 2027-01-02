package io.github.pwpp08.notes.ui.page

import android.view.View
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.style.PageSettingsDialog
import io.github.pwpp08.notes.style.NoteStyleDialog
import io.github.pwpp08.notes.style.PaperChoice
import io.github.pwpp08.notes.style.Template
import io.github.pwpp08.notes.style.PageFlow
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import io.github.pwpp08.notes.settings.WheelTool
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.Around
import io.github.pwpp08.notes.ai.AskTray
import io.github.pwpp08.notes.ai.LocalTutor
import io.github.pwpp08.notes.ai.TutorPanel
import io.github.pwpp08.notes.ai.webp
import io.github.pwpp08.notes.cards.FlashcardTool
import io.github.pwpp08.notes.cards.FlashcardWidget
import io.github.pwpp08.notes.cards.LassoCardMaker
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.digital.DigitalDialog
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.pdf.pdfOf
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.LocalReadings
import io.github.pwpp08.notes.reading.PageSearchBar
import io.github.pwpp08.notes.reading.SumLayer
import io.github.pwpp08.notes.reading.ToTextDialog
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.settings.ToolbarTool
import io.github.pwpp08.notes.ui.Actions
import io.github.pwpp08.notes.ui.AddToCanvasDialog
import io.github.pwpp08.notes.together.LocalBoards
import io.github.pwpp08.notes.ui.Ask
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalGoToSource
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.draw.DrawingData
import io.github.pwpp08.notes.ui.draw.DrawingScreen
import io.github.pwpp08.notes.ui.draw.isDrawing
import io.github.pwpp08.notes.ui.draw.readDrawing
import io.github.pwpp08.notes.ui.draw.redrawn
import io.github.pwpp08.notes.ui.menuFor
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.panel.DocumentsTab
import io.github.pwpp08.notes.ui.panel.PanelTab
import io.github.pwpp08.notes.ui.panel.WithSidePanel
import io.github.pwpp08.notes.ui.panel.rememberSidePanel
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.widgets.WidgetLayer
import io.github.pwpp08.notes.ui.widgets.WidgetTools
import io.github.pwpp08.notes.ui.widgets.rememberWidgets
import io.github.pwpp08.notes.ui.widgets.simpleWidgets
import io.github.pwpp08.notes.voice.LocalVoice
import io.github.pwpp08.notes.voice.PagePlayers
import io.github.pwpp08.notes.voice.RecordingsPanel
import io.github.pwpp08.notes.voice.VoiceBar
import io.github.pwpp08.notes.voice.rememberListening
import io.github.pwpp08.notes.voice.rememberRecord
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** An open document, and the tabs that lead from the notes of [home] to its PDFs and back. */
@Composable
fun PageScreen(
    doc: Doc,
    home: Doc?,
    library: Library,
    store: InkStore,
    widgets: WidgetStore,
    tools: Tools,
    actions: Actions,
    onNotice: (String) -> Unit,
    onDesk: (Desk) -> Unit,
    onPenButton: (PenButton?) -> Unit,
    onOpen: (Doc) -> Unit,
    onNew: suspend (DocType) -> Doc,
) = Box(Modifier.fillMaxSize()) {
    val attached = home?.let(library::attached).orEmpty()
    // A tab that was put away stays away, unless its PDF is the one on the screen.
    val hidden = home?.let { tools.hiddenPdfs(it.id) }.orEmpty()
    val tabbed = attached.filter { it.id !in hidden || it.id == doc.id }
    // Two pages share the screen of a tablet, with the notes first.
    val split = home?.takeIf { it.id == doc.id && !LocalRoom.current.phone }
        ?.let { tools.splitPdf(it.id) }?.let { id -> tabbed.find { it.id == id } }
    // What is open in the tabs stays read, so that going from one to the other takes no time.
    val kept = remember(home?.id) { HashMap<String, PageEditor>() }
    DisposableEffect(tools) { onDispose { tools.pageAt = null } }
    // The PDFs on the tabs are opened ahead, so that the first switch to one does not wait either.
    val pdfs = LocalPdfs.current
    LaunchedEffect(home?.id, tabbed.map { it.id }) {
        val next = home?.let { tools.lastBeside(it.id) }
        // The one read last comes last, and so stays the longest.
        for (pdf in tabbed.filter { it.id != doc.id && it.id != split?.id }.sortedBy { it.id == next }.takeLast(Pdfs.KEPT)) {
            pdf.pdf?.let { pdfs.warm(it, (tools.pageNumber(pdf.id) ?: 1) - 1) }
        }
    }
    // One document can lead straight to another, and nothing of the first may stay.
    key(doc.id) {
        OpenDoc(
            doc, home, kept.takeIf { attached.isNotEmpty() }, split, library, store, widgets, tools, actions, onNotice, onDesk,
            // A notebook and its PDFs are used as one, so the way back is under the same button.
            PenButton.of((home ?: doc).penButton), onPenButton, onOpen, onNew,
            tabs = attached.isNotEmpty(),
            onAttach = { actions.ask(Ask.Attach(doc)) }.takeIf { home?.id == doc.id && attached.isEmpty() && !LocalRoom.current.viewer },
        )
    }
    // Outside of the key, so that a finger can stay on a tab while the page under it changes.
    if (home != null && attached.isNotEmpty()) {
        Switcher(
            home, tabbed, doc, split, tools, actions::flip,
            onHide = {
                if (doc.id == it.id) actions.flip(home, home)
                tools.hidePdf(home.id, it.id, true)
            },
            onDetach = {
                if (tools.splitPdf(home.id) == it.id) tools.split(home.id, null)
                actions.detach(home, it)
                onNotice(tr("{0} stays in your library, with what you wrote on it.", it.name))
            },
        ) { actions.ask(Ask.Attach(home)) }
    }
}

/**
 * The editor of a document that is on the screen, or null while it is being read. [kept] holds
 * those of the tabs, so that one document never has two.
 */
@Composable
private fun rememberEditor(doc: Doc, kept: MutableMap<String, PageEditor>?, store: InkStore, tools: Tools, ink: Int): PageEditor? {
    val before = remember { store.arrived.value }
    val editor by produceState(kept?.get(doc.id)) {
        value?.let { ready ->
            tools.arriving = null
            // It may have changed while another tab was open.
            do {
                val seen = ready.version
                val now = store.read(doc.id)
            } while (!ready.takeOver(now.pages, now.strokes, now.items, seen))
            return@produceState
        }
        val open = store.open(doc.id)
        val history = tools.histories.remove(doc.id) ?: History()
        value = withContext(Dispatchers.Default) {
            // Pages open at their top. The rest is shaped when it comes into view.
            val flow = if (doc.type.paged) PageFlow.of(doc.layout) else PageFlow.Down
            PageEditor(open.pages, open.strokes, open.items, ink, history, flow = flow) { store.save(doc.id, it) }.also { it.prepare(Bounds(0f, 0f, 1400f, 900f)) }
        }
        tools.arriving = null
        // The side panel shows all pages of a notebook, and shaping their ink while scrolling would hold it up.
        if (doc.type.paged) withContext(Dispatchers.Default) { value?.marks?.forEach { it.shape(fine = false) } }
    }
    LaunchedEffect(editor) {
        val open = editor ?: return@LaunchedEffect
        store.arrived.filter { it != before }.collect {
            do {
                val seen = open.version
                val now = store.read(doc.id)
            } while (!open.takeOver(now.pages, now.strokes, now.items, seen))
        }
    }
    val layerContext = LocalContext.current
    LaunchedEffect(editor, doc.id) {
        editor?.layers = LayerStore.forDoc(layerContext, doc.id)
    }
    LaunchedEffect(editor, kept) { editor?.let { kept?.put(doc.id, it) } }
    DisposableEffect(editor) {
        val open = editor
        onDispose {
            open?.deselect()
            // Tape hides again what is under it once the document is left.
            open?.coverAll()
            // Kept without the view, which holds on to large pictures.
            open?.onTouched = {}
            open?.onChange = {}
        }
    }
    // Imported notes come with ink that was never written here.
    val readings = LocalReadings.current
    LaunchedEffect(readings) { readings?.look(doc.id) }
    return editor
}

/** The page, with the tools floating along one edge. */
@Composable
private fun OpenDoc(
    doc: Doc,
    home: Doc?,
    kept: MutableMap<String, PageEditor>?,
    split: Doc?,
    library: Library,
    store: InkStore,
    widgets: WidgetStore,
    tools: Tools,
    actions: Actions,
    onNotice: (String) -> Unit,
    onDesk: (Desk) -> Unit,
    penButton: PenButton?,
    onPenButton: (PenButton?) -> Unit,
    onOpen: (Doc) -> Unit,
    onNew: suspend (DocType) -> Doc,
    tabs: Boolean,
    onAttach: (() -> Unit)?,
) {
    val ink = colors.pageInk.toArgb()
    val editor = rememberEditor(doc, kept, store, tools, ink)
    val desk = if (doc.type.paged) doc.desk ?: Desk.Plain else Desk.Plain
    // The trays take on the desk's color.
    val phone = LocalRoom.current.phone
    // On a phone the desk is most of what is around a page, and has to stand out from it.
    CompositionLocalProvider(LocalNotesColors provides colors.on(desk).let { if (phone && desk == Desk.Plain) it.copy(desk = it.thumb) else it }) {
        Box(Modifier.fillMaxSize().padding(top = if (phone) 0.dp else 12.dp).background(if (doc.type == DocType.Canvas) colors.canvas else colors.desk)) {
            val open = editor
            if (open != null) Page(doc, home, open, kept, split, library, store, widgets, tools, ink, desk, actions, onNotice, onDesk, penButton, onPenButton, onOpen, onNew, tabs, onAttach)
            else tools.arriving?.takeIf { it.doc.id == doc.id }?.let { Box(if (phone) Modifier.safeDrawingPadding() else Modifier) { Grown(it, tools) } }
        }
    }
}

internal fun NotesColors.on(desk: Desk) = when (desk) {
    Desk.Plain -> this
    Desk.Sky -> copy(desk = skyDesk, glass = skyPanel)
    Desk.Amber -> copy(desk = amberDesk, glass = amberPanel)
}

internal fun paperOf(colors: NotesColors, type: DocType) = PaperColors(
    desk = colors.desk.toArgb(),
    paper = (if (type == DocType.Canvas) colors.canvas else colors.paper).toArgb(),
    line = colors.grid.toArgb(), dot = colors.dot.toArgb(), accent = colors.blue.toArgb(), handle = colors.surface.toArgb(),
    label = colors.surface.toArgb(), onLabel = colors.ink3.toArgb(),
)

@Composable
private fun Page(
    doc: Doc,
    home: Doc?,
    main: PageEditor,
    kept: MutableMap<String, PageEditor>?,
    split: Doc?,
    library: Library,
    store: InkStore,
    widgetStore: WidgetStore,
    tools: Tools,
    ink: Int,
    desk: Desk,
    actions: Actions,
    onNotice: (String) -> Unit,
    onDesk: (Desk) -> Unit,
    penButton: PenButton?,
    onPenButton: (PenButton?) -> Unit,
    onOpen: (Doc) -> Unit,
    onNew: suspend (DocType) -> Doc,
    tabbed: Boolean,
    onAttach: (() -> Unit)?,
) {
    var mainView by remember(main) { mutableStateOf<PageView?>(null) }
    // The second page of a split screen. The toolbar and what opens over a page go to the one touched last.
    val other = split?.let { key(it.id) { rememberEditor(it, kept, store, tools, ink) } }
    var otherView by remember(other) { mutableStateOf<PageView?>(null) }
    var onOther by remember(other) { mutableStateOf(false) }
    val second = onOther && other != null && otherView != null
    val editor = if (second) other else main
    val view = if (second) otherView else mainView
    val shownDoc = if (second) split else doc
    fun use(toOther: Boolean) {
        if (toOther == onOther) return
        tools.typing?.end()
        (if (toOther) main else other)?.deselect()
        onOther = toOther
    }
    val look = colors
    val paper = remember(look, doc.type) { paperOf(look, doc.type) }
    val tutor = LocalTutor.current
    val side = rememberSidePanel()
    val phone = LocalRoom.current.phone
    val viewer = LocalRoom.current.viewer
    // A phone is only for reading as it is.
    val readMode = !viewer && tools.readingMode(doc.id)
    var searching by rememberSaveable { mutableStateOf(false) }
    var styling by rememberSaveable { mutableStateOf(false) }
    var settingPages by rememberSaveable { mutableStateOf(false) }
    val styleItems = if (viewer) emptyList() else listOf(
        MenuItem(tr("Note style"), R.drawable.ic_notebook_pen, colors.ink) { styling = true },
        MenuItem(tr("Page settings"), R.drawable.ic_columns_2, colors.ink) { settingPages = true },
    )
    // Inside a document the cover is part of its note style.
    val cover = tr("Edit cover")
    val docItems = menuFor(doc, library, actions).filter { it.name != cover } + styleItems
    LaunchedEffect(mainView, doc.layout) {
        if (doc.type.paged) mainView?.arrange(PageFlow.of(doc.layout))
    }
    var deck by rememberSaveable { mutableStateOf<String?>(null) }
    val widgets = rememberWidgets(doc.id, widgetStore, side)
    widgets?.kinds = if (viewer) simpleWidgets else WidgetKind.entries
    // A notebook and its PDFs share one list.
    val family = remember(home, doc, library) { (home ?: doc).let { listOf(it) + library.attached(it) } }
    val listening = rememberListening(main, mainView, onNotice)
    val record = rememberRecord(doc.id, onNotice)
    val live = LocalVoice.current.live
    val carry = rememberCarry(mainView, tools, onNotice)
    val searches = doc.pdf != null || LocalReadings.current != null
    val searchName = tr("Search in {0}", doc.type.label)
    val tabs = buildList {
        if (phone) add(PanelTab("documents", tr("Documents"), R.drawable.ic_folder) {
            // A single page needs no question about which one.
            val page = mainView?.takeIf { main.leaves.size > 1 }?.let { main.leaves.getOrNull(it.current)?.page?.id }
            val more = docItems.filter { it.name != tr("Rename") && it.name != tr("Export") }
            val search = MenuItem(searchName, R.drawable.ic_text_search, colors.ink) {
                side.close()
                searching = true
            }
            DocumentsTab(doc, library, if (searches) listOf(search) + more else more, { actions.ask(Ask.Rename(doc)) }, { actions.ask(Ask.Export(doc, page)) })
        })
        if (doc.type.paged) mainView?.let {
            add(PanelTab("pages", tr("Pages"), if (phone) R.drawable.ic_file_text else R.drawable.ic_gallery_vertical_end, width = 232.dp) { PagesPanel(main, it, paper) })
        }
        // A small window has no room for two documents.
        if (!phone) add(PanelTab("beside", tr("Read beside"), R.drawable.ic_columns_2) {
            BesidePane(doc, library, library.attached(doc), store, tools, carry, { actions.attachFiles(doc) }.takeIf { doc.type != DocType.Pdf })
        })
        if (!viewer) add(PanelTab("tutor", tr("Tutor"), R.drawable.ic_graduation_cap) { TutorPanel(doc, tutor, Modifier.fillMaxSize()) })
        if (phone) add(PanelTab("cards", tr("Flashcards"), R.drawable.ic_gallery_vertical_end) { FlashcardWidget(LocalCards.current, deck) { deck = it } })
        if (!viewer) add(PanelTab("recordings", tr("Recordings"), R.drawable.ic_audio_lines) { RecordingsPanel(family, listening, record) })
        widgets?.let { addAll(it.tabs()) }
    }
    val pictures = rememberPictureTools(view, tools, onNotice)
    val mainFaces = rememberFaces(main, library, store, tools)
    val otherFaces = other?.let { rememberFaces(it, library, store, tools) }
    val faces = if (second) otherFaces!! else mainFaces
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    /** The picture whose table or chart is being read or changed, by its id. */
    var making by rememberSaveable { mutableStateOf<String?>(null) }
    /** Selected ink strokes being turned into a digital table or chart. */
    var makingInk by remember { mutableStateOf<Triple<Set<String>, Bounds, android.graphics.Bitmap>?>(null) }
    var growing by remember { mutableStateOf<Growing?>(null) }

    fun openCard(item: PlacedItem) {
        item.recording?.let { id ->
            // The recording can be of a document that this was copied from, whose list is elsewhere.
            if (!viewer && editor.faces[id]?.gone == null) scope.launch {
                if (family.none { it.id == listening.voice.recording(id)?.docId }) return@launch
                listening.look = id
                side.show("recordings")
            }
            return
        }
        val shown = library.doc(item.shownDoc ?: return) ?: return
        val face = editor.faces[shown.id]?.takeIf { it.leaf != null } ?: return
        if (growing == null) view?.let { growing = Growing.of(shown, face, item, editor, it.viewport) }
    }

    fun place(get: suspend () -> Doc) {
        choosing = false
        scope.launch {
            val chosen = get()
            val face = faces.load(chosen)
            view?.let { editor.placeCard(chosen, face, it) }
        }
    }

    widgets?.onSnapshot = { picture, row ->
        val open = view
        if (picture == null || open == null) onNotice(tr("The snapshot could not be taken."))
        else scope.launch { open.placeImage(picture, SnapshotSource(url = row.url.takeIf { row.kind == WidgetKind.Browser || row.kind == WidgetKind.YouTube })) }
    }

    val bringing = rememberBringing(doc.id, view, listening, onNotice)
    /** The drawing suite that is open: for a new drawing, "", or for the picture with this id. */
    var drawing by rememberSaveable { mutableStateOf<String?>(null) }

    var typing by remember(editor) { mutableStateOf<Typing?>(null) }
    var linking by remember { mutableStateOf<Linking?>(null) }
    var converting by remember { mutableStateOf<Set<String>?>(null) }
    val goToSource = LocalGoToSource.current
    val web = LocalUriHandler.current
    val follow = { link: PlacedItem ->
        val address = link.sourceUrl?.let(::webAddress)
        if (address != null) web.openUri(address) else if (Goal.of(link) != null) goToSource(link) else onNotice(tr("This link leads nowhere."))
    }

    var recallMask by remember { mutableStateOf<Pair<String, String>?>(null) }
    var connectStickyId by remember { mutableStateOf<String?>(null) }
    var linkTapeCardId by remember { mutableStateOf<String?>(null) }
    if (recallMask != null) {
        val (tapeId, cardId) = recallMask!!
        RecallMaskDialog(cardId, onReveal = { editor.peek(tapeId, look = true) }) { recallMask = null }
    }
    if (connectStickyId != null) {
        ConnectStickyDialog(editor, connectStickyId!!) { connectStickyId = null }
    }
    if (linkTapeCardId != null) {
        LinkTapeCardDialog(editor, linkTapeCardId!!) { linkTapeCardId = null }
    }

    /** What lies on top of the ink takes a tap first. Says whether something did. */
    fun tapped(editor: PageEditor, x: Float, y: Float, dp: Float): Boolean {
        val top = editor.itemAt(x, y)
            // A link over a flat word, or a dash, is lower than a finger.
            ?: editor.itemsIn(Bounds(x, y, x, y).grown(10 * dp)).lastOrNull { it.extra is Link && !editor.isAway(it) }
            ?: return false
        when (val extra = top.extra) {
            is Tape -> {
                if (extra.cardId != null && top.id !in editor.open) {
                    recallMask = top.id to extra.cardId
                } else {
                    editor.peek(top.id)
                }
            }
            is Link -> follow(top)
            is Sticky -> {
                if (extra.folded) editor.fold(top.id, away = false, kept = !viewer && !tools.readingMode(doc.id))
                else if (editor.onCorner(top, x, y, 40 * dp)) editor.fold(top.id, away = true, kept = !viewer && !tools.readingMode(doc.id))
                else return false
            }
            else -> return false
        }
        return true
    }

    LaunchedEffect(main, ink) { main.setInk(ink) }
    LaunchedEffect(other, ink) { other?.setInk(ink) }
    val boards = LocalBoards.current
    val sharing = boards?.shared?.collectAsState()?.value?.get(doc.id)
    val life = LocalLifecycleOwner.current
    LaunchedEffect(boards, doc.id, life) {
        if (boards != null && doc.type != DocType.Pdf) life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            boards.follow(doc.id) { onNotice(tr("Writing together has ended. The page stays with you.")) }
        }
    }
    val pdf = pdfOf(doc)
    var taken by remember { mutableIntStateOf(0) }
    LaunchedEffect(mainView, tools.goal) {
        val goal = tools.goal?.takeIf { it.docId == doc.id } ?: return@LaunchedEffect
        val page = mainView ?: return@LaunchedEffect
        val leaf = main.leaf(goal.pageId)
        if (leaf == null) onNotice(tr("The page this leads to is no longer there."))
        else {
            if (page.width == 0) page.startAt = goal else page.show(goal)
            goal.area?.run { main.uncover(Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top), kept = false) }
        }
        tools.goal = null
    }

    LaunchedEffect(mainView) {
        val open = mainView ?: return@LaunchedEffect
        // Its place is known once it was laid out, which moves it.
        snapshotFlow { open.viewport.let { if (open.width == 0) null else open.current + 1 } }.filterNotNull().collect { tools.turnedTo(doc.id, it) }
    }

    /** Remembers the place, so that a textbook opens where reading stopped. */
    fun leave(open: PageView?) {
        if (open == null || open.width == 0) return
        val page = open.current.takeIf { doc.type != DocType.Canvas && it > 0 }
        tools.leave(doc.id, open.viewport, page?.let { main.leaves[it].page.id }, open.whole)
    }
    DisposableEffect(mainView) {
        val open = mainView
        val finish = open?.let { it::finishWriting }
        tools.writing = finish
        onDispose {
            open?.finishWriting()
            if (tools.writing === finish) tools.writing = null
            leave(open)
        }
    }
    DisposableEffect(otherView) {
        val open = otherView
        val finish = open?.let { it::finishWriting }
        tools.writingSplit = finish
        onDispose {
            if (open == null) return@onDispose
            open.finishWriting()
            if (tools.writingSplit === finish) tools.writingSplit = null
            val at = split ?: return@onDispose
            if (open.width > 0) tools.leave(at.id, open.viewport, open.editor.leaves[open.current].page.id.takeIf { open.current > 0 }, open.whole)
            // The page that stays takes the pen back.
            mainView?.claimPen()
        }
    }
    LaunchedEffect(otherView) {
        val open = otherView ?: return@LaunchedEffect
        val at = split ?: return@LaunchedEffect
        snapshotFlow { open.viewport.let { if (open.width == 0) null else open.current + 1 } }.filterNotNull().collect { tools.turnedTo(at.id, it) }
    }
    val talk = remember(tutor, doc.id) { tutor.chat(doc.id) }
    DisposableEffect(talk, view) {
        val see = view?.let { v -> suspend { v.seenPicture()?.webp() } }
        talk.see = see
        onDispose { if (talk.see === see) talk.see = null }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        tools.finishWriting()
        // Android may end the app from here on without a word.
        leave(mainView)
    }
    // The picture in the side panel is of the page that was last left.
    LaunchedEffect(side.open) { if (phone && side.open != null) leave(mainView) }
    // The page itself runs on under the bars at the bottom of a phone, and what floats over it does not.
    val low = if (phone) WindowInsets.safeDrawing.getBottom(LocalDensity.current) else 0
    val bar = if (phone) WindowInsets.navigationBars.getBottom(LocalDensity.current) else 0
    // Beside the panel the toolbar would only be in the way.
    val reading = phone && (!tools.out || side.current(tabs) != null)
    WithSidePanel(side, tabs, tools.panel) {
        // Nor does it end at a panel below it, which can leave some of it in sight beside itself.
        val under = tools.panel.under
        val free = !(phone && side.current(tabs) != null) && growing == null
        val room = if (phone) Modifier.fillMaxSize().safeDrawingPadding() else Modifier.fillMaxSize().clip(remember(under) { Over(under) })
        Box(room.tabsOver(tools, free)) {
            val stacked = LocalRoom.current.upright
            val share = tools.splitShare
            fun part(of: Float) = if (stacked) Modifier.fillMaxWidth().fillMaxHeight(of) else Modifier.fillMaxHeight().fillMaxWidth(of)
            val first = if (split == null) Modifier.fillMaxSize() else part(share)
            // Where the second page lies, from the other corner.
            val rest = part(1 - share).align(Alignment.BottomEnd)
            key(main) {
                AndroidView(
                    factory = {
                        PageView(it, main, tools, doc.type).also { made ->
                            made.start = tools.places[doc.id]
                            made.startWhole = doc.id in tools.wholes
                            made.startPage = tools.lastPage(doc.id)
                            mainView = made
                        }
                    },
                    // Android would take a line that starts at the edge of the screen for going back.
                    modifier = first.clipToBounds().reaching(low + under).then(if (tools.out && tools.fingerWrites) Modifier.systemGestureExclusion() else Modifier),
                    update = {
                        it.onUsed = { use(false) }
                        it.inkColor = ink
                        it.colors = paper
                        it.pdf = pdf.pages
                        it.onSnapshot = { leaf, area ->
                            scope.launch {
                                tools.copy(snapshot(it, leaf, area, doc.id, pdf.pages), snapshot = true)
                                taken++
                            }
                        }
                        val dp = it.resources.displayMetrics.density
                        it.readOnly = readMode
                        it.keepClear(((if (readMode) 0f else tools.clearTop) + if (tabbed) TABS else 0f) * dp, (if (readMode) 0f else tools.clearBottom) * dp + bar + under)
                        it.penButton = penButton
                        it.onDrop = { x, y ->
                            val kind = tools.dropper
                            tools.dropper = null
                            if (kind != null) scope.launch { tools.dropped = kind to colorAt(it, x, y) }
                        }
                        it.moment = listening.voice::moment
                        // Ink lies on top of cards and pictures.
                        it.onTap = { x, y -> if (!tapped(main, x, y, dp / it.viewport.scale) && !listening.jump(x, y, 12 * dp / it.viewport.scale)) main.itemAt(x, y)?.let(::openCard) }
                        it.onLeaveText = {
                            tools.typing?.end()
                            typing = null
                        }
                        it.onText = { x, y, again ->
                            if (again != null && again.extra !is Words) {
                                if (again.extra == null) making = again.id
                            } else {
                                main.deselect()
                                typing = it.typeAt(x, y, again)
                            }
                        }
                    },
                )
            }
            if (split != null) {
                val pages = pdfOf(split)
                Box(rest.background(colors.desk).clipToBounds()) {
                    other?.let { beside ->
                        key(beside) {
                            AndroidView(
                                factory = {
                                    PageView(it, beside, tools, split.type).also { made ->
                                        made.start = tools.places[split.id]
                                        made.startPage = tools.lastPage(split.id)
                                        made.contentDescription = tr("Page of {0}", split.name)
                                        otherView = made
                                    }
                                },
                                // A toolbar on the right would lie over the page.
                                modifier = Modifier.fillMaxSize().padding(end = if (!stacked && !readMode && tools.edge == Edge.Right) 72.dp else 0.dp)
                                    .then(if (tools.fingerWrites) Modifier.systemGestureExclusion() else Modifier),
                                update = {
                                    it.onUsed = { use(true) }
                                    it.inkColor = ink
                                    it.colors = paper
                                    it.pdf = pages.pages
                                    it.onSnapshot = { leaf, area ->
                                        scope.launch {
                                            tools.copy(snapshot(it, leaf, area, split.id, pages.pages), snapshot = true)
                                            taken++
                                        }
                                    }
                                    val dp = it.resources.displayMetrics.density
                                    it.readOnly = readMode
                                    // Below the notes, the tabs and a toolbar at the top are not over it.
                                    it.keepClear(if (stacked || readMode) 0f else (tools.clearTop + TABS) * dp, if (readMode) 0f else tools.clearBottom * dp)
                                    it.penButton = penButton
                                    it.moment = listening.voice::moment
                                    it.onDrop = { x, y ->
                                        val kind = tools.dropper
                                        tools.dropper = null
                                        if (kind != null) scope.launch { tools.dropped = kind to colorAt(it, x, y) }
                                    }
                                    it.onTap = { x, y -> tapped(beside, x, y, dp / it.viewport.scale) }
                                    it.onLeaveText = {
                                        tools.typing?.end()
                                        typing = null
                                    }
                                    it.onText = { x, y, again ->
                                        if (again == null || again.extra is Words) {
                                            beside.deselect()
                                            typing = it.typeAt(x, y, again)
                                        }
                                    }
                                },
                            )
                        }
                    }
                    if (pages.missing) Hint(tr("This PDF is still on its way to this device."), Modifier.align(Alignment.Center))
                }
                SplitDivider(stacked, share, tools::splitShare)
            }
            // Under the widgets, whose header it would cover.
            LocalDocChrome.current?.let { chrome ->
                val onToolbar = ToolbarTool.Back in tools.choices.resolveToolbar(doc.id, library.path(doc.folderId).asReversed().map { it.id }).first.slots
                if (chrome.onToggleHeader != null && !chrome.showHeader && !(onToolbar && chrome.onBack != null)) BackButton(chrome, tools)
            }
            // Beside the toolbar, which stays in reach whatever is open.
            // Or beside the tray, which would cover the corner that changes a widget's size.
            if (!readMode) widgets?.let { WidgetLayer(it, if (reading) PaddingValues(end = TRAY - 12.dp) else tools.edge.clear, windows = !viewer) }
            mainView?.let { page ->
                if (!viewer && !readMode && (typing == null || second)) {
                    if (tools.choices.solvesSums) {
                        SumLayer(main, page)
                    }
                    if (tools.choices.spellcheckInk) {
                        io.github.pwpp08.notes.reading.SpellcheckLayer(doc, main, page)
                    }
                    if (tools.choices.autocompleteInk) {
                        io.github.pwpp08.notes.reading.AutocompleteLayer(doc, main, page)
                    }
                }
            }
            mainView?.let {
                CardButtons(main, it, ::openCard)
                PagePlayers(main, it, listening)
            }
            if (doc.type == DocType.Canvas && !reading) mainView?.let {
                // In a corner that the toolbar leaves free.
                val corner = if (tools.edge == Edge.Left) Alignment.BottomEnd else Alignment.BottomStart
                MiniMap(main, it, Modifier.align(corner).padding(16.dp).padding(bottom = if (readMode) 0.dp else tools.clearBottom.dp))
            }
            // The dialogs of what the toolbar opens stay when its button is not on it.
            var showLayers by remember { mutableStateOf(false) }
            var showReference by remember { mutableStateOf(false) }
            if (showLayers) LayersDialog(editor) { showLayers = false }
            if (showReference && widgets != null) {
                io.github.pwpp08.notes.ui.widgets.ReferenceLookupDialog(
                    onOpenUrl = { url -> widgets.openUrl(url) },
                    onClose = { showReference = false },
                )
            }
            var cardArea by remember { mutableStateOf<Pair<String?, ByteArray>?>(null) }
            var pickingPdfCards by remember { mutableStateOf(false) }
            val cardTutor = LocalTutor.current
            if (cardArea != null) {
                io.github.pwpp08.notes.ai.MakeCardsDialog(cardTutor, doc, text = cardArea!!.first, picture = cardArea!!.second) { cardArea = null }
            }
            if (pickingPdfCards) {
                io.github.pwpp08.notes.ai.PdfCardsDialog(cardTutor, doc, editor.leaves, LocalPdfs.current) { pickingPdfCards = false }
            }
            val visualContext = LocalContext.current
            val visualStore = remember(visualContext) { io.github.pwpp08.notes.ai.VisualStyleStore(visualContext) }
            var visualStyle by remember(doc.id) { mutableStateOf(visualStore.get(doc.id)) }
            val chrome = LocalDocChrome.current
            // The folders above this document, the nearest first, whose own choices come before the app's.
            val folderChain = remember(doc.folderId, library) { library.path(doc.folderId).asReversed().map { it.id } }
            val rawToolbarSlots = tools.choices.resolveToolbar(doc.id, folderChain).first
            val toolbarSlots = if (!viewer && widgets != null) {
                rawToolbarSlots.copy(slots = rawToolbarSlots.slots.filterNot { it == ToolbarTool.Widgets })
            } else {
                rawToolbarSlots
            }
            val placed = toolbarSlots.slots.toSet()
            val attaching = view?.let { page ->
                Attaching(
                    pdf = { actions.ask(Ask.Attach(home ?: doc)) }.takeIf { doc.type != DocType.Pdf || home != null },
                    record = { if (live == null) record() else side.show("recordings") },
                    image = pictures.choose,
                    camera = bringing.camera,
                    scan = bringing.scan,
                    audio = bringing.audio,
                    drawing = {
                        page.finishWriting()
                        editor.deselect()
                        drawing = ""
                    },
                    note = { page.placeNote() },
                    table = { rows, columns ->
                        page.placeTable(rows, columns)
                        tools.tool = Tool.Lasso
                    },
                )
            }
            fun askTutor() {
                editor.deselect()
                tools.tool = Tool.Ask
            }
            // Here and not in the toolbar, whose buttons are made anew while they are moved about.
            var arranging by remember { mutableStateOf(false) }
            if (arranging) DocToolbarDialog(doc.id, folderChain, library, tools.choices) { arranging = false }
            if (readMode) ReadingBar(
                searchName.takeIf { searches }, searching, { searching = !searching },
                { tools.readingMode(doc.id, false) },
                Modifier.align(Alignment.TopEnd).padding(top = if (tabbed) TABS.dp else 0.dp).padding(12.dp),
            )
            if (!reading && !readMode) Toolbar(
                editor, tools, toolbarSlots,
                canPaste = pictures.copied || (tools.tool == Tool.Lasso || tools.snapped) && !tools.clipboard.isEmpty,
                onPaste = { if (pictures.copied) pictures.paste() else view?.paste() },
                onClearPage = {
                    tools.finishWriting()
                    val pageId = view?.let { editor.leaves.getOrNull(it.current)?.page?.id } ?: editor.leaves.firstOrNull()?.page?.id
                    if (pageId != null) editor.clearPage(pageId)
                },
                onCustomize = { arranging = true },
            ) { tool ->
                when (tool) {
                    ToolbarTool.Widgets -> if (viewer) widgets?.let { WidgetTools(it) }
                    ToolbarTool.Paper -> PaperTool(
                        editor, shownDoc.type, desk, onDesk, penButton, onPenButton, tools, shownDoc,
                        library = library,
                        folderChain = folderChain,
                        onToolbar = { arranging = true },
                        showDocHeader = chrome?.showHeader == true,
                        onToggleDocHeader = chrome?.onToggleHeader,
                        onNoteStyle = { styling = true },
                        onPageSettings = { settingPages = true },
                        onPdfCards = if (doc.type == DocType.Pdf) { { pickingPdfCards = true } } else null,
                        visualStyle = visualStyle,
                        onVisualStyle = {
                            visualStyle = it
                            visualStore.set(doc.id, it)
                        },
                    )
                    ToolbarTool.Image -> ToolButton(tr("Image"), R.drawable.ic_image, false) { pictures.choose() }
                    ToolbarTool.Attach -> attaching?.let { AttachTool(it) }
                    ToolbarTool.Ask -> ToolButton(tr("Ask the tutor"), R.drawable.ic_sparkles, tools.tool == Tool.Ask) { askTutor() }
                    ToolbarTool.Record -> ToolButton(tr("Record"), R.drawable.ic_mic, live != null, tint = if (live != null) colors.red else colors.ink) {
                        if (live == null) record() else side.show("recordings")
                    }
                    ToolbarTool.Search -> if (searches) ToolButton(searchName, R.drawable.ic_text_search, searching) { searching = !searching }
                    ToolbarTool.ScanPaper -> if (doc.type == DocType.Notebook) ToolButton(tr("Scan paper"), R.drawable.ic_scan, false) { actions.scanPaper(doc) }
                    ToolbarTool.AttachPdf -> if (onAttach != null) ToolButton(tr("Attach a PDF"), R.drawable.ic_paperclip, false, onClick = onAttach)
                    ToolbarTool.AddNotebook -> if (doc.type == DocType.Canvas) ToolButton(tr("Add notebook"), R.drawable.ic_book_plus, choosing) { choosing = true }
                    ToolbarTool.WriteTogether -> if (boards != null && doc.type != DocType.Pdf) {
                        ToolButton(tr("Write together"), R.drawable.ic_users, sharing != null, tint = if (sharing?.people?.isNotEmpty() == true) colors.blue else colors.ink) {
                            actions.ask(Ask.Share(doc))
                        }
                    }
                    ToolbarTool.SidePanel -> if (tabs.isNotEmpty()) ToolButton(tr("Side panel"), R.drawable.ic_panel_left, side.current(tabs) != null) { side.toggle(tabs) }
                    ToolbarTool.DocMore -> MenuButton({ open -> ToolButton(tr("More"), R.drawable.ic_ellipsis, false, onClick = open) }, docItems, towardsPage())
                    ToolbarTool.Home -> chrome?.let { ToolButton(tr("Home"), R.drawable.ic_house, false, onClick = it.onHome) }
                    ToolbarTool.Back -> chrome?.let { c -> c.onBack?.let { back -> ToolButton(c.backLabel ?: tr("Back"), R.drawable.ic_arrow_left, false, onClick = back) } }
                    ToolbarTool.MoreTools -> view?.let {
                        MoreTools(
                            tools, it, pictures.choose,
                            onLayers = { showLayers = true },
                            onReference = if (widgets != null) { { showReference = true } } else null,
                            onScanPaper = { actions.scanPaper(doc) }.takeIf { doc.type == DocType.Notebook && ToolbarTool.ScanPaper !in placed },
                            onAsk = { askTutor() }.takeIf { ToolbarTool.Ask !in placed },
                            onRecord = { if (live == null) record() else side.show("recordings") }.takeIf { ToolbarTool.Record !in placed },
                            liveRecording = live != null,
                            onSearch = { searching = !searching }.takeIf { searches },
                            onAttach = onAttach.takeIf { ToolbarTool.AttachPdf !in placed },
                            onAddNotebook = { choosing = true }.takeIf { doc.type == DocType.Canvas && ToolbarTool.AddNotebook !in placed },
                            onShare = { actions.ask(Ask.Share(doc)) }.takeIf { boards != null && doc.type != DocType.Pdf && ToolbarTool.WriteTogether !in placed },
                            sharingActive = sharing != null,
                            onBack = chrome?.onBack,
                            backLabel = chrome?.backLabel,
                            onHome = chrome?.onHome,
                            docMenuItems = docItems,
                            onRead = {
                                tools.finishWriting()
                                tools.typing?.end()
                                typing = null
                                editor.deselect()
                                tools.dropper = null
                                showLayers = false
                                side.close()
                                tools.readingMode(doc.id, true)
                            },
                            showDocHeader = chrome?.showHeader == true,
                            onToggleDocHeader = chrome?.onToggleHeader,
                            attaching = attaching.takeIf { ToolbarTool.Attach !in placed },
                        )
                    }
                    // Drawn by the toolbar itself.
                    else -> Unit
                }
            }
            // A PDF's own pages keep the look they have; these are about the pages of plain paper.
            val plain = main.leaves.firstOrNull { it.page.pdfPage == null }?.page
            if (styling) {
                val paperNow = plain?.let { page ->
                    val template = Template.of(page.template)
                    PaperChoice(template?.base ?: page.paper ?: if (doc.type.paged) Paper.Grid else Paper.Dots, template)
                }
                NoteStyleDialog(doc.name, doc.cover, paperNow, doc.type.paged, plain?.paperTint, { styling = false }) { made, paper ->
                    styling = false
                    if (made != doc.cover) actions.setCover(doc, made)
                    if (paper != null) {
                        tools.finishWriting()
                        main.setPaper(paper.paper, paper.template)
                    }
                }
            }
            if (settingPages) PageSettingsDialog(
                flow = if (doc.type.paged) PageFlow.of(doc.layout) else null,
                onFlow = { actions.setLayout(doc, it.key) },
                tint = plain?.paperTint,
                colored = plain != null && doc.type.paged,
                onTint = {
                    tools.finishWriting()
                    main.setPaperTint(it)
                },
                onClose = { settingPages = false },
            )
            var ringedCardsArea by remember { mutableStateOf<Pair<String?, ByteArray>?>(null) }
            var restylePicture by remember { mutableStateOf<ByteArray?>(null) }
            val ringedTutor = LocalTutor.current
            val ringedScope = rememberCoroutineScope()
            val pageContext = LocalContext.current
            val pageVisualStore = remember(pageContext) { io.github.pwpp08.notes.ai.VisualStyleStore(pageContext) }
            if (ringedCardsArea != null) {
                io.github.pwpp08.notes.ai.MakeCardsDialog(ringedTutor, doc, text = ringedCardsArea!!.first, picture = ringedCardsArea!!.second) { ringedCardsArea = null }
            }
            restylePicture?.let { pic ->
                io.github.pwpp08.notes.ai.VisualDialog(
                    tutor = ringedTutor,
                    doc = doc,
                    picture = pic,
                    initialStyle = pageVisualStore.get(doc.id),
                    onStyleChange = { pageVisualStore.set(doc.id, it) },
                    onClose = { restylePicture = null },
                )
            }
            if (tools.dropper != null) Hint(tr("Tap a color on the page."), Modifier.align(Alignment.BottomCenter).padding(bottom = tools.clearBottom.dp))
            if (tools.tool == Tool.Ask && !reading && !readMode) view?.let {
                val pdfs = LocalPdfs.current
                AskTray(
                    it, tools,
                    onSend = { action, picture, ring ->
                        val whole = tools.tellAround
                        talk.ask(action, picture) { if (whole) aroundOf(ring, it, doc, library, pdfs) else null }
                        side.show("tutor")
                        // Back to writing, and the page is free of the menu while the answer comes.
                        tools.tool = Tool.Pen
                    },
                    modifier = Modifier.align(tools.edge.place).padding(tools.edge.clear).padding(16.dp),
                    onMakeCards = { bytes ->
                        ringedCardsArea = null to bytes
                        tools.tool = Tool.Pen
                    },
                    onRestyle = { bytes ->
                        restylePicture = bytes
                        tools.tool = Tool.Pen
                    },
                )
            }
            view?.takeIf { !readMode }?.let { page ->
              Box(if (second) rest else first) {
                SelectionMenu(
                    editor, tools, page, { id -> making = id }, { again -> typing = page.typeAt(0f, 0f, again) },
                    { over, old -> linking = Linking(over, old) }, follow, if (LocalReadings.current == null) null else { ink -> converting = ink },
                    onConnectSticky = { connectStickyId = it },
                    onLinkTapeCard = { linkTapeCardId = it },
                    onDraw = { id -> drawing = id },
                    onMakeInkDigital = { ids, bounds -> makingInk = Triple(ids, bounds, page.renderSelectedInk(ids, bounds)) },
                )
                page.ringed?.let { ring ->
                    Row(Modifier.align(Alignment.TopStart).nextTo(page.viewport.toScreen(ring), 16.dp, page.clearTop).tray().clip(NotesShapes.control).background(colors.surface)) {
                        ToolButton(tr("Link"), R.drawable.ic_link, false) {
                            linking = Linking(ring, null)
                            page.ringed = null
                        }
                        ToolButton(tr("Make flashcards"), R.drawable.ic_gallery_vertical_end, false) {
                            ringedScope.launch {
                                val bmp = pictureOf(page, ring.grown(12f), most = PAGE_MOST)
                                page.ringed = null
                                ringedCardsArea = null to bmp.webp()
                            }
                        }
                    }
                }
                typing?.let { now -> key(now) { TypingLayer(now, page, tools) { page.onLeaveText() } } }
              }
                if (editor.open.isNotEmpty()) Box(Modifier.align(Alignment.TopCenter).padding(top = tools.clearTop.dp + 12.dp + if (tabbed) TABS.dp else 0.dp).tray().clip(NotesShapes.control)) {
                    Button(tr("Cover all"), editor::coverAll, icon = R.drawable.ic_eye_off)
                }
            }
            if (searching) mainView?.let {
                val pdfs = LocalPdfs.current
                // While reading, the bar that leads back to writing is up there.
                val top = (if (readMode) 64.dp else tools.clearTop.dp) + 12.dp + if (tabbed) TABS.dp else 0.dp
                PageSearchBar(doc, remember(doc.pdf) { doc.pdf?.let(pdfs::text) }, main, it, Modifier.align(Alignment.TopCenter).padding(top = top)) { searching = false }
            }
            val below = Modifier.align(Alignment.BottomCenter).padding(bottom = if (readMode) 0.dp else tools.clearBottom.dp, end = if (reading) TRAY - 10.dp else 0.dp)
            VoiceBar(listening, below.padding(16.dp))
            if (pdf.missing) Hint(tr("This PDF is still on its way to this device."), below) else SnapshotHint(taken, below)
            LassoCardMaker(doc.name)
            // While something is selected, its menu needs the room.
            if (reading && (editor.selection == null || side.current(tabs) != null)) PhoneTray(
                widgets, side.current(tabs) != null,
                onPanel = { side.toggle(tabs) },
                Modifier.align(Alignment.BottomEnd),
            )
            var wheelCenter by remember { mutableStateOf<Offset?>(null) }
            var wheelPointer by remember { mutableStateOf<Offset?>(null) }
            var wheelHighlight by remember { mutableStateOf<Int?>(null) }
            var wheelHighlightSub by remember { mutableStateOf<Int?>(null) }
            fun closeWheel() {
                wheelCenter = null
                wheelPointer = null
                wheelHighlight = null
                wheelHighlightSub = null
            }
            fun pickWheelTool(tool: WheelTool, page: PageView) {
                when (tool) {
                    WheelTool.Pen1 -> { tools.choose(StrokeKind.Pen, 0); tools.tool = Tool.Pen }
                    WheelTool.Pen2 -> { tools.choose(StrokeKind.Pen, 1); tools.tool = Tool.Pen }
                    WheelTool.Pen3 -> { tools.choose(StrokeKind.Pen, 2); tools.tool = Tool.Pen }
                    WheelTool.Highlighter -> tools.tool = Tool.Highlighter
                    WheelTool.Eraser -> tools.tool = Tool.Eraser
                    WheelTool.Lasso -> tools.tool = Tool.Lasso
                    WheelTool.Ask -> tools.tool = Tool.Ask
                    WheelTool.Snapshot -> tools.tool = Tool.Snapshot
                    WheelTool.Text -> tools.tool = Tool.Text
                    WheelTool.Ruler -> page.turnRuler()
                    WheelTool.Calipers -> page.turnCalipers()
                    WheelTool.Undo -> tools.undo(editor)
                }
            }
            val (wheelSlots, wheelSource) = tools.choices.resolveWheel(doc.id, folderChain)
            view?.let { page ->
                DisposableEffect(page, wheelSlots) {
                    // The second page of a split screen does not begin in the corner.
                    fun at(x: Float, y: Float): Offset {
                        val own = IntArray(2).also(page::getLocationInWindow)
                        val corner = IntArray(2).also { mainView?.getLocationInWindow(it) }
                        return Offset(x + own[0] - corner[0], y + own[1] - corner[1])
                    }
                    page.onWheelStart = { x, y ->
                        wheelCenter = at(x, y)
                        wheelPointer = null
                        wheelHighlight = null
                        wheelHighlightSub = null
                    }
                    page.onWheelMove = move@{ x, y ->
                        if (wheelCenter == null) return@move
                        wheelPointer = at(x, y)
                    }
                    page.onWheelEnd = { keep ->
                        val slots = wheelSlots.slots
                        val mainIdx = wheelHighlight
                        val subIdx = wheelHighlightSub
                        wheelPointer = null
                        when {
                            !keep -> closeWheel()
                            mainIdx != null && subIdx != null && mainIdx in slots.indices -> {
                                subOptionsFor(slots[mainIdx], tools, editor).getOrNull(subIdx)?.onApply?.invoke()
                                closeWheel()
                            }
                            mainIdx != null && mainIdx in slots.indices -> {
                                pickWheelTool(slots[mainIdx], page)
                                closeWheel()
                            }
                            else -> Unit
                        }
                    }
                    onDispose {
                        page.onWheelStart = null
                        page.onWheelMove = null
                        page.onWheelEnd = null
                    }
                }
                wheelCenter?.let { center ->
                    ToolWheelOverlay(
                        center = center,
                        dragPointer = wheelPointer,
                        slots = wheelSlots.slots,
                        highlighted = wheelHighlight,
                        highlightedSub = wheelHighlightSub,
                        tools = tools,
                        editor = editor,
                        onHover = { main, sub ->
                            wheelHighlight = main
                            wheelHighlightSub = sub
                        },
                        onPick = { chosen ->
                            pickWheelTool(chosen, page)
                            closeWheel()
                        },
                        onPickSub = { sub ->
                            sub.onApply()
                            closeWheel()
                        },
                        onDismiss = ::closeWheel,
                        onReorder = { next ->
                            when (wheelSource) {
                                io.github.pwpp08.notes.settings.OverrideSource.Doc -> tools.choices.setWheelForDoc(doc.id, next)
                                is io.github.pwpp08.notes.settings.OverrideSource.Folder -> tools.choices.setWheelForFolder(wheelSource.folderId, next)
                                io.github.pwpp08.notes.settings.OverrideSource.App -> tools.choices.wheelTools = next
                            }
                        },
                    )
                }
            }
            growing?.let { card ->
                Grow(card, tools) {
                    tools.arriving = card
                    tools.histories[doc.id] = editor.history
                    onOpen(card.doc)
                }
            }
        }
    }
    CarryLayer(carry)
    val drawingOn = view
    DisposableEffect(drawing, drawingOn, mainView, otherView) {
        val id = drawing
        // Both halves of a split screen.
        val pages = listOfNotNull(mainView, otherView)
        if (id != null && drawingOn != null) {
            // A page's own ink layer would lie over the screen beside the suite's.
            pages.forEach {
                it.finishWriting()
                it.visibility = View.INVISIBLE
            }
            tools.cover = { Drawing(id, doc, drawingOn, tools, onNotice) { drawing = null } }
        }
        onDispose {
            pages.forEach { it.visibility = View.VISIBLE }
            tools.cover = null
        }
    }
    making?.let { id -> editor.items.find { it.id == id } }?.let { item -> DigitalDialog(item, editor, tutor, library, store) { making = null } }
    makingInk?.let { (ids, bounds, bmp) ->
        io.github.pwpp08.notes.digital.InkDigitalDialog(ids, bounds, bmp, editor, tutor) { makingInk = null }
    }
    view?.let { page -> linking?.let { LinkDialog(it.over, it.old, editor, page, doc, library, store) { linking = null } } }
    converting?.let { ink -> ToTextDialog(ink, doc, editor) { converting = null } }
    if (choosing) AddToCanvasDialog(library, doc, { choosing = false }, { place { onNew(DocType.Notebook) } }) { place { it } }
}

/** All that reading mode leaves on the screen: finding words, and the way back to the pens. */
@Composable
private fun ReadingBar(search: String?, searching: Boolean, onSearch: () -> Unit, onStop: () -> Unit, modifier: Modifier) =
    Row(modifier.tray().stopTaps(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (search != null) ToolButton(search, R.drawable.ic_text_search, searching, onClick = onSearch)
        ToolButton(tr("Stop reading"), R.drawable.ic_pencil, false, onClick = onStop)
    }

/** The drawing suite over the page, for a new drawing or the one in the picture [id]. */
@Composable
private fun Drawing(id: String, doc: Doc, view: PageView, tools: Tools, onNotice: (String) -> Unit, onClose: () -> Unit) {
    val editor = view.editor
    val context = LocalContext.current
    val image = editor.items.find { it.id == id }?.image
    // Null while it is read, so that the suite is not opened empty over a drawing that is there.
    val start by produceState<Result<DrawingData?>?>(null, id) { value = Result.success(withContext(Dispatchers.IO) { image?.let { readDrawing(context, it) } }) }
    val read = start ?: return
    if (id.isNotEmpty() && read.getOrNull() == null) {
        LaunchedEffect(id) {
            onNotice(tr("This drawing cannot be opened. It may still be on its way to this device."))
            onClose()
        }
        return
    }
    DrawingScreen(
        key = id.ifEmpty { doc.id }, start = read.getOrNull(), tools = tools, onNotice = onNotice,
        onDone = { drawn ->
            val old = editor.items.find { it.id == id }
            if (old == null) drawn?.let { view.placeImage(it.image) }
            else if (drawn == null) editor.removeItem(id)
            else read.getOrNull()?.let { editor.changeItem(redrawn(old, it, drawn)) }
        },
        onClose = onClose,
    )
}

/** A link that is being made [over] a word, or an [old] one that is changed. */
private class Linking(val over: Bounds, val old: PlacedItem?)

/** All of something, and [more] pixels below it. */
private class Over(val more: Int) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(Rect(0f, 0f, size.width, size.height + more))
}

/** As high as there is room, and [more] pixels past that at the bottom. */
private fun Modifier.reaching(more: Int) = layout { measurable, limits ->
    val placed = measurable.measure(Constraints.fixed(limits.maxWidth, limits.maxHeight + more))
    layout(limits.maxWidth, limits.maxHeight) { placed.place(0, 0) }
}

/** What the tutor gets besides the circled part. Leaves out whatever cannot be had, or takes too long. */
private suspend fun aroundOf(ring: Loop, view: PageView, doc: Doc, library: Library, pdfs: Pdfs): Around {
    val pages = try {
        withContext(Dispatchers.Main) { view.picturesAround(ring).map { it.webp() } }
    } catch (e: IllegalStateException) {
        // The document was closed in the meantime, and its PDF with it.
        Log.w("PageScreen", "Asked without the page", e)
        emptyList()
    }
    val middle = ring.bounds?.let { view.editor.leafNear(it.centerX, it.centerY) }?.page?.pdfPage
    val print = if (doc.pdf == null || middle == null) null else withTimeoutOrNull(4_000) {
        // Reading a large PDF cannot be broken off, so it goes on by itself when it takes too long.
        CoroutineScope(Dispatchers.IO).async { pdfs.print(doc.pdf, middle - 1..middle + 1) }.await()
    }
    return Around(pages, "${library.where(doc.spaceId, doc.folderId)} / ${doc.name}", print)
}

/** Says for a moment that the snapshot was taken, since nothing on the page changes. */
@Composable
private fun SnapshotHint(taken: Int, modifier: Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(taken) {
        shown = taken > 0
        delay(5_000)
        shown = false
    }
    if (shown) Hint(tr("Snapshot copied. Tap Paste here or in any other note."), modifier)
}

@Composable
private fun Hint(text: String, modifier: Modifier) = Box(
    modifier.padding(24.dp).heightIn(min = 48.dp).background(colors.action, NotesShapes.control)
        .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center,
) { Txt(text, Modifier.padding(vertical = 8.dp), color = colors.onAction, maxLines = 2) }

@Composable
internal fun Modifier.tray() = shadow(8.dp, NotesShapes.toolbar).background(colors.glass).padding(5.dp)

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ToolButton(
    label: String,
    icon: Int,
    on: Boolean,
    enabled: Boolean = true,
    tint: Color = colors.ink,
    size: Dp = 48.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) = io.github.pwpp08.notes.ui.HoverTip(label) {
    Box(
        Modifier.size(size).padding(2.dp)
            .border(1.5.dp, if (on) colors.ink2 else Color.Transparent, NotesShapes.control)
            .clip(NotesShapes.control)
            .combinedClickable(enabled, role = Role.Button, onLongClick = onLongClick, onClick = onClick)
            .semantics {
                contentDescription = label
                selected = on
            },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tint = if (enabled) tint else colors.disabled) }
}

/** A pen on the toolbar. A second tap opens its presets. Only pens show their color: the owner wants the highlighter black like the other icons. */
@Composable
internal fun PenTool(label: String, icon: Int, tool: Tool, kind: StrokeKind, tools: Tools, onPick: (Tool) -> Unit) = Box {
    // A color that was taken off the page goes back to the menu that asked for it.
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(tools.dropped) { if (tools.dropped?.first == kind) open = true }
    val on = tools.tool == tool
    var quick by remember { mutableStateOf(false) }
    ToolButton(label, icon, on, tint = if (kind == StrokeKind.Pen) tools.current(kind).color.shown() else colors.ink, onLongClick = {
        if (!on) onPick(tool)
        quick = true
    }) { if (on) open = true else onPick(tool) }
    if (quick) PenFlyout(kind, tools, onMore = {
        quick = false
        open = true
    }) { quick = false }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        PenMenu(label, kind, tools) {
            open = false
            tools.dropper = kind
        }
    }
}

/** The color as it looks on this paper, solid even for highlighter. */
@Composable
internal fun Int.shown() = if (this == StrokeRow.AUTO) colors.ink else Color(this).copy(alpha = 1f)

/** Above a box on the page, [above] away from it, or below it when there is no room under [clear] pixels at the top. */
internal fun Modifier.nextTo(box: Bounds, above: Dp, clear: Float = 0f) = layout { measurable, limits ->
    val menu = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
    layout(limits.maxWidth, limits.maxHeight) {
        val y = (box.top - above.toPx() - menu.height).let { if (it >= clear) it else box.bottom + minOf(above, 32.dp).toPx() }
        menu.place(
            (box.centerX - menu.width / 2).toInt().coerceIn(0, maxOf(0, limits.maxWidth - menu.width)),
            y.toInt().coerceIn(0, maxOf(0, limits.maxHeight - menu.height)),
        )
    }
}

/** What can be done with what is selected, above it or below it when there is no room. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun BoxScope.SelectionMenu(
    editor: PageEditor, tools: Tools, view: PageView, onValues: (item: String) -> Unit, onType: (PlacedItem) -> Unit,
    onLink: (over: Bounds, old: PlacedItem?) -> Unit, onFollow: (PlacedItem) -> Unit, onText: ((ink: Set<String>) -> Unit)?,
    onConnectSticky: (String) -> Unit,
    onLinkTapeCard: (String) -> Unit,
    onMakeInkDigital: ((Set<String>, Bounds) -> Unit)? = null,
    onDraw: (item: String) -> Unit = {},
) {
    val selection = editor.selection ?: return
    if (view.busy) return
    val box = view.viewport.toScreen(selection.bounds)
    var showLayout by remember(selection.ids) { mutableStateOf(false) }
    var inkAlign by remember(selection.ids) { mutableStateOf(InkAlign.Left) }
    var inkSpacing by remember(selection.ids) { mutableStateOf(InkSpacing.Normal) }
    fun applyLayout(align: InkAlign, spacing: InkSpacing) {
        inkAlign = align
        inkSpacing = spacing
        val strokes = editor.marks.mapNotNull { m ->
            val b = m.bounds ?: return@mapNotNull null
            if (m.row.id in selection.ids) ReflowStroke(m.row.id, b) else null
        }
        if (strokes.isEmpty()) return
        val plan = ReflowPlan.of(strokes)
        val result = plan.layout(selection.bounds.right - selection.bounds.left, align = align, spacing = spacing)
        if (result.moves.isNotEmpty()) editor.reflow(result.moves)
    }
    val selectedMarks = remember(selection.ids, editor.marks) { editor.marks.filter { it.row.id in selection.ids } }
    val isDiagram = remember(selectedMarks) {
        selectedMarks.size >= 2 && io.github.pwpp08.notes.digital.looksLikeDiagram(selectedMarks.mapNotNull { it.bounds })
    }
    val viewer = LocalRoom.current.viewer
    val goToSource = LocalGoToSource.current
    // In two lines where one is too wide for the screen.
    Column(
        Modifier.align(Alignment.TopStart).nextTo(box, 56.dp, view.clearTop).tray().clip(NotesShapes.control).background(colors.surface),
    ) {
        FlowRow {
            val one = editor.items.find { it.id == selection.ids.singleOrNull() }
            val papers = editor.items.filter { it.id in selection.ids && (it.extra is Sticky || it.extra is Tape) }
            if (papers.isNotEmpty() && !viewer) NoteColors(papers.map { it.extra.let { e -> if (e is Sticky) e.color else (e as Tape).color } }.distinct().singleOrNull()) { editor.recolor(it) }
            if (one != null) when (val extra = one.extra) {
                is Sticky -> {
                    ToolButton(if (extra.folded) tr("Open note") else tr("Fold away"), if (extra.folded) R.drawable.ic_maximize_2 else R.drawable.ic_minimize_2, false) { editor.fold(one.id, !extra.folded, kept = !viewer) }
                    if (!viewer) ToolButton(tr("Connect"), R.drawable.ic_git_branch, extra.linksTo.isNotEmpty()) { onConnectSticky(one.id) }
                }
                is Tape -> {
                    val open = one.id in editor.open
                    ToolButton(if (open) tr("Cover") else tr("Look under it"), if (open) R.drawable.ic_eye_off else R.drawable.ic_eye, false) { editor.peek(one.id) }
                    if (!viewer) ToolButton(tr("Link card"), R.drawable.ic_graduation_cap, extra.cardId != null) { onLinkTapeCard(one.id) }
                }
                is Words -> if (!viewer) ToolButton(tr("Edit text"), R.drawable.ic_pencil, false) {
                    editor.deselect()
                    onType(one)
                }
                is Link -> {
                    ToolButton(tr("Open link"), R.drawable.ic_square_arrow_out_up_right, false) { onFollow(one) }
                    if (!viewer) ToolButton(tr("Change link"), R.drawable.ic_pencil, false) { onLink(editor.boundsOf(one), one) }
                }
                null -> Unit
            }
            one?.takeIf { it.extra == null && (Goal.of(it) != null || it.sourceUrl != null) }?.let { item ->
                ToolButton(tr("Go to source"), R.drawable.ic_square_arrow_out_up_right, false) { goToSource(item) }
            }
            editor.items.find { it.id == selection.ids.singleOrNull() }?.takeIf { it.kind == ItemKind.Image && it.extra == null }?.let { item ->
                if (viewer) Unit
                else if (item.data != null) ToolButton(tr("Edit values"), R.drawable.ic_pencil, false) { onValues(item.id) }
                // A piece of a book may well be a chart, so there the offer is in words. It is never done unasked: each reading counts as a question.
                else if (item.sourceDoc != null) Button(tr("Make digital"), { onValues(item.id) }, Modifier.padding(horizontal = 8.dp), R.drawable.ic_chart_column, primary = true)
                else ToolButton(tr("Make digital"), R.drawable.ic_chart_column, false) { onValues(item.id) }
                if (!viewer && isDrawing(item.image)) ToolButton(tr("Edit drawing"), R.drawable.ic_palette, false) {
                    editor.deselect()
                    onDraw(item.id)
                }
                if (item.data == null) ToolButton(tr("Crop"), R.drawable.ic_crop, editor.cropping) { if (editor.cropping) editor.stopCropping() else editor.startCropping(item.id) }
            }
            if (!viewer && selection.hasInk && isDiagram && onMakeInkDigital != null) {
                Button(tr("Make digital"), { onMakeInkDigital(selection.ids, selection.bounds) }, Modifier.padding(horizontal = 6.dp), R.drawable.ic_chart_column, primary = true)
            }
            ToolButton(tr("Copy"), R.drawable.ic_copy, false) { tools.copy(editor.copied()) }
            ToolButton(tr("Duplicate"), R.drawable.ic_copy_plus, false) { editor.duplicate() }
            // The word with its link in one is a link already.
            val linked = editor.items.any { it.id in selection.ids && it.extra is Link }
            if (!viewer && !linked && (selection.hasInk || one?.extra is Words)) ToolButton(tr("Link"), R.drawable.ic_link, false) { onLink(selection.bounds, null) }
            if (!viewer && selection.onlyInk) ToolButton(tr("Layout"), R.drawable.ic_layout_grid, showLayout) { showLayout = !showLayout }
            if (onText != null && !viewer && selection.hasInk) ToolButton(tr("To text"), R.drawable.ic_text_cursor_input, false) { onText(selection.ids) }
            if (selection.hasInk) FlashcardTool(editor)
            ToolButton(tr("Delete"), R.drawable.ic_trash_2, false, tint = colors.red) { editor.delete() }
        }
        androidx.compose.animation.AnimatedVisibility(showLayout && selection.onlyInk) {
            Row(
                Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((a, label) in listOf(InkAlign.Left to tr("Left"), InkAlign.Center to tr("Center"), InkAlign.Right to tr("Right"))) {
                    val on = inkAlign == a
                    Box(
                        Modifier.clip(NotesShapes.chip)
                            .background(if (on) colors.panel else colors.surface)
                            .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.chip)
                            .clickable(role = Role.RadioButton) { applyLayout(a, inkSpacing) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) { Txt(label, style = io.github.pwpp08.notes.ui.theme.NotesType.caption, color = if (on) colors.ink else colors.ink2) }
                }
                Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                for ((sp, label) in listOf(InkSpacing.Compact to tr("Tight"), InkSpacing.Normal to tr("Normal"), InkSpacing.Wide to tr("Wide"))) {
                    val on = inkSpacing == sp
                    Box(
                        Modifier.clip(NotesShapes.chip)
                            .background(if (on) colors.panel else colors.surface)
                            .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.chip)
                            .clickable(role = Role.RadioButton) { applyLayout(inkAlign, sp) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) { Txt(label, style = io.github.pwpp08.notes.ui.theme.NotesType.caption, color = if (on) colors.ink else colors.ink2) }
                }
            }
        }
    }
}
