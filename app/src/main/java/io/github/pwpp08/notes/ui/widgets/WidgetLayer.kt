package io.github.pwpp08.notes.ui.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.WidgetColor
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Along
import io.github.pwpp08.notes.ui.page.LocalEdge
import io.github.pwpp08.notes.ui.page.SPen
import io.github.pwpp08.notes.ui.page.ToolButton
import io.github.pwpp08.notes.ui.page.towardsPage
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** For the toolbar: one compact button that toggles active widgets and adds new ones. */
@Composable
fun WidgetTools(host: WidgetHost) = AddWidget(host)

@Composable
private fun AddWidget(host: WidgetHost) = Box {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    ToolButton(tr("Add widget"), R.drawable.ic_grid_2x2_plus, open || host.rows.any { host.visible(it) }) {
        // Or the keyboard would come back over the new widget once the menu closes.
        focus.clearFocus()
        open = true
    }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.padding(8.dp).tray().width(292.dp).clip(NotesShapes.control).background(colors.surface)
                .verticalScroll(rememberScrollState()).padding(6.dp),
        ) {
            if (host.rows.isNotEmpty()) {
                for (row in host.rows) key(row.id) {
                    val on = host.visible(row)
                    Row(
                        Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                host.toggle(row)
                                open = false
                            }.padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        io.github.pwpp08.notes.ui.Icon(
                            row.kind.look.icon,
                            tint = row.color.color().let { if (on) it else it.copy(alpha = .5f) },
                        )
                        Txt(if (on) tr("Hide {0}", row.name) else tr("Show {0}", row.name), Modifier.weight(1f))
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 1.dp).background(colors.line))
            }
            for (kind in host.kinds) Row(
                Modifier.fillMaxWidth().height(56.dp).clip(NotesShapes.button)
                    .clickable(role = Role.Button) {
                        open = false
                        host.add(kind)
                    }.padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetBadge(kind)
                Column {
                    Txt(kind.look.name)
                    Txt(kind.look.about, style = NotesType.caption, color = colors.ink3)
                }
            }
        }
    }
}

@Composable
internal fun WidgetBadge(kind: WidgetKind, tint: Color = kind.look.color.color()) = Box(
    Modifier.size(36.dp).background(colors.surface, NotesShapes.control).border(1.dp, colors.line, NotesShapes.control),
    contentAlignment = Alignment.Center,
) { Icon(kind.look.icon, tint = tint) }

/**
 * Floating widgets, over the page and under the toolbar, which [room] leaves free. The layer itself
 * lets every touch through, so the pen writes on whatever part of the page is not covered.
 * With [windows] they go to the sides and shrink like floating windows, and without they stay plain.
 */
@Composable
fun WidgetLayer(host: WidgetHost, room: PaddingValues, windows: Boolean, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize()) {
    host.windows = windows
    host.phone = LocalRoom.current.phone
    BackHandler(host.expanded != null) { host.expanded = null }
    BoxWithConstraints(Modifier.fillMaxSize().padding(room)) {
        host.area = maxWidth.value to maxHeight.value
        for (row in host.floating) key(row.id) { FloatingWidget(host, row, maxWidth.value, maxHeight.value) }
        for (row in host.rested) key(row.id) {
            // Out of sight and out of reach, only to stay loaded.
            Box(Modifier.offset { IntOffset(-100_000, 0) }.requiredSize(row.width.dp, row.height.dp).clearAndSetSemantics {}) { host.content(row.id)() }
        }
    }
    if (windows) WidgetEdges(host, room)
}

/** A widget under a finger: what is seen of it, the size it is laid out at, and what letting go does. */
private class Moving(val seen: Frame, val width: Float, val height: Float, val away: Boolean = false)

private val frames = TwoWayConverter<Frame, AnimationVector4D>(
    { AnimationVector4D(it.x, it.y, it.width, it.height) }, { Frame(it.v1, it.v2, it.v3, it.v4) },
)

