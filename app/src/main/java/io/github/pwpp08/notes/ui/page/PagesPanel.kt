package io.github.pwpp08.notes.ui.page

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.core.content.res.ResourcesCompat
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.AutoCardsDialog
import io.github.pwpp08.notes.ai.AutoCardsLine
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Orientation
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.pdf.Margin
import io.github.pwpp08.notes.pdf.PdfPages
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.LocalReadings
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Sheet
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** The key of the empty page at the end of the list. */
private const val NEXT = "next"

/** Small pictures of all pages, for the side panel. */
@Composable
fun PagesPanel(editor: PageEditor, view: PageView, paper: PaperColors) = Column {
    val current by remember(view) { derivedStateOf { view.current } }
    val list = rememberLazyListState()
    LaunchedEffect(current) {
        if (list.layoutInfo.visibleItemsInfo.none { it.index == current && it.offset >= 0 }) list.animateScrollToItem(current)
    }
    // Left alone, the list follows its first page to wherever that is moved, out of sight of the open one.
    val order = editor.leaves.map { it.page.id }
    val drawn = remember(list) { arrayOf(order) }
    SideEffect {
        if (drawn[0] != order) Snapshot.withoutReadObservation { list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
        drawn[0] = order
    }
    val move = remember(editor, list) { PageMove(editor, list) }
    LaunchedEffect(move.held) { if (move.held != null) move.scrollAtEdges() }
    val viewer = LocalRoom.current.viewer
    val row = LocalRoom.current.panelBelow

    /** How wide a page is in the list. In a row, all of it has to fit above its name. */
    fun wide(shape: Bounds, room: Dp) = if (row) minOf(240.dp, (room - 56.dp) * shape.aspect).coerceAtLeast(48.dp) else 188.dp

    var onlyMarked by rememberSaveable { mutableStateOf(false) }
    val marked = editor.leaves.filter { it.page.bookmark != null }
    // Without a bookmark there is nothing to choose between.
    val listed = onlyMarked && marked.isNotEmpty()
    var marking by remember { mutableStateOf<String?>(null) }

    fun LazyListScope.pages(room: Dp) {
        items(move.order(editor.leaves), key = { it.page.id }) { leaf ->
            val held = leaf.page.id == move.held
            val moved = if (held) Modifier.graphicsLayer { if (row) translationX = move.offset else translationY = move.offset } else Modifier.animateItem()
            Box(Modifier.widthIn(max = wide(leaf.bounds, room)).zIndex(if (held) 1f else 0f).then(moved)) {
                Thumbnail(editor, view.pdf, leaf, leaf.index == current, paper, { marking = leaf.page.id }) { view.goTo(leaf.index) }
            }
        }
        if (!viewer) item(key = NEXT) {
            val shape = editor.leaves.last().bounds
            NextPage(shape, Modifier.widthIn(max = wide(shape, room))) {
                editor.addPage()
                view.goTo(editor.leaves.lastIndex)
            }
        }
    }
    Txt(tr("Pages"), Modifier.padding(8.dp), style = NotesType.bodyStrong)
    if (marked.isNotEmpty()) Box(Modifier.widthIn(max = 260.dp).padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
        Choices(listOf(false, true), listed, { onlyMarked = it }) { Txt(if (it) tr("Bookmarks") else tr("All pages"), style = NotesType.caption) }
    }
    marking?.let { id ->
        editor.leaf(id)?.let { BookmarkDialog(it, { marking = null }) { color, name -> editor.setBookmark(id, color, name) } }
    }
    if (listed) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            for (leaf in marked) BookmarkRow(leaf, leaf.index == current) { view.goTo(leaf.index) }
        }
        return@Column
    }
    val drag = Modifier.pointerInput(move, viewer, row) {
        if (!viewer) detectDragGesturesAfterLongPress({ move.start(if (row) it.x else it.y) }, { move.end() }, { move.end() }) { change, by ->
            change.consume()
            move.by(if (row) by.x else by.y)
        }
    }
    val around = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val room = maxHeight
        // Or the list would take a quick drag for a scroll.
        val free = move.held == null
        if (row) LazyRow(Modifier.fillMaxSize().then(drag), list, around, horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = free) { pages(room) }
        else LazyColumn(
            Modifier.fillMaxSize().then(drag), list, around,
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally, userScrollEnabled = free,
        ) { pages(room) }
    }
}

