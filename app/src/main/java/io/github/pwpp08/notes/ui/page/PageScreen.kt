package io.github.pwpp08.notes.ui.page

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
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
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.digital.DigitalDialog
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.pdf.pdfOf
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.LocalReadings
import io.github.pwpp08.notes.reading.PageSearchBar
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.ui.Actions
import io.github.pwpp08.notes.ui.AddToCanvasDialog
import io.github.pwpp08.notes.together.LocalBoards
import io.github.pwpp08.notes.ui.Ask
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalGoToSource
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.menuFor
import io.github.pwpp08.notes.ui.panel.DocumentsTab
import io.github.pwpp08.notes.ui.panel.PanelTab
import io.github.pwpp08.notes.ui.panel.WithSidePanel
import io.github.pwpp08.notes.ui.panel.rememberSidePanel
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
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
    onLanguage: (Language) -> Unit,
    onPenButton: (PenButton?) -> Unit,
    onOpen: (Doc) -> Unit,
    onNew: suspend (DocType) -> Doc,
) = Box(Modifier.fillMaxSize()) {
    val attached = home?.let(library::attached).orEmpty()
    // What is open in the tabs stays read, so that going from one to the other takes no time.
    val kept = remember(home?.id) { HashMap<String, PageEditor>() }
    DisposableEffect(tools) { onDispose { tools.pageAt = null } }
    // One document can lead straight to another, and nothing of the first may stay.
    key(doc.id) {
        OpenDoc(
            doc, home, kept.takeIf { attached.isNotEmpty() }, library, store, widgets, tools, actions, onNotice, onDesk, onLanguage,
            // A notebook and its PDFs are used as one, so the way back is under the same button.
            PenButton.of((home ?: doc).penButton), onPenButton, onOpen, onNew,
            tabs = attached.isNotEmpty(),
            onAttach = { actions.ask(Ask.Attach(doc)) }.takeIf { home?.id == doc.id && attached.isEmpty() && !LocalRoom.current.viewer },
        )
    }
    // Outside of the key, so that a finger can stay on a tab while the page under it changes.
    if (home != null && attached.isNotEmpty()) Switcher(home, attached, doc, tools, actions::flip) { actions.ask(Ask.Attach(home)) }
}