@Composable
private fun FloatingWidget(host: WidgetHost, row: WidgetRow, areaWidth: Float, areaHeight: Float) {
    val look = row.kind.look
    val expanded = host.expanded == row.id
    val saved = row.frame.within(areaWidth, areaHeight, look.minWidth, look.minHeight)
    val mini = host.minis[row.id]?.within(areaWidth, areaHeight)
    val full = if (expanded) Frame(12f, 0f, areaWidth - 12, areaHeight - 12) else saved
    val rest = if (expanded) full else mini ?: full
    // Follows the finger here, and is saved once when it lets go.
    var moving by remember { mutableStateOf<Moving?>(null) }
    val gliding = remember {
        Animatable(
            if (host.opened != row.id) rest
            else rest.scaled(.5f).let { it.copy(x = if (rest.left(areaWidth)) 0f else areaWidth - it.width, y = rest.y + 48) },
            frames,
        )
    }
    val held = moving
    LaunchedEffect(rest, held == null) { if (held == null) gliding.animateTo(rest, spring(stiffness = Spring.StiffnessMediumLow)) }
    val seen = held?.seen ?: gliding.value
    val width = held?.width ?: full.width
    val height = held?.height ?: full.height
    val away = held?.away == true
    val shape = if (seen.width / width < .7f) NotesShapes.control else NotesShapes.card
    val shrink by animateFloatAsState(if (away) .6f else 1f)
    val start by rememberUpdatedState(rest)
    val size by rememberUpdatedState(full)
    val scope = rememberCoroutineScope()

    /** Glides on from where the finger left it. */
    fun land() {
        val from = moving?.seen ?: return
        scope.launch {
            gliding.snapTo(from)
            moving = null
        }
    }

    fun Modifier.drags(how: (from: Frame, dx: Float, dy: Float) -> Moving, end: (Moving) -> Unit) =
        pointerInput(areaWidth, areaHeight) {
            // Added up apart from what is shown, so that going past the edge and back feels right.
            var from = Frame(0f, 0f, 1f, 1f)
            var dx = 0f
            var dy = 0f
            detectDragGestures(
                onDragStart = {
                    from = start
                    dx = 0f
                    dy = 0f
                },
                onDragEnd = {
                    moving?.let(end)
                    land()
                },
                onDragCancel = { land() },
            ) { change, by ->
                change.consume()
                dx += by.x.toDp().value
                dy += by.y.toDp().value
                moving = how(from, dx, dy)
            }
        }

    /** Over the page, and over its sides to be put away there. */
    fun Modifier.moves(end: (Frame) -> Unit) = drags({ from, dx, dy ->
        val at = from.copy(x = from.x + dx, y = (from.y + dy).coerceIn(0f, maxOf(0f, areaHeight - from.height)))
        if (host.windows) Moving(at, size.width, size.height, away = at.outside(areaWidth) > Frame.AWAY)
        else Moving(at.within(areaWidth, areaHeight), size.width, size.height)
    }) { if (it.away) host.putAway(row.id, it.seen.left(areaWidth)) else end(it.seen) }

    fun Modifier.pulls(fromLeft: Boolean): Modifier {
        fun pulled(from: Frame, dx: Float, dy: Float) = from.pulled(dx, dy, fromLeft, areaWidth, areaHeight, look.minWidth, look.minHeight, shrinks = host.windows)
        var mini = false
        return drags({ from, dx, dy -> pulled(from, dx, dy).let { mini = it.mini; Moving(it.seen, it.width, it.height) } }) { at ->
            // Its own size stays as it was, for when it comes back.
            if (mini) host.minis[row.id] = size.mini().let { small ->
                small.copy(x = if (fromLeft) at.seen.right - small.width else at.seen.x, y = at.seen.y)
                    .aside(host.minis.filterKeys { it != row.id }.values.toList(), areaWidth, areaHeight)
            }
            else host.widgets.change(row.id) { it.copy(x = at.seen.x, y = at.seen.y, width = at.width, height = at.height) }
        }
    }

    Box(
        Modifier.zIndex(if (expanded) Float.MAX_VALUE else host.floating.count { it.z < row.z }.toFloat())
            .offset { IntOffset(seen.x.dp.roundToPx(), seen.y.dp.roundToPx()) }
            .graphicsLayer {
                scaleX = shrink
                scaleY = shrink
                transformOrigin = TransformOrigin(.5f, 0f)
            }
            .size(seen.width.dp, seen.height.dp)
            .shadow(6.dp, shape)
            .background(colors.surface)
            .border(1.5.dp, row.color.color(), shape)
            .handles { host.widgets.toFront(row.id) }
            .semantics { contentDescription = tr("{0} widget", row.name) },
    ) {
        // Laid out at its full size and drawn smaller, so that a mini widget is a live picture of itself.
        Box(
            Modifier.drawnAt(seen.width / width, width, height).padding(6.dp)
                .then(if (mini != null) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            Column {
                WidgetHeader(host, row, if (expanded) Modifier else Modifier.moves { at ->
                    val to = at.within(areaWidth, areaHeight).snapped(areaWidth, areaHeight)
                    host.widgets.change(row.id) { it.copy(x = to.x, y = to.y, width = to.width, height = to.height) }
                })
                Box(Modifier.weight(1f).fillMaxWidth().clip(NotesShapes.control)) { host.content(row.id)() }
            }
        }
        if (mini != null) Box(
            Modifier.matchParentSize()
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { host.grow(row.id) }
                .moves { at -> host.minis[row.id] = at.aside(host.minis.filterKeys { it != row.id }.values.toList(), areaWidth, areaHeight) }
                .semantics { contentDescription = tr("Enlarge {0}", row.name) },
        )
        else if (!expanded) {
            if (host.windows) Corner(row, left = true, Modifier.align(Alignment.BottomStart).pulls(fromLeft = true))
            Corner(row, left = false, Modifier.align(Alignment.BottomEnd).pulls(fromLeft = false))
        }
        if (away) Box(Modifier.matchParentSize().background(colors.ink3.copy(alpha = .6f)), contentAlignment = Alignment.Center) {
            WidgetBadge(row.kind, row.color.color())
        }
    }
}

/** Lays out at one size in dp and draws at another, from the top left corner. */
private fun Modifier.drawnAt(scale: Float, width: Float, height: Float) = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints.fixed(width.dp.roundToPx(), height.dp.roundToPx()))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/** Keeps touches from reaching the page, and ignores the hand that rests on a widget while the pen writes. */
internal fun Modifier.handles(onPress: () -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (SPen.isNear && event.changes.all { it.type == PointerType.Touch }) event.changes.forEach { it.consume() }
            else if (event.type == PointerEventType.Press) onPress()
        }
    }
}

