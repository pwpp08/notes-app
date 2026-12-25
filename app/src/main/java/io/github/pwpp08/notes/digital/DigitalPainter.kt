package io.github.pwpp08.notes.digital

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import io.github.pwpp08.notes.ui.page.Bounds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a table or chart is drawn with. The colors of the series have an order that is safe for the color-blind, on each paper. */
class DigitalLook(night: Boolean, val paper: Int, val line: Int) {
    val ink = (if (night) 0xFFF5F5F5 else 0xFF111111).toInt()
    val soft = (if (night) 0xFFA0A0A0 else 0xFF555555).toInt()
    val series = (
        if (night) listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF, 0xFFEB6263)
        else listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2, 0xFFEC4647)
        ).map { it.toInt() }
}

private const val PAD = 14f
private const val CELL_X = 10f
private const val CELL_Y = 7f
private const val WIDEST = 240f
private const val CHART_WIDTH = 520f
private const val PLOT_HEIGHT = 250f

/** Draws tables and charts, in page units of their own that grow with the box they are given. Not for two threads at once. */
class DigitalPainter {
    // The device's own font has every letter and sign that a book may use.
    private val plain = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f }
    private val strong = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
    private val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 17f; typeface = Typeface.DEFAULT_BOLD }
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /** Lines are broken for the paint that draws them, so a layout belongs to this painter. */
    private abstract inner class Laid(val width: Float, val height: Float) {
        abstract fun draw(canvas: Canvas, look: DigitalLook)
    }

    private val laid = LruCache<Digital, Laid>(24)

    private fun laidOut(of: Digital) = laid[of] ?: (if (of.kind == DigitalKind.Table) Grid(of) else Chart(of)).also { laid.put(of, it) }

    /** Its width and height when it is as large as writing. */
    fun sizeOf(digital: Digital): Pair<Float, Float> = laidOut(digital).run { width to height }

    /** Fills [box], in the pixels of the canvas, which may already be turned. */
    fun draw(canvas: Canvas, digital: Digital, box: Bounds, look: DigitalLook) {
        val laid = laidOut(digital)
        canvas.withSave {
            translate(box.left, box.top)
            scale((box.right - box.left) / laid.width, (box.bottom - box.top) / laid.height)
            fill.color = look.paper
            drawRoundRect(0f, 0f, laid.width, laid.height, 10f, 10f, fill)
            line.color = look.line
            line.strokeWidth = 1f
            drawRoundRect(0.5f, 0.5f, laid.width - 0.5f, laid.height - 0.5f, 10f, 10f, line)
            for ((paint, color) in listOf(plain to look.ink, strong to look.ink, head to look.ink, small to look.soft)) paint.color = color
            laid.draw(this, look)
        }
    }

    private fun broken(text: String, paint: TextPaint, width: Float, right: Boolean = false, lines: Int = 12): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.roundToInt().coerceAtLeast(1))
            .setAlignment(if (right) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()

    private fun Canvas.put(text: StaticLayout, x: Float, y: Float) = withTranslation(x, y) { text.draw(this) }

    private val roughly = "Values estimated from a picture"

    private inner class Table(val widths: List<Float>, val cells: List<List<StaticLayout>>, val heights: List<Float>)

    private fun measured(of: Digital): Table {
        val all = listOf(of.columns) + of.rows
        val widths = of.columns.indices.map { c ->
            all.withIndex().maxOf { (r, row) -> (if (r == 0) strong else plain).measureText(row[c]) }.coerceIn(24f, WIDEST) + 1
        }
        val numbers = of.columns.indices.map { it > 0 && it in of.numeric }
        val cells = all.mapIndexed { r, row -> row.mapIndexed { c, text -> broken(text, if (r == 0) strong else plain, widths[c], numbers[c]) } }
        return Table(widths, cells, cells.map { row -> row.maxOf { it.height } + 2 * CELL_Y })
    }

    private fun Table.wide() = widths.sum() + 2 * CELL_X * widths.size

    private inner class Grid(private val of: Digital, private val table: Table = measured(of), private val title: StaticLayout? = heading(of, table.wide())) :
        Laid(table.wide() + 2 * PAD, table.heights.sum() + 2 * PAD + titled(title) + if (of.rough) 20f else 0f) {
        override fun draw(canvas: Canvas, look: DigitalLook) {
            title?.let { canvas.put(it, PAD + CELL_X, PAD) }
            var y = PAD + titled(title)
            for ((r, row) in table.cells.withIndex()) {
                var x = PAD
                for ((c, cell) in row.withIndex()) {
                    canvas.put(cell, x + CELL_X, y + CELL_Y)
                    x += table.widths[c] + 2 * CELL_X
                }
                y += table.heights[r]
                if (r == table.cells.lastIndex) break
                line.color = if (r == 0) look.soft else look.line
                line.strokeWidth = if (r == 0) 1.5f else 1f
                canvas.drawLine(PAD, y, width - PAD, y, line)
            }
            if (of.rough) canvas.drawText(roughly, PAD + CELL_X, height - PAD, small)
        }
    }

    private fun heading(of: Digital, width: Float) = of.title.takeIf { it.isNotEmpty() }?.let { broken(it, head, maxOf(width - 2 * CELL_X, 60f), lines = 3) }
    private fun titled(title: StaticLayout?) = title?.let { it.height + 8f } ?: 0f

    /** The names of the series, in rows as wide as the chart. */
    private fun legend(names: List<String>, width: Float): List<List<Pair<Int, String>>> {
        val rows = ArrayList<MutableList<Pair<Int, String>>>()
        var x = Float.MAX_VALUE
        for ((i, name) in names.withIndex()) {
            val text = TextUtils.ellipsize(name, small, width - 30, TextUtils.TruncateAt.END).toString()
            val wide = small.measureText(text) + 32
            if (x + wide > width) {
                rows += mutableListOf<Pair<Int, String>>()
                x = 0f
            }
            rows.last() += i to text
            x += wide
        }
        return rows
    }

    private inner class Chart(
        private val of: Digital,
        private val title: StaticLayout? = heading(of, CHART_WIDTH - 2 * PAD),
        private val names: List<List<Pair<Int, String>>> = when {
            of.kind == DigitalKind.Pie -> of.rows.mapIndexed { i, _ -> listOf(i to "") }
            of.numeric.size < 2 -> emptyList()
            else -> legend(of.numeric.map { of.columns[it].ifEmpty { "Series $it" } }, CHART_WIDTH - 2 * PAD)
        },
        private val top: Float = PAD + titled(title) + if (of.kind == DigitalKind.Pie) 0f else names.size * 20f + if (of.unit.isEmpty()) 14f else 26f,
    ) : Laid(CHART_WIDTH, top + PAD + (if (of.rough) 20f else 0f) + if (of.kind == DigitalKind.Pie) maxOf(PLOT_HEIGHT, names.size * 26f) else PLOT_HEIGHT + 22f) {
        override fun draw(canvas: Canvas, look: DigitalLook) {
            title?.let { canvas.put(it, PAD, PAD) }
            if (of.kind == DigitalKind.Pie) pie(canvas, look) else {
                for ((row, entries) in names.withIndex()) {
                    var x = PAD
                    val y = PAD + titled(title) + row * 20f + 10
                    for ((i, name) in entries) {
                        fill.color = look.series[i]
                        canvas.drawRoundRect(x, y - 5, x + 10, y + 5, 2.5f, 2.5f, fill)
                        canvas.drawText(name, x + 16, y + 4, small)
                        x += small.measureText(name) + 32
                    }
                }
                plot(canvas, look)
            }
            if (of.rough) canvas.drawText(roughly, PAD, height - PAD + 2, small)
        }

        private fun plot(canvas: Canvas, look: DigitalLook) {
            val series = of.numeric.map(of::series)
            val values = series.flatten().filterNotNull()
            val bars = of.kind == DigitalKind.Bars
            // Bars are compared by their length, so they have to start at zero. Lines are not.
            val low = if (bars || values.min() in 0.0..values.max() / 2) minOf(0.0, values.min()) else values.min()
            val high = if (bars) maxOf(0.0, values.max()) else values.max()
            val marks = ticks(low, high)
            val left = PAD + marks.maxOf { small.measureText(short(it)) } + 8
            val right = width - PAD
            val bottom = top + PLOT_HEIGHT
            fun y(value: Double) = (bottom - (value - marks.first()) / (marks.last() - marks.first()) * PLOT_HEIGHT).toFloat()
            line.strokeWidth = 1f
            small.textAlign = Paint.Align.RIGHT
            for (mark in marks) {
                line.color = if (mark == 0.0) look.soft else look.line
                canvas.drawLine(left, y(mark), right, y(mark), line)
                canvas.drawText(short(mark), left - 6, y(mark) + 4, small)
            }
            small.textAlign = Paint.Align.LEFT
            if (of.unit.isNotEmpty()) canvas.drawText(TextUtils.ellipsize(of.unit, small, right - PAD, TextUtils.TruncateAt.END).toString(), PAD, top - 10, small)

            val count = of.rows.size
            val band = (right - left) / count
            // Where the names along the bottom are numbers, a line has to respect how far apart they are.
            val along = of.rows.map { numberOf(it[0]) }.takeIf { !bars && it.all { n -> n != null } }?.map { it!! }?.takeIf { n -> n.zipWithNext().all { (a, b) -> b > a } }
            fun x(i: Int) = if (along == null) left + (i + 0.5f) * band else left + 10 + ((along[i] - along[0]) / (along.last() - along[0]) * (right - left - 20)).toFloat()

            if (bars) bars(canvas, look, series, band, ::x, ::y) else lines(canvas, look, series, ::x, ::y)

            // As many names as fit beside each other.
            small.textAlign = Paint.Align.CENTER
            val widest = of.rows.maxOf { small.measureText(it[0]) }.coerceAtMost(90f) + 8
            val every = maxOf(1, kotlin.math.ceil(widest / ((right - left) / count)).toInt()).let { if (count <= 8) 1 else it }
            for (i in 0 until count step every) {
                val name = TextUtils.ellipsize(of.rows[i][0], small, maxOf(band * every - 4, 24f), TextUtils.TruncateAt.END).toString()
                canvas.drawText(name, x(i), bottom + 17, small)
            }
            small.textAlign = Paint.Align.LEFT
        }

        private val shape = Path()

        private fun bars(canvas: Canvas, look: DigitalLook, series: List<List<Double?>>, band: Float, x: (Int) -> Float, y: (Double) -> Float) {
            val thick = minOf(24f, (band * 0.8f - 2 * (series.size - 1)) / series.size).coerceAtLeast(1f)
            val all = series.size * thick + 2 * (series.size - 1)
            val base = y(0.0)
            for ((s, values) in series.withIndex()) for ((i, value) in values.withIndex()) {
                if (value == null || value == 0.0) continue
                val from = x(i) - all / 2 + s * (thick + 2)
                val end = y(value)
                val r = minOf(4f, thick / 2, abs(end - base))
                // Only the end that says something is round.
                val corners = if (value > 0) floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
                shape.rewind()
                shape.addRoundRect(from, minOf(base, end), from + thick, maxOf(base, end), corners, Path.Direction.CW)
                fill.color = look.series[s]
                canvas.drawPath(shape, fill)
                if (series.size > 1) continue
                val label = short(value)
                if (small.measureText(label) > band - 2) continue
                small.textAlign = Paint.Align.CENTER
                canvas.drawText(label, x(i), if (value > 0) end - 5 else end + 14, small)
            }
        }

        private fun lines(canvas: Canvas, look: DigitalLook, series: List<List<Double?>>, x: (Int) -> Float, y: (Double) -> Float) {
            for ((s, values) in series.withIndex()) {
                shape.rewind()
                var going = false
                for ((i, value) in values.withIndex()) {
                    if (value != null) if (going) shape.lineTo(x(i), y(value)) else shape.moveTo(x(i), y(value))
                    going = value != null
                }
                line.color = look.series[s]
                line.strokeWidth = 2f
                canvas.drawPath(shape, line)
                for ((i, value) in values.withIndex()) {
                    // A point without neighbours would not show in the line.
                    if (value == null || values.size > 20 && (values.getOrNull(i - 1) != null || values.getOrNull(i + 1) != null)) continue
                    fill.color = look.paper
                    canvas.drawCircle(x(i), y(value), 6f, fill)
                    fill.color = look.series[s]
                    canvas.drawCircle(x(i), y(value), 4f, fill)
                }
            }
        }

        private fun pie(canvas: Canvas, look: DigitalLook) {
            val values = of.series(of.numeric[0]).map { it ?: 0.0 }
            val sum = values.sum()
            val high = height - top - PAD - if (of.rough) 20f else 0f
            val r = PLOT_HEIGHT / 2 - 6
            val cx = PAD + r + 6
            val cy = top + high / 2
            var from = -90f
            for ((i, value) in values.withIndex()) {
                val sweep = (360 * value / sum).toFloat()
                fill.color = look.series[i]
                canvas.drawArc(cx - r, cy - r, cx + r, cy + r, from, sweep, true, fill)
                from += sweep
            }
            // Gaps in the color of the paper.
            line.color = look.paper
            line.strokeWidth = 2f
            if (values.count { it > 0 } > 1) for (value in values) {
                canvas.drawLine(cx, cy, cx + (r + 1) * cos(from * PI / 180).toFloat(), cy + (r + 1) * sin(from * PI / 180).toFloat(), line)
                from += (360 * value / sum).toFloat()
            }
            val x = cx + r + 28
            var y = cy - values.size * 13f + 17
            for ((i, value) in values.withIndex()) {
                fill.color = look.series[i]
                canvas.drawRoundRect(x, y - 10, x + 10, y, 2.5f, 2.5f, fill)
                val share = "${short(value)}${if (abs(sum - 100) < 0.5) "" else " (${(100 * value / sum).roundToInt()}%)"}"
                val room = width - PAD - x - 16
                val name = TextUtils.ellipsize(of.rows[i][0], plain, room - plain.measureText(share) - 12, TextUtils.TruncateAt.END).toString()
                canvas.drawText(name, x + 16, y, plain)
                strong.textAlign = Paint.Align.RIGHT
                canvas.drawText(share, width - PAD, y, strong)
                strong.textAlign = Paint.Align.LEFT
                y += 26
            }
        }
    }
}
