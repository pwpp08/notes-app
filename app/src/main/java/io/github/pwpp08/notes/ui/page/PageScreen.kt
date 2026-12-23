package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.PdfSearchBar
import io.github.pwpp08.notes.pdf.pdfOf
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalPictures
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.panel.PanelTab
import io.github.pwpp08.notes.ui.panel.SidePanel
import io.github.pwpp08.notes.ui.panel.rememberSidePanel
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** An open document: the page, with the tools floating on its right. */
@Composable
fun PageScreen(doc: Doc, store: InkStore, tools: Tools, onDesk: (Desk) -> Unit) {
    val ink = colors.ink.toArgb()
    val editor by produceState<PageEditor?>(null, doc.id) {
        val open = store.open(doc.id)
        value = withContext(Dispatchers.Default) { PageEditor(open.pages, open.strokes, open.items, ink) { store.save(doc.id, it) } }
    }
    val desk = if (doc.type.paged) doc.desk ?: Desk.Plain else Desk.Plain
    // The trays take on the desk's color.
    CompositionLocalProvider(LocalNotesColors provides colors.on(desk)) {
        editor?.let { Page(doc, it, tools, ink, desk, onDesk) }
    }
}

private fun NotesColors.on(desk: Desk) = when (desk) {
    Desk.Plain -> this
    Desk.Sky -> copy(desk = skyDesk, glass = skyPanel)
    Desk.Amber -> copy(desk = amberDesk, glass = amberPanel)
}

