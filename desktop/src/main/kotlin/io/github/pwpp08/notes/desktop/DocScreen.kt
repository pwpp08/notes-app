package io.github.pwpp08.notes.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesType
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.pow

enum class Tool { Hand, Pen, Highlighter, Eraser }

/** What the mouse does on a page. The colors and sizes are the tablet's first ones. */
class Tools {
    var tool by mutableStateOf(Tool.Hand)
    var pen by mutableIntStateOf(StrokeRow.AUTO)
    var highlighter by mutableIntStateOf(highlighters[0])
    val kind get() = if (tool == Tool.Highlighter) StrokeKind.Highlighter else StrokeKind.Pen
    val color get() = if (tool == Tool.Highlighter) highlighter else pen
    val size get() = if (tool == Tool.Highlighter) 18f else 2.5f

    companion object {
        val pens = listOf(StrokeRow.AUTO, 0xFF0088FF.toInt(), 0xFFFF383C.toInt(), 0xFF34C759.toInt())
        val highlighters = listOf(0x66FFD60A, 0x6634C759, 0x660088FF, 0x66FF2D55)
    }
}

/** A document: its pages below each other, or a canvas without edges. */
@Composable
fun DocScreen(notes: Notes, doc: Doc, tools: Tools, scope: CoroutineScope, keys: Keys, onBack: () -> Unit, onOpen: (Doc) -> Unit) {
    val library = notes.library.value
    val open = remember(doc.id) { OpenDoc(notes.database, doc.id, scope).also { notes.open = it } }
    val pictures = remember(notes) { Pictures(notes.files, scope) }
    val pdf = remember(doc.pdf) { doc.pdf?.let { pictures.Pdf(it) } }
    LaunchedEffect(open) { open.follow() }
    DisposableEffect(open) { onDispose { open.close() } }
    DisposableEffect(pdf) { onDispose { pdf?.close() } }
    val look = colors
    val measurer = rememberTextMeasurer(64)
    val painter = remember(look, pictures, library) { Painter(look, pictures, measurer) { id -> library?.doc(id)?.name } }
    var zoom by remember(doc.id) { mutableFloatStateOf(1f) }
    val go = { id: String -> library?.doc(id)?.takeIf { it.id != doc.id }?.let(onOpen) ?: Unit }
    fun zoomBy(by: Float) {
        zoom = (zoom * by).coerceIn(0.3f, 6f)
    }
    DisposableEffect(open) {
        val mine: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { e ->
            val command = e.isCtrlPressed || e.isMetaPressed
            if (e.type != KeyEventType.KeyDown || !command) false else when (e.key) {
                Key.Z -> if (e.isShiftPressed) open.redo() else open.undo()
                Key.Y -> open.redo()
                Key.Equals, Key.Plus, Key.NumPadAdd -> zoomBy(1.2f)
                Key.Minus, Key.NumPadSubtract -> zoomBy(1 / 1.2f)
                Key.Zero, Key.NumPad0 -> zoom = 1f
                else -> null
            } != null
        }
        keys.page = mine
        onDispose { if (keys.page === mine) keys.page = null }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton("arrow_left", "Back", onClick = onBack)
            Txt(doc.name, Modifier.weight(1f).padding(horizontal = 8.dp), NotesType.title)
            ToolBar(open, tools)
            Box(Modifier.width(12.dp))
            IconButton("minus", "Zoom out") { zoomBy(1 / 1.2f) }
            Txt("${Math.round(zoom * 100)}%", Modifier.width(44.dp), NotesType.caption, colors.ink3)
            IconButton("plus", "Zoom in") { zoomBy(1.2f) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        val attached = library?.attached(doc).orEmpty()
        if (attached.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (other in attached) Row(
                Modifier.height(34.dp).clip(NotesShapes.button).border(1.dp, colors.line, NotesShapes.button).clickable { onOpen(other) }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon("paperclip", colors.ink3, 16.dp)
                Txt(other.name, style = NotesType.caption)
            }
        }
        Box(Modifier.fillMaxSize().background(if (doc.type == DocType.Canvas) colors.canvas else colors.desk).clipToBounds()) {
            if (open.ready) if (doc.type == DocType.Canvas) Endless(open, painter, tools, zoom, ::zoomBy, go) else Sheets(open, painter, pdf, tools, zoom, ::zoomBy, go)
            if (pdf?.missing == true) Txt("This PDF is still on its way to this computer.", Modifier.align(Alignment.BottomCenter).padding(24.dp), color = colors.ink3)
        }
    }
}

@Composable
private fun ToolBar(open: OpenDoc, tools: Tools) {
    for ((tool, icon) in listOf(Tool.Hand to "hand", Tool.Pen to "pencil", Tool.Highlighter to "highlighter", Tool.Eraser to "eraser")) {
        IconButton(icon, tool.name, on = tools.tool == tool) { tools.tool = tool }
    }
    val choices = when (tools.tool) {
        Tool.Pen -> Tools.pens
        Tool.Highlighter -> Tools.highlighters
        else -> emptyList()
    }
    for (color in choices) Box(
        Modifier.size(28.dp).clip(CircleShape).border(2.dp, if (color == tools.color) colors.ink2 else Color.Transparent, CircleShape)
            .clickable { if (tools.tool == Tool.Pen) tools.pen = color else tools.highlighter = color }
            .semantics { contentDescription = "Color ${choices.indexOf(color) + 1}" }.padding(5.dp).background(if (color == StrokeRow.AUTO) colors.ink else Color(color).copy(alpha = 1f), CircleShape),
    )
    IconButton("undo_2", "Undo", enabled = open.canUndo) { open.undo() }
    IconButton("redo_2", "Redo", enabled = open.canRedo) { open.redo() }
}

/** Pages below each other. */
@Composable
private fun Sheets(open: OpenDoc, painter: Painter, pdf: Pictures.Pdf?, tools: Tools, zoom: Float, onZoom: (Float) -> Unit, onOpen: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current.density
    val widest = open.pages.maxOfOrNull { it.sheet.width } ?: SHEET_WIDTH
    // At 100% a page is as wide as the window has room for, up to its size on the tablet.
    val fit = minOf((maxWidth.value - 48f) / widest, 1.2f).coerceAtLeast(0.1f)
    val scale = fit * zoom
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var side by remember { mutableFloatStateOf(0f) }
    val room = maxOf(0f, widest * scale - maxWidth.value + 48f) / 2 * density
    side = side.coerceIn(-room, room)
    LazyColumn(
        Modifier.fillMaxSize().wheel(onZoom) { side = (side - it.x).coerceIn(-room, room) }.dragging(tools) { by ->
            side = (side + by.x).coerceIn(-room, room)
            scope.launch { list.scrollBy(-by.y) }
        },
        list, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 20.dp),
    ) {
        items(open.pages, { it.id }) { page ->
            Box(Modifier.graphicsLayer { translationX = side }.requiredWidth((page.sheet.width * scale).dp).height((page.sheet.height * scale).dp).clipToBounds()) {
                val view = View(scale * density, Offset(-page.sheet.left * scale * density, 0f))
                val items = open.shown.filter { it.pageId == page.id }
                val marks = open.marks[page.id].orEmpty()
                Canvas(Modifier.fillMaxSize().graphicsLayer { }) { with(painter) { page(page, items, marks, view, pdf, open::isOpen) } }
                Labels(items.mapNotNull { i -> painter.label(i)?.let { Rect(i.x, i.y, i.x + i.width, i.y + i.height) to it } }, view)
                Writing(open, page, painter, tools, view)
                Tapping(open, page, tools, view, onOpen)
            }
        }
    }
    VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).padding(2.dp))
}

