package io.github.pwpp08.notes.ui.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.settings.WheelTool
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** True when a fast pen gesture moves decisively upward to open the flick-up toolwheel. */
fun isFlickUp(dx: Float, dy: Float, dp: Float): Boolean =
    dy < -32f * dp && abs(dy) > abs(dx) * 1.3f

/** Returns which slice (starting at 12 o'clock, going clockwise) lies under ([x], [y]), or null in the dead zone. */
fun wheelSliceAt(cx: Float, cy: Float, x: Float, y: Float, count: Int, deadZonePx: Float): Int? {
    if (count <= 0) return null
    val dx = x - cx
    val dy = y - cy
    if (hypot(dx, dy) < deadZonePx) return null
    // Shift so slice 0 is centered at 12 o'clock (-PI/2) and runs clockwise in [0, 2*PI).
    val step = 2.0 * PI / count
    val angle = (atan2(dy, dx) + PI / 2.0 + step / 2.0 + 2.0 * PI) % (2.0 * PI)
    return (angle / step).toInt().coerceIn(0, count - 1)
}

fun WheelTool.icon(): Int = when (this) {
    WheelTool.Pen1, WheelTool.Pen2, WheelTool.Pen3 -> R.drawable.ic_pen_tool
    WheelTool.Highlighter -> R.drawable.ic_highlighter
    WheelTool.Eraser -> R.drawable.ic_eraser
    WheelTool.Lasso -> R.drawable.ic_lasso
    WheelTool.Ask -> R.drawable.ic_sparkles
    WheelTool.Snapshot -> R.drawable.ic_snapshot
    WheelTool.Text -> R.drawable.ic_type
    WheelTool.Ruler -> R.drawable.ic_ruler
    WheelTool.Calipers -> R.drawable.ic_calipers
    WheelTool.Undo -> R.drawable.ic_undo_2
}

/** Radial flyout toolwheel opened by holding the pen button and flicking up on the page. */
@Composable
fun ToolWheelOverlay(
    center: Offset,
    slots: List<WheelTool>,
    highlighted: Int?,
    tools: Tools,
    onPick: (WheelTool) -> Unit,
    onDismiss: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0.85f, animationSpec = tween(140), label = "wheelEnter")
    val scrimAlpha by animateFloatAsState(if (shown) 0.28f else 0f, animationSpec = tween(140), label = "wheelScrim")

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(colors.scrim.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        val density = LocalDensity.current
        val radiusPx = with(density) { 104.dp.toPx() }
        val itemSizePx = with(density) { 64.dp.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val safeRadius = radiusPx + itemSizePx / 2f + marginPx
        val cx = center.x.coerceIn(safeRadius, (wPx - safeRadius).coerceAtLeast(safeRadius))
        val cy = center.y.coerceIn(safeRadius, (hPx - safeRadius).coerceAtLeast(safeRadius))

        // Center cancel button.
        Box(
            Modifier
                .offset { IntOffset((cx - with(density) { 24.dp.toPx() }).roundToInt(), (cy - with(density) { 24.dp.toPx() }).roundToInt()) }
                .graphicsLayer { scaleX = enter; scaleY = enter; alpha = enter }
                .size(48.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(colors.surface)
                .border(1.dp, colors.line, CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss)
                .semantics { contentDescription = tr("Cancel") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(R.drawable.ic_x, tint = colors.ink2, size = 18.dp)
        }

        slots.forEachIndexed { i, tool ->
            val angle = -PI / 2.0 + (2.0 * PI * i) / slots.size
            val ix = cx + cos(angle).toFloat() * radiusPx * enter - itemSizePx / 2f
            val iy = cy + sin(angle).toFloat() * radiusPx * enter - itemSizePx / 2f
            val active = highlighted == i
            val sliceScale by animateFloatAsState(if (active) 1.08f else 1f, animationSpec = tween(90), label = "sliceScale")
            val penTint = when (tool) {
                WheelTool.Pen1 -> tools.pens.getOrNull(0)?.color?.shown()
                WheelTool.Pen2 -> tools.pens.getOrNull(1)?.color?.shown()
                WheelTool.Pen3 -> tools.pens.getOrNull(2)?.color?.shown()
                else -> null
            } ?: if (active) colors.ink else colors.ink2
            Column(
                Modifier
                    .offset { IntOffset(ix.roundToInt(), iy.roundToInt()) }
                    .graphicsLayer { scaleX = sliceScale * enter; scaleY = sliceScale * enter; alpha = enter }
                    .size(64.dp)
                    .shadow(if (active) 10.dp else 6.dp, CircleShape)
                    .clip(CircleShape)
                    .background(if (active) colors.panel else colors.surface)
                    .border(if (active) 1.5.dp else 1.dp, if (active) colors.ink2 else colors.line, CircleShape)
                    .clickable(role = Role.Button) { onPick(tool) },
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(tool.icon(), tint = penTint, size = 20.dp)
                Txt(tool.label, style = NotesType.caption, color = if (active) colors.ink else colors.ink2)
            }
        }
    }
}
