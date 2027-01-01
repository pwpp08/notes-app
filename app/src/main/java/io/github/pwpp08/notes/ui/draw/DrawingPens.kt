package io.github.pwpp08.notes.ui.draw

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

private val Barrel = Color(0xFFE4E4E8)
private val Edge = Color(0xFF8A8A92)
private val Wood = Color(0xFFE8C9A0)
private val Metal = Color(0xFFB9BCC4)
private val Dark = Color(0xFF34343A)

/** Every tool as a picture of itself standing upright, its tip in the color in hand. */
@Composable
internal fun PenPicture(tool: DrawTool, color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    // Drawn on a grid of 32 by 72.
    val u = minOf(size.width / 32f, size.height / 72f)
    val left = (size.width - 32 * u) / 2
    fun at(x: Float, y: Float) = Offset(left + x * u, y * u)
    fun shape(fill: Color, vararg points: Pair<Float, Float>) {
        val path = Path().apply {
            points.forEachIndexed { i, (x, y) -> at(x, y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            close()
        }
        drawPath(path, fill)
        drawPath(path, Edge, style = Stroke(0.6f * u))
    }
    fun box(fill: Color, x: Float, y: Float, w: Float, h: Float, round: Float = 1.5f) {
        val corner = CornerRadius(round * u)
        drawRoundRect(fill, at(x, y), Size(w * u, h * u), corner)
        drawRoundRect(Edge, at(x, y), Size(w * u, h * u), corner, style = Stroke(0.6f * u))
    }
    fun barrel(body: Color, band: Color, top: Float) {
        box(body, 8f, top, 16f, 76f - top)
        box(band, 8f, top + 10, 16f, 6f, 0f)
    }
    when (tool) {
        DrawTool.Pencil -> {
            barrel(Dark, color, 30f)
            shape(Wood, 8f to 30f, 16f to 8f, 24f to 30f)
            shape(color, 13f to 16f, 16f to 8f, 19f to 16f)
        }
        DrawTool.Pen -> {
            barrel(Barrel, color, 30f)
            shape(Metal, 9f to 30f, 14f to 14f, 18f to 14f, 23f to 30f)
            box(color, 14.6f, 7f, 2.8f, 8f, 1.4f)
        }
        DrawTool.Fountain -> {
            barrel(Dark, color, 32f)
            shape(Metal, 10f to 32f, 10f to 24f, 16f to 7f, 22f to 24f, 22f to 32f)
            drawLine(Dark, at(16f, 9f), at(16f, 23f), 0.9f * u, StrokeCap.Round)
            drawCircle(color, 2.2f * u, at(16f, 24f))
        }
        DrawTool.Calligraphy -> {
            barrel(Barrel, color, 30f)
            shape(Dark, 10f to 30f, 11f to 16f, 21f to 16f, 22f to 30f)
            shape(color, 11f to 16f, 11f to 13f, 21f to 6f, 21f to 16f)
        }
        DrawTool.Paintbrush -> {
            barrel(Barrel, color, 36f)
            box(Metal, 10f, 28f, 12f, 9f)
            val tip = Path().apply {
                val from = at(11f, 28f)
                moveTo(from.x, from.y)
                cubicTo(at(9f, 20f).x, at(9f, 20f).y, at(15f, 14f).x, at(15f, 14f).y, at(16f, 5f).x, at(16f, 5f).y)
                cubicTo(at(17f, 14f).x, at(17f, 14f).y, at(23f, 20f).x, at(23f, 20f).y, at(21f, 28f).x, at(21f, 28f).y)
                close()
            }
            drawPath(tip, color)
            drawPath(tip, Edge, style = Stroke(0.6f * u))
        }
        DrawTool.Watercolor -> {
            barrel(Barrel, color, 38f)
            box(Metal, 7f, 27f, 18f, 12f)
            box(color.copy(alpha = 0.55f), 7.5f, 11f, 17f, 16f, 7f)
            drawCircle(color, 3f * u, at(16f, 15f))
        }
        DrawTool.Crayon -> {
            box(color, 7f, 24f, 18f, 52f)
            box(Barrel, 7f, 34f, 18f, 28f, 0f)
            drawLine(color, at(8f, 39f), at(24f, 39f), 2f * u)
            drawLine(color, at(8f, 57f), at(24f, 57f), 2f * u)
            shape(color, 8.5f to 24f, 13f to 9f, 19f to 9f, 23.5f to 24f)
        }
        DrawTool.Marker -> {
            barrel(color, Barrel, 30f)
            box(Dark, 9f, 20f, 14f, 10f)
            shape(color, 11f to 20f, 11f to 10f, 21f to 6f, 21f to 20f)
        }
        DrawTool.Eraser -> eraser(u, ::at, ::box)
    }
}

private fun DrawScope.eraser(u: Float, at: (Float, Float) -> Offset, box: (Color, Float, Float, Float, Float, Float) -> Unit) {
    box(Color(0xFFF2A0AC), 7f, 14f, 18f, 24f, 6f)
    box(Barrel, 7f, 32f, 18f, 44f, 1.5f)
    drawLine(Edge, at(8f, 38f), at(24f, 38f), 1f * u)
}