@Composable
private fun Endless(open: OpenDoc, painter: Painter, tools: Tools, zoom: Float, onZoom: (Float) -> Unit, onOpen: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current.density
    val page = open.pages.firstOrNull() ?: return@BoxWithConstraints
    val marks = open.marks[page.id].orEmpty()
    val middle = Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f)
    // Opens on what is there, wherever that is.
    var at by remember(open) {
        val all = marks.mapNotNull { it.reach } + open.items.map { Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
        val corner = if (all.isEmpty()) Offset.Zero else Offset(all.minOf { it.left } - 40, all.minOf { it.top } - 40)
        mutableStateOf(corner * -density)
    }
    var before by remember(open) { mutableFloatStateOf(zoom) }
    if (before != zoom) {
        // Around the middle of the window.
        at = middle + (at - middle) * (zoom / before)
        before = zoom
    }
    val view = View(zoom * density, at)
    Canvas(Modifier.fillMaxSize()) { with(painter) { endless(page, open.shown, marks, view, open::isOpen) } }
    Labels(open.items.mapNotNull { i -> painter.label(i)?.let { Rect(i.x, i.y, i.x + i.width, i.y + i.height) to it } }, view)
    Box(Modifier.fillMaxSize().wheel(onZoom, vertical = true) { at -= it }.dragging(tools) { at += it }) {
        Writing(open, page, painter, tools, view)
        Tapping(open, page, tools, view, onOpen)
    }
}

@Composable
private fun Labels(labels: List<Pair<Rect, String>>, view: View) {
    val density = LocalDensity.current.density
    for ((box, text) in labels) {
        val on = view.toWindow(box)
        Box(
            Modifier.graphicsLayer {
                translationX = on.left
                translationY = on.top
            }.size((on.width / density).dp, (on.height / density).dp).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) { Txt(text, style = NotesType.caption, color = colors.ink2, maxLines = 2) }
    }
}

