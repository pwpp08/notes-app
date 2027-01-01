package io.github.pwpp08.notes.ui.draw

import androidx.ink.brush.Brush
import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.ui.page.GRAIN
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
    Paintbrush("brush", english("Brush"), 14f, 3f..60f),
    Watercolor("watercolor", english("Watercolor"), 36f, 10f..96f),
    Crayon("crayon", english("Crayon"), 16f, 6f..48f),
    Marker("marker", english("Marker"), 24f, 8f..72f),
    Eraser("eraser", english("Eraser"), 32f, 6f..120f);

    val label get() = tr(said)

    companion object {
        /** A tool of a newer version draws as the ordinary pen. */
        fun of(key: String) = entries.find { it.key == key } ?: Pen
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
        DrawTool.Paintbrush -> pen(Look.Brush)
        DrawTool.Marker -> brush(StrokeKind.Highlighter, see(color, 0.45f), size, color)
        DrawTool.Calligraphy -> own(calligraphy, color)
        DrawTool.Crayon -> own(crayon, color)
        DrawTool.Watercolor -> own(watercolor, see(color, 0.22f))
        DrawTool.Eraser -> own(watercolor, color)
    }
}
