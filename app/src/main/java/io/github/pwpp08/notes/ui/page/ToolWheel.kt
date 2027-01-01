package io.github.pwpp08.notes.ui.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.settings.ToolWheelSlots
import io.github.pwpp08.notes.settings.WheelTool
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.words.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** True when a fast pen gesture moves decisively upward to open the toolwheel. */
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

/** Main curved arc spans the left and upper-left of the pen tip so a right-handed grip stays clear. */
internal const val WHEEL_ARC_CENTER_DEG = 205f
internal const val WHEEL_ARC_START_DEG = 128f
internal const val WHEEL_ARC_END_DEG = 282f
internal const val WHEEL_ARC_MAX_SPAN_DEG = 290f

/** Rounded-rectangle corner style shared by the tool wheel buttons and preview. */
internal val WheelButtonShape = RoundedCornerShape(12.dp)

/**
 * Computes a radius for [count] icons spaced [slotArc] apart so icons never cram together.
 * Once the arc span reaches [maxSpanDeg], the radius expands smoothly along the circle line.
 */
fun wheelRadiusFor(count: Int, baseRadius: Float, slotArc: Float = 48f, maxSpanDeg: Float = WHEEL_ARC_MAX_SPAN_DEG): Float {
    if (count <= 1) return baseRadius
    val maxSpanRad = Math.toRadians(maxSpanDeg.toDouble()).toFloat()
    val needed = ((count - 1) * slotArc) / maxSpanRad
    return maxOf(baseRadius, needed)
}

/**
 * Dynamic angular range (startDeg, endDeg) centered at [centerDeg] that expands with [count]
 * so adding more tools lengthens the arc instead of crowding existing buttons.
 */
fun wheelArcRange(
    count: Int,
    radius: Float,
    slotArc: Float = 48f,
    centerDeg: Float = WHEEL_ARC_CENTER_DEG,
    maxSpanDeg: Float = WHEEL_ARC_MAX_SPAN_DEG,
): Pair<Float, Float> {
    if (count <= 1 || radius <= 0f) return centerDeg to centerDeg
    val stepDeg = Math.toDegrees((slotArc / radius).toDouble()).toFloat()
    val span = (stepDeg * (count - 1)).coerceAtMost(maxSpanDeg)
    return (centerDeg - span / 2f) to (centerDeg + span / 2f)
}

/** Draws a curved ribbon with soft rounded-rectangle end caps extending past the first and last button centers. */
internal fun DrawScope.drawRoundedArcRibbon(
    center: Offset,
    radius: Float,
    startDeg: Float,
    endDeg: Float,
    bandWidth: Float,
    fillColor: Color,
    borderColor: Color,
    cornerRadius: Float,
    borderWidth: Float = 2f,
) {
    // Extend past slot 0 and slot last so end buttons have equal margin on outer sides and ends.
    val padDeg = if (radius > 1f) Math.toDegrees(((bandWidth * 0.50f) / radius).toDouble()).toFloat() else 0f
    val sDeg = startDeg - padDeg
    val eDeg = endDeg + padDeg
    val sweep = (eDeg - sDeg).coerceAtLeast(1f)
    val topLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2f, radius * 2f)
    val capLen = (bandWidth * 0.34f).coerceAtLeast(cornerRadius)

    fun drawCap(angleDeg: Float, color: Color, extra: Float) {
        val rad = Math.toRadians(angleDeg.toDouble())
        val ex = center.x + cos(rad).toFloat() * radius
        val ey = center.y + sin(rad).toFloat() * radius
        val w = bandWidth + extra
        val h = capLen + extra
        rotate(angleDeg, pivot = Offset(ex, ey)) {
            drawRoundRect(
                color = color,
                topLeft = Offset(ex - w / 2f, ey - h / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(cornerRadius + extra / 2f, cornerRadius + extra / 2f),
            )
        }
    }

    // Outer border first so the fill smoothly covers the inner seam.
    drawArc(borderColor, sDeg, sweep, false, topLeft, arcSize, style = Stroke(bandWidth + borderWidth, cap = StrokeCap.Butt))
    drawCap(sDeg, borderColor, borderWidth)
    drawCap(eDeg, borderColor, borderWidth)

    drawArc(fillColor, sDeg, sweep, false, topLeft, arcSize, style = Stroke(bandWidth, cap = StrokeCap.Butt))
    drawCap(sDeg, fillColor, 0f)
    drawCap(eDeg, fillColor, 0f)
}

