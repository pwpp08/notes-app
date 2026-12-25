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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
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
class Painter(private val colors: NotesColors, private val pictures: Pictures, private val nameOf: (String) -> String?) {
    private val night = colors.paper.luminance() < 0.5f

    /** A page of a notebook or PDF with all that is on it. */
    fun DrawScope.page(page: Page, items: List<PlacedItem>, marks: List<Mark>, view: View, pdf: Pictures.Pdf?) {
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
    }

    /** A canvas, which has no edges. */
    fun DrawScope.endless(page: Page, items: List<PlacedItem>, marks: List<Mark>, view: View) {
        val all = Rect(Offset.Zero, size)
        paper(page.paper ?: Paper.Dots, view, Rect(view.at, view.at), all)
        items(items, view)
        for (m in marks) if (m.reach?.let(view::toWindow)?.overlaps(all) == true) mark(m, view)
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
        for (i in items) {
            val box = view.toWindow(Rect(i.x, i.y, i.x + i.width, i.y + i.height))
            withTransform({ rotate(i.turn * 180 / PI.toFloat(), box.center) }) {
                val picture = i.image?.let { pictures.image("images", it) }
                if (picture != null) {
                    val (l, t, r, b) = i.crop?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 } ?: listOf(0f, 0f, 1f, 1f)
                    drawImage(
                        picture, IntOffset((l * picture.width).toInt(), (t * picture.height).toInt()),
                        IntSize(((r - l) * picture.width).toInt().coerceAtLeast(1), ((b - t) * picture.height).toInt().coerceAtLeast(1)),
                        box.topLeft.round(), box.size.round(), filterQuality = FilterQuality.Medium,
                    )
                } else {
                    // A picture on its way, a card of another document or a recording.
                    val round = CornerRadius(12 * view.scale)
                    drawRoundRect(colors.card, box.topLeft, box.size, round)
                    drawRoundRect(colors.line, box.topLeft, box.size, round, androidx.compose.ui.graphics.drawscope.Stroke(density))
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

    fun color(argb: Int) = if (argb == StrokeRow.AUTO) colors.pageInk else Color(argb)

    fun DrawScope.mark(mark: Mark, view: View, color: Color = color(mark.row.color)) {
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
