package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.compose.ui.graphics.toArgb
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.layer
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalLook
import io.github.pwpp08.notes.digital.DigitalPainter
import io.github.pwpp08.notes.style.PaperTint
import io.github.pwpp08.notes.style.Print
import io.github.pwpp08.notes.style.Template
import io.github.pwpp08.notes.style.prints
import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.Words as Words_
import io.github.pwpp08.notes.ui.theme.DarkNotesColors
import io.github.pwpp08.notes.ui.theme.LightNotesColors
import io.github.pwpp08.notes.words.tr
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

/** Applies an explicit page [tint], or keeps theme defaults when null. */
fun PaperColors.tinted(tint: String?): PaperColors =
    PaperTint.of(tint)?.let { PaperColors(desk, it.paper, it.line, it.dot, accent, handle, label, onLabel) } ?: this

/** The corner that is turned over on a sticky note, in page units. */
const val NOTE_CORNER = 26f

/**
 * Ink sorted by what it lies on. What was written on a sticky note is drawn with that note, or a
 * note lying over another would show the ink of both. Ink whose note is gone, because another
 * tablet deleted it meanwhile, is ink of the page: no stroke may ever be out of sight.
 */
class Layers(items: List<PlacedItem>, marks: List<Mark>) {
    private val notes = items.filter { it.extra is Sticky }.associateBy { it.id }
    private val ink = marks.groupBy { it.row.onItem?.takeIf(notes::containsKey) }

    val page get() = ink[null].orEmpty()

    /** What lies over the ink of the page, lowest first. */
    val over = items.filter { it.layer > 0 && !it.isAway(notes) }

    /** The ink on a note, or nothing while it is folded. */
    fun on(id: String) = if ((notes[id]?.extra as? Sticky)?.folded == false) ink[id].orEmpty() else emptyList()
}

/** How large the corner is that is turned over, on a note of this size. */
fun Sticky.corner(width: Float, height: Float) = minOf(width, height).let { side -> if (folded) side * 0.45f else minOf(NOTE_CORNER, side / 3) }

/** How much darker the back of the paper is there, from 0 to 1. */
const val FOLD_SHADE = 0.16f