/** Maps a pointer around ([cx], [cy]) to the nearest slot index along [[startDeg], [endDeg]] for reordering. */
internal fun slotIndexAtAngle(
    cx: Float,
    cy: Float,
    x: Float,
    y: Float,
    count: Int,
    startDeg: Float,
    endDeg: Float,
): Int {
    if (count <= 1) return 0
    val raw = Math.toDegrees(atan2((y - cy).toDouble(), (x - cx).toDouble())).toFloat()
    val mid = (startDeg + endDeg) / 2f
    // Unwrap raw into [mid - 180, mid + 180) so arcs crossing 0/360° stay continuous.
    var angle = raw
    while (angle - mid > 180f) angle -= 360f
    while (angle - mid < -180f) angle += 360f
    val span = (endDeg - startDeg).coerceAtLeast(1f)
    return (((angle - startDeg) / span) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

/** Which slice of the main curved arc (and optional outer sub-arc) sits under a pointer. */
data class WheelHit(val main: Int?, val sub: Int?)

/** Angle in degrees for slot [index] of [count] along [[startDeg], [endDeg]]. */
fun arcAngleDeg(index: Int, count: Int, startDeg: Float = WHEEL_ARC_START_DEG, endDeg: Float = WHEEL_ARC_END_DEG): Float {
    if (count <= 1) return (startDeg + endDeg) / 2f
    return startDeg + (endDeg - startDeg) * index / (count - 1)
}

/** Angular range (startDeg, endDeg) for a secondary outer arc centered on [centerDeg]. */
fun subArcRange(centerDeg: Float, subCount: Int, subRadius: Float, slotArc: Float = 44f): Pair<Float, Float> {
    if (subCount <= 1 || subRadius <= 0f) return centerDeg to centerDeg
    val stepDeg = Math.toDegrees((slotArc / subRadius).toDouble()).toFloat()
    val halfSpan = stepDeg * (subCount - 1) / 2f
    return (centerDeg - halfSpan) to (centerDeg + halfSpan)
}

/** Computes relative angle delta from [startDeg] in [-180, 180) style so arcs crossing 360° stay smooth. */
private fun angleFromStart(rawDeg: Float, startDeg: Float, endDeg: Float): Float {
    val mid = (startDeg + endDeg) / 2f
    var angle = rawDeg
    while (angle - mid > 180f) angle -= 360f
    while (angle - mid < -180f) angle += 360f
    return angle - startDeg
}

/**
 * Hit-tests a pointer at ([x], [y]) against the curved main arc centered at ([cx], [cy])
 * and, when [hoveredMain] has [subCount] > 0, its concentric outer sub-arc.
 */
fun arcHitTest(
    cx: Float,
    cy: Float,
    x: Float,
    y: Float,
    mainRadius: Float,
    mainHalfBand: Float,
    subRadius: Float,
    subHalfBand: Float,
    mainCount: Int,
    hoveredMain: Int?,
    subCount: Int,
    startDeg: Float = WHEEL_ARC_START_DEG,
    endDeg: Float = WHEEL_ARC_END_DEG,
    subStartDeg: Float = startDeg,
    subEndDeg: Float = endDeg,
): WheelHit {
    if (mainCount <= 0) return WheelHit(null, null)
    val dx = x - cx
    val dy = y - cy
    val dist = hypot(dx, dy)
    val angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()

    // Check outer sub-arc first when a parent tool's sub-options are currently visible.
    if (hoveredMain != null && subCount > 0 && dist in (subRadius - subHalfBand)..(subRadius + subHalfBand)) {
        val span = (subEndDeg - subStartDeg).coerceAtLeast(1f)
        val pad = if (subCount > 1) span / (subCount - 1) / 2f else 18f
        val rel = angleFromStart(angle, subStartDeg, subEndDeg)
        if (rel in -pad..(span + pad)) {
            val idx = if (subCount == 1) 0 else ((rel / span) * (subCount - 1)).roundToInt().coerceIn(0, subCount - 1)
            return WheelHit(hoveredMain, idx)
        }
    }

    // Check main arc band (allow generous radial capture while dragging across the curve).
    val minR = mainRadius - mainHalfBand
    val maxR = mainRadius + mainHalfBand + if (subCount > 0) 0f else 18f
    if (dist in minR..maxR) {
        val span = (endDeg - startDeg).coerceAtLeast(1f)
        val pad = if (mainCount > 1) span / (mainCount - 1) / 2f else 24f
        val rel = angleFromStart(angle, startDeg, endDeg)
        if (rel in -pad..(span + pad)) {
            val idx = if (mainCount == 1) 0 else ((rel / span) * (mainCount - 1)).roundToInt().coerceIn(0, mainCount - 1)
            return WheelHit(idx, null)
        }
    }

    // Close to center acts as cancel zone; drifting away keeps nothing highlighted.
    return WheelHit(if (dist < minR) null else hoveredMain, null)
}

/** One quick option shown in the outer curved arc when hovering a tool on the main wheel. */
data class WheelSubOption(
    val label: String,
    val selected: Boolean,
    val icon: Int? = null,
    val colorSwatch: Int? = null,
    val circleDp: Float? = null,
    val onApply: () -> Unit,
)

/** Builds the sub-options fanned out outside [tool] when it is hovered. */
internal fun subOptionsFor(
    tool: WheelTool,
    tools: Tools,
    editor: PageEditor,
): List<WheelSubOption> = when (tool) {
    WheelTool.Pen1, WheelTool.Pen2, WheelTool.Pen3 -> {
        val presetIdx = when (tool) {
            WheelTool.Pen1 -> 0
            WheelTool.Pen2 -> 1
            else -> 2
        }
        val preset = tools.pens.getOrNull(presetIdx) ?: tools.current(StrokeKind.Pen)
        val colorsList = (listOf(preset.color) + tools.palette(StrokeKind.Pen).colors + penColors).distinct().take(3)
        buildList {
            for (c in colorsList) add(
                WheelSubOption(
                    label = nameOf(c),
                    selected = preset.color == c,
                    colorSwatch = c,
                    onApply = {
                        tools.choose(StrokeKind.Pen, presetIdx)
                        tools.change(StrokeKind.Pen, tools.current(StrokeKind.Pen).copy(color = c))
                        tools.tool = Tool.Pen
                    },
                ),
            )
            add(
                WheelSubOption(
                    label = Look.Fountain.label,
                    selected = preset.look == Look.Fountain,
                    icon = R.drawable.ic_pen_tool,
                    onApply = {
                        tools.choose(StrokeKind.Pen, presetIdx)
                        val cur = tools.current(StrokeKind.Pen)
                        tools.change(StrokeKind.Pen, cur.copy(look = if (cur.look == Look.Fountain) null else Look.Fountain))
                        tools.tool = Tool.Pen
                    },
                ),
            )
            add(
                WheelSubOption(
                    label = Look.Pencil.label,
                    selected = preset.look == Look.Pencil,
                    icon = R.drawable.ic_pencil,
                    onApply = {
                        tools.choose(StrokeKind.Pen, presetIdx)
                        val cur = tools.current(StrokeKind.Pen)
                        tools.change(StrokeKind.Pen, cur.copy(look = if (cur.look == Look.Pencil) null else Look.Pencil))
                        tools.tool = Tool.Pen
                    },
                ),
            )
        }
    }
    WheelTool.Highlighter -> {
        val current = tools.current(StrokeKind.Highlighter)
        val colorsList = (listOf(current.color) + tools.palette(StrokeKind.Highlighter).colors + highlighterColors).distinct().take(4)
        buildList {
            for (c in colorsList) add(
                WheelSubOption(
                    label = nameOf(c),
                    selected = current.color == c,
                    colorSwatch = c,
                    onApply = {
                        tools.change(StrokeKind.Highlighter, current.copy(color = c))
                        tools.tool = Tool.Highlighter
                    },
                ),
            )
            add(
                WheelSubOption(
                    label = tr("Keep level"),
                    selected = tools.choices.keepLevel,
                    icon = R.drawable.ic_ruler,
                    onApply = {
                        tools.choices.keepLevel = !tools.choices.keepLevel
                        tools.tool = Tool.Highlighter
                    },
                ),
            )
        }
    }
    WheelTool.Eraser -> {
        val choices = tools.choices
        buildList {
            for ((size, name) in eraserSizes zip listOf(tr("Small"), tr("Medium"), tr("Large"))) {
                add(
                    WheelSubOption(
                        label = tr("{0} eraser", name),
                        selected = choices.eraserSize == size,
                        circleDp = (size * 1.4f).coerceIn(8f, 22f),
                        onApply = {
                            choices.eraserSize = size
                            tools.tool = Tool.Eraser
                        },
                    ),
                )
            }
            add(
                WheelSubOption(
                    label = if (choices.erasesParts) tr("Whole strokes") else tr("What it touches"),
                    selected = choices.erasesParts,
                    icon = R.drawable.ic_eraser,
                    onApply = {
                        choices.erasesParts = !choices.erasesParts
                        tools.tool = Tool.Eraser
                    },
                ),
            )
            add(
                WheelSubOption(
                    label = tr("Only highlighter"),
                    selected = choices.onlyHighlighter,
                    icon = R.drawable.ic_highlighter,
                    onApply = {
                        val next = !choices.onlyHighlighter
                        choices.onlyHighlighter = next
                        if (next) choices.eraserOnlyTape = false
                        tools.tool = Tool.Eraser
                    },
                ),
            )
        }
    }
    WheelTool.Lasso -> {
        val choices = tools.choices
        listOf(
            WheelSubOption(
                label = tr("Freehand"),
                selected = !choices.lassoRectangular,
                icon = R.drawable.ic_lasso,
                onApply = {
                    choices.lassoRectangular = false
                    tools.tool = Tool.Lasso
                },
            ),
            WheelSubOption(
                label = tr("Rectangle"),
                selected = choices.lassoRectangular,
                icon = R.drawable.ic_square_stack,
                onApply = {
                    choices.lassoRectangular = true
                    tools.tool = Tool.Lasso
                },
            ),
        )
    }
    WheelTool.Ask -> io.github.pwpp08.notes.ai.Action.entries.map { action ->
        WheelSubOption(
            label = action.label,
            selected = false,
            icon = action.icon,
            onApply = {
                tools.pendingAskAction = action.name
                tools.tool = Tool.Ask
            },
        )
    }
    else -> emptyList()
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

/**
 * Computes a safe center so neither the curved main arc nor its outer sub-arc clips off-screen.
 * Keeps [labelPx] free above them for the name of the tool, unless the window is too low for that.
 */
internal fun safeWheelCenter(
    raw: Offset,
    widthPx: Float,
    heightPx: Float,
    mainRadiusPx: Float,
    subRadiusPx: Float,
    bandPx: Float,
    marginPx: Float,
    startDeg: Float = WHEEL_ARC_START_DEG,
    endDeg: Float = WHEEL_ARC_END_DEG,
    labelPx: Float = 0f,
): Offset {
    var minX = 0f
    var maxX = 0f
    var minY = 0f
    var maxY = 0f
    val steps = 20
    val padDeg = if (mainRadiusPx > 1f) Math.toDegrees(((bandPx * 0.55f) / mainRadiusPx).toDouble()).toFloat() else 0f
    val outerR = subRadiusPx + bandPx * 0.65f
    for (s in 0..steps) {
        val deg = (startDeg - padDeg) + ((endDeg + padDeg) - (startDeg - padDeg)) * s / steps
        val rad = Math.toRadians(deg.toDouble())
        val cx = cos(rad).toFloat()
        val cy = sin(rad).toFloat()
        minX = minOf(minX, cx * mainRadiusPx - bandPx * 0.6f)
        maxX = maxOf(maxX, cx * mainRadiusPx + bandPx * 0.6f)
        minY = minOf(minY, cy * mainRadiusPx - bandPx * 0.6f)
        maxY = maxOf(maxY, cy * mainRadiusPx + bandPx * 0.6f)
        minX = minOf(minX, cx * outerR * 0.96f)
        minY = minOf(minY, cy * outerR * 0.96f)
        maxX = maxOf(maxX, cx * outerR * 0.96f)
        maxY = maxOf(maxY, cy * outerR * 0.96f)
    }
    val loX = (-minX + marginPx).coerceAtLeast(marginPx)
    val hiX = (widthPx - maxX - marginPx).coerceAtLeast(loX)
    val topY = (-minY + marginPx).coerceAtLeast(marginPx)
    val hiY = (heightPx - maxY - marginPx).coerceAtLeast(topY)
    val loY = minOf(topY + labelPx, hiY)
    return Offset(raw.x.coerceIn(loX, hiX), raw.y.coerceIn(loY, hiY))
}

/**
 * Curved arc tool wheel opened by holding the pen button and tapping the screen once.
 * Hovering over a button fans out a concentric outer arc with sub-options; long-pressing any
 * main button drags it around the arc to reorder live.
 */
@Composable
fun ToolWheelOverlay(
    center: Offset,
    dragPointer: Offset?,
    slots: List<WheelTool>,
    highlighted: Int?,
    highlightedSub: Int?,
    tools: Tools,
    editor: PageEditor,
    onHover: (Int?, Int?) -> Unit,
    onPick: (WheelTool) -> Unit,
    onPickSub: (WheelSubOption) -> Unit,
    onDismiss: () -> Unit,
    onReorder: ((ToolWheelSlots) -> Unit)? = null,
) {
    var shown by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draggingTool by remember { mutableStateOf<WheelTool?>(null) }
    var dragPos by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0.85f, animationSpec = tween(140), label = "wheelEnter")

    val subOptions = remember(
        editing,
        highlighted,
        slots,
        tools.tool,
        tools.pens.toList(),
        tools.choices.eraserSize,
        tools.choices.erasesParts,
        tools.choices.onlyHighlighter,
        tools.choices.lassoRectangular,
        tools.choices.keepLevel,
    ) {
        if (editing) emptyList()
        else highlighted?.let { slots.getOrNull(it) }?.let { subOptionsFor(it, tools, editor) }.orEmpty()
    }
    val subEnter by animateFloatAsState(if (subOptions.isNotEmpty()) 1f else 0f, animationSpec = tween(130), label = "subWheelEnter")

    val currentSlots by rememberUpdatedState(slots)
    val currentReorder by rememberUpdatedState(onReorder)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        val density = LocalDensity.current
        val baseRadiusPx = with(density) { 94.dp.toPx() }
        val mainBandPx = with(density) { 58.dp.toPx() }
        val slotArcPx = with(density) { 54.dp.toPx() }
        val mainRadiusPx = wheelRadiusFor(slots.size, baseRadiusPx, slotArcPx)
        val (arcStartDeg, arcEndDeg) = wheelArcRange(slots.size, mainRadiusPx, slotArcPx)
        val subGapPx = with(density) { 64.dp.toPx() }
        val subRadiusPx = mainRadiusPx + subGapPx
        val subBandPx = with(density) { 54.dp.toPx() }
        val subSlotArcPx = with(density) { 48.dp.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }
        val cornerPx = with(density) { 14.dp.toPx() }
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val safe = safeWheelCenter(center, wPx, hPx, mainRadiusPx, subRadiusPx, mainBandPx, marginPx, arcStartDeg, arcEndDeg, labelPx = with(density) { 36.dp.toPx() })
        val cx = safe.x
        val cy = safe.y
        val currentCx by rememberUpdatedState(cx)
        val currentCy by rememberUpdatedState(cy)
        val currentStart by rememberUpdatedState(arcStartDeg)
        val currentEnd by rememberUpdatedState(arcEndDeg)

        val subRange = remember(highlighted, slots.size, subOptions.size, arcStartDeg, arcEndDeg) {
            if (highlighted != null && subOptions.isNotEmpty()) {
                val parentDeg = arcAngleDeg(highlighted, slots.size, arcStartDeg, arcEndDeg)
                subArcRange(parentDeg, subOptions.size, subRadiusPx, subSlotArcPx)
            } else null
        }

        // Keep drag hit-testing aligned with the clamped expanding arc center.
        LaunchedEffect(dragPointer, cx, cy, slots.size, subOptions.size, subRange, editing) {
            if (editing) return@LaunchedEffect
            val pos = dragPointer ?: return@LaunchedEffect
            val hit = arcHitTest(
                cx = cx, cy = cy, x = pos.x, y = pos.y,
                mainRadius = mainRadiusPx, mainHalfBand = mainBandPx * 0.62f,
                subRadius = subRadiusPx, subHalfBand = subBandPx * 0.72f,
                mainCount = slots.size, hoveredMain = highlighted,
                subCount = subOptions.size,
                startDeg = arcStartDeg, endDeg = arcEndDeg,
                subStartDeg = subRange?.first ?: arcStartDeg,
                subEndDeg = subRange?.second ?: arcEndDeg,
            )
            if (hit.main != highlighted || hit.sub != highlightedSub) {
                onHover(hit.main, hit.sub)
            }
        }

        val bandColor = colors.surface.copy(alpha = 0.96f)
        val bandBorder = if (editing) colors.ink2 else colors.line
        val activeFill = colors.panel
        val activeRing = colors.ink2
        val iconIdle = colors.ink2
        val iconActive = colors.ink

        // Track stylus hover directly over the overlay so hovering reveals sub-options smoothly.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(slots, highlighted, subOptions.size, cx, cy, editing, arcStartDeg, arcEndDeg) {
                    if (editing) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pos = event.changes.firstOrNull()?.position ?: continue
                            when (event.type) {
                                PointerEventType.Enter, PointerEventType.Move -> {
                                    val hit = arcHitTest(
                                        cx = cx, cy = cy, x = pos.x, y = pos.y,
                                        mainRadius = mainRadiusPx, mainHalfBand = mainBandPx * 0.62f,
                                        subRadius = subRadiusPx, subHalfBand = subBandPx * 0.72f,
                                        mainCount = slots.size, hoveredMain = highlighted,
                                        subCount = subOptions.size,
                                        startDeg = arcStartDeg, endDeg = arcEndDeg,
                                        subStartDeg = subRange?.first ?: arcStartDeg,
                                        subEndDeg = subRange?.second ?: arcEndDeg,
                                    )
                                    if (hit.main != highlighted || hit.sub != highlightedSub) {
                                        onHover(hit.main, hit.sub)
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                },
        ) {
            // Draw rounded-rectangle curved ribbon for the expanding main arc and outer sub-arc.
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = enter }) {
                drawRoundedArcRibbon(
                    center = Offset(cx, cy),
                    radius = mainRadiusPx * enter,
                    startDeg = arcStartDeg,
                    endDeg = arcEndDeg,
                    bandWidth = mainBandPx,
                    fillColor = bandColor,
                    borderColor = bandBorder,
                    cornerRadius = cornerPx,
                )

                if (subRange != null && subEnter > 0.01f) {
                    val subR = mainRadiusPx + (subRadiusPx - mainRadiusPx) * subEnter
                    drawRoundedArcRibbon(
                        center = Offset(cx, cy),
                        radius = subR,
                        startDeg = subRange.first,
                        endDeg = subRange.second,
                        bandWidth = subBandPx,
                        fillColor = bandColor.copy(alpha = bandColor.alpha * subEnter),
                        borderColor = bandBorder.copy(alpha = bandBorder.alpha * subEnter),
                        cornerRadius = cornerPx * 0.9f,
                    )
                }
            }

            // Name the hovered tool or sub-option, clear of both arcs.
            val hoveredLabel = if (!editing) {
                if (highlightedSub != null) subOptions.getOrNull(highlightedSub)?.label
                else highlighted?.let { slots.getOrNull(it)?.label }
            } else null
            if (!hoveredLabel.isNullOrBlank()) {
                val bands = listOfNotNull(
                    WheelBand(mainRadiusPx, mainBandPx, arcStartDeg, arcEndDeg),
                    subRange?.let { WheelBand(subRadiusPx, subBandPx, it.first, it.second) },
                )
                val labelGapPx = with(density) { 8.dp.toPx() }
                Box(
                    Modifier
                        .layout { measurable, limits ->
                            val placeable = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                            layout(0, 0) {
                                val at = wheelLabelAt(Size(placeable.width.toFloat(), placeable.height.toFloat()), Offset(cx, cy), bands, Size(wPx, hPx), labelGapPx)
                                placeable.place(at.x.roundToInt(), at.y.roundToInt())
                            }
                        }
                        .shadow(4.dp, io.github.pwpp08.notes.ui.theme.NotesShapes.chip)
                        .background(colors.surface, io.github.pwpp08.notes.ui.theme.NotesShapes.chip)
                        .border(1.dp, colors.line, io.github.pwpp08.notes.ui.theme.NotesShapes.chip)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    io.github.pwpp08.notes.ui.Txt(hoveredLabel, style = io.github.pwpp08.notes.ui.theme.NotesType.caption, color = colors.ink)
                }
            }

            // Rounded-rectangle close / done button at the anchor point.
            val closeSizePx = with(density) { 38.dp.toPx() }
            Box(
                Modifier
                    .offset { IntOffset((cx - closeSizePx / 2f).roundToInt(), (cy - closeSizePx / 2f).roundToInt()) }
                    .graphicsLayer { scaleX = enter; scaleY = enter; alpha = enter }
                    .size(38.dp)
                    .shadow(4.dp, WheelButtonShape)
                    .clip(WheelButtonShape)
                    .background(if (editing) activeFill else colors.surface)
                    .border(if (editing) 1.5.dp else 1.dp, if (editing) activeRing else colors.line, WheelButtonShape)
                    .clickable(role = Role.Button) {
                        if (editing) {
                            editing = false
                            draggingTool = null
                            dragPos = null
                        } else {
                            onDismiss()
                        }
                    }
                    .semantics { contentDescription = if (editing) tr("Done") else tr("Cancel") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (editing) R.drawable.ic_check else R.drawable.ic_x, tint = if (editing) iconActive else colors.ink2, size = 16.dp)
            }

            // Main arc buttons with rounded-rectangle silhouette and live long-press drag reorder.
            val btnSizePx = with(density) { 40.dp.toPx() }
            slots.forEachIndexed { i, tool ->
                val rad = Math.toRadians(arcAngleDeg(i, slots.size, arcStartDeg, arcEndDeg).toDouble())
                val baseIx = cx + cos(rad).toFloat() * mainRadiusPx * enter - btnSizePx / 2f
                val baseIy = cy + sin(rad).toFloat() * mainRadiusPx * enter - btnSizePx / 2f
                val isDragged = draggingTool == tool
                val ix = if (isDragged && dragPos != null) dragPos!!.x - btnSizePx / 2f else baseIx
                val iy = if (isDragged && dragPos != null) dragPos!!.y - btnSizePx / 2f else baseIy
                val active = !editing && highlighted == i
                val scale by animateFloatAsState(
                    if (isDragged) 1.18f else if (active) 1.12f else 1f,
                    animationSpec = tween(90),
                    label = "wheelBtnScale",
                )
                val penColor = when (tool) {
                    WheelTool.Pen1 -> tools.pens.getOrNull(0)?.color
                    WheelTool.Pen2 -> tools.pens.getOrNull(1)?.color
                    WheelTool.Pen3 -> tools.pens.getOrNull(2)?.color
                    else -> null
                }
                val tint = when {
                    penColor != null && penColor != io.github.pwpp08.notes.data.StrokeRow.AUTO -> Color(penColor).copy(alpha = 1f)
                    active || isDragged -> iconActive
                    else -> iconIdle
                }
                Box(
                    Modifier
                        .offset { IntOffset(ix.roundToInt(), iy.roundToInt()) }
                        .graphicsLayer { scaleX = scale * enter; scaleY = scale * enter; alpha = enter }
                        .size(40.dp)
                        .shadow(if (isDragged) 6.dp else 0.dp, WheelButtonShape)
                        .clip(WheelButtonShape)
                        .background(if (active || isDragged) activeFill else if (editing) colors.surface else Color.Transparent)
                        .border(
                            width = if (active || isDragged) 1.5.dp else if (editing) 1.dp else 0.dp,
                            color = if (active || isDragged) activeRing else if (editing) colors.line else Color.Transparent,
                            shape = WheelButtonShape,
                        )
                        .then(
                            if (onReorder != null) Modifier.pointerInput(tool) {
                                var pointer = Offset.Zero
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { start ->
                                        editing = true
                                        draggingTool = tool
                                        val idx = currentSlots.indexOf(tool).coerceAtLeast(0)
                                        val startRad = Math.toRadians(arcAngleDeg(idx, currentSlots.size, currentStart, currentEnd).toDouble())
                                        val bx = currentCx + cos(startRad).toFloat() * mainRadiusPx - btnSizePx / 2f
                                        val by = currentCy + sin(startRad).toFloat() * mainRadiusPx - btnSizePx / 2f
                                        pointer = Offset(bx + start.x, by + start.y)
                                        dragPos = pointer
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        pointer += amount
                                        dragPos = pointer
                                        val target = slotIndexAtAngle(
                                            currentCx, currentCy, pointer.x, pointer.y,
                                            currentSlots.size, currentStart, currentEnd,
                                        )
                                        val list = currentSlots
                                        val from = list.indexOf(tool)
                                        if (from >= 0 && from != target) {
                                            currentReorder?.invoke(ToolWheelSlots(list).moveTo(tool, target))
                                        }
                                    },
                                    onDragEnd = {
                                        draggingTool = null
                                        dragPos = null
                                    },
                                    onDragCancel = {
                                        draggingTool = null
                                        dragPos = null
                                    },
                                )
                            } else Modifier,
                        )
                        .clickable(enabled = !editing, role = Role.Button) { onPick(tool) }
                        .semantics {
                            contentDescription = tool.label
                            selected = active || isDragged
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(tool.icon(), tint = tint, size = 18.dp)
                }
            }

            // Secondary outer curved sub-options arc.
            if (subRange != null && subEnter > 0.05f) {
                val subBtnPx = with(density) { 36.dp.toPx() }
                val r = mainRadiusPx + (subRadiusPx - mainRadiusPx) * subEnter
                subOptions.forEachIndexed { j, opt ->
                    val deg = arcAngleDeg(j, subOptions.size, subRange.first, subRange.second)
                    val rad = Math.toRadians(deg.toDouble())
                    val sx = cx + cos(rad).toFloat() * r - subBtnPx / 2f
                    val sy = cy + sin(rad).toFloat() * r - subBtnPx / 2f
                    val active = highlightedSub == j
                    val scale by animateFloatAsState(if (active) 1.14f else 1f, animationSpec = tween(90), label = "subBtnScale")
                    val subShape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier
                            .offset { IntOffset(sx.roundToInt(), sy.roundToInt()) }
                            .graphicsLayer { scaleX = scale * subEnter; scaleY = scale * subEnter; alpha = subEnter }
                            .size(36.dp)
                            .clip(subShape)
                            .background(if (active || opt.selected) activeFill else Color.Transparent)
                            .border(if (active) 1.5.dp else 0.dp, if (active) activeRing else Color.Transparent, subShape)
                            .clickable(role = Role.Button) { onPickSub(opt) }
                            .semantics {
                                contentDescription = opt.label
                                selected = active || opt.selected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            opt.colorSwatch != null -> {
                                val swatch = if (opt.colorSwatch == io.github.pwpp08.notes.data.StrokeRow.AUTO) colors.ink else Color(opt.colorSwatch).copy(alpha = 1f)
                                val swatchShape = RoundedCornerShape(6.dp)
                                Box(
                                    Modifier.size(if (opt.selected) 20.dp else 16.dp)
                                        .clip(swatchShape)
                                        .background(swatch)
                                        .border(if (opt.selected) 2.dp else 1.dp, if (opt.selected) activeRing else colors.line, swatchShape),
                                )
                            }
                            opt.circleDp != null -> {
                                Box(Modifier.size(opt.circleDp.dp).border(1.5.dp, if (active || opt.selected) iconActive else iconIdle, CircleShape))
                            }
                            opt.icon != null -> {
                                // As large as on the main arc: smaller, its lines get thinner and look fainter.
                                Icon(opt.icon, tint = if (active || opt.selected) iconActive else iconIdle, size = 18.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
