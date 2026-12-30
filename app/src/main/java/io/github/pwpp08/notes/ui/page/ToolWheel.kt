package io.github.pwpp08.notes.ui.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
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

/** Main curved arc spans the left and upper-left of the pen tip so a right-handed grip stays clear. */
internal const val WHEEL_ARC_START_DEG = 128f
internal const val WHEEL_ARC_END_DEG = 282f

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

/** Normalizes any angle in degrees into [0, 360). */
private fun normDeg(deg: Float): Float = ((deg % 360f) + 360f) % 360f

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
    val angle = normDeg(Math.toDegrees(atan2(dy, dx).toDouble()).toFloat())

    // Check outer sub-arc first when a parent tool's sub-options are currently visible.
    if (hoveredMain != null && subCount > 0 && dist in (subRadius - subHalfBand)..(subRadius + subHalfBand)) {
        val span = (subEndDeg - subStartDeg).coerceAtLeast(1f)
        val pad = if (subCount > 1) span / (subCount - 1) / 2f else 18f
        val rel = angle - subStartDeg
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
        val rel = angle - startDeg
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

/** Computes a safe center so neither the curved main arc nor its outer sub-arc clips off-screen. */
internal fun safeWheelCenter(
    raw: Offset,
    widthPx: Float,
    heightPx: Float,
    mainRadiusPx: Float,
    subRadiusPx: Float,
    bandPx: Float,
    marginPx: Float,
): Offset {
    val outer = subRadiusPx + bandPx / 2f + marginPx
    val cx = raw.x.coerceIn(outer, (widthPx - bandPx).coerceAtLeast(outer))
    val cy = raw.y.coerceIn(outer, (heightPx - (mainRadiusPx * 0.7f + bandPx)).coerceAtLeast(outer))
    return Offset(cx, cy)
}

/**
 * Curved arc toolwheel opened by holding the pen button and flicking up on the page.
 * Hovering (or sliding) over a button fans out a concentric outer arc with that tool's sub-options.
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
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(if (shown) 1f else 0.85f, animationSpec = tween(140), label = "wheelEnter")

    val subOptions = remember(highlighted, slots, tools.tool, tools.pens.toList(), tools.choices.eraserSize, tools.choices.erasesParts, tools.choices.onlyHighlighter, tools.choices.lassoRectangular, tools.choices.keepLevel) {
        highlighted?.let { slots.getOrNull(it) }?.let { subOptionsFor(it, tools, editor) }.orEmpty()
    }
    val subEnter by animateFloatAsState(if (subOptions.isNotEmpty()) 1f else 0f, animationSpec = tween(130), label = "subWheelEnter")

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
        val mainRadiusPx = with(density) { 88.dp.toPx() }
        val mainBandPx = with(density) { 46.dp.toPx() }
        val subRadiusPx = with(density) { 142.dp.toPx() }
        val subBandPx = with(density) { 42.dp.toPx() }
        val slotArcPx = with(density) { 46.dp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val safe = safeWheelCenter(center, wPx, hPx, mainRadiusPx, subRadiusPx, mainBandPx, marginPx)
        val cx = safe.x
        val cy = safe.y

        val subRange = remember(highlighted, slots.size, subOptions.size) {
            if (highlighted != null && subOptions.isNotEmpty()) {
                val parentDeg = arcAngleDeg(highlighted, slots.size)
                subArcRange(parentDeg, subOptions.size, subRadiusPx, slotArcPx)
            } else null
        }

        // Keep drag-from-flick hit-testing aligned with the clamped arc center.
        LaunchedEffect(dragPointer, cx, cy, slots.size, subOptions.size, subRange) {
            val pos = dragPointer ?: return@LaunchedEffect
            val hit = arcHitTest(
                cx = cx, cy = cy, x = pos.x, y = pos.y,
                mainRadius = mainRadiusPx, mainHalfBand = mainBandPx * 0.62f,
                subRadius = subRadiusPx, subHalfBand = subBandPx * 0.72f,
                mainCount = slots.size, hoveredMain = highlighted,
                subCount = subOptions.size,
                subStartDeg = subRange?.first ?: WHEEL_ARC_START_DEG,
                subEndDeg = subRange?.second ?: WHEEL_ARC_END_DEG,
            )
            if (hit.main != highlighted || hit.sub != highlightedSub) {
                onHover(hit.main, hit.sub)
            }
        }

        val bandColor = colors.surface.copy(alpha = 0.96f)
        val bandBorder = colors.line
        val activeFill = colors.panel
        val activeRing = colors.ink2
        val iconIdle = colors.ink2
        val iconActive = colors.ink

        // Track stylus hover directly over the overlay so hovering reveals sub-options smoothly.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(slots, highlighted, subOptions.size, cx, cy) {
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
                                        subStartDeg = subRange?.first ?: WHEEL_ARC_START_DEG,
                                        subEndDeg = subRange?.second ?: WHEEL_ARC_END_DEG,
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
            // Draw the smooth curved pill ribbon for the main arc and the secondary outer sub-arc.
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = enter }) {
                val mainR = mainRadiusPx * enter
                val mainTopLeft = Offset(cx - mainR, cy - mainR)
                val mainSize = androidx.compose.ui.geometry.Size(mainR * 2f, mainR * 2f)
                val sweep = WHEEL_ARC_END_DEG - WHEEL_ARC_START_DEG
                // Subtle outer rim + pill curve.
                drawArc(bandBorder, WHEEL_ARC_START_DEG, sweep, false, mainTopLeft, mainSize, style = Stroke(mainBandPx + 2f, cap = StrokeCap.Round))
                drawArc(bandColor, WHEEL_ARC_START_DEG, sweep, false, mainTopLeft, mainSize, style = Stroke(mainBandPx, cap = StrokeCap.Round))

                if (subRange != null && subEnter > 0.01f) {
                    val subR = (mainRadiusPx + (subRadiusPx - mainRadiusPx) * subEnter)
                    val subTopLeft = Offset(cx - subR, cy - subR)
                    val subSize = androidx.compose.ui.geometry.Size(subR * 2f, subR * 2f)
                    val subSweep = (subRange.second - subRange.first).coerceAtLeast(1f)
                    val subAlpha = subEnter
                    drawArc(
                        bandBorder.copy(alpha = bandBorder.alpha * subAlpha),
                        subRange.first, subSweep, false, subTopLeft, subSize,
                        style = Stroke(subBandPx + 2f, cap = StrokeCap.Round),
                    )
                    drawArc(
                        bandColor.copy(alpha = bandColor.alpha * subAlpha),
                        subRange.first, subSweep, false, subTopLeft, subSize,
                        style = Stroke(subBandPx, cap = StrokeCap.Round),
                    )
                }
            }

            // Small close button at the anchor point.
            val closeSizePx = with(density) { 36.dp.toPx() }
            Box(
                Modifier
                    .offset { IntOffset((cx - closeSizePx / 2f).roundToInt(), (cy - closeSizePx / 2f).roundToInt()) }
                    .graphicsLayer { scaleX = enter; scaleY = enter; alpha = enter }
                    .size(36.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(1.dp, colors.line, CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = tr("Cancel") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(R.drawable.ic_x, tint = colors.ink2, size = 16.dp)
            }

            // Main arc buttons.
            val btnSizePx = with(density) { 40.dp.toPx() }
            slots.forEachIndexed { i, tool ->
                val rad = Math.toRadians(arcAngleDeg(i, slots.size).toDouble())
                val ix = cx + cos(rad).toFloat() * mainRadiusPx * enter - btnSizePx / 2f
                val iy = cy + sin(rad).toFloat() * mainRadiusPx * enter - btnSizePx / 2f
                val active = highlighted == i
                val scale by animateFloatAsState(if (active) 1.12f else 1f, animationSpec = tween(90), label = "wheelBtnScale")
                val penColor = when (tool) {
                    WheelTool.Pen1 -> tools.pens.getOrNull(0)?.color
                    WheelTool.Pen2 -> tools.pens.getOrNull(1)?.color
                    WheelTool.Pen3 -> tools.pens.getOrNull(2)?.color
                    else -> null
                }
                val tint = when {
                    penColor != null && penColor != io.github.pwpp08.notes.data.StrokeRow.AUTO -> Color(penColor).copy(alpha = 1f)
                    active -> iconActive
                    else -> iconIdle
                }
                Box(
                    Modifier
                        .offset { IntOffset(ix.roundToInt(), iy.roundToInt()) }
                        .graphicsLayer { scaleX = scale * enter; scaleY = scale * enter; alpha = enter }
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (active) activeFill else Color.Transparent)
                        .border(if (active) 1.5.dp else 0.dp, if (active) activeRing else Color.Transparent, CircleShape)
                        .clickable(role = Role.Button) { onPick(tool) }
                        .semantics {
                            contentDescription = tool.label
                            selected = active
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
                    Box(
                        Modifier
                            .offset { IntOffset(sx.roundToInt(), sy.roundToInt()) }
                            .graphicsLayer { scaleX = scale * subEnter; scaleY = scale * subEnter; alpha = subEnter }
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (active || opt.selected) activeFill else Color.Transparent)
                            .border(if (active) 1.5.dp else 0.dp, if (active) activeRing else Color.Transparent, CircleShape)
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
                                Box(
                                    Modifier.size(if (opt.selected) 20.dp else 16.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(if (opt.selected) 2.dp else 1.dp, if (opt.selected) activeRing else colors.line, CircleShape),
                                )
                            }
                            opt.circleDp != null -> {
                                Box(Modifier.size(opt.circleDp.dp).border(1.5.dp, if (active || opt.selected) iconActive else iconIdle, CircleShape))
                            }
                            opt.icon != null -> {
                                Icon(opt.icon, tint = if (active || opt.selected) iconActive else iconIdle, size = 16.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
