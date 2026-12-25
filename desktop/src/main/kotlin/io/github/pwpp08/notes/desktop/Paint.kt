package io.github.pwpp08.notes.desktop

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Page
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
import io.github.pwpp08.notes.ui.grotesk
import io.github.pwpp08.notes.ui.theme.NotesColors
import kotlin.math.PI
import kotlin.math.ceil

/** Where the page lies in the window: a point of it times [scale], and then moved by [at]. */
data class View(val scale: Float, val at: Offset) {
    fun toPage(p: Offset) = (p - at) / scale
    fun toWindow(p: Offset) = p * scale + at
    fun toWindow(r: Rect) = Rect(toWindow(r.topLeft), toWindow(r.bottomRight))
}

private val inverted = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))

/** Draws pages the way the tablet's Painter does. */
class Painter(private val colors: NotesColors, private val pictures: Pictures, private val text: TextMeasurer, private val nameOf: (String) -> String?) {
    private val night = colors.paper.luminance() < 0.5f

    /** A page of a notebook or PDF with all that is on it. */
    fun DrawScope.page(page: Page, items: List<PlacedItem>, all: List<Mark>, view: View, pdf: Pictures.Pdf?, isOpen: (PlacedItem) -> Boolean = { false }) {
        val (marks, onNotes) = sorted(items, all)
        val sheet = view.toWindow(page.sheet)
        drawRect(colors.paper, sheet.topLeft, sheet.size)
        val print = page.pdfPage
        if (print != null) pdf?.page(print, page.wide * view.scale)?.let {
            val on = view.toWindow(Rect(0f, 0f, page.wide, page.high))
            drawImage(it, dstOffset = on.topLeft.round(), dstSize = on.size.round(), colorFilter = inverted.takeIf { night }, filterQuality = FilterQuality.Medium)
        } else paper(page.paper ?: Paper.Grid, view, sheet, sheet)
        items(items, view)
        val under = if (print != null && items.isEmpty()) marks.takeWhile { it.row.kind == StrokeKind.Highlighter } else emptyList()
        // As if it lay under the print, so that words stay fully black.
        if (under.isNotEmpty()) drawIntoCanvas { canvas ->
            canvas.saveLayer(sheet, Paint().apply { blendMode = if (night) BlendMode.Screen else BlendMode.Multiply })
            for (m in under) mark(m, view)
            canvas.restore()
        }
        for (m in marks.drop(under.size)) mark(m, view)
        over(items, onNotes, view, isOpen)
    }

    /** A canvas, which has no edges. */
    fun DrawScope.endless(page: Page, items: List<PlacedItem>, drawn: List<Mark>, view: View, isOpen: (PlacedItem) -> Boolean = { false }) {
        val (marks, onNotes) = sorted(items, drawn)
        val all = Rect(Offset.Zero, size)
        paper(page.paper ?: Paper.Dots, view, Rect(view.at, view.at), all)
        items(items, view)
        for (m in marks) if (m.reach?.let(view::toWindow)?.overlaps(all) == true) mark(m, view)
        over(items, onNotes, view, isOpen)
    }

    /** The ink of the page, and that of each note. Ink whose note is gone is ink of the page: no stroke may ever be out of sight. */
    private fun sorted(items: List<PlacedItem>, marks: List<Mark>): Pair<List<Mark>, Map<String?, List<Mark>>> {
        val notes = items.filter { it.extra is Sticky }.map { it.id }.toSet()
        if (notes.isEmpty()) return marks to emptyMap()
        val by = marks.groupBy { it.row.onItem?.takeIf(notes::contains) }
        return by[null].orEmpty() to by
    }