/** The wheel moves the page, and with Ctrl or Command held it zooms. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.wheel(onZoom: (Float) -> Unit, vertical: Boolean = false, onMove: (Offset) -> Unit) = pointerInput(vertical) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Scroll) continue
            val by = event.changes.fold(Offset.Zero) { sum, c -> sum + c.scrollDelta }
            if (event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed) onZoom(1.1f.pow(-by.y))
            else if (vertical) onMove(by * 48f * density)
            else {
                // Up and down is the list's own business.
                if (by.x != 0f) onMove(Offset(by.x * 48f * density, 0f))
                continue
            }
            event.changes.forEach { it.consume() }
        }
    }
}

/** Drags the page: with the hand, or with the middle or right button whatever the tool. */
private fun Modifier.dragging(tools: Tools, onDrag: (Offset) -> Unit) = pointerInput(tools) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val drags = event.buttons.isTertiaryPressed || event.buttons.isSecondaryPressed || tools.tool == Tool.Hand && event.buttons.isPrimaryPressed
            if (event.type != PointerEventType.Move || !drags) continue
            val change = event.changes.first()
            onDrag(change.position - change.previousPosition)
            change.consume()
        }
    }
}

/** With the hand, a click looks under tape, opens a folded note, and follows a link or a card. */
@Composable
private fun Tapping(open: OpenDoc, page: Page, tools: Tools, view: View, onOpen: (String) -> Unit) {
    if (tools.tool != Tool.Hand) return
    val now by rememberUpdatedState(view)
    val web = LocalUriHandler.current
    Box(Modifier.fillMaxSize().pointerInput(open, page.id) {
        detectTapGestures { at ->
            val item = open.itemAt(page.id, now.toPage(at)) ?: return@detectTapGestures
            when (item.extra) {
                is Tape -> open.look(item)
                is Sticky -> if (open.items.any { it.id == item.id && (it.extra as? Sticky)?.folded == true }) open.look(item)
                is Link -> item.sourceUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let(web::openUri) ?: item.sourceDoc?.let(onOpen)
                else -> item.shownDoc?.let(onOpen)
            }
        }
    })
}

/** Takes what the mouse writes or rubs out on one page. The page below is not drawn anew until the line ends. */
@Composable
private fun Writing(open: OpenDoc, page: Page, painter: Painter, tools: Tools, view: View) {
    if (tools.tool == Tool.Hand) return
    val now by rememberUpdatedState(view)
    val points = remember(open, page.id) { mutableStateListOf<Offset>() }
    val gone = remember(open, page.id) { mutableStateListOf<Mark>() }
    val rubber = colors.paper.copy(alpha = 0.7f)
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = "Page to write on" }.pointerInput(open, page.id, tools) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent()
                    if (down.type != PointerEventType.Press || !down.buttons.isPrimaryPressed) continue
                    val times = mutableListOf(0f)
                    val start = down.changes.first()
                    val tool = tools.tool
                    points.clear()
                    points += now.toPage(start.position)
                    start.consume()
                    fun rub(from: Offset, to: Offset) {
                        val radius = 8f / now.scale * density
                        gone += open.marksAt(page.id, to).filter { it !in gone && it.touched(from, to, radius) }
                    }
                    if (tool == Tool.Eraser) rub(points[0], points[0])
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.first()
                        if (event.type == PointerEventType.Move) {
                            val at = now.toPage(change.position)
                            if (at != points.last()) {
                                if (tool == Tool.Eraser) rub(points.last(), at)
                                points += at
                                times += (change.uptimeMillis - start.uptimeMillis) / 1000f
                            }
                            change.consume()
                        }
                        if (!event.buttons.isPrimaryPressed) break
                    }
                    if (tool == Tool.Eraser) open.erase(gone.toList()) else open.draw(page.id, points.toList(), times, tools.kind, tools.color, tools.size)
                    points.clear()
                    gone.clear()
                }
            }
        },
    ) {
        with(painter) { for (m in gone) mark(m, view, rubber) }
        if (points.isNotEmpty() && tools.tool != Tool.Eraser) {
            val path = Path().apply {
                points.forEachIndexed { i, p -> now.toWindow(p).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                if (points.size == 1) lineTo(now.toWindow(points[0]).x + 0.1f, now.toWindow(points[0]).y)
            }
            val cap = if (tools.tool == Tool.Highlighter) StrokeCap.Butt else StrokeCap.Round
            drawPath(path, painter.color(tools.color), style = Stroke(tools.size * now.scale, cap = cap, join = StrokeJoin.Round))
        }
    }
}