private val Bounds.aspect get() = (right - left) / (bottom - top)

/** An empty page that becomes a real one with a tap. */
@Composable
private fun NextPage(shape: Bounds, modifier: Modifier, onAdd: () -> Unit) {
    val blue = colors.blue
    Column(
        modifier.fillMaxWidth().aspectRatio(shape.aspect).clip(NotesShapes.button)
            .background(colors.surface.copy(alpha = .45f))
            .drawBehind {
                val line = 1.5.dp.toPx()
                drawRoundRect(
                    blue, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(8.dp.toPx()),
                    Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onAdd),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(R.drawable.ic_plus, tint = blue)
        Txt(tr("Add page"), style = NotesType.caption, color = blue)
    }
}

@Composable
private fun Thumbnail(editor: PageEditor, pdf: PdfPages?, leaf: Leaf, on: Boolean, paper: PaperColors, onMark: () -> Unit, onOpen: () -> Unit) = Column {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    var pictures by remember { mutableIntStateOf(0) }
    val painter = remember(pdf) { Painter(density, ImagePainter(Pictures.of(context)) { pictures++ }, ResourcesCompat.getFont(context, R.font.space_grotesk)).also { it.pdf = pdf?.small } }
    val name = tr("Page {0}", leaf.index + 1)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(leaf.bounds.aspect).clip(NotesShapes.button)
            .border(if (on) 2.dp else 1.dp, if (on) colors.blue else colors.line, NotesShapes.button)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics {
                contentDescription = name
                selected = on
            },
    ) {
        editor.version // Drawn again after every change,
        pictures // and when a picture has been read.
        val scale = size.width / leaf.bounds.run { right - left }
        drawIntoCanvas {
            val v = Viewport(scale, -leaf.bounds.left * scale, -leaf.top * scale)
            painter.page(it.nativeCanvas, leaf, editor.items, editor.marks, v, paper, editor.faces)
            leaf.page.bookmark?.let { color -> ribbon(color, 14.dp.toPx()) }
        }
    }
    val viewer = LocalRoom.current.viewer
    Row(Modifier.fillMaxWidth().height(if (viewer) 32.dp else 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(start = if (viewer) 0.dp else 48.dp), contentAlignment = Alignment.Center) {
            Txt(name, style = NotesType.caption, color = if (on) colors.ink else colors.ink3)
        }
        val ink = colors.ink
        val row = LocalRoom.current.panelBelow
        if (!viewer) MenuButton({ open -> IconButton(R.drawable.ic_ellipsis, tr("{0} options", name), open) }, buildList {
            add(MenuItem(if (leaf.page.bookmark == null) tr("Bookmark") else tr("Change bookmark"), R.drawable.ic_bookmark, ink, onMark))
            add(MenuItem(tr("Add page after"), R.drawable.ic_file_plus, ink) { editor.addPage(leaf.index) })
            if (leaf.index > 0) add(MenuItem(if (row) tr("Move left") else tr("Move up"), if (row) R.drawable.ic_arrow_left else R.drawable.ic_arrow_up, ink) { editor.movePage(leaf.index, leaf.index - 1) })
            if (leaf.index < editor.leaves.lastIndex) {
                add(MenuItem(if (row) tr("Move right") else tr("Move down"), if (row) R.drawable.ic_arrow_right else R.drawable.ic_arrow_down, ink) { editor.movePage(leaf.index, leaf.index + 1) })
            }
            if (editor.leaves.size > 1) add(MenuItem(tr("Delete page"), R.drawable.ic_trash_2, colors.red) { editor.deletePage(leaf.index) })
        })
    }
}

/** The colors a bookmark can have. */
private val bookmarkColors = penColors.drop(1).take(5)

/** What a bookmark is called: its own name, or where it is now. */
private val Leaf.bookmarkName get() = page.bookmarkName ?: tr("Page {0}", index + 1)

