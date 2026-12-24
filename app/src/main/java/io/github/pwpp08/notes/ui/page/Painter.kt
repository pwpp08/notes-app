package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import kotlin.math.ceil

class PaperColors(
    val desk: Int, val paper: Int, val line: Int, val dot: Int, val accent: Int, val handle: Int,
    val label: Int, val onLabel: Int,
)

/** Draws paper, what is placed on it and finished ink, for the open page and for its thumbnail alike. */
class Painter(private val dp: Float, private val items: ItemPainter? = null, private val font: Typeface? = null) {
    private val renderer = CanvasStrokeRenderer.create()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = font
    }

    // Not "matrix": inside withSave that would mean the canvas's own.
    private val toScreen = Matrix()

    /** One page of a notebook with everything on it, cut off at the paper's edge. */
    fun page(
        canvas: Canvas, leaf: Leaf, placed: List<PlacedItem>, marks: List<Mark>, v: Viewport, colors: PaperColors,
        skip: Set<String> = emptySet(),
    ) {
        val s = v.toScreen(leaf.bounds)
        sheet(canvas, leaf, v, colors)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            items(this, leaf, placed, v, colors, skip)
            for (m in marks) {
                if (m.row.pageId == leaf.page.id && m.row.id !in skip) stroke(this, m, m.at, v)
            }
        }
    }

    /** What is placed on one page, lowest first. */
    fun items(canvas: Canvas, leaf: Leaf, placed: List<PlacedItem>, v: Viewport, colors: PaperColors, skip: Set<String> = emptySet()) {
        for (i in placed) if (i.pageId == leaf.page.id && i.id !in skip) items?.draw(canvas, i, leaf.boundsOf(i), v, colors)
    }

    /** What lies under everything placed or drawn on a page. The open page draws this anew each time and keeps the rest in an [InkCache]. */
    fun sheet(canvas: Canvas, leaf: Leaf, v: Viewport, colors: PaperColors) {
        val s = v.toScreen(leaf.bounds)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            drawColor(colors.paper)
            pattern(this, leaf.page.paper ?: Paper.Grid, v, s, colors)
        }
    }

    fun stroke(canvas: Canvas, mark: Mark, at: Affine, v: Viewport, fine: Boolean = false) {
        // Far out on a canvas the two halves of the shift are huge and nearly cancel, too much so for floats.
        val x = at.c.toDouble() * v.scale + v.x
        val y = at.f.toDouble() * v.scale + v.y
        toScreen.setValues(floatArrayOf(at.a * v.scale, at.b * v.scale, x.toFloat(), at.d * v.scale, at.e * v.scale, y.toFloat(), 0f, 0f, 1f))
        canvas.withMatrix(toScreen) { renderer.draw(canvas, mark.shape(fine), toScreen) }
    }

    /** The print of a canvas, which has no edges. Closing in, new dots appear halfway between the old. */
    fun endless(canvas: Canvas, paper: Paper, v: Viewport, colors: PaperColors) {
        val apart = if (paper == Paper.Lines) 32 else 24
        var step = apart * v.scale.toDouble()
        while (step < apart * dp / 2) step *= 2
        while (step >= apart * dp) step /= 2
        val near = ((step / (apart * dp) - 0.75) * 4).coerceAtLeast(0.0)
        if (near > 0) print(canvas, paper, v, step, colors, near)
        print(canvas, paper, v, step * 2, colors, 1.0)
    }

    private fun print(canvas: Canvas, paper: Paper, v: Viewport, step: Double, colors: PaperColors, strength: Double) {
        val color = if (paper == Paper.Grid) colors.line else colors.dot
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val x0 = v.x.toDouble().mod(step)
        val y0 = v.y.toDouble().mod(step)
        paint.color = color
        paint.alpha = (255 * strength).toInt()
        paint.strokeWidth = dp
        if (paper == Paper.Dots) dotted(canvas, Bounds(0f, 0f, width, height), x0.toFloat(), y0.toFloat(), step.toFloat(), dp, color)
        if (paper == Paper.Grid || paper == Paper.Lines) for (i in 0..((height - y0) / step).toInt()) (y0 + i * step).toFloat().let { canvas.drawLine(0f, it, width, it, paint) }
        if (paper == Paper.Grid) for (i in 0..((width - x0) / step).toInt()) (x0 + i * step).toFloat().let { canvas.drawLine(it, 0f, it, height, paint) }
        paint.alpha = 255
    }

    /** One dot in the middle of a square, by the square's size and the dot's. Repeated over the page it draws faster than thousands of dots. */
    private val tiles = HashMap<Triple<Int, Float, Int>, BitmapShader>()

    private fun dotted(canvas: Canvas, area: Bounds, x: Float, y: Float, step: Float, radius: Float, color: Int) {
        val size = ceil(step).toInt()
        val shader = tiles.getOrPut(Triple(size, radius, color)) {
            if (tiles.size > 8) tiles.clear()
            val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            Canvas(tile).drawCircle(size / 2f, size / 2f, radius, Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color })
            BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        shader.setLocalMatrix(Matrix().apply {
            setScale(step / size, step / size)
            postTranslate(x - step / 2, y - step / 2)
        })
        tiled.shader = shader
        tiled.alpha = paint.alpha
        canvas.drawRect(area.left, area.top, area.right, area.bottom, tiled)
    }

    private val tiled = Paint(Paint.FILTER_BITMAP_FLAG)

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

    private fun first(start: Float, step: Float) = start + step * maxOf(1f, ceil(-start / step))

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
        paint.color = color
        dotted(canvas, s.copy(left = s.left + step / 2, top = s.top + step / 2), s.left.mod(step), s.top.mod(step), step, dp.coerceAtMost(v.scale), color)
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