/** The page, with the tools floating along one edge. */
@Composable
private fun OpenDoc(
    doc: Doc,
    home: Doc?,
    kept: MutableMap<String, PageEditor>?,
    library: Library,
    store: InkStore,
    widgets: WidgetStore,
    tools: Tools,
    actions: Actions,
    onNotice: (String) -> Unit,
    onDesk: (Desk) -> Unit,
    onLanguage: (Language) -> Unit,
    penButton: PenButton?,
    onPenButton: (PenButton?) -> Unit,
    onOpen: (Doc) -> Unit,
    onNew: suspend (DocType) -> Doc,
    tabs: Boolean,
    onAttach: (() -> Unit)?,
) {
    val ink = colors.pageInk.toArgb()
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
            PageEditor(open.pages, open.strokes, open.items, ink, history) { store.save(doc.id, it) }.also { it.prepare(Bounds(0f, 0f, 1400f, 900f)) }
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
    LaunchedEffect(editor, kept) { editor?.let { kept?.put(doc.id, it) } }
    DisposableEffect(editor) {
        val open = editor
        onDispose {
            open?.deselect()
            // Kept without the view, which holds on to large pictures.
            open?.onTouched = {}
            open?.onChange = {}
        }
    }
    // Imported notes come with ink that was never written here.
    val readings = LocalReadings.current
    LaunchedEffect(readings) { readings?.look(doc.id) }
    val desk = if (doc.type.paged) doc.desk ?: Desk.Plain else Desk.Plain
    // The trays take on the desk's color.
    val phone = LocalRoom.current.phone
    // On a phone the desk is most of what is around a page, and has to stand out from it.
    CompositionLocalProvider(LocalNotesColors provides colors.on(desk).let { if (phone && desk == Desk.Plain) it.copy(desk = it.thumb) else it }) {
        Box(Modifier.fillMaxSize().padding(top = if (phone) 0.dp else 12.dp).background(if (doc.type == DocType.Canvas) colors.canvas else colors.desk)) {
            val open = editor
            if (open != null) Page(doc, home, open, library, store, widgets, tools, ink, desk, actions, onNotice, onDesk, onLanguage, penButton, onPenButton, onOpen, onNew, tabs, onAttach)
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
    editor: PageEditor,
    library: Library,
    store: InkStore,
    widgetStore: WidgetStore,
    tools: Tools,
    ink: Int,
    desk: Desk,
    actions: Actions,
    onNotice: (String) -> Unit,
    onDesk: (Desk) -> Unit,
    onLanguage: (Language) -> Unit,
    penButton: PenButton?,
    onPenButton: (PenButton?) -> Unit,
    onOpen: (Doc) -> Unit,
    onNew: suspend (DocType) -> Doc,
    tabbed: Boolean,
    onAttach: (() -> Unit)?,
) {
    var view by remember(editor) { mutableStateOf<PageView?>(null) }
    val look = colors
    val paper = remember(look, doc.type) { paperOf(look, doc.type) }
    val tutor = LocalTutor.current
    val side = rememberSidePanel()
    val phone = LocalRoom.current.phone
    val viewer = LocalRoom.current.viewer
    var searching by rememberSaveable { mutableStateOf(false) }
    var deck by rememberSaveable { mutableStateOf<String?>(null) }
    val widgets = rememberWidgets(doc.id, widgetStore, side)
    widgets?.kinds = if (viewer) simpleWidgets else WidgetKind.entries
    // A notebook and its PDFs share one list.
    val family = remember(home, doc, library) { (home ?: doc).let { listOf(it) + library.attached(it) } }
    val listening = rememberListening(editor, view, onNotice)
    val record = rememberRecord(doc.id, onNotice)
    val live = LocalVoice.current.live
    val carry = rememberCarry(view, tools, onNotice)
    LaunchedEffect(tools.askedBeside) {
        if (tools.askedBeside != doc.id) return@LaunchedEffect
        tools.askedBeside = null
        if (!phone) side.show("beside")
    }
    val searches = doc.pdf != null || LocalReadings.current != null
    val searchName = "Search in ${doc.type.label}"
    val tabs = buildList {
        if (phone) add(PanelTab("documents", "Documents", R.drawable.ic_folder) {
            // A single page needs no question about which one.
            val page = view?.takeIf { editor.leaves.size > 1 }?.let { editor.leaves.getOrNull(it.current)?.page?.id }
            val more = menuFor(doc, library, actions).filter { it.name != "Rename" && it.name != "Export" }
            val search = MenuItem(searchName, R.drawable.ic_text_search, colors.ink) {
                side.close()
                searching = true
            }
            DocumentsTab(doc, library, if (searches) listOf(search) + more else more, { actions.ask(Ask.Rename(doc)) }, { actions.ask(Ask.Export(doc, page)) })
        })
        if (doc.type.paged) view?.let {
            add(PanelTab("pages", "Pages", if (phone) R.drawable.ic_file_text else R.drawable.ic_gallery_vertical_end, width = 232.dp) { PagesPanel(editor, it, paper) })
        }
        // A small window has no room for two documents.
        if (!phone) add(PanelTab("beside", "Read beside", R.drawable.ic_columns_2) {
            BesidePane(doc, library, library.attached(doc), store, tools, carry, { actions.attachFiles(doc) }.takeIf { doc.type != DocType.Pdf })
        })
        if (!viewer) add(PanelTab("tutor", "Tutor", R.drawable.ic_graduation_cap) { TutorPanel(doc, tutor, Modifier.fillMaxSize()) })
        if (phone) add(PanelTab("cards", "Flashcards", R.drawable.ic_gallery_vertical_end) { FlashcardWidget(LocalCards.current, deck) { deck = it } })
        if (!viewer) add(PanelTab("recordings", "Recordings", R.drawable.ic_audio_lines) { RecordingsPanel(family, listening, record) })
        widgets?.let { addAll(it.tabs()) }
    }
    val pictures = rememberPictureTools(view, tools, onNotice)
    val faces = rememberFaces(editor, library, store, tools)
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    /** The picture whose table or chart is being read or changed, by its id. */
    var making by rememberSaveable { mutableStateOf<String?>(null) }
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
        if (picture == null || open == null) onNotice("The snapshot could not be taken.")
        else scope.launch { open.placeImage(picture, SnapshotSource(url = row.url.takeIf { row.kind == WidgetKind.Browser || row.kind == WidgetKind.YouTube })) }
    }

    LaunchedEffect(editor, ink) { editor.setInk(ink) }
    val boards = LocalBoards.current
    val sharing = boards?.shared?.collectAsState()?.value?.get(doc.id)
    val life = LocalLifecycleOwner.current
    LaunchedEffect(boards, doc.id, life) {
        if (boards != null && doc.type != DocType.Pdf) life.repeatOnLifecycle(Lifecycle.State.STARTED) {
            boards.follow(doc.id) { onNotice("Writing together has ended. The page stays with you.") }
        }
    }
    val pdf = pdfOf(doc)
    var taken by remember { mutableIntStateOf(0) }
    LaunchedEffect(view, tools.goal) {
        val goal = tools.goal?.takeIf { it.docId == doc.id } ?: return@LaunchedEffect
        val page = view ?: return@LaunchedEffect
        if (page.width == 0) page.startAt = goal else page.show(goal)
        tools.goal = null
    }

    LaunchedEffect(view) {
        val open = view ?: return@LaunchedEffect
        // Its place is known once it was laid out, which moves it.
        snapshotFlow { open.viewport.let { if (open.width == 0) null else open.current + 1 } }.filterNotNull().collect { tools.turnedTo(doc.id, it) }
    }

    /** Remembers the place, so that a textbook opens where reading stopped. */
    fun leave(open: PageView?) {
        if (open == null || open.width == 0) return
        val page = open.current.takeIf { doc.type != DocType.Canvas && it > 0 }
        tools.leave(doc.id, open.viewport, page?.let { editor.leaves[it].page.id }, open.whole)
    }
    DisposableEffect(view) {
        val open = view
        val finish = open?.let { it::finishWriting }
        tools.writing = finish
        onDispose {
            if (tools.writing === finish) tools.writing = null
            leave(open)
        }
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
        leave(view)
    }
    // The picture in the side panel is of the page that was last left.
    LaunchedEffect(side.open) { if (phone && side.open != null) leave(view) }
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
            key(editor) {
                AndroidView(
                    factory = {
                        PageView(it, editor, tools, doc.type).also { made ->
                            made.start = tools.places[doc.id]
                            made.startWhole = doc.id in tools.wholes
                            made.startPage = tools.lastPage(doc.id)
                            view = made
                        }
                    },
                    // Android would take a line that starts at the edge of the screen for going back.
                    modifier = Modifier.fillMaxSize().reaching(low + under).then(if (tools.out && tools.fingerWrites) Modifier.systemGestureExclusion() else Modifier),
                    update = {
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
                        it.keepClear((tools.clearTop + if (tabbed) TABS else 0f) * dp, tools.clearBottom * dp + bar + under)
                        it.penButton = penButton
                        it.moment = listening.voice::moment
                        // Ink lies on top of cards and pictures.
                        it.onTap = { x, y -> if (!listening.jump(x, y, 12 * dp / it.viewport.scale)) editor.itemAt(x, y)?.let(::openCard) }
                    },
                )
            }
            // Beside the toolbar, which stays in reach whatever is open.
            // Or beside the tray, which would cover the corner that changes a widget's size.
            widgets?.let { WidgetLayer(it, if (reading) PaddingValues(end = TRAY - 12.dp) else tools.edge.clear, windows = !viewer) }
            view?.let {
                CardButtons(editor, it, ::openCard)
                PagePlayers(editor, it, listening)
            }
            if (doc.type == DocType.Canvas && !reading) view?.let {
                // In a corner that the toolbar leaves free.
                val corner = if (tools.edge == Edge.Left) Alignment.BottomEnd else Alignment.BottomStart
                MiniMap(editor, it, Modifier.align(corner).padding(16.dp).padding(bottom = tools.clearBottom.dp))
            }
            if (!reading) Toolbar(
                editor, tools,
                canPaste = pictures.copied || (tools.tool == Tool.Lasso || tools.snapped) && !tools.clipboard.isEmpty,
                onPaste = { if (pictures.copied) pictures.paste() else view?.paste() },
                first = { widgets?.let { WidgetTools(it) } },
            ) {
                ToolButton("Ask the tutor", R.drawable.ic_sparkles, tools.tool == Tool.Ask) {
                    editor.deselect()
                    tools.tool = Tool.Ask
                }
                ToolButton("Record", R.drawable.ic_mic, live != null, tint = if (live != null) colors.red else colors.ink) {
                    if (live == null) record() else side.show("recordings")
                }
                ToolButton("Image", R.drawable.ic_image, false, onClick = pictures.choose)
                if (tabs.isNotEmpty()) {
                    ToolButton("Side panel", R.drawable.ic_panel_left, side.current(tabs) != null) { side.toggle(tabs) }
                }
                if (searches) {
                    ToolButton(searchName, R.drawable.ic_text_search, searching) { searching = !searching }
                }
                // Behind the panel, since the end is out of sight on a tablet that lies, and the side panel is needed more often.
                if (doc.type == DocType.Notebook) ToolButton("Scan paper", R.drawable.ic_scan, false) { actions.scanPaper(doc) }
                if (onAttach != null) ToolButton("Attach a PDF", R.drawable.ic_paperclip, false, onClick = onAttach)
                if (doc.type == DocType.Canvas) ToolButton("Add notebook", R.drawable.ic_book_plus, choosing) { choosing = true }
                if (boards != null && doc.type != DocType.Pdf) ToolButton("Write together", R.drawable.ic_users, sharing != null, tint = if (sharing?.people?.isNotEmpty() == true) colors.blue else colors.ink) {
                    actions.ask(Ask.Share(doc))
                }
                PaperTool(editor, doc.type, desk, onDesk, Language.of(doc.language) ?: Language.default, onLanguage, penButton, onPenButton, tools, doc)
            }
            if (tools.tool == Tool.Ask && !reading) view?.let {
                val pdfs = LocalPdfs.current
                AskTray(it, tools, onSend = { action, picture, ring ->
                    val whole = tools.tellAround
                    talk.ask(action, picture) { if (whole) aroundOf(ring, it, doc, library, pdfs) else null }
                    side.show("tutor")
                    // Back to writing, and the page is free of the menu while the answer comes.
                    tools.tool = Tool.Pen
                }, Modifier.align(tools.edge.place).padding(tools.edge.clear).padding(16.dp))
            }
            view?.let { SelectionMenu(editor, tools, it) { id -> making = id } }
            if (searching) view?.let {
                val pdfs = LocalPdfs.current
                val top = tools.clearTop.dp + 12.dp + if (tabbed) TABS.dp else 0.dp
                PageSearchBar(doc, remember(doc.pdf) { doc.pdf?.let(pdfs::text) }, editor, it, Modifier.align(Alignment.TopCenter).padding(top = top)) { searching = false }
            }
            val below = Modifier.align(Alignment.BottomCenter).padding(bottom = tools.clearBottom.dp, end = if (reading) TRAY - 10.dp else 0.dp)
            VoiceBar(listening, below.padding(16.dp))
            if (pdf.missing) Hint("This PDF is still on its way to this device.", below) else SnapshotHint(taken, below)
            LassoCardMaker(doc.name)
            // While something is selected, its menu needs the room.
            if (reading && (editor.selection == null || side.current(tabs) != null)) PhoneTray(
                widgets, side.current(tabs) != null,
                onPanel = { side.toggle(tabs) },
                Modifier.align(Alignment.BottomEnd),
            )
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
    making?.let { id -> editor.items.find { it.id == id } }?.let { item -> DigitalDialog(item, editor, tutor, library, store) { making = null } }
    if (choosing) AddToCanvasDialog(library, doc, { choosing = false }, { place { onNew(DocType.Notebook) } }) { place { it } }
}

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
    val middle = ring.bounds?.let { view.editor.leafNear(it.centerY) }?.page?.pdfPage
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
    if (shown) Hint("Snapshot copied. Tap Paste here or in any other note.", modifier)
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
internal fun ToolButton(
    label: String,
    icon: Int,
    on: Boolean,
    enabled: Boolean = true,
    tint: Color = colors.ink,
    onClick: () -> Unit,
) = Box(
    Modifier.size(48.dp).padding(2.dp)
        .border(1.5.dp, if (on) colors.ink2 else Color.Transparent, NotesShapes.control)
        .clip(NotesShapes.control)
        .clickable(enabled, role = Role.Button, onClick = onClick)
        .semantics {
            contentDescription = label
            selected = on
        },
    contentAlignment = Alignment.Center,
) { Icon(icon, tint = if (enabled) tint else colors.disabled) }

/** A pen on the toolbar. A second tap opens its presets. Only pens show their color: the owner wants the highlighter black like the other icons. */
@Composable
internal fun PenTool(label: String, icon: Int, tool: Tool, kind: StrokeKind, tools: Tools, onPick: (Tool) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    val on = tools.tool == tool
    ToolButton(label, icon, on, tint = if (kind == StrokeKind.Pen) tools.current(kind).color.shown() else colors.ink) { if (on) open = true else onPick(tool) }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        PenMenu(label, kind, tools)
    }
}

