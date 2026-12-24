package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.window.PopupPositionProvider
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes

/** The edge the toolbar is on, for whatever is inside it. */
internal val LocalEdge = compositionLocalOf { Edge.Right }

internal val Edge.place
    get() = when (this) {
        Edge.Left -> Alignment.CenterStart
        Edge.Right -> Alignment.CenterEnd
        Edge.Top -> Alignment.TopCenter
        Edge.Bottom -> Alignment.BottomCenter
    }

/** Room for the toolbar, for what floats over the page beside it. */
internal val Edge.clear
    get() = when (this) {
        Edge.Left -> PaddingValues(start = 90.dp)
        Edge.Right -> PaddingValues(end = 90.dp)
        Edge.Top -> PaddingValues(top = 90.dp)
        Edge.Bottom -> PaddingValues(bottom = 90.dp)
    }

private val Edge.icon
    get() = when (this) {
        Edge.Left -> R.drawable.ic_panel_left
        Edge.Right -> R.drawable.ic_panel_right
        Edge.Top -> R.drawable.ic_panel_top
        Edge.Bottom -> R.drawable.ic_panel_bottom
    }

/**
 * The tools, along the edge of the page they were last put on. Fills the page but only its buttons
 * take touches. [more] is a group of [ToolButton]s; a tray opened from one uses [towardsPage].
 * Where it lies is in [Tools.toolbarAt], for whatever else floats over the page.
 */
