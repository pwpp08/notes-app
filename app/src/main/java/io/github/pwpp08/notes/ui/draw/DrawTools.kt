package io.github.pwpp08.notes.ui.draw

import androidx.ink.brush.Brush
import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.ui.page.GRAIN
import io.github.pwpp08.notes.ui.page.WASH
import io.github.pwpp08.notes.ui.page.brush
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

/**
 * What one can draw with. Saved by [key]. As with the pens of the page, a drawing is shaped anew
 * each time it is opened, so what a tool draws must not change once people have it.
 * [sizes] are the thinnest and thickest, in units of the drawing, and [size] is where it starts.
 */
enum class DrawTool(val key: String, private val said: String, val size: Float, val sizes: ClosedFloatingPointRange<Float>) {
    Pencil("pencil", english("Pencil"), 5f, 1.5f..24f),
    Pen("pen", english("Pen"), 4f, 1f..24f),
    Fountain("fountain", english("Fountain"), 6f, 2f..32f),
    Calligraphy("calligraphy", english("Calligraphy"), 14f, 4f..48f),
    Paintbrush("brush2", english("Brush"), 14f, 3f..60f),
    Watercolor("watercolor2", english("Watercolor"), 36f, 10f..96f),
    Crayon("crayon2", english("Crayon"), 16f, 6f..48f),
    Marker("marker2", english("Marker"), 24f, 8f..72f),
    Eraser("eraser", english("Eraser"), 32f, 6f..120f);

    val label get() = tr(said)

    companion object {
        /** Also finds a tool by the key it had before its brush changed. A tool of a newer version draws as the ordinary pen. */
        fun of(key: String) = entries.find { it.key == key || it.key == "${key}2" } ?: Pen
    }
}

private fun pressure(target: TargetNode.Target, from: Float, to: Float): BrushBehavior {
    val reported = SourceNode(SourceNode.Source.NORMALIZED_PRESSURE, 0f, 1f, OutOfRange.CLAMP)
    val smooth = DampingNode(dampOver = ProgressDomain.TIME_IN_SECONDS, strength = 0.04f, input = reported)
    return BrushBehavior(terminalNode = TargetNode(target, from, to, smooth))
}

/** A flat nib that is held at a slant. */
private val calligraphy by lazy {
    BrushFamily(
        tip = BrushTip(scaleX = 1f, scaleY = 0.12f, cornerRounding = 0.2f, rotationDegrees = 45f, behaviors = listOf(pressure(TargetNode.Target.SIZE_MULTIPLIER, 0.8f, 1.2f))),
        paint = BrushPaint(),
    )
}

/** Wax that catches on the high spots of the paper: the pencil's grain, three times as coarse. */
private val crayon by lazy {
    BrushFamily(
        tip = BrushTip(
            scaleX = 1f, scaleY = 1f, cornerRounding = 0.8f,
            behaviors = listOf(pressure(TargetNode.Target.SIZE_MULTIPLIER, 0.8f, 1.2f), pressure(TargetNode.Target.OPACITY_MULTIPLIER, 0.7f, 1.4f)),
        ),
        paint = BrushPaint(
            textureLayers = listOf(
                BrushPaint.TilingTexture(clientTextureId = GRAIN, sizeX = 192f, sizeY = 192f, blendMode = BrushPaint.TextureLayer.BlendMode.DST_IN),
            ),
        ),
    )
}

/** A wet, wide brush. It is see-through, so strokes build up on each other. */
private val watercolor by lazy {
    BrushFamily(tip = BrushTip(scaleX = 1f, scaleY = 1f, cornerRounding = 1f, behaviors = listOf(pressure(TargetNode.Target.SIZE_MULTIPLIER, 0.5f, 1.4f))), paint = BrushPaint())
}

private fun speed(from: Float, to: Float): BrushBehavior {
    val reported = SourceNode(SourceNode.Source.SPEED_IN_MULTIPLES_OF_BRUSH_SIZE_PER_SECOND, 5f, 60f, OutOfRange.CLAMP)
    val smooth = DampingNode(dampOver = ProgressDomain.TIME_IN_SECONDS, strength = 0.08f, input = reported)
    return BrushBehavior(terminalNode = TargetNode(TargetNode.Target.SIZE_MULTIPLIER, from, to, smooth))
}