private fun DrawScope.ribbon(color: Int, wide: Float) = drawIntoCanvas {
    val path = Path().apply { ribbon(size.width - 1.8f * wide, 0f, wide, 1.7f * wide) }
    it.nativeCanvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).also { paint -> paint.color = color })
}

@Composable
private fun BookmarkRow(leaf: Leaf, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button).background(if (on) colors.key else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick).padding(end = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Canvas(Modifier.size(34.dp, 26.dp)) { leaf.page.bookmark?.let { ribbon(it, 14.dp.toPx()) } }
    Txt(leaf.bookmarkName, Modifier.weight(1f))
    if (leaf.page.bookmarkName != null) Txt("${leaf.index + 1}", style = NotesType.caption, color = colors.ink3)
}

/** Gives a page a bookmark, changes it or takes it away. */
@Composable
private fun BookmarkDialog(leaf: Leaf, onClose: () -> Unit, onDone: (color: Int?, name: String?) -> Unit) {
    val old = leaf.page
    var name by rememberSaveable { mutableStateOf(old.bookmarkName.orEmpty()) }
    var color by rememberSaveable { mutableIntStateOf(old.bookmark ?: bookmarkColors[0]) }
    NotesDialog(if (old.bookmark == null) tr("Add bookmark") else tr("Change bookmark"), onClose) {
        Field(tr("Name"), name, tr("Page {0}", leaf.index + 1)) { name = it }
        Row { for (c in bookmarkColors) ColorDot(c, c == color, Modifier.weight(1f)) { color = c } }
        WideButton(if (old.bookmark == null) tr("Add") else tr("Save"), {
            onDone(color, name)
            onClose()
        })
        if (old.bookmark != null) Button(tr("Remove bookmark"), {
            onDone(null, null)
            onClose()
        }, icon = R.drawable.ic_trash_2)
    }
}

/** A page being dragged to another place in the panel. Nothing is changed until it is let go. */
private class PageMove(private val editor: PageEditor, private val list: LazyListState) {
    /** The id of the page under the finger. */
    var held by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    private var from = -1
    private var to by mutableIntStateOf(-1)

    fun order(leaves: List<Leaf>) =
        if (held == null || from !in leaves.indices || to !in leaves.indices) leaves
        else leaves.toMutableList().apply { add(to, removeAt(from)) }

    private fun shown() = list.layoutInfo.visibleItemsInfo.filter { it.key != NEXT }

    /** [at] is along the list, like every place in here. */
    fun start(at: Float) {
        val item = shown().find { at.toInt() - list.layoutInfo.beforeContentPadding in it.offset..it.offset + it.size } ?: return
        from = item.index
        to = item.index
        offset = 0f
        held = item.key as String
    }

    fun by(far: Float) {
        if (held == null) return
        offset += far
        settle()
    }

    /** Makes room where the dragged page's middle is now. */
    private fun settle() {
        // Until the list has caught up with the last change, places in it mean nothing.
        val me = shown().find { it.key == held && it.index == to } ?: return
        val top = me.offset + offset
        // As soon as its edge is past the middle of the next one.
        val over = shown().lastOrNull { it.index > to && it.offset + it.size / 2 < top + me.size }
            ?: shown().firstOrNull { it.index < to && it.offset + it.size / 2 > top } ?: return
        // The page stays under the finger while its place in the list changes.
        offset += if (over.index > to) me.offset - (over.offset + over.size - me.size) else me.offset - over.offset
        // Without this the list follows the page at its top to its new place, which undoes the move.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        to = over.index
    }

    suspend fun scrollAtEdges() {
        while (held != null) {
            withFrameNanos {}
            val me = shown().find { it.key == held } ?: continue
            val info = list.layoutInfo
            val top = me.offset + offset
            val by = when {
                top < info.viewportStartOffset -> -16f
                top + me.size > info.viewportEndOffset -> 16f
                else -> continue
            }
            offset += list.scrollBy(by)
            settle()
        }
    }

