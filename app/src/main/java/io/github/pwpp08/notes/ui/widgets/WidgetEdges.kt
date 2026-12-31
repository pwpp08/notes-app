package io.github.pwpp08.notes.ui.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay

private const val REST = 2_500L

/**
 * What sits at the sides of the page: tabs with the widgets that were put away, and a thin handle
 * that pulls out a strip with all of them. A side with the toolbar has neither, since the toolbar
 * has a button for every widget.
 */
@Composable
internal fun WidgetEdges(host: WidgetHost, room: PaddingValues) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val way = LocalLayoutDirection.current
    val left = room.calculateStartPadding(way) == 0.dp
    val right = room.calculateEndPadding(way) == 0.dp
    val top = room.calculateTopPadding() + 24.dp
    val bottom = room.calculateBottomPadding() + 24.dp
    val height = maxOf(maxHeight - top - bottom, 120.dp)
    if (left) Tabs(host, true, top + 80.dp, height - 80.dp)
    if (right) Tabs(host, false, top + 80.dp, height - 80.dp)
    if (left || right) Strip(host, onLeft = !right, top, height)
}

private fun sideOf(onLeft: Boolean) = if (onLeft) Alignment.TopStart else Alignment.TopEnd

/** Round only where it faces the page. */
private fun shapeOf(onLeft: Boolean) =
    if (onLeft) RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp) else RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)

/** Slides nearly out of sight after a moment. A touch brings it back, and then an icon opens its widget. */
@Composable
private fun BoxScope.Tabs(host: WidgetHost, onLeft: Boolean, top: Dp, height: Dp) {
    val rows = host.away.filter { it.frame.left(host.area.first) == onLeft }.sortedByDescending { it.changedAt }
    if (rows.isEmpty()) return
    var out by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(rows.map { it.id }, touched) {
        out = true
        delay(REST)
        out = false
    }
    val gone by animateDpAsState(if (out) 0.dp else 38.dp)
    Box(Modifier.align(sideOf(onLeft)).offset(x = if (onLeft) -gone else gone, y = top).handles {}.systemGestureExclusion()) {
        Column(
            Modifier.shadow(6.dp, shapeOf(onLeft)).background(colors.glass).border(1.dp, colors.line, shapeOf(onLeft))
                .heightIn(max = height).verticalScroll(rememberScrollState()).padding(4.dp),
        ) { for (row in rows) Tab(row) { host.toggle(row) } }
        if (!out) Box(
            Modifier.matchParentSize().clip(shapeOf(onLeft)).clickable(role = Role.Button) { touched++ }
                .semantics { contentDescription = tr("Widgets put away") },
        )
    }
}

@Composable
private fun Tab(row: WidgetRow, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(NotesShapes.control).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = tr("Bring back {0}", row.name) },
    contentAlignment = Alignment.Center,
) { WidgetBadge(row.kind, row.color.color()) }

@Composable
private fun BoxScope.Strip(host: WidgetHost, onLeft: Boolean, top: Dp, height: Dp) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun pull() {
        // Or the keyboard would come back over the widget.
        focus.clearFocus()
        open = true
    }
    BackHandler(open) { open = false }
    if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onPress = { open = false }) })
    else Box(
        Modifier.align(sideOf(onLeft)).offset(y = top).size(20.dp, 72.dp).handles {}.systemGestureExclusion()
            .pointerInput(onLeft) { detectHorizontalDragGestures { _, by -> if (if (onLeft) by > 0 else by < 0) pull() } }
            .clickable(role = Role.Button) { pull() }
            .semantics { contentDescription = tr("All widgets") },
    ) {
        Box(Modifier.align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 3.dp).size(4.dp, 56.dp).background(colors.ink3.copy(alpha = .5f), NotesShapes.key))
    }
    AnimatedVisibility(
        open, Modifier.align(sideOf(onLeft)).offset(y = top),
        enter = slideInHorizontally { if (onLeft) -it else it },
        exit = slideOutHorizontally { if (onLeft) -it else it },
    ) {
        Column(
            Modifier.padding(horizontal = 8.dp).shadow(8.dp, NotesShapes.card).background(colors.glass).border(1.dp, colors.line, NotesShapes.card)
                .width(92.dp).heightIn(max = height).verticalScroll(rememberScrollState()).padding(6.dp),
        ) {
            if (host.rows.isNotEmpty()) {
                for (row in host.rows) {
                    val on = host.visible(row)
                    Column(
                        Modifier.fillMaxWidth().clip(NotesShapes.control).clickable(role = Role.Button) {
                            open = false
                            host.toggle(row)
                        }.semantics { contentDescription = if (on) tr("Hide {0}", row.name) else tr("Show {0}", row.name) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        WidgetBadge(row.kind, row.color.color().let { if (on) it else it.copy(alpha = .5f) })
                        Txt(if (on) tr("Hide {0}", row.name) else tr("Show {0}", row.name), style = NotesType.caption)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 1.dp).background(colors.line))
            }
            for (kind in WidgetKind.entries) Column(
                Modifier.fillMaxWidth().clip(NotesShapes.control).clickable(role = Role.Button) {
                    open = false
                    host.open(kind)
                }.semantics { contentDescription = tr("Open {0}", kind.look.name) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WidgetBadge(kind)
                Txt(kind.look.name, style = NotesType.caption)
            }
        }
    }
}