/** The color as it looks on this paper, solid even for highlighter. */
@Composable
internal fun Int.shown() = if (this == StrokeRow.AUTO) colors.ink else Color(this).copy(alpha = 1f)

@Composable
private fun PenMenu(label: String, kind: StrokeKind, tools: Tools) = Column(
    Modifier.padding(8.dp).tray().width(292.dp).clip(NotesShapes.control).background(colors.surface)
        .verticalScroll(rememberScrollState()).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    val current = tools.current(kind)
    Txt("$label presets", style = NotesType.caption, color = colors.ink3)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.presets(kind).forEachIndexed { i, preset ->
            val on = i == tools.chosen(kind)
            Box(
                Modifier.weight(1f).height(48.dp).clip(NotesShapes.button)
                    .background(if (on) colors.panel else colors.surface)
                    .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
                    .clickable(role = Role.RadioButton) { tools.choose(kind, i) }
                    .semantics {
                        contentDescription = "$label ${i + 1}"
                        selected = on
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.fillMaxWidth().height(preset.size.dp.coerceIn(2.dp, 20.dp)).background(preset.color.shown(), CircleShape)) }
        }
    }
    Txt("Color", style = NotesType.caption, color = colors.ink3)
    Row {
        for (color in if (kind == StrokeKind.Pen) penColors else highlighterColors) {
            ColorDot(color, color == current.color, Modifier.weight(1f)) { tools.change(kind, current.copy(color = color)) }
        }
    }
    Txt("Thickness", style = NotesType.caption, color = colors.ink3)
    Row {
        for (size in if (kind == StrokeKind.Pen) penSizes else highlighterSizes) {
            val on = size == current.size
            Box(
                Modifier.weight(1f).height(48.dp).clip(NotesShapes.button)
                    .background(if (on) colors.panel else colors.surface)
                    .clickable(role = Role.RadioButton) { tools.change(kind, current.copy(size = size)) }
                    .semantics {
                        contentDescription = "Thickness $size"
                        selected = on
                    },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size((size * if (kind == StrokeKind.Pen) 2 else 1).dp).background(colors.ink, CircleShape)) }
        }
    }
    Toggle("Write with a finger", tools.fingerWrites, onChange = tools::letFingerWrite)
}

