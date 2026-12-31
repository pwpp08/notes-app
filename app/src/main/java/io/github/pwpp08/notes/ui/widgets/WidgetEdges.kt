package io.github.pwpp08.notes.ui.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay

private const val REST = 2_500L

/**
 * What sits at the sides of the page: tabs with the widgets that were put away, and a thin handle
 * that pulls out a strip with all widget kinds. Long-pressing the handle or open grip moves it.
 */
@Composable
internal fun WidgetEdges(host: WidgetHost, room: PaddingValues) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val way = LocalLayoutDirection.current
    val settings = LocalSettings.current
    val left = room.calculateStartPadding(way) == 0.dp
    val right = room.calculateEndPadding(way) == 0.dp
    val top = room.calculateTopPadding() + 24.dp
    val bottom = room.calculateBottomPadding() + 24.dp
    val height = maxOf(maxHeight - top - bottom, 120.dp)
    val chosenLeft = when (settings.widgetStripSide) {
        "left" -> left
        "right" -> !right
        else -> !right
    }
    val fraction = settings.widgetStripTop.coerceIn(0f, 1f)
    val handleHeight = 72.dp
    val travelDp = (height - handleHeight).coerceAtLeast(1.dp)
    val handleTop = top + travelDp * fraction
    val tabsBaseTop = top + 84.dp
    val tabsTopLeft = if (chosenLeft && handleTop in (tabsBaseTop - handleHeight)..(tabsBaseTop + 64.dp)) (handleTop + handleHeight + 8.dp).coerceAtMost(top + height - 48.dp) else tabsBaseTop
    val tabsTopRight = if (!chosenLeft && handleTop in (tabsBaseTop - handleHeight)..(tabsBaseTop + 64.dp)) (handleTop + handleHeight + 8.dp).coerceAtMost(top + height - 48.dp) else tabsBaseTop
    if (left) Tabs(host, onLeft = true, onlyFreeEdge = !right, top = tabsTopLeft, height = maxOf(top + height - tabsTopLeft, 64.dp))
    if (right) Tabs(host, onLeft = false, onlyFreeEdge = !left, top = tabsTopRight, height = maxOf(top + height - tabsTopRight, 64.dp))
    if (left || right) {
        Strip(
            host = host,
            onLeft = chosenLeft,
            canLeft = left,
            canRight = right,
            minTop = top,
            maxHeight = height,
            screenWidth = maxWidth,
            fraction = fraction,
            onMove = { newFraction, newLeft ->
                settings.widgetStripTop = newFraction.coerceIn(0f, 1f)
                settings.widgetStripSide = if (newLeft) "left" else "right"
            },
        )
    }
}

private fun sideOf(onLeft: Boolean) = if (onLeft) Alignment.TopStart else Alignment.TopEnd

/** Round only where it faces the page. */
private fun shapeOf(onLeft: Boolean) =
    if (onLeft) RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp) else RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)

/** Slides nearly out of sight after a moment. A touch brings it back, and then an icon opens its widget. */
@Composable
private fun BoxScope.Tabs(host: WidgetHost, onLeft: Boolean, onlyFreeEdge: Boolean, top: Dp, height: Dp) {
    val rows = (if (onlyFreeEdge) host.away else host.away.filter { it.frame.left(host.area.first) == onLeft })
        .sortedByDescending { it.changedAt }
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
private fun BoxScope.Strip(
    host: WidgetHost,
    onLeft: Boolean,
    canLeft: Boolean,
    canRight: Boolean,
    minTop: Dp,
    maxHeight: Dp,
    screenWidth: Dp,
    fraction: Float,
    onMove: (Float, Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var liveFraction by remember { mutableFloatStateOf(fraction) }
    var liveLeft by remember { mutableStateOf(onLeft) }
    LaunchedEffect(fraction, onLeft, dragging) {
        if (!dragging) {
            liveFraction = fraction
            liveLeft = onLeft
        }
    }
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val handleHeight = 72.dp
    val travelDp = (maxHeight - handleHeight).coerceAtLeast(1.dp)
    val travelPx = with(density) { travelDp.toPx() }.coerceAtLeast(1f)
    val widthPx = with(density) { screenWidth.toPx() }.coerceAtLeast(1f)
    val effectiveLeft = if (dragging) liveLeft else onLeft
    val effectiveFraction = if (dragging) liveFraction else fraction
    val handleTop = minTop + travelDp * effectiveFraction
    // Keep the expanded strip comfortably inside the available vertical space.
    val stripTop = minTop + (travelDp * effectiveFraction).coerceAtMost((maxHeight - 260.dp).coerceAtLeast(0.dp))

    fun pull() {
        // Or the keyboard would come back over the widget.
        focus.clearFocus()
        open = true
    }

    var dragX by remember { mutableFloatStateOf(0f) }
    fun startDrag() {
        dragging = true
        liveFraction = fraction
        liveLeft = onLeft
        dragX = if (onLeft) 0f else widthPx
    }
    fun updateDrag(dx: Float, dy: Float) {
        liveFraction = (liveFraction + dy / travelPx).coerceIn(0f, 1f)
        dragX = (dragX + dx).coerceIn(0f, widthPx)
        liveLeft = when {
            canLeft && canRight -> dragX < widthPx / 2f
            canLeft -> true
            else -> false
        }
    }
    fun endDrag() {
        dragging = false
        onMove(liveFraction, liveLeft)
    }

    BackHandler(open) { open = false }
    if (open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onPress = { open = false }) })
    else Box(
        Modifier.align(sideOf(effectiveLeft)).offset(y = handleTop).size(20.dp, handleHeight).handles {}.systemGestureExclusion()
            .pointerInput(effectiveLeft, canLeft, canRight, travelPx, widthPx, fraction) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { startDrag() },
                    onDrag = { change, amount ->
                        change.consume()
                        updateDrag(amount.x, amount.y)
                    },
                    onDragEnd = { endDrag() },
                    onDragCancel = { dragging = false },
                )
            }
            .pointerInput(effectiveLeft) { detectHorizontalDragGestures { _, by -> if (if (effectiveLeft) by > 0 else by < 0) pull() } }
            .clickable(role = Role.Button) { pull() }
            .semantics { contentDescription = tr("All widgets") },
    ) {
        Box(
            Modifier.align(if (effectiveLeft) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 3.dp)
                .size(if (dragging) 6.dp else 4.dp, 56.dp)
                .background(if (dragging) colors.ink else colors.ink3.copy(alpha = .5f), NotesShapes.key),
        )
    }
    AnimatedVisibility(
        open, Modifier.align(sideOf(effectiveLeft)).offset(y = stripTop),
        enter = slideInHorizontally { if (effectiveLeft) -it else it },
        exit = slideOutHorizontally { if (effectiveLeft) -it else it },
    ) {
        Column(
            Modifier.padding(horizontal = 8.dp).shadow(8.dp, NotesShapes.card).background(colors.glass)
                .border(1.dp, if (dragging) colors.ink2 else colors.line, NotesShapes.card)
                .width(92.dp).heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle grip bar to drag the flyout bar along the edge or to the opposite side.
            Box(
                Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(NotesShapes.control)
                    .pointerInput(effectiveLeft, canLeft, canRight, travelPx, widthPx, fraction) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startDrag() },
                            onDrag = { change, amount ->
                                change.consume()
                                updateDrag(amount.x, amount.y)
                            },
                            onDragEnd = { endDrag() },
                            onDragCancel = { dragging = false },
                        )
                    }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(R.drawable.ic_grip_horizontal, tint = if (dragging) colors.ink else colors.ink3, size = 14.dp)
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
