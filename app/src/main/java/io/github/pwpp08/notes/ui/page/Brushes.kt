package io.github.pwpp08.notes.ui.page

import androidx.ink.brush.Brush
import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushPaint.TextureLayer
import androidx.ink.brush.BrushTip
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow

/*
 * What every pen draws like. Saved ink holds only where the pen went and how hard it pressed, and
 * is shaped anew by these each time, so changing any of them changes all old notes.
 */

/** How finely ink is shaped, in page units. Fine enough to stay smooth at eight times life size. */
private const val EPSILON = 0.05f

/** For [Mark.fine], which is only made of ink looked at from closer than that. */
const val FINE = 0.0125f

/** The name under which the renderer is asked for the pencil's grain, see [Grain]. */
const val GRAIN = "pencil"

/** And for the clouds of watercolor in the drawing suite. */
const val WASH = "wash"

/** The side of one tile of the pencil's grain, in page units. */
private const val GRAIN_SIZE = 64f

/** What the pen reports, spread over a range. */
private fun follow(target: TargetNode.Target, from: Float, to: Float, source: SourceNode.Source, start: Float = 0f, end: Float = 1f): BrushBehavior {
    val reported = SourceNode(source, sourceValueRangeStart = start, sourceValueRangeEnd = end, sourceOutOfRangeBehavior = OutOfRange.CLAMP)
    // Just enough smoothing to hide the sensor's steps without lagging behind the hand.
    val smooth = DampingNode(dampOver = ProgressDomain.TIME_IN_SECONDS, strength = 0.04f, input = reported)
    return BrushBehavior(terminalNode = TargetNode(target, targetModifierRangeStart = from, targetModifierRangeEnd = to, input = smooth))
}

/** From how thick at the lightest touch to how thick when pressed hard. Ink without pressure, such as a finger's, is as thick as chosen. */
private fun pressure(light: Float, hard: Float) = follow(TargetNode.Target.SIZE_MULTIPLIER, light, hard, SourceNode.Source.NORMALIZED_PRESSURE)

private fun round(vararg behaviors: BrushBehavior) =
    BrushTip(scaleX = 1f, scaleY = 1f, cornerRounding = 1f, behaviors = behaviors.toList())

/**
 * Our own pen, because the stock one shows pressure only near the top of the range. Half as
 * thick at the lightest touch, as thick as chosen at ordinary pressure, and 1.6 times when
 * pressed hard.
 */
private val penFamily by lazy { BrushFamily(tip = round(pressure(0.5f, 1.6f)), paint = BrushPaint()) }

// By version, so that a library update never changes old notes.
private val highlighterFamily by lazy { StockBrushes.highlighter(version = StockBrushes.HighlighterVersion.V1) }

/** A nib with a flat end held at a slant, so lines swell by where they go and not only by pressure. */
private val fountainFamily by lazy {
    BrushFamily(
        tip = BrushTip(scaleX = 1f, scaleY = 0.35f, cornerRounding = 1f, rotationDegrees = 45f, behaviors = listOf(pressure(0.6f, 1.5f))),
        paint = BrushPaint(),
    )
}

/** Twice as thick is the most, see [widest]. */
private val brushFamily by lazy { BrushFamily(tip = round(pressure(0.2f, 2f)), paint = BrushPaint()) }

private val dashedFamily by lazy { StockBrushes.dashedLine(StockBrushes.DashedLineVersion.V1) }

/** Round dots, with their middles two sizes apart. */
private val dottedFamily by lazy {
    BrushFamily(tip = BrushTip(scaleX = 1f, scaleY = 1f, cornerRounding = 1f, particleGapDistanceScale = 2f), paint = BrushPaint())
}

/** Pressing makes it darker rather than wider, and leaning it far over makes it broad. */
private val pencilFamily by lazy {
    BrushFamily(
        tip = round(
            follow(TargetNode.Target.OPACITY_MULTIPLIER, 0.35f, 1.3f, SourceNode.Source.NORMALIZED_PRESSURE),
            // Upright is 0 and flat on the paper 1.57. A hand that writes holds it at 0.5 to 0.8.
            follow(TargetNode.Target.SIZE_MULTIPLIER, 1f, LEANING, SourceNode.Source.TILT_IN_RADIANS, start = 0.85f, end = 1.25f),
        ),
        paint = BrushPaint(
            textureLayers = listOf(
                BrushPaint.TilingTexture(
                    clientTextureId = GRAIN,
                    sizeX = GRAIN_SIZE,
                    sizeY = GRAIN_SIZE,
                    // Only how see-through the grain is counts. The color is the pencil's.
                    blendMode = TextureLayer.BlendMode.DST_IN,
                ),
            ),
        ),
    )
}

/** How many times thicker than chosen a pencil draws when it lies almost flat. */
private const val LEANING = 6f

/** How many times thicker than chosen this can get. */
val Look?.widest get() = if (this == Look.Pencil) LEANING else 2f

private fun familyOf(kind: StrokeKind, look: Look?) = when {
    kind != StrokeKind.Pen -> highlighterFamily
    else -> when (look) {
        null -> penFamily
        Look.Fountain -> fountainFamily
        Look.Brush -> brushFamily
        Look.Pencil -> pencilFamily
        Look.Dashed -> dashedFamily
        Look.Dotted -> dottedFamily
    }
}

fun brush(kind: StrokeKind, color: Int, size: Float, ink: Int, epsilon: Float = EPSILON, look: Look? = null): Brush = Brush.createWithColorIntArgb(
    familyOf(kind, look),
    if (color == StrokeRow.AUTO) ink else color,
    size,
    // Tiny strokes, made while zoomed far in, need finer edges. The thinnest pen, 1.5, does not.
    minOf(epsilon, size / 30),
)