/** Thin where the stroke starts or ends, over so many brush sizes. */
private fun taper(source: SourceNode.Source, over: Float, tip: Float) =
    BrushBehavior(terminalNode = TargetNode(TargetNode.Target.SIZE_MULTIPLIER, tip, 1f, SourceNode(source, 0f, over, OutOfRange.CLAMP)))

/** A soft hair brush: it swells under pressure, thins when swept quickly and ends in points. */
private val hair by lazy {
    BrushFamily(
        tip = BrushTip(
            scaleX = 1f, scaleY = 1f, cornerRounding = 1f,
            behaviors = listOf(
                pressure(TargetNode.Target.SIZE_MULTIPLIER, 0.25f, 1.8f),
                speed(1f, 0.65f),
                taper(SourceNode.Source.DISTANCE_TRAVELED_IN_MULTIPLES_OF_BRUSH_SIZE, 2f, 0.3f),
                taper(SourceNode.Source.DISTANCE_REMAINING_IN_MULTIPLES_OF_BRUSH_SIZE, 2.5f, 0.15f),
            ),
        ),
        paint = BrushPaint(),
    )
}

private fun textured(id: String, side: Float) =
    BrushPaint.TilingTexture(clientTextureId = id, sizeX = side, sizeY = side, blendMode = BrushPaint.TextureLayer.BlendMode.DST_IN)

/** Paint thinned with water: uneven, as pigment settles, and see-through, so strokes build up. */
private val wash by lazy {
    BrushFamily(
        tip = BrushTip(
            scaleX = 1f, scaleY = 1f, cornerRounding = 1f,
            behaviors = listOf(pressure(TargetNode.Target.SIZE_MULTIPLIER, 0.5f, 1.4f), pressure(TargetNode.Target.OPACITY_MULTIPLIER, 0.6f, 1.6f)),
        ),
        paint = BrushPaint(textureLayers = listOf(textured(WASH, 220f))),
    )
}

/** As [crayon], with finer grain, which reads as wax and not as noise. */
private val wax by lazy {
    BrushFamily(
        tip = BrushTip(
            scaleX = 1f, scaleY = 1f, cornerRounding = 0.9f,
            behaviors = listOf(pressure(TargetNode.Target.SIZE_MULTIPLIER, 0.8f, 1.2f), pressure(TargetNode.Target.OPACITY_MULTIPLIER, 0.8f, 1.6f)),
        ),
        paint = BrushPaint(textureLayers = listOf(textured(GRAIN, 110f))),
    )
}

/** The slanted flat end of a marker, which does not grow darker where one stroke crosses itself. */
private val chisel by lazy {
    BrushFamily(
        tip = BrushTip(scaleX = 0.4f, scaleY = 1f, cornerRounding = 0.15f, rotationDegrees = 25f),
        paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD),
    )
}

private fun see(color: Int, share: Float) = (color and 0xFFFFFF) or ((share * 255).toInt() shl 24)

private const val EPSILON = 0.05f

/** [color] is solid. The eraser takes only the shape from its brush. */
fun DrawTool.brush(color: Int, size: Float): Brush {
    fun pen(look: Look?) = brush(StrokeKind.Pen, color, size, color, look = look)
    fun own(family: BrushFamily, ink: Int) = Brush.createWithColorIntArgb(family, ink, size, EPSILON)
    return when (this) {
        DrawTool.Pencil -> pen(Look.Pencil)
        DrawTool.Pen -> pen(null)
        DrawTool.Fountain -> pen(Look.Fountain)
        DrawTool.Paintbrush -> own(hair, color)
        DrawTool.Marker -> own(chisel, see(color, 0.6f))
        DrawTool.Calligraphy -> own(calligraphy, color)
        DrawTool.Crayon -> own(wax, color)
        DrawTool.Watercolor -> own(wash, see(color, 0.38f))
        DrawTool.Eraser -> own(watercolor, color)
    }
}

/** The brush a saved line was drawn with, which is not always what its tool draws with now. */
fun brushOf(key: String, color: Int, size: Float): Brush {
    fun own(family: BrushFamily, ink: Int) = Brush.createWithColorIntArgb(family, ink, size, EPSILON)
    return when (key) {
        "brush" -> brush(StrokeKind.Pen, color, size, color, look = Look.Brush)
        "marker" -> brush(StrokeKind.Highlighter, see(color, 0.45f), size, color)
        "crayon" -> own(crayon, color)
        "watercolor" -> own(watercolor, see(color, 0.22f))
        else -> DrawTool.of(key).brush(color, size)
    }
}
