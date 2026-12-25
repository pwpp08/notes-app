package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalLook
import io.github.pwpp08.notes.digital.DigitalPainter
import kotlin.math.PI
import kotlin.math.ceil

class PaperColors(
    val desk: Int, val paper: Int, val line: Int, val dot: Int, val accent: Int, val handle: Int,
    val label: Int, val onLabel: Int,
)

/** Draws the pages of the document's PDF, whole, [on] this part of the screen. */
interface Backdrop {
    fun draw(canvas: Canvas, page: Int, on: Bounds, night: Boolean)
}

/** Whether light and dark are swapped on this paper. */
val PaperColors.night get() = ColorUtils.calculateLuminance(paper) < 0.5

/** How highlighter goes over the print of a PDF: as if it lay under it, so that words stay fully black. */
val PaperColors.through get() = if (night) BlendMode.SCREEN else BlendMode.MULTIPLY

/** Draws paper, what is placed on it and finished ink, for the open page and for its thumbnail alike. */
class Painter(private val dp: Float, private val images: ImagePainter? = null, private val font: Typeface? = null) {
    /** The pages of the PDF that is written on, if there is one. */
    var pdf: Backdrop? = null

    private val renderer = CanvasStrokeRenderer.create(Grain)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = font
    }

    private val through = Paint()

    val cards by lazy { CardPainter(this, font) }

    // Not "matrix": inside withSave that would mean the canvas's own.
    private val toScreen = Matrix()

    /** One page of a notebook with everything on it, cut off at the paper's edge. */
    fun page(
        canvas: Canvas, leaf: Leaf, items: List<PlacedItem>, marks: List<Mark>, v: Viewport, colors: PaperColors,
        faces: Map<String, Face> = emptyMap(), pdf: Backdrop? = this.pdf,
    ) {
        val s = v.toScreen(leaf.bounds)
        sheet(canvas, leaf, v, colors, pdf)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            placed(this, leaf, items, v, colors, faces)
            val own = marks.filter { it.row.pageId == leaf.page.id }
            val under = if (leaf.showsThrough(items)) own.takeWhile { it.row.kind == StrokeKind.Highlighter } else emptyList()
            if (under.isNotEmpty()) {
                through.blendMode = colors.through
                val seen = clipBounds
                val layer = saveLayer(seen.left.toFloat(), seen.top.toFloat(), seen.right.toFloat(), seen.bottom.toFloat(), through)
                for (m in under) stroke(this, m, m.at, v)
                restoreToCount(layer)
            }
            for (m in own.drop(under.size)) stroke(this, m, m.at, v)
        }
    }

    /** What is placed on one page, lowest first. [faces] says what documents look like. */
    fun placed(canvas: Canvas, leaf: Leaf, items: List<PlacedItem>, v: Viewport, colors: PaperColors, faces: Map<String, Face>) {
        for (i in items) if (i.pageId == leaf.page.id) item(canvas, i, leaf.boundsOf(i), v, colors, faces)
    }

    /** One item, at [box] in the document before it is turned. */
    fun item(canvas: Canvas, item: PlacedItem, box: Bounds, v: Viewport, colors: PaperColors, faces: Map<String, Face>) = when (item.kind) {
        ItemKind.Document -> if (item.recording != null) cards.player(canvas, box, item.turn, v, colors, faces[item.recording])
        else cards.draw(canvas, box, item.turn, v, colors, faces[item.shownDoc])
        ItemKind.Image -> item.data?.let(::valuesOf)?.let { values(canvas, it, box, item.turn, v, colors) } ?: images?.draw(canvas, item, box, v, colors) ?: Unit
    }

    private val tables by lazy { DigitalPainter(font) }

    /** Reading them again for every cell of the page would take longer than drawing them. */
    private val known = LruCache<String, Digital>(32)
    private fun valuesOf(data: String) = known[data] ?: Digital.of(data)?.also { known.put(data, it) }

    private fun values(canvas: Canvas, digital: Digital, box: Bounds, turn: Float, v: Viewport, colors: PaperColors) {
        val s = v.toScreen(box)
        val seen = canvas.clipBounds
        if (!s.turned(turn).touches(Bounds(seen.left.toFloat(), seen.top.toFloat(), seen.right.toFloat(), seen.bottom.toFloat()))) return
        canvas.withRotation(turn * 180 / PI.toFloat(), s.centerX, s.centerY) { tables.draw(this, digital, s, DigitalLook(colors.night, colors.paper, colors.dot)) }
    }

    /** What lies under everything placed or drawn on a page. The open page draws this anew each time and keeps the rest in an [InkCache]. */
    fun sheet(canvas: Canvas, leaf: Leaf, v: Viewport, colors: PaperColors, pdf: Backdrop? = this.pdf) {
        val s = v.toScreen(leaf.bounds)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            drawColor(colors.paper)
            val print = leaf.page.pdfPage
            if (print != null) pdf?.draw(this, print, v.toScreen(leaf.printed), colors.night)
            else pattern(this, leaf.page.paper ?: Paper.Grid, v, s, colors)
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

    private fun first(start: Float, step: Float, seen: Int) = start + step * maxOf(1f, ceil((seen - start) / step))

    private fun rows(canvas: Canvas, v: Viewport, s: Bounds, apart: Float, color: Int) {
        paint.color = color
        paint.strokeWidth = dp.coerceAtMost(v.scale)
        val step = step(v, apart)
        val seen = canvas.clipBounds // Not the screen: on a turned card that lies askew.
        var y = first(s.top, step, seen.top)
        while (y < minOf(s.bottom, seen.bottom.toFloat())) {
            canvas.drawLine(maxOf(s.left, seen.left.toFloat()), y, minOf(s.right, seen.right.toFloat()), y, paint)
            y += step
        }
    }

    private fun columns(canvas: Canvas, v: Viewport, s: Bounds, apart: Float, color: Int) {
        paint.color = color
        paint.strokeWidth = dp.coerceAtMost(v.scale)
        val step = step(v, apart)
        val seen = canvas.clipBounds
        var x = first(s.left, step, seen.left)
        while (x < minOf(s.right, seen.right.toFloat())) {
            canvas.drawLine(x, maxOf(s.top, seen.top.toFloat()), x, minOf(s.bottom, seen.bottom.toFloat()), paint)
            x += step
        }
    }

    private fun dots(canvas: Canvas, v: Viewport, s: Bounds, color: Int) {
        val step = step(v, 24f)
        val seen = canvas.clipBounds
        val area = Bounds(
            maxOf(s.left + step / 2, seen.left.toFloat()), maxOf(s.top + step / 2, seen.top.toFloat()),
            minOf(s.right, seen.right.toFloat()), minOf(s.bottom, seen.bottom.toFloat()),
        )
        if (area.right <= area.left || area.bottom <= area.top) return
        paint.color = color
        dotted(canvas, area, s.left.mod(step), s.top.mod(step), step, dp.coerceAtMost(v.scale), color)
    }

    private val dashes by lazy { DashPathEffect(floatArrayOf(8 * dp, 6 * dp), 0f) }

    /** Where the next page will be: [s] on the screen, with a plus in the middle of what shows of it between [top] and [bottom]. */
    fun next(canvas: Canvas, s: Bounds, top: Float, bottom: Float, colors: PaperColors) {
        paint.color = ColorUtils.setAlphaComponent(colors.paper, 0x73)
        canvas.drawRoundRect(s.left, s.top, s.right, s.bottom, 8 * dp, 8 * dp, paint)
        paint.style = Paint.Style.STROKE
        paint.color = colors.accent
        paint.strokeWidth = 1.5f * dp
        paint.pathEffect = dashes
        canvas.drawRoundRect(s.left, s.top, s.right, s.bottom, 8 * dp, 8 * dp, paint)
        paint.pathEffect = null
        paint.style = Paint.Style.FILL

        val x = s.centerX
        val room = minOf(64 * dp, (s.bottom - s.top) / 2)
        val y = ((maxOf(s.top, top) + minOf(s.bottom, bottom)) / 2).coerceIn(s.top + room, s.bottom - room)
        paint.color = colors.handle
        canvas.drawCircle(x, y - 10 * dp, 26 * dp, paint)
        paint.color = colors.accent
        paint.strokeWidth = 2 * dp
        canvas.drawLine(x - 9 * dp, y - 10 * dp, x + 9 * dp, y - 10 * dp, paint)
        canvas.drawLine(x, y - 19 * dp, x, y - dp, paint)
        text.color = colors.accent
        text.textSize = 14 * dp
        canvas.drawText("Add page", x, y + 38 * dp, text)
    }

    /** The page number, in the gap below its page. */
    fun number(canvas: Canvas, leaf: Leaf, v: Viewport, colors: PaperColors) {
        val x = v.x + leaf.bounds.centerX * v.scale
        val y = v.y + (leaf.bounds.bottom + SHEET_GAP / 2) * v.scale
        val gap = SHEET_GAP * v.scale
        // Still readable where pages are as small as on a phone.
        val high = maxOf(0.3f * gap, minOf(0.42f * gap, 9 * dp)).coerceAtMost(11 * dp)
        paint.color = colors.label
        canvas.drawRoundRect(x - 1.8f * high, y - high, x + 1.8f * high, y + high, high, high, paint)
        text.color = colors.onLabel
        text.textSize = high * 1.2f
        canvas.drawText("${leaf.index + 1}", x, y - (text.ascent() + text.descent()) / 2, text)
    }
}
