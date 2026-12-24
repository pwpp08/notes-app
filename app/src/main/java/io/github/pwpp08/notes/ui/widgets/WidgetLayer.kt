package io.github.pwpp08.notes.ui.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

/** For the toolbar: a button for every widget to show or put it away, and one to add another. */
@Composable
fun WidgetTools(host: WidgetHost) = Along {
    val rows = host.widgets.rows
    val scroll = rememberScrollState()
    val few = if (LocalEdge.current.upright) Modifier.heightIn(max = 192.dp).verticalScroll(scroll) else Modifier.widthIn(max = 192.dp).horizontalScroll(scroll)
    if (rows.isNotEmpty()) Along(few) {
        for (row in rows) key(row.id) {
            val on = host.visible(row)
            ToolButton(
                (if (on) "Hide " else "Show ") + row.name, row.kind.look.icon, on,
                tint = row.color.color().let { if (on) it else it.copy(alpha = .5f) },
            ) { host.toggle(row) }
        }
    }
    AddWidget(host)
}

@Composable
private fun AddWidget(host: WidgetHost) = Box {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    ToolButton("Add widget", R.drawable.ic_grid_2x2_plus, open) {
        // Or the keyboard would come back over the new widget once the menu closes.
        focus.clearFocus()
        open = true
    }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.padding(8.dp).tray().width(292.dp).clip(NotesShapes.control).background(colors.surface)
                .verticalScroll(rememberScrollState()).padding(6.dp),
        ) {
            for (kind in WidgetKind.entries) Row(
                Modifier.fillMaxWidth().height(56.dp).clip(NotesShapes.button)
                    .clickable(role = Role.Button) {
                        open = false
                        host.add(kind)
                    }.padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).border(1.dp, colors.line, NotesShapes.control),
                    contentAlignment = Alignment.Center,
                ) { Icon(kind.look.icon, tint = kind.look.color.color()) }
                Column {
                    Txt(kind.look.name)
                    Txt(kind.look.about, style = NotesType.caption, color = colors.ink3)
                }
            }
        }
    }
}

/**
 * Floating widgets, over the page and under the toolbar. The layer itself lets every touch
 * through, so the pen writes on whatever part of the page is not covered.
 */
@Composable
fun WidgetLayer(host: WidgetHost, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxSize()) {
    host.area = maxWidth.value to maxHeight.value
    BackHandler(host.expanded != null) { host.expanded = null }
    for (row in host.floating) key(row.id) { FloatingWidget(host, row, maxWidth.value, maxHeight.value) }
}

@Composable
private fun FloatingWidget(host: WidgetHost, row: WidgetRow, areaWidth: Float, areaHeight: Float) {
    val look = row.kind.look
    val expanded = host.expanded == row.id
    val saved = Frame(row.x, row.y, row.width, row.height).within(areaWidth, areaHeight, look.minWidth, look.minHeight)
    // Follows the finger here, and is saved once when it lets go.
    var moving by remember { mutableStateOf<Frame?>(null) }
    val frame = if (expanded) Frame(12f, 0f, areaWidth - 12, areaHeight - 12) else moving ?: saved
    val start by rememberUpdatedState(frame)

    fun land(at: Frame) {
        moving = null
        host.widgets.change(row.id) { it.copy(x = at.x, y = at.y, width = at.width, height = at.height) }
    }

    fun Modifier.drags(how: (Frame, Float, Float) -> Frame, end: (Frame) -> Frame) =
        if (expanded) this else pointerInput(areaWidth, areaHeight) {
            // Kept apart from what is shown, so that going past the edge and back feels right.
            var held = Frame(0f, 0f, 0f, 0f)
            detectDragGestures(
                onDragStart = { held = start },
                onDragEnd = { moving?.let { land(end(it)) } },
                onDragCancel = { moving?.let { land(it) } },
            ) { change, by ->
                change.consume()
                held = how(held, by.x.toDp().value, by.y.toDp().value)
                moving = held.within(areaWidth, areaHeight, look.minWidth, look.minHeight)
            }
        }

    Box(
        Modifier.zIndex(if (expanded) Float.MAX_VALUE else host.floating.count { it.z < row.z }.toFloat())
            .offset { IntOffset(frame.x.dp.roundToPx(), frame.y.dp.roundToPx()) }
            .size(frame.width.dp, frame.height.dp)
            .shadow(6.dp, NotesShapes.card)
            .background(colors.surface)
            .border(1.5.dp, row.color.color(), NotesShapes.card)
            .handles { host.widgets.toFront(row.id) }
            .semantics { contentDescription = "${row.name} widget" }
            .padding(6.dp),
    ) {
        Column {
            WidgetHeader(host, row, Modifier.drags({ f, dx, dy -> f.copy(x = f.x + dx, y = f.y + dy) }) { it.snapped(areaWidth, areaHeight) })
            Box(Modifier.weight(1f).fillMaxWidth().clip(NotesShapes.control)) { host.content(row.id)() }
        }
        if (!expanded) Corner(
            row,
            Modifier.align(Alignment.BottomEnd).drags({ f, dx, dy ->
                f.copy(
                    width = (f.width + dx).coerceIn(look.minWidth, maxOf(look.minWidth, areaWidth - f.x)),
                    height = (f.height + dy).coerceIn(look.minHeight, maxOf(look.minHeight, areaHeight - f.y)),
                )
            }) { it },
        )
    }
}