    /** What lies over the ink of the page: notes with their own ink, what lies on them, links and tape. */
    private fun DrawScope.over(items: List<PlacedItem>, ink: Map<String?, List<Mark>>, view: View, isOpen: (PlacedItem) -> Boolean) {
        val folded = items.filter { (it.extra as? Sticky)?.folded == true }.map { it.id }.toSet()
        for (i in items) {
            val extra = i.extra ?: continue
            if (extra.layer == 0 || extra.on in folded) continue
            val box = view.toWindow(Rect(i.x, i.y, i.x + i.width, i.y + i.height))
            withTransform({ rotate(i.turn * 180 / PI.toFloat(), box.center) }) {
                when (extra) {
                    is Words -> words(extra, i, box)
                    is Sticky -> {
                        val side = minOf(i.width, i.height)
                        val corner = (if (extra.folded) side * 0.45f else minOf(26f, side / 3)) * view.scale
                        val (r, t) = box.right - corner to box.top + corner
                        drawPath(shape(listOf(box.topLeft, Offset(r, box.top), Offset(box.right, t), box.bottomRight, box.bottomLeft)), paper(extra.color))
                        drawPath(shape(listOf(Offset(r, box.top), Offset(r, t), Offset(box.right, t))), shade(extra.color, 0.12f))
                    }
                    is Tape -> if (isOpen(i)) drawRect(
                        shade(extra.color, 0.4f), box.topLeft, box.size,
                        style = Stroke(1.5f * view.scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * view.scale, 5 * view.scale))),
                    ) else drawRect(paper(extra.color), box.topLeft, box.size)
                    is Link -> drawRect(colors.blue, Offset(box.left, box.bottom - 2 * view.scale), Size(box.width, 2 * view.scale))
                }
            }
            if (extra is Sticky && !extra.folded) for (m in ink[i.id].orEmpty()) mark(m, view)
        }
    }

    private fun shape(points: List<Offset>) = Path().apply {
        points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }

    private fun paper(color: NoteColor) = Color(if (night) color.dark else color.light)
    private fun shade(color: NoteColor, by: Float) = lerp(paper(color), if (night) Color.White else Color.Black, by)

    /** Broken in the measure of the page and then scaled, so that lines end at the same word at every zoom. */
    private fun DrawScope.words(words: Words, item: PlacedItem, box: Rect) = write(words.text, words.size, if (words.bold) 700 else 400, color(words.color), box.topLeft, box.width / item.width, item.width - 12, 6f)

    private fun DrawScope.write(words: String, size: Float, weight: Int, color: Color, at: Offset, by: Float, width: Float, edge: Float = 0f) {
        val laid = text.measure(words, TextStyle(fontFamily = grotesk, fontWeight = FontWeight(weight), fontSize = size.sp), constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)), density = Density(1f))
        withTransform({
            translate(at.x, at.y)
            scale(by, by, Offset.Zero)
            translate(edge, edge)
        }) { drawText(laid, color) }
    }

    /** A table made by hand. One read from a picture brings that picture, and is shown by it. */
    private fun DrawScope.table(of: Digital, item: PlacedItem, box: Rect, view: View) {
        drawRoundRect(colors.paper, box.topLeft, box.size, CornerRadius(16 * view.scale))
        drawRoundRect(colors.line, box.topLeft, box.size, CornerRadius(16 * view.scale), Stroke(density))
        val lines = listOf(of.columns) + of.rows
        val wide = List(of.columns.size) { of.widths.getOrElse(it) { Digital.WIDTH } }
        val high = box.height / lines.size
        for ((r, line) in lines.withIndex()) {
            if (r > 0) drawLine(colors.line, Offset(box.left, box.top + r * high), Offset(box.right, box.top + r * high), density)
            var x = box.left
            for ((c, w) in wide.withIndex()) {
                val across = box.width * w / wide.sum()
                if (r == 0 && c > 0) drawLine(colors.line, Offset(x, box.top), Offset(x, box.bottom), density)
                line.getOrNull(c)?.takeIf { it.isNotBlank() }?.let { write(it, 15f, if (r == 0) 500 else 400, colors.pageInk, Offset(x + 10 * view.scale, box.top + r * high + 9 * view.scale), view.scale, across / view.scale - 20) }
                x += across
            }
        }
    }

    /** The print of the paper that starts at the corner of [sheet], as far as it lies in [area]. */
    private fun DrawScope.paper(paper: Paper, view: View, sheet: Rect, area: Rect) {
        if (paper == Paper.Blank) return
        var step = (if (paper == Paper.Lines) 32 else 24) * view.scale
        while (step < 10 * density.coerceAtMost(view.scale * 3)) step *= 2
        val thin = density.coerceAtMost(view.scale)
        fun lines(from: Float, start: Float, end: Float) = generateSequence(from + step * ceil((start - from) / step).let { if (from == start) 1f else it }) { it + step }.takeWhile { it < end }
        val color = if (paper == Paper.Grid) colors.grid else colors.dot
        if (paper == Paper.Dots) for (y in lines(sheet.top, area.top, area.bottom)) for (x in lines(sheet.left, area.left, area.right)) drawCircle(color, thin, Offset(x, y))
        else for (y in lines(sheet.top, area.top, area.bottom)) drawLine(color, Offset(area.left, y), Offset(area.right, y), thin)
        if (paper == Paper.Grid) for (x in lines(sheet.left, area.left, area.right)) drawLine(color, Offset(x, area.top), Offset(x, area.bottom), thin)
    }

    private fun DrawScope.items(items: List<PlacedItem>, view: View) {
        for (i in items) if (i.layer == 0) {
            val box = view.toWindow(Rect(i.x, i.y, i.x + i.width, i.y + i.height))
            withTransform({ rotate(i.turn * 180 / PI.toFloat(), box.center) }) {
                val typed = i.extra as? Words
                val table = if (i.image == null && typed == null) i.data?.let(Digital::of) else null
                val picture = i.image?.let { pictures.image("images", it) }
                if (picture != null) {
                    val (l, t, r, b) = i.crop?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 } ?: listOf(0f, 0f, 1f, 1f)
                    drawImage(
                        picture, IntOffset((l * picture.width).toInt(), (t * picture.height).toInt()),
                        IntSize(((r - l) * picture.width).toInt().coerceAtLeast(1), ((b - t) * picture.height).toInt().coerceAtLeast(1)),
                        box.topLeft.round(), box.size.round(), filterQuality = FilterQuality.Medium,
                    )
                } else if (typed != null) words(typed, i, box)
                else if (table != null) table(table, i, box, view)
                else {
                    // A picture on its way, a card of another document or a recording.
                    val round = CornerRadius(12 * view.scale)
                    drawRoundRect(colors.card, box.topLeft, box.size, round)
                    drawRoundRect(colors.line, box.topLeft, box.size, round, Stroke(density))
                }
            }
        }
    }

    /** What a card on the page says, for whoever draws text on top. */
    fun label(item: PlacedItem): String? = when {
        item.recording != null -> "Recording"
        item.shownDoc != null -> nameOf(item.shownDoc!!) ?: "Deleted document"
        else -> null
    }

    /** A pencil is a little see-through. Its grain is left out. */
    private fun ink(row: StrokeRow) = color(row.color).let { if (Look.of(row.look) == Look.Pencil) it.copy(alpha = it.alpha * 0.75f) else it }

    fun color(argb: Int) = if (argb == StrokeRow.AUTO) colors.pageInk else Color(argb)

    fun DrawScope.mark(mark: Mark, view: View, color: Color = ink(mark.row)) {
        if (mark.reach == null) return
        val p = mark.row.place
        val matrix = Matrix().apply {
            values[Matrix.ScaleX] = p.a * view.scale
            values[Matrix.SkewX] = p.b * view.scale
            values[Matrix.TranslateX] = p.c * view.scale + view.at.x
            values[Matrix.SkewY] = p.d * view.scale
            values[Matrix.ScaleY] = p.e * view.scale
            values[Matrix.TranslateY] = p.f * view.scale + view.at.y
        }
        withTransform({ transform(matrix) }) { drawPath(mark.shape, color) }
    }

    private fun Offset.round() = IntOffset(Math.round(x), Math.round(y))
    private fun Size.round() = IntSize(Math.round(width).coerceAtLeast(1), Math.round(height).coerceAtLeast(1))
}