@Composable
private fun Page(doc: Doc, editor: PageEditor, tools: Tools, ink: Int, desk: Desk, onDesk: (Desk) -> Unit) {
    var view by remember(editor) { mutableStateOf<PageView?>(null) }
    val paper = PaperColors(
        desk = colors.desk.toArgb(),
        paper = (if (doc.type == DocType.Canvas) colors.page else colors.paper).toArgb(),
        line = colors.grid.toArgb(), dot = colors.dot.toArgb(), accent = colors.blue.toArgb(), handle = colors.surface.toArgb(),
        label = colors.surface.toArgb(), onLabel = colors.ink3.toArgb(),
    )
    val side = rememberSidePanel()
    val tabs = buildList {
        if (doc.type.paged) view?.let {
            add(PanelTab("pages", "Pages", R.drawable.ic_gallery_vertical_end, width = 232.dp) { PagesPanel(editor, it, paper) })
        }
    }
    LaunchedEffect(editor, ink) { editor.setInk(ink) }
    val pdf = pdfOf(doc)
    var searching by rememberSaveable { mutableStateOf(false) }
    var taken by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val images = File(LocalPictures.current.parentFile, "images")
    LaunchedEffect(view, tools.goal) {
        val goal = tools.goal?.takeIf { it.docId == doc.id } ?: return@LaunchedEffect
        val page = view ?: return@LaunchedEffect
        if (page.width == 0) page.opening = goal else page.show(goal)
        tools.goal = null
    }
    DisposableEffect(view) {
        val open = view
        onDispose { if (open != null && doc.type.paged) tools.leaveAt(doc.id, editor.leaves[open.current].page.id) }
    }
    DisposableEffect(view) {
        val finish = view?.let { it::finishWriting }
        tools.writing = finish
        onDispose { if (tools.writing === finish) tools.writing = null }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        tools.finishWriting()
        view?.let { if (doc.type.paged) tools.leaveAt(doc.id, editor.leaves[it.current].page.id) }
    }
    Row(Modifier.fillMaxSize().padding(top = 12.dp).background(if (doc.type == DocType.Canvas) colors.page else colors.desk)) {
        SidePanel(side, tabs)
        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            key(editor) {
                AndroidView(
                    factory = { PageView(it, editor, tools, doc.type).also { made ->
                            tools.leftAt(doc.id)?.takeIf { doc.type.paged }?.let { page -> made.opening = Goal(doc.id, page, null) }
                            view = made
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    update = {
                        it.inkColor = ink
                        it.colors = paper
                        it.pdf = pdf.pages
                        it.onSnapshot = { leaf, area ->
                            scope.launch {
                                tools.copy(Snapshot.take(doc.id, editor, leaf, area, !doc.type.paged, pdf.pages))
                                taken++
                            }
                        }
                    },
                )
            }
            Toolbar(editor, tools, Modifier.align(Alignment.CenterEnd).padding(16.dp), onPaste = {
                val snapshot = tools.snapshot
                val page = view
                if (snapshot != null && page != null) scope.launch { page.middle.let { (x, y) -> snapshot.paste(editor, images, x, y) } }
                else page?.paste()
            }) {
                if (tabs.isNotEmpty()) {
                    ToolButton("Side panel", R.drawable.ic_panel_left, side.current(tabs) != null) { side.toggle(tabs) }
                }
                if (doc.pdf != null) ToolButton("Search in PDF", R.drawable.ic_text_search, searching) { searching = !searching }
                PaperTool(editor, doc.type, desk, onDesk)
            }
            view?.let { SelectionMenu(editor, tools, it) }
            if (searching && doc.pdf != null) view?.let {
                val pdfs = LocalPdfs.current
                PdfSearchBar(remember(doc.pdf) { pdfs.text(doc.pdf) }, editor, it, Modifier.align(Alignment.TopCenter).padding(12.dp)) { searching = false }
            }
            if (pdf.missing) Hint("This PDF is still on its way to this tablet.", Modifier.align(Alignment.BottomCenter))
            else SnapshotHint(taken, Modifier.align(Alignment.BottomCenter))
        }
    }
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
) { Txt(text, color = colors.onAction) }

@Composable
internal fun Modifier.tray() = shadow(8.dp, NotesShapes.toolbar).background(colors.glass).padding(5.dp)

@Composable
private fun Toolbar(editor: PageEditor, tools: Tools, modifier: Modifier, onPaste: () -> Unit, more: @Composable () -> Unit) = Column(
    // Taps between the buttons stop here instead of reaching the page.
    modifier.tray().clickable(interactionSource = null, indication = null) {},
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    @Composable
    fun Group(content: @Composable () -> Unit) =
        Column(Modifier.clip(NotesShapes.control).background(colors.surface)) { content() }

    fun pick(tool: Tool) {
        if (tool != Tool.Lasso) editor.deselect()
        tools.tool = tool
    }
    Group {
        PenTool("Pen", R.drawable.ic_pen_tool, Tool.Pen, StrokeKind.Pen, tools, ::pick)
        PenTool("Highlighter", R.drawable.ic_highlighter, Tool.Highlighter, StrokeKind.Highlighter, tools, ::pick)
        ToolButton("Eraser", R.drawable.ic_eraser, tools.tool == Tool.Eraser) { pick(Tool.Eraser) }
        ToolButton("Lasso", R.drawable.ic_lasso, tools.tool == Tool.Lasso) { pick(Tool.Lasso) }
        ToolButton("Snapshot", R.drawable.ic_scan, tools.tool == Tool.Snapshot) { pick(Tool.Snapshot) }
    }
    if (tools.snapshot != null || tools.tool == Tool.Lasso && tools.clipboard.isNotEmpty()) Group {
        ToolButton("Paste", R.drawable.ic_clipboard_paste, false, onClick = onPaste)
    }
    Group {
        ToolButton("Undo", R.drawable.ic_undo_2, false, enabled = editor.history.canUndo) { editor.undo() }
        ToolButton("Redo", R.drawable.ic_redo_2, false, enabled = editor.history.canRedo) { editor.redo() }
    }
    Group(more)
}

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

/** A pen on the toolbar. A second tap opens its presets. */
@Composable
private fun PenTool(label: String, icon: Int, tool: Tool, kind: StrokeKind, tools: Tools, onPick: (Tool) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    val on = tools.tool == tool
    ToolButton(label, icon, on, tint = tools.current(kind).color.shown()) { if (on) open = true else onPick(tool) }
    if (open) Popup(LeftOf, onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        PenMenu(label, kind, tools)
    }
}

/** The color as it looks on this paper, solid even for highlighter. */
@Composable
private fun Int.shown() = if (this == StrokeRow.AUTO) colors.ink else Color(this).copy(alpha = 1f)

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
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
            .clickable(role = Role.Switch) { tools.letFingerWrite(!tools.fingerWrites) }
            .semantics { selected = tools.fingerWrites },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt("Write with a finger", Modifier.weight(1f))
        Box(
            Modifier.size(52.dp, 32.dp).background(if (tools.fingerWrites) colors.toggle else colors.key, CircleShape).padding(2.dp),
            contentAlignment = if (tools.fingerWrites) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(28.dp).background(Color.White, CircleShape)) }
    }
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

/** What can be done with circled ink, above it or below it when there is no room. */
@Composable
private fun BoxScope.SelectionMenu(editor: PageEditor, tools: Tools, view: PageView) {
    val selection = editor.selection ?: return
    if (view.busy) return
    val box = view.viewport.toScreen(selection.bounds)
    Row(
        Modifier.align(Alignment.TopStart).layout { measurable, limits ->
            val menu = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
            layout(limits.maxWidth, limits.maxHeight) {
                val above = box.top - 56.dp.toPx() - menu.height
                val y = if (above >= 0) above else box.bottom + 32.dp.toPx()
                menu.place(
                    (box.centerX - menu.width / 2).toInt().coerceIn(0, maxOf(0, limits.maxWidth - menu.width)),
                    y.toInt().coerceIn(0, maxOf(0, limits.maxHeight - menu.height)),
                )
            }
        }.tray().clip(NotesShapes.control).background(colors.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (color in penColors) ColorDot(color, false, Modifier.width(40.dp)) { editor.recolor(color) }
        ToolButton("Copy", R.drawable.ic_copy, false) { tools.copy(editor.copied()) }
        ToolButton("Delete", R.drawable.ic_trash_2, false, tint = colors.red) { editor.delete() }
    }
}

internal object LeftOf : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ) = IntOffset(
        (anchorBounds.left - popupContentSize.width).coerceAtLeast(0),
        anchorBounds.top.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height)),
    )
}