/** The arcs in the lower corners that change the size. */
@Composable
private fun Corner(row: WidgetRow, left: Boolean, modifier: Modifier) {
    val color = row.color.color()
    Canvas(modifier.size(32.dp).semantics { contentDescription = tr("Resize {0}", row.name) + if (left) tr(" from the left") else "" }) {
        val r = 10.dp.toPx()
        val gap = 1.dp.toPx()
        drawArc(
            color, if (left) 90f else 0f, 90f, false,
            Offset(if (left) gap else size.width - gap - 2 * r, size.height - gap - 2 * r), Size(2 * r, 2 * r),
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/** Drag it to move the widget, tap the name for everything else. */
@Composable
private fun WidgetHeader(host: WidgetHost, row: WidgetRow, modifier: Modifier) = Row(
    modifier.fillMaxWidth().height(44.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (!row.docked) SmallButton(row, R.drawable.ic_panel_left, tr("Dock {0}", row.name)) { host.dock(row.id) }
    else SmallButton(row, R.drawable.ic_picture_in_picture_2, tr("Undock {0}", row.name)) { host.undock(row.id) }
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { WidgetMenu(host, row) }
    when {
        row.kind == WidgetKind.Calculator -> {
            val more = row.scientific != false
            SmallButton(row, null, if (more) tr("Fewer keys") else tr("More keys"), if (more) "123" else "f(x)") {
                host.widgets.change(row.id) { it.copy(scientific = !more) }
            }
        }
        row.docked -> SmallButton(row, R.drawable.ic_x, tr("Close {0}", row.name)) { if (host.visible(row)) host.toggle(row) }
        host.expanded == row.id -> SmallButton(row, R.drawable.ic_minimize_2, tr("Shrink {0}", row.name)) { host.expanded = null }
        else -> SmallButton(row, R.drawable.ic_maximize_2, tr("Expand {0}", row.name)) { host.expanded = row.id }
    }
}

@Composable
private fun SmallButton(row: WidgetRow, icon: Int?, label: String, text: String? = null, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(NotesShapes.button).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) {
    Box(Modifier.height(28.dp).background(row.color.soft(), NotesShapes.key).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        if (icon != null) Icon(icon, tint = row.color.color(), size = 16.dp)
        if (text != null) Txt(text, style = NotesType.caption)
    }
}

@Composable
private fun WidgetMenu(host: WidgetHost, row: WidgetRow) {
    var sure by remember { mutableStateOf(false) }
    MenuButton({ open ->
        Box(
            Modifier.height(44.dp).clip(NotesShapes.button).clickable(role = Role.Button, onClick = open)
                .semantics { contentDescription = tr("{0} options", row.name) },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.height(28.dp).background(row.color.soft(), NotesShapes.key).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(row.kind.look.icon, tint = row.color.color(), size = 16.dp)
                Txt(row.name, Modifier.weight(1f, fill = false), NotesType.caption)
            }
        }
    }, buildList {
        val ink = colors.ink
        if (row.docked) add(MenuItem(tr("Window view"), R.drawable.ic_picture_in_picture_2, ink) { host.undock(row.id) })
        else add(MenuItem(tr("To the side"), R.drawable.ic_panel_left, ink) { host.dock(row.id) })
        // A phone only shows a page.
        if (!host.phone) add(MenuItem(tr("Snapshot"), R.drawable.ic_crop, ink) { host.frame(row.id) })
        val next = WidgetColor.entries[(row.color.ordinal + 1) % WidgetColor.entries.size]
        add(MenuItem(tr("Change color"), row.kind.look.icon, next.color()) { host.widgets.change(row.id) { it.copy(color = next) } })
        add(MenuItem(tr("Close"), R.drawable.ic_x, ink) { if (host.visible(row)) host.toggle(row) })
        add(MenuItem(tr("Remove"), R.drawable.ic_trash_2, colors.red) {
            if (host.holdsWork(row)) sure = true else host.remove(row.id)
        })
    })
    if (sure) NotesDialog(tr("Remove {0}?", row.name), { sure = false }) {
        Txt(tr("What is in it will be gone for good. Close keeps it for later."), maxLines = 4)
        WideButton(tr("Remove"), { host.remove(row.id) })
        Button(tr("Keep"), { sure = false })
    }
}

/** A widget in the side panel, which draws everything around it. */
@Composable
fun DockedWidget(host: WidgetHost, row: WidgetRow) = Column(
    Modifier.fillMaxSize().clip(NotesShapes.control).background(colors.surface)
        .border(1.5.dp, row.color.color(), NotesShapes.control).padding(4.dp),
) {
    WidgetHeader(host, row, Modifier)
    Box(Modifier.weight(1f).fillMaxHeight().clip(NotesShapes.control)) { host.content(row.id)() }
}