/** Keeps touches from reaching the page, and ignores the hand that rests on a widget while the pen writes. */
private fun Modifier.handles(onPress: () -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (SPen.isNear && event.changes.all { it.type == PointerType.Touch }) event.changes.forEach { it.consume() }
            else if (event.type == PointerEventType.Press) onPress()
        }
    }
}

/** The arc in the corner that changes the size. */
@Composable
private fun Corner(row: WidgetRow, modifier: Modifier) {
    val color = row.color.color()
    Canvas(modifier.size(32.dp).semantics { contentDescription = "Resize ${row.name}" }) {
        val r = 10.dp.toPx()
        val end = size.width - 1.dp.toPx()
        drawArc(
            color, 0f, 90f, false, Offset(end - 2 * r, end - 2 * r), Size(2 * r, 2 * r),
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
    if (!row.docked) SmallButton(row, R.drawable.ic_panel_left, "Dock ${row.name}") { host.dock(row.id) }
    else SmallButton(row, R.drawable.ic_picture_in_picture_2, "Undock ${row.name}") { host.undock(row.id) }
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { WidgetMenu(host, row) }
    when {
        row.kind == WidgetKind.Calculator -> {
            val more = row.scientific != false
            SmallButton(row, null, if (more) "Fewer keys" else "More keys", if (more) "123" else "f(x)") {
                host.widgets.change(row.id) { it.copy(scientific = !more) }
            }
        }
        row.docked -> Box(Modifier.width(44.dp))
        host.expanded == row.id -> SmallButton(row, R.drawable.ic_minimize_2, "Shrink ${row.name}") { host.expanded = null }
        else -> SmallButton(row, R.drawable.ic_maximize_2, "Expand ${row.name}") { host.expanded = row.id }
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
                .semantics { contentDescription = "${row.name} options" },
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
        if (row.docked) add(MenuItem("To the page", R.drawable.ic_picture_in_picture_2, ink) { host.undock(row.id) })
        else add(MenuItem("To the side", R.drawable.ic_panel_left, ink) { host.dock(row.id) })
        val next = WidgetColor.entries[(row.color.ordinal + 1) % WidgetColor.entries.size]
        add(MenuItem("Change color", row.kind.look.icon, next.color()) { host.widgets.change(row.id) { it.copy(color = next) } })
        add(MenuItem("Hide", R.drawable.ic_eye_off, ink) { if (host.visible(row)) host.toggle(row) })
        add(MenuItem("Remove", R.drawable.ic_trash_2, colors.red) {
            if (host.holdsWork(row)) sure = true else host.remove(row.id)
        })
    })
    if (sure) NotesDialog("Remove ${row.name}?", { sure = false }) {
        Txt("What is in it will be gone for good. Hide keeps it for later.", maxLines = 4)
        WideButton("Remove", { host.remove(row.id) })
        Button("Keep", { sure = false })
    }
}

/** A widget in the side panel, which draws everything around it. */
@Composable
fun DockedWidget(host: WidgetHost, row: WidgetRow) = Column(
    Modifier.fillMaxSize().clip(NotesShapes.control).background(colors.surface)
        .border(1.5.dp, row.color.color(), NotesShapes.control).padding(6.dp),
) {
    WidgetHeader(host, row, Modifier)
    Box(Modifier.weight(1f).fillMaxHeight().clip(NotesShapes.control)) { host.content(row.id)() }
}