@Composable
internal fun Toolbar(editor: PageEditor, tools: Tools, canPaste: Boolean, onPaste: () -> Unit, first: @Composable () -> Unit, more: @Composable () -> Unit) {
    val edge = tools.edge
    val spots = remember { Spots() }
    // The finger that drags the toolbar: where it began and where it is on the page.
    var start by remember { mutableStateOf(Offset.Zero) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    DisposableEffect(tools) { onDispose { tools.toolbarAt = IntRect.Zero } }

    @Composable
    fun Handle() = MenuButton({ open ->
        Box(
            Modifier.size(48.dp).onPlaced { spots.handle = it }
                .pointerInput(tools) {
                    detectDragGestures(
                        onDragStart = {
                            start = spots.onPage(it)
                            finger = start
                        },
                        onDrag = { change, by ->
                            change.consume()
                            finger = finger?.plus(by)
                        },
                        onDragEnd = {
                            finger?.let { tools.dock(spots.nearest(it)) }
                            finger = null
                        },
                        onDragCancel = { finger = null },
                    )
                }
                .clip(NotesShapes.control)
                .clickable(role = Role.Button, onClick = open)
                .semantics { contentDescription = "Move toolbar" },
            contentAlignment = Alignment.Center,
        ) { Icon(if (edge.upright) R.drawable.ic_grip_horizontal else R.drawable.ic_grip_vertical, tint = colors.ink3) }
    }, Edge.entries.filter { it != edge }.map { to -> MenuItem(to.label, to.icon, colors.ink) { tools.dock(to) } }, towardsPage())

    Box(Modifier.fillMaxSize().onPlaced { spots.page = it }) {
        finger?.let { spots.nearest(it) }?.let { to ->
            Box(
                Modifier.align(to.place).padding(16.dp).size(if (to.upright) 58.dp else 280.dp, if (to.upright) 280.dp else 58.dp)
                    .background(colors.key, NotesShapes.toolbar),
            )
        }
        CompositionLocalProvider(LocalEdge provides edge) {
            // A phone has no room for the handle; its toolbar is moved on the settings screen.
            val handle = !LocalRoom.current.phone
            val bar = Modifier.align(edge.place).padding(if (handle) 16.dp else 8.dp)
                .onGloballyPositioned { tools.toolbarAt = it.boundsInParent().roundToIntRect() }
                .offset { finger?.minus(start)?.round() ?: IntOffset.Zero }
                .tray()
                .stopTaps()
            val scroll = rememberScrollState()
            if (edge.upright) Column(bar) {
                if (handle) Handle()
                Column(
                    Modifier.weight(1f, fill = false).clip(NotesShapes.control).hint(scroll, colors.glass).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) { Groups(editor, tools, canPaste, onPaste, first, more) }
                if (!handle) Done(editor, tools)
            } else Row(bar) {
                if (handle) Handle()
                Row(
                    Modifier.weight(1f, fill = false).clip(NotesShapes.control).hint(scroll, colors.glass).horizontalScroll(scroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) { Groups(editor, tools, canPaste, onPaste, first, more) }
                if (!handle) Done(editor, tools)
            }
        }
    }
}

/** Always in reach at the end of a phone's toolbar. Puts the tools away and goes back to reading. */
@Composable
private fun Done(editor: PageEditor, tools: Tools) = ToolButton("Done writing", R.drawable.ic_check, false) {
    editor.deselect()
    tools.finishWriting()
    if (tools.tool == Tool.Ask) tools.tool = Tool.Pen
    tools.drawing = false
}

/** Lets the buttons fade out at an end where there are more of them. */
private fun Modifier.hint(scroll: ScrollState, into: Color) = drawWithContent {
    drawContent()
    val far = 28.dp.toPx()
    // Stronger the more there is, so that it comes and goes smoothly.
    fun fade(more: Int, before: Boolean) {
        val edge = into.copy(alpha = (more / far).coerceIn(0f, 1f))
        val shades = listOf(edge, into.copy(alpha = 0f)).let { if (before) it else it.reversed() }
        if (size.height > size.width) {
            val from = if (before) 0f else size.height - far
            drawRect(Brush.verticalGradient(shades, from, from + far), Offset(0f, from), Size(size.width, far))
        } else {
            val from = if (before) 0f else size.width - far
            drawRect(Brush.horizontalGradient(shades, from, from + far), Offset(from, 0f), Size(far, size.height))
        }
    }
    fade(scroll.value, before = true)
    if (scroll.maxValue != Int.MAX_VALUE) fade(scroll.maxValue - scroll.value, before = false)
}

/** Where things are, so that a finger on the handle can be followed across the page. */
private class Spots {
    var page: LayoutCoordinates? = null
    var handle: LayoutCoordinates? = null

    fun onPage(onHandle: Offset) = handle?.takeIf { it.isAttached }?.let { page?.localPositionOf(it, onHandle) } ?: Offset.Zero

    fun nearest(at: Offset): Edge {
        val size = page?.size ?: return Edge.Right
        val x = at.x / size.width
        val y = at.y / size.height
        return mapOf(Edge.Left to x, Edge.Right to 1 - x, Edge.Top to y, Edge.Bottom to 1 - y).minBy { it.value }.key
    }
}

@Composable
private fun Groups(editor: PageEditor, tools: Tools, canPaste: Boolean, onPaste: () -> Unit, first: @Composable () -> Unit, more: @Composable () -> Unit) {
    fun pick(tool: Tool) {
        if (tool != Tool.Lasso) editor.deselect()
        tools.take(tool)
    }
    // On a phone only the start of the toolbar is in view, so what writing needs comes first.
    val phone = LocalRoom.current.phone

    @Composable
    fun Snapshot() = ToolButton("Snapshot", R.drawable.ic_scan, tools.holds(Tool.Snapshot)) { pick(Tool.Snapshot) }

    if (!phone) Group(first)
    Group {
        if (tools.phone) ToolButton("Move the page", R.drawable.ic_hand, tools.moving) {
            editor.deselect()
            tools.letFingerWrite(tools.moving)
        }
        PenTool("Pen", R.drawable.ic_pen_tool, Tool.Pen, StrokeKind.Pen, tools, ::pick)
        PenTool("Highlighter", R.drawable.ic_highlighter, Tool.Highlighter, StrokeKind.Highlighter, tools, ::pick)
        ToolButton("Eraser", R.drawable.ic_eraser, tools.holds(Tool.Eraser)) { pick(Tool.Eraser) }
        ToolButton("Lasso", R.drawable.ic_lasso, tools.holds(Tool.Lasso)) { pick(Tool.Lasso) }
        if (!phone) Snapshot()
    }
    if (canPaste) Group {
        ToolButton("Paste", R.drawable.ic_clipboard_paste, false, onClick = onPaste)
    }
    Group {
        ToolButton("Undo", R.drawable.ic_undo_2, false, enabled = editor.history.canUndo) { editor.undo() }
        ToolButton("Redo", R.drawable.ic_redo_2, false, enabled = editor.history.canRedo) { editor.redo() }
    }
    if (phone) Group {
        Snapshot()
        first()
    }
    Group(more)
}

@Composable
private fun Group(content: @Composable () -> Unit) = Along(Modifier.clip(NotesShapes.control).background(colors.surface), content)

/** Lays buttons out the way the toolbar runs. */
@Composable
internal fun Along(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (LocalEdge.current.upright) Column(modifier) { content() } else Row(modifier) { content() }
}

/** Opens a tray beside its button, on the side where the page is. */
@Composable
internal fun towardsPage(): PopupPositionProvider = LocalEdge.current.let { remember(it) { TowardsPage(it) } }

private class TowardsPage(private val edge: Edge) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = when (edge) {
            Edge.Left -> anchorBounds.right
            Edge.Right -> anchorBounds.left - popupContentSize.width
            else -> anchorBounds.left
        }
        val y = when (edge) {
            Edge.Top -> anchorBounds.bottom
            Edge.Bottom -> anchorBounds.top - popupContentSize.height
            else -> anchorBounds.top
        }
        return IntOffset(
            x.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)),
            y.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height)),
        )
    }
}
