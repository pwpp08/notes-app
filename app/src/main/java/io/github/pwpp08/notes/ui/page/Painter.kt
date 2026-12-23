package io.github.pwpp08.notes.ui.page

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.StrokeKind

class PaperColors(
    val desk: Int, val paper: Int, val line: Int, val dot: Int, val accent: Int, val handle: Int,
    val label: Int, val onLabel: Int,
)

/** Draws the pages of the document's PDF, whole, [on] this part of the screen. */
interface Backdrop {
    fun draw(canvas: Canvas, page: Int, on: Bounds, night: Boolean)
}

/** Draws paper and finished ink, for the open page and for its thumbnail alike. */
class Painter(private val dp: Float, private val font: Typeface? = null) {
    /** The pages of the PDF that is written on, if there is one. */
    var pdf: Backdrop? = null

    private val renderer = CanvasStrokeRenderer.create()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = font
    }

    private val through = Paint()

    // Not "matrix": inside withSave that would mean the canvas's own.
    private val toScreen = Matrix()

    /** One page of a notebook with its ink, cut off at the paper's edge. */
    fun page(canvas: Canvas, leaf: Leaf, marks: List<Mark>, v: Viewport, colors: PaperColors, skip: Set<String> = emptySet()) {
        val s = v.toScreen(leaf.bounds)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            drawColor(colors.paper)
            val pdfPage = leaf.page.pdfPage
            if (pdfPage == null) {
                pattern(this, leaf.page.paper ?: Paper.Grid, v, s, colors)
                for (m in marks) {
                    if (m.row.pageId == leaf.page.id && m.row.id !in skip) stroke(this, m, m.at, v)
                }
            } else {
                val night = ColorUtils.calculateLuminance(colors.paper) < 0.5
                pdf?.draw(this, pdfPage, v.toScreen(leaf.printed), night)
                val own = marks.filter { it.row.pageId == leaf.page.id && it.row.id !in skip }
                val (over, under) = own.partition { it.row.kind == StrokeKind.Pen }
                if (under.isNotEmpty()) {
                    // As if the highlighter lay under the print, so that words stay fully black.
                    through.blendMode = if (night) BlendMode.SCREEN else BlendMode.MULTIPLY
                    val layer = saveLayer(maxOf(s.left, 0f), maxOf(s.top, 0f), minOf(s.right, width.toFloat()), minOf(s.bottom, height.toFloat()), through)
                    for (m in under) stroke(this, m, m.at, v)
                    restoreToCount(layer)
                }
                for (m in over) stroke(this, m, m.at, v)
            }
        }
    }

    fun stroke(canvas: Canvas, mark: Mark, at: Affine, v: Viewport) {
        toScreen.setValues(floatArrayOf(at.a, at.b, at.c, at.d, at.e, at.f, 0f, 0f, 1f))
        toScreen.postScale(v.scale, v.scale)
        toScreen.postTranslate(v.x, v.y)
        canvas.withMatrix(toScreen) { renderer.draw(canvas, mark.stroke, toScreen) }
    }

    /** The paper's print inside [s], which is on the screen and starts where the paper does. */
    fun pattern(canvas: Canvas, paper: Paper, v: Viewport, s: Bounds, colors: PaperColors) {
        when (paper) {
            Paper.Blank -> Unit
            Paper.Grid -> {
                rows(canvas, v, s, 24f, colors.line)
                columns(canvas, v, s, 24f, colors.line)
            }
            Paper.Lines -> rows(canvas, v, s, 32f, colors.dot)
            Paper.Dots -> dots(canvas, v, s, colors.dot)
        }
    }

    /** Lines or dots this far apart on the page; doubled when zoomed out, so they never crowd. */
    private fun step(v: Viewport, apart: Float): Float {
        var step = apart
        while (step * v.scale < 12 * dp.coerceAtMost(v.scale * 3)) step *= 2
        return step * v.scale
    }

    private fun first(start: Float, step: Float) = start + step * maxOf(1f, kotlin.math.ceil(-start / step))

    private fun rows(canvas: Canvas, v: Viewport, s: Bounds, apart: Float, color: Int) {
        paint.color = color
        paint.strokeWidth = dp.coerceAtMost(v.scale)
        val step = step(v, apart)
        var y = first(s.top, step)
        while (y < minOf(s.bottom, canvas.height.toFloat())) {
            canvas.drawLine(maxOf(s.left, 0f), y, minOf(s.right, canvas.width.toFloat()), y, paint)
            y += step
        }
    }

    private fun columns(canvas: Canvas, v: Viewport, s: Bounds, apart: Float, color: Int) {
        paint.color = color
        paint.strokeWidth = dp.coerceAtMost(v.scale)
        val step = step(v, apart)
        var x = first(s.left, step)
        while (x < minOf(s.right, canvas.width.toFloat())) {
            canvas.drawLine(x, maxOf(s.top, 0f), x, minOf(s.bottom, canvas.height.toFloat()), paint)
            x += step
        }
    }

    private fun dots(canvas: Canvas, v: Viewport, s: Bounds, color: Int) {
        val step = step(v, 24f)
        val points = ArrayList<Float>()
        var y = first(s.top, step)
        while (y < minOf(s.bottom, canvas.height.toFloat())) {
            var x = first(s.left, step)
            while (x < minOf(s.right, canvas.width.toFloat())) {
                points += x
                points += y
                x += step
            }
            y += step
        }
        paint.color = color
        paint.strokeWidth = 2 * dp.coerceAtMost(v.scale)
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawPoints(points.toFloatArray(), paint)
    }

    /** The page number, in the gap below its page. */
    fun number(canvas: Canvas, leaf: Leaf, v: Viewport, colors: PaperColors) {
        val x = v.x + leaf.bounds.centerX * v.scale
        val y = v.y + (leaf.bounds.bottom + SHEET_GAP / 2) * v.scale
        val high = (SHEET_GAP * 0.3f * v.scale).coerceAtMost(11 * dp)
        paint.color = colors.label
        canvas.drawRoundRect(x - 1.8f * high, y - high, x + 1.8f * high, y + high, high, high, paint)
        text.color = colors.onLabel
        text.textSize = high * 1.2f
        canvas.drawText("${leaf.index + 1}", x, y - (text.ascent() + text.descent()) / 2, text)
    }
}