/** Whether this lies on a note that is folded. */
fun PlacedItem.isAway(notes: Map<String, PlacedItem>) = (extra?.on?.let(notes::get)?.extra as? Sticky)?.folded == true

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

    /** One page of a notebook with everything on it, cut off at the paper's edge. Without [covers], what lies under tape is seen. */
    fun page(
        canvas: Canvas, leaf: Leaf, items: List<PlacedItem>, marks: List<Mark>, v: Viewport, colors: PaperColors,
        faces: Map<String, Face> = emptyMap(), pdf: Backdrop? = this.pdf, covers: Boolean = true,
    ) {
        val s = v.toScreen(leaf.bounds)
        sheet(canvas, leaf, v, colors, pdf)
        @Suppress("NAME_SHADOWING")
        val colors = colors.tinted(leaf.page.paperTint)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            placed(this, leaf, items, v, colors, faces)
            val ink = Layers(items.filter { it.pageId == leaf.page.id }, marks.filter { it.row.pageId == leaf.page.id })
            val under = if (leaf.showsThrough(items)) ink.page.takeWhile { it.row.kind == StrokeKind.Highlighter } else emptyList()
            if (under.isNotEmpty()) {
                through.blendMode = colors.through
                val seen = clipBounds
                val layer = saveLayer(seen.left.toFloat(), seen.top.toFloat(), seen.right.toFloat(), seen.bottom.toFloat(), through)
                for (m in under) stroke(this, m, m.at, v)
                restoreToCount(layer)
            }
            for (m in ink.page.drop(under.size)) stroke(this, m, m.at, v)
            over(this, leaf, ink, v, colors, covers)
        }
    }

    /** Everything on a canvas: what is placed there, the ink, and what lies on top of that. */
    fun endlessly(canvas: Canvas, leaf: Leaf, items: List<PlacedItem>, marks: List<Mark>, v: Viewport, colors: PaperColors, faces: Map<String, Face>, covers: Boolean = true) {
        placed(canvas, leaf, items, v, colors, faces)
        val ink = Layers(items, marks)
        for (m in ink.page) stroke(canvas, m, m.at, v)
        over(canvas, leaf, ink, v, colors, covers)
    }

    private fun over(canvas: Canvas, leaf: Leaf, ink: Layers, v: Viewport, colors: PaperColors, covers: Boolean) {
        stickyConnections(canvas, leaf, ink.over, v, colors)
        for (i in ink.over) if (covers || i.extra !is Tape) over(canvas, i, leaf.boundsOf(i), ink.on(i.id), v, colors)
    }

    /** Draws crisp directional arrows between sticky notes linked via [Sticky.linksTo]. */
    fun stickyConnections(canvas: Canvas, leaf: Leaf, items: List<PlacedItem>, v: Viewport, colors: PaperColors) {
        val byId = items.filter { it.extra is Sticky && it.pageId == leaf.page.id }.associateBy { it.id }
        if (byId.size < 2) return
        val strokeWidth = (2.2f * v.scale).coerceAtLeast(1.5f)
        val headLen = (12f * v.scale).coerceAtLeast(6f)
        val lineColor = if (colors.night) Color.argb(210, 220, 220, 230) else Color.argb(190, 45, 50, 60)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = strokeWidth
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = lineColor
        paint.pathEffect = null
        for (fromItem in byId.values) {
            val sticky = fromItem.extra as? Sticky ?: continue
            if (sticky.linksTo.isEmpty()) continue
            val a = v.toScreen(leaf.boundsOf(fromItem))
            val ax = a.centerX
            val ay = a.centerY
            for (toId in sticky.linksTo) {
                val toItem = byId[toId] ?: continue
                val b = v.toScreen(leaf.boundsOf(toItem))
                val bx = b.centerX
                val by = b.centerY
                val dx = bx - ax
                val dy = by - ay
                val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist < 1f) continue
                val ux = dx / dist
                val uy = dy / dist
                val halfA = minOf(a.right - a.left, a.bottom - a.top) * 0.45f
                val halfB = minOf(b.right - b.left, b.bottom - b.top) * 0.48f
                val sx = ax + ux * halfA
                val sy = ay + uy * halfA
                val ex = bx - ux * halfB
                val ey = by - uy * halfB
                canvas.drawLine(sx, sy, ex, ey, paint)
                val angle = kotlin.math.atan2(uy.toDouble(), ux.toDouble()).toFloat()
                val spread = 0.48f
                val lx = ex - headLen * kotlin.math.cos((angle - spread).toDouble()).toFloat()
                val ly = ey - headLen * kotlin.math.sin((angle - spread).toDouble()).toFloat()
                val rx = ex - headLen * kotlin.math.cos((angle + spread).toDouble()).toFloat()
                val ry = ey - headLen * kotlin.math.sin((angle + spread).toDouble()).toFloat()
                canvas.drawLine(ex, ey, lx, ly, paint)
                canvas.drawLine(ex, ey, rx, ry, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private val lifted = Path()

    /** Something that lies over the ink of the page: a sticky note with its own ink, what lies on that, a link or tape. [open] tape shows what is under it. */
    fun over(canvas: Canvas, item: PlacedItem, box: Bounds, ink: List<Mark>, v: Viewport, colors: PaperColors, open: Boolean = false) {
        val s = v.toScreen(box)
        canvas.withRotation(item.turn * 180 / PI.toFloat(), s.centerX, s.centerY) {
            when (val extra = item.extra) {
                is Words -> typed.draw(this, extra, s, item.width, extra.shown(colors))
                is Sticky -> {
                    val corner = extra.corner(item.width, item.height) * v.scale
                    lifted.rewind()
                    lifted.moveTo(s.left, s.top)
                    lifted.lineTo(s.right - corner, s.top)
                    lifted.lineTo(s.right, s.top + corner)
                    lifted.lineTo(s.right, s.bottom)
                    lifted.lineTo(s.left, s.bottom)
                    lifted.close()
                    paint.color = extra.color.on(colors)
                    drawPath(lifted, paint)
                    // The corner that is turned over, by which it is folded away.
                    lifted.rewind()
                    lifted.moveTo(s.right - corner, s.top)
                    lifted.lineTo(s.right - corner, s.top + corner)
                    lifted.lineTo(s.right, s.top + corner)
                    lifted.close()
                    paint.color = ColorUtils.blendARGB(extra.color.on(colors), if (colors.night) Color.WHITE else Color.BLACK, FOLD_SHADE)
                    drawPath(lifted, paint)
                }
                is Tape -> if (open) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1.5f * v.scale
                    paint.color = ColorUtils.blendARGB(extra.color.on(colors), if (colors.night) Color.WHITE else Color.BLACK, 0.4f)
                    paint.pathEffect = DashPathEffect(floatArrayOf(6 * v.scale, 5 * v.scale), 0f)
                    drawRect(s.left, s.top, s.right, s.bottom, paint)
                    paint.pathEffect = null
                    paint.style = Paint.Style.FILL
                } else {
                    paint.color = extra.color.on(colors)
                    drawRect(s.left, s.top, s.right, s.bottom, paint)
                    paint.color = ColorUtils.blendARGB(extra.color.on(colors), if (colors.night) Color.WHITE else Color.BLACK, 0.08f)
                    val edge = minOf(5 * v.scale, (s.right - s.left) / 4)
                    drawRect(s.left, s.top, s.left + edge, s.bottom, paint)
                    drawRect(s.right - edge, s.top, s.right, s.bottom, paint)
                    if (extra.cardId != null) {
                        val h = (s.bottom - s.top)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = (1.5f * v.scale).coerceAtLeast(1f)
                        paint.color = colors.accent
                        drawRect(s.left, s.top, s.right, s.bottom, paint)
                        paint.style = Paint.Style.FILL
                        paint.textAlign = Paint.Align.CENTER
                        paint.textSize = (h * 0.62f).coerceIn(10f, 24f * v.scale)
                        val ty = s.centerY - (paint.descent() + paint.ascent()) / 2f
                        drawText("?", s.centerX, ty, paint)
                        paint.textAlign = Paint.Align.LEFT
                    }
                }
                is Link -> {
                    paint.color = colors.accent
                    drawRect(s.left, s.bottom - 2 * v.scale, s.right, s.bottom, paint)
                }
                else -> Unit
            }
        }
        for (m in ink) stroke(canvas, m, m.at, v)
    }

    private fun NoteColor.on(colors: PaperColors) = if (colors.night) dark else light

    /** What is placed on one page under the ink, lowest first. [faces] says what documents look like. */
    fun placed(canvas: Canvas, leaf: Leaf, items: List<PlacedItem>, v: Viewport, colors: PaperColors, faces: Map<String, Face>) {
        for (i in items) if (i.pageId == leaf.page.id && i.layer == 0) item(canvas, i, leaf.boundsOf(i), v, colors, faces)
    }

    /** One item, at [box] in the document before it is turned. */
    fun item(canvas: Canvas, item: PlacedItem, box: Bounds, v: Viewport, colors: PaperColors, faces: Map<String, Face>) = when (item.kind) {
        ItemKind.Document -> if (item.recording != null) cards.player(canvas, box, item.turn, v, colors, faces[item.recording])
        else cards.draw(canvas, box, item.turn, v, colors, faces[item.shownDoc])
        ItemKind.Image -> when (val extra = item.extra) {
            null -> item.data?.let(::valuesOf)?.let { values(canvas, it, box, item.turn, v, colors) } ?: images?.draw(canvas, item, box, v, colors) ?: Unit
            is Words -> words(canvas, extra, item, box, v, colors)
            else -> over(canvas, item, box, emptyList(), v, colors)
        }
    }

    private val typed by lazy { TextPainter(font) }

    private fun words(canvas: Canvas, words: Words, item: PlacedItem, box: Bounds, v: Viewport, colors: PaperColors) {
        val s = v.toScreen(box)
        canvas.withRotation(item.turn * 180 / PI.toFloat(), s.centerX, s.centerY) { typed.draw(this, words, s, item.width, words.shown(colors)) }
    }

    private fun Words.shown(colors: PaperColors) = if (color == StrokeRow.AUTO) (if (colors.night) DarkNotesColors else LightNotesColors).pageInk.toArgb() else color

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
        val tinted = colors.tinted(leaf.page.paperTint)
        canvas.withSave {
            clipRect(s.left, s.top, s.right, s.bottom)
            drawColor(tinted.paper)
            val print = leaf.page.pdfPage
            if (print != null) pdf?.draw(this, print, v.toScreen(leaf.printed), tinted.night)
            else printed(this, leaf, v, s, tinted)
        }
    }

    /** What is printed on a page of plain paper: its template, or else the ruling. */
    private fun printed(canvas: Canvas, leaf: Leaf, v: Viewport, s: Bounds, colors: PaperColors) {
        val template = Template.of(leaf.page.template)
        if (template != null) template(canvas, template, leaf.printed, v, colors)
        else pattern(canvas, leaf.page.paper ?: Paper.Grid, v, s, colors)
    }

    private val sheets = HashMap<Triple<Template, Pair<Float, Float>, Speech>, List<Print>>()

    /** Prints [template] on the part [on] of the document. */
    fun template(canvas: Canvas, template: Template, on: Bounds, v: Viewport, colors: PaperColors) {
        val size = on.right - on.left to on.bottom - on.top
        val list = sheets.getOrPut(Triple(template, size, Words_.speech)) { prints(template, size.first, size.second) }
        val s = v.toScreen(on)
        paint.strokeWidth = dp.coerceAtMost(v.scale).coerceAtLeast(0.5f)
        // Fine rules would only gray the page when seen from far.
        val guides = 12 * v.scale >= 4
        val quiet = if (colors.night) 0xFF8E8E93.toInt() else 0xFF6E6E73.toInt()
        for (p in list) when (p) {
            is Print.Line -> if (p.strong || guides) {
                paint.color = if (p.strong || template != Template.Graph && template != Template.Fine) colors.dot else colors.line
                canvas.drawLine(s.left + p.x0 * v.scale, s.top + p.y0 * v.scale, s.left + p.x1 * v.scale, s.top + p.y1 * v.scale, paint)
            }
            is Print.Shade -> {
                paint.color = colors.line
                canvas.drawRect(s.left + p.left * v.scale, s.top + p.top * v.scale, s.left + p.right * v.scale, s.top + p.bottom * v.scale, paint)
            }
            is Print.Words -> {
                text.textAlign = Paint.Align.LEFT
                text.color = quiet
                text.textSize = p.size * v.scale
                canvas.drawText(p.text, s.left + p.x * v.scale, s.top + p.y * v.scale, text)
                text.textAlign = Paint.Align.CENTER
            }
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

    /** The page number, in the gap below its page. */
    fun number(canvas: Canvas, leaf: Leaf, v: Viewport, colors: PaperColors) {
        val x = v.x + leaf.bounds.centerX * v.scale
        val y = v.y + (leaf.bounds.bottom + SHEET_GAP / 2) * v.scale
        val gap = SHEET_GAP * v.scale
        // Still readable where pages are zoomed far out or shown on a small screen.
        val high = maxOf(0.3f * gap, minOf(0.42f * gap, 9 * dp)).coerceIn(6.5f * dp, 11 * dp)
        paint.color = colors.label
        canvas.drawRoundRect(x - 1.8f * high, y - high, x + 1.8f * high, y + high, high, high, paint)
        text.color = colors.onLabel
        text.textSize = high * 1.2f
        canvas.drawText("${leaf.index + 1}", x, y - (text.ascent() + text.descent()) / 2, text)
    }
}