private val colorNames = mapOf(
    StrokeRow.AUTO to "Black or white", 0x0088FF to "Blue", 0xFF383C to "Red", 0x34C759 to "Green",
    0xFF8D28 to "Orange", 0x6D5BFF to "Violet", 0xFF2D55 to "Pink", 0xFFD60A to "Yellow",
)

@Composable
private fun ColorDot(color: Int, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.height(48.dp).clip(NotesShapes.button).clickable(role = Role.RadioButton, onClick = onClick)
        .semantics {
            contentDescription = colorNames[color and 0xFFFFFF] ?: "Color"
            selected = on
        },
    contentAlignment = Alignment.Center,
) {
    if (on) Box(Modifier.size(32.dp).border(1.5.dp, colors.ink2, CircleShape))
    Box(Modifier.size(24.dp).background(color.shown(), CircleShape))
}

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
private fun BoxScope.SelectionMenu(editor: PageEditor, tools: Tools, view: PageView, onValues: (item: String) -> Unit) {
    val selection = editor.selection ?: return
    if (view.busy) return
    val box = view.viewport.toScreen(selection.bounds)
    // In two lines where one is too wide for the screen.
    FlowRow(
        Modifier.align(Alignment.TopStart).nextTo(box, 56.dp, view.clearTop).tray().clip(NotesShapes.control).background(colors.surface),
    ) {
        if (selection.hasInk) for (color in penColors) ColorDot(color, false, Modifier.width(40.dp)) { editor.recolor(color) }
        val goToSource = LocalGoToSource.current
        editor.items.find { it.id == selection.ids.singleOrNull() }?.takeIf { Goal.of(it) != null || it.sourceUrl != null }?.let { item ->
            ToolButton("Go to source", R.drawable.ic_square_arrow_out_up_right, false) { goToSource(item) }
        }
        editor.items.find { it.id == selection.ids.singleOrNull() }?.takeIf { it.kind == ItemKind.Image }?.let { item ->
            if (LocalRoom.current.viewer) Unit
            else if (item.data != null) ToolButton("Edit values", R.drawable.ic_pencil, false) { onValues(item.id) }
            // A piece of a book may well be a chart, so there the offer is in words. It is never done unasked: each reading counts as a question.
            else if (item.sourceDoc != null) Button("Make digital", { onValues(item.id) }, Modifier.padding(horizontal = 8.dp), R.drawable.ic_chart_column, primary = true)
            else ToolButton("Make digital", R.drawable.ic_chart_column, false) { onValues(item.id) }
            if (item.data == null) ToolButton("Crop", R.drawable.ic_crop, editor.cropping) { if (editor.cropping) editor.stopCropping() else editor.startCropping(item.id) }
        }
        ToolButton("Copy", R.drawable.ic_copy, false) { tools.copy(editor.copied()) }
        ToolButton("Duplicate", R.drawable.ic_copy_plus, false) { editor.duplicate() }
        if (selection.hasInk) FlashcardTool(editor)
        ToolButton("Delete", R.drawable.ic_trash_2, false, tint = colors.red) { editor.delete() }
    }
}