    fun end() {
        val (a, b) = from to to
        held = null
        offset = 0f
        editor.movePage(a, b)
    }
}

/** Chooses the paper, the desk around it, whether flashcards are made from it, toolbar/wheel overrides, and for a PDF the margins. */
@Composable
fun PaperTool(
    editor: PageEditor, type: DocType, desk: Desk, onDesk: (Desk) -> Unit,
    penButton: PenButton?, onPenButton: (PenButton?) -> Unit, tools: Tools, doc: Doc,
    library: Library? = null,
    folderChain: List<String> = emptyList(),
    showDocHeader: Boolean = false,
    onToggleDocHeader: (() -> Unit)? = null,
    onPdfCards: (() -> Unit)? = null,
    onNoteStyle: (() -> Unit)? = null,
    onPageSettings: (() -> Unit)? = null,
    visualStyle: io.github.pwpp08.notes.ai.VisualStyle = io.github.pwpp08.notes.ai.VisualStyle.Minimal,
    onVisualStyle: ((io.github.pwpp08.notes.ai.VisualStyle) -> Unit)? = null,
    buttonSize: androidx.compose.ui.unit.Dp = 48.dp,
) = Box {
    var open by remember { mutableStateOf(false) }
    var subPage by remember { mutableStateOf<String?>(null) }
    var cards by remember { mutableStateOf(false) }
    if (cards) AutoCardsDialog(doc) { cards = false }
    ToolButton(tr("Paper"), R.drawable.ic_sliders_horizontal, open, size = buttonSize) {
        subPage = null
        open = true
    }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.padding(8.dp).tray().width(340.dp).clip(NotesShapes.control).background(colors.surface)
                .verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (subPage) {
                "button" -> {
                    PenButtonPage(penButton, tools, onPenButton) { subPage = null }
                    return@Column
                }
                "toolbar" -> if (library != null) {
                    ToolbarOverridePage(doc.id, folderChain, library, tools.choices) { subPage = null }
                    return@Column
                }
                "wheel" -> if (library != null) {
                    WheelOverridePage(doc.id, folderChain, library, tools.choices) { subPage = null }
                    return@Column
                }
            }
            if (!LocalRoom.current.viewer) for ((label, icon, go) in listOf(
                Triple(tr("Note style"), R.drawable.ic_notebook_pen, onNoteStyle),
                Triple(tr("Page settings"), R.drawable.ic_columns_2, onPageSettings),
            )) if (go != null) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
                    .clickable(role = Role.Button) {
                        open = false
                        go()
                    }.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, tint = colors.ink2)
                Txt(label, Modifier.weight(1f))
            }
            if (type == DocType.Pdf) {
                val margin = editor.leaves[0].page.margin ?: 0f
                Txt(tr("Margins"), style = NotesType.caption, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in Margin.entries) Choice(m.label, m.width == margin, Modifier.weight(1f), { editor.setMargin(m.width) }) {
                        val edge = Modifier.fillMaxHeight().width((m.width / 40).dp).background(colors.blueSoft)
                        Row(Modifier.size(28.dp).border(1.dp, colors.ink3, NotesShapes.key).clip(NotesShapes.key)) {
                            Box(edge)
                            Box(Modifier.weight(1f))
                            Box(edge)
                        }
                    }
                }
            }
            // A PDF's own pages keep the look they have; this is for pages added between them.
            val plain = editor.leaves.firstOrNull { it.page.pdfPage == null }
            val chosen = plain?.page?.paper ?: if (type.paged) Paper.Grid else Paper.Dots
            if (plain != null) Txt(tr("Paper"), style = NotesType.caption, color = colors.ink3)
            if (plain != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (paper in Paper.entries) Choice(paper.label, paper == chosen, Modifier.weight(1f), { editor.setPaper(paper) }) {
                    Print(paper)
                }
            }
            if (plain != null && type.paged) {
                val tint = plain.page.paperTint
                val tints = listOf(
                    Triple(null, tr("Auto"), colors.paper),
                    Triple("white", tr("White"), Color(0xFFFFFFFF)),
                    Triple("cream", tr("Cream"), Color(0xFFFAF3E0)),
                    Triple("dark", tr("Dark"), Color(0xFF1E1E22)),
                )
                Txt(tr("Paper color"), style = NotesType.caption, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((key, label, swatch) in tints) Choice(label, key == tint, Modifier.weight(1f), { editor.setPaperTint(key) }) {
                        Box(Modifier.size(28.dp).background(swatch, CircleShape).border(1.dp, colors.line, CircleShape))
                    }
                }
            }
            if (type == DocType.Notebook && plain != null) {
                val lies = plain.page.orientation
                Txt(tr("Pages"), style = NotesType.caption, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (way in Orientation.entries) Choice(way.label, way == lies, Modifier.weight(1f), { editor.setOrientation(way) }) { Sheet(way) }
                }
            }
            if (type.paged) {
                Txt(tr("Desk"), style = NotesType.caption, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in Desk.entries) Choice(d.label, d == desk, Modifier.weight(1f), { onDesk(d) }) {
                        val color = when (d) {
                            Desk.Plain -> colors.panel
                            Desk.Sky -> colors.skyDesk
                            Desk.Amber -> colors.amberDesk
                        }
                        Box(Modifier.size(28.dp).background(color, CircleShape).border(1.dp, colors.line, CircleShape))
                    }
                }
            }
            if (onToggleDocHeader != null) {
                io.github.pwpp08.notes.ui.Toggle(tr("Show header"), showDocHeader) { onToggleDocHeader() }
            }
            if (onVisualStyle != null) {
                Txt(tr("Diagram style"), style = NotesType.caption, color = colors.ink3)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (option in io.github.pwpp08.notes.ai.VisualStyle.entries) {
                        val on = option == visualStyle
                        Box(
                            Modifier.heightIn(min = 36.dp).clip(NotesShapes.button)
                                .background(if (on) colors.panel else colors.surface)
                                .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
                                .clickable(role = Role.RadioButton) { onVisualStyle(option) }
                                .semantics { selected = on }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt(option.label, style = NotesType.caption, color = if (on) colors.ink else colors.ink2)
                        }
                    }
                }
            }
            AutoCardsLine(doc) {
                open = false
                cards = true
            }
            if (onPdfCards != null) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
                    .clickable(role = Role.Button) {
                        open = false
                        onPdfCards()
                    }.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_gallery_vertical_end, tint = colors.ink2)
                Txt(tr("Make flashcards from pages"), Modifier.weight(1f))
            }
            if (!LocalRoom.current.viewer) {
                PenButtonRow(penButton, tools) { subPage = "button" }
                if (library != null) {
                    val (_, toolbarSource) = tools.choices.resolveToolbar(doc.id, folderChain)
                    OverrideRow(tr("Toolbar"), toolbarSource.describe(library), R.drawable.ic_sliders_horizontal) { subPage = "toolbar" }
                    val (_, wheelSource) = tools.choices.resolveWheel(doc.id, folderChain)
                    OverrideRow(tr("Tool wheel"), wheelSource.describe(library), R.drawable.ic_lasso) { subPage = "wheel" }
                }
            }
        }
    }
}

@Composable
internal fun Choice(name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit, picture: @Composable () -> Unit) = Column(
    modifier.clip(NotesShapes.button)
        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
        .clickable(role = Role.RadioButton, onClick = onClick)
        .semantics { selected = on }
        .padding(vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { picture() }
    Txt(name, style = NotesType.caption)
}

@Composable
private fun Print(paper: Paper) {
    val color: Color = colors.ink3
    Canvas(Modifier.size(28.dp)) {
        val step = size.width / 4
        for (i in 0..4) {
            val at = i * step
            if (paper == Paper.Lines || paper == Paper.Grid) drawLine(color, Offset(0f, at), Offset(size.width, at), 1.dp.toPx())
            if (paper == Paper.Grid) drawLine(color, Offset(at, 0f), Offset(at, size.height), 1.dp.toPx())
            if (paper == Paper.Dots) for (j in 0..4) drawCircle(color, 1.2.dp.toPx(), Offset(at, j * step))
        }
    }
}
