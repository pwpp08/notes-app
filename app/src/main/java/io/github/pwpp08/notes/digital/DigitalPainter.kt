package io.github.pwpp08.notes.digital

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.words.tr
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What a table or chart is drawn with. Like the app's widgets, a shape has a border in its color
 * and is filled with a soft version of it. The colors have an order that the color-blind can
 * tell apart, on each paper.
 */
class DigitalLook(night: Boolean, val paper: Int, val line: Int) {
    val ink = (if (night) 0xFFF5F5F5 else 0xFF111111).toInt()
    val soft = (if (night) 0xFF949494 else 0xFF555555).toInt()
    val head = ColorUtils.blendARGB(paper, ink, if (night) 0.09f else 0.045f)
    val series = (
        if (night) listOf(0xFF3D9DFF, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9184FF, 0xFFEB6263)
        else listOf(0xFF0088FF, 0xFFFF8D28, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6D5BFF, 0xFFEC4647)
        ).map { it.toInt() }
    val fills = series.map { ColorUtils.blendARGB(paper, it, if (night) 0.3f else 0.2f) }
}

private const val PAD = 22f
private const val ROUND = 16f
/** The tinted head of a table comes this close to the border. */
private const val EDGE = 10f
private const val CELL_X = 14f
private const val CELL_Y = 9f
private const val WIDEST = 240f
/** How narrow a column with long lines can be made, even when its words are short. */
private const val SHORTEST_LINE = 90f
/** More than a cell would ever need, so that making a table narrow does not cut its text off. */
private const val MOST_LINES = 200

/** The lowest row of a table made by hand, which leaves room for handwriting. */
private const val BLANK_ROW = 44f
private const val CHART_WIDTH = 520f
private const val PLOT_HEIGHT = 230f

/** Half the space between two pieces of a pie. */
private const val GAP = 2.5f

/** Draws tables and charts, in page units of their own that grow with the box they are given. Not for two threads at once. */
class DigitalPainter(font: Typeface?) {
    constructor(context: Context) : this(ResourcesCompat.getFont(context, R.font.space_grotesk))

    /** Letters that the app's font does not have, such as Greek ones, come from the device's own. */
    private val face = font

    private fun text(size: Float, weight: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size
        typeface = face
        fontVariationSettings = "'wght' $weight"
        // Figures of one width, so that they stand under each other.
        fontFeatureSettings = "tnum"
    }

    private val plain = text(15f, 400)
    private val strong = text(15f, 500)
    private val head = text(19f, 500)
    private val label = text(14f, 400)
    private val small = text(13f, 400)
    private val value = text(14f, 500)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dots = DashPathEffect(floatArrayOf(0.1f, 7f), 0f)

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
            drawRoundRect(0f, 0f, laid.width, laid.height, ROUND, ROUND, fill)
            line.color = look.line
            line.strokeWidth = 1f
            drawRoundRect(0.5f, 0.5f, laid.width - 0.5f, laid.height - 0.5f, ROUND, ROUND, line)
            for (paint in listOf(plain, strong, head, value)) paint.color = look.ink
            for (paint in listOf(label, small)) paint.color = look.soft
            laid.draw(this, look)
        }
    }

    private fun broken(text: String, paint: TextPaint, width: Float, right: Boolean = false, lines: Int = 12): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.roundToInt().coerceAtLeast(1))
            .setAlignment(if (right) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()

    private fun Canvas.put(text: StaticLayout, x: Float, y: Float) = withTranslation(x, y) { text.draw(this) }

    /** A shape in one of the colors of the series. Too small for a border, it is filled with the color itself. */
    private fun Canvas.shape(path: Path, look: DigitalLook, series: Int, bordered: Boolean = true) {
        fill.color = if (bordered) look.fills[series] else look.series[series]
        drawPath(path, fill)
        if (!bordered) return
        line.color = look.series[series]
        line.strokeWidth = 2f
        drawPath(path, line)
    }

    private fun Canvas.swatch(x: Float, y: Float, look: DigitalLook, series: Int) {
        fill.color = look.fills[series]
        drawRoundRect(x + 1, y - 5, x + 11, y + 5, 3.5f, 3.5f, fill)
        line.color = look.series[series]
        line.strokeWidth = 2f
        drawRoundRect(x + 1, y - 5, x + 11, y + 5, 3.5f, 3.5f, line)
    }

    private val roughly get() = tr("Values estimated from a picture")

    private inner class Table(val widths: List<Float>, val cells: List<List<StaticLayout>>, val heights: List<Float>)

    private fun measured(of: Digital): Table {
        val all = listOf(of.columns) + of.rows
        fun paint(r: Int, c: Int) = if (r == 0) label else if (c == 0) strong else plain
        var widths = of.columns.indices.map { c ->
            // A table to write in, or one that was resized, is as wide as it was made, and what is typed goes on in the next line.
            of.widths.getOrNull(c) ?: (all.withIndex().maxOf { (r, row) -> paint(r, c).measureText(row[c]) }.coerceIn(24f, WIDEST) + 1)
        }
        // A little wider rather than a title in many lines.
        val short = minOf(head.measureText(of.title) + 2 * CELL_X + 2, 340f) - (widths.sum() + 2 * CELL_X * widths.size)
        if (short > 0 && (of.blank || of.widths.isEmpty())) widths = widths.map { it + short / widths.size }
        val numbers = of.columns.indices.map { it > 0 && it in of.numeric }
        val cells = all.mapIndexed { r, row -> row.mapIndexed { c, text -> broken(text, paint(r, c), widths[c], numbers[c], lines = MOST_LINES) } }
        return Table(widths, cells, cells.map { row -> maxOf(row.maxOf { it.height } + 2 * CELL_Y, if (of.blank) BLANK_ROW else 0f) })
    }

    /**
     * The table [of] made about [width] wide as a whole, its words going on in new lines. No column gets
     * narrower than its longest word, and one that was read from something no wider than its longest line.
     */
    fun rewrapped(of: Digital, width: Float): Digital {
        val all = listOf(of.columns) + of.rows
        fun paint(r: Int, c: Int) = if (r == 0) label else if (c == 0) strong else plain
        fun longest(c: Int, parts: Regex) = all.withIndex().maxOf { (r, row) -> row.getOrElse(c) { "" }.split(parts).maxOf { paint(r, c).measureText(it) } } + 1
        val room = width - 2 * EDGE - 2 * CELL_X * of.columns.size
        val words = of.columns.indices.map { longest(it, Regex("\\s+")).coerceIn(if (of.blank) Digital.range.start else Digital.set.start, WIDEST) }
        val widths = if (of.blank) {
            // Columns that were made by hand keep their shares.
            val now = of.columns.indices.map { of.widths.getOrElse(it) { Digital.WIDTH } }
            now.indices.map { (now[it] * room / now.sum()).coerceIn(minOf(words[it], Digital.range.endInclusive), Digital.range.endInclusive) }
        } else {
            val lines = of.columns.indices.map { longest(it, Regex("\n")).coerceIn(words[it], Digital.set.endInclusive) }
            // A column of sentences does not shrink to one word a line.
            val least = words.indices.map { maxOf(words[it], minOf(lines[it], SHORTEST_LINE)) }
            // Each column gets the same part of what it could still use.
            val spare = lines.sum() - least.sum()
            val part = if (spare > 0) ((room - least.sum()) / spare).coerceIn(0f, 1f) else 1f
            least.indices.map { least[it] + part * (lines[it] - least[it]) }
        }
        return of.copy(widths = widths)
    }

    private fun Table.wide() = widths.sum() + 2 * CELL_X * widths.size

    private fun titled(title: StaticLayout?) = title?.let { it.height + 18f } ?: 0f

    private inner class Grid(private val of: Digital, private val table: Table = measured(of), private val title: StaticLayout? = heading(of, table.wide() - CELL_X)) :
        Laid(table.wide() + 2 * EDGE, EDGE + titled(title) + table.heights.sum() + (if (of.rough) 26f else 0f) + EDGE - 4) {
        override fun draw(canvas: Canvas, look: DigitalLook) {
            title?.let { canvas.put(it, EDGE + CELL_X, EDGE + 6) }
            var y = EDGE + titled(title)
            fill.color = look.head
            canvas.drawRoundRect(EDGE, y, width - EDGE, y + table.heights[0], 10f, 10f, fill)
            for ((r, row) in table.cells.withIndex()) {
                var x = EDGE
                for ((c, cell) in row.withIndex()) {
                    canvas.put(cell, x + CELL_X, y + CELL_Y)
                    x += table.widths[c] + 2 * CELL_X
                }
                y += table.heights[r]
                if (r == 0 || r == table.cells.lastIndex) continue
                line.color = look.line
                line.strokeWidth = 1f
                canvas.drawLine(EDGE + CELL_X, y, width - EDGE - CELL_X, y, line)
            }
            if (of.blank) {
                // Columns are told apart by what stands in them, which here may be nothing.
                var x = EDGE
                line.color = look.line
                line.strokeWidth = 1f
                for (w in table.widths.dropLast(1)) {
                    x += w + 2 * CELL_X
                    canvas.drawLine(x, EDGE + titled(title), x, y, line)
                }
            }
            if (of.rough) canvas.drawText(roughly, EDGE + CELL_X, y + 18, small)
        }
    }

    private fun heading(of: Digital, width: Float) = of.title.takeIf { it.isNotEmpty() }?.let { broken(it, head, maxOf(width, 60f), lines = 3) }

    /** The names of the series, in rows as wide as the chart. */
    private fun legend(names: List<String>, width: Float): List<List<Pair<Int, String>>> {
        val rows = ArrayList<MutableList<Pair<Int, String>>>()
        var x = Float.MAX_VALUE
        for ((i, name) in names.withIndex()) {
            val text = TextUtils.ellipsize(name, label, width - 30, TextUtils.TruncateAt.END).toString()
            val wide = label.measureText(text) + 38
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
        private val names: List<List<Pair<Int, String>>> =
            if (of.kind == DigitalKind.Pie || of.numeric.size < 2) emptyList() else legend(of.numeric.map { of.columns[it].ifEmpty { tr("Series {0}", it) } }, CHART_WIDTH - 2 * PAD),
        /** Below the title, then below the unit, then below the names of the series. */
        private val under: Float = PAD + (title?.height ?: 0),
        private val named: Float = under + if (of.unit.isEmpty()) 0f else 22f,
        private val top: Float = named + (if (names.isEmpty()) 0f else 12f + names.size * 22f) + if (of.kind == DigitalKind.Pie) 14f else 30f,
    ) : Laid(CHART_WIDTH, top + PAD + (if (of.rough) 24f else 0f) + if (of.kind == DigitalKind.Pie) maxOf(PLOT_HEIGHT, of.rows.size * 34f) else PLOT_HEIGHT + 22f) {
        override fun draw(canvas: Canvas, look: DigitalLook) {
            title?.let { canvas.put(it, PAD, PAD - 2) }
            if (of.unit.isNotEmpty()) canvas.drawText(TextUtils.ellipsize(of.unit, label, width - 2 * PAD, TextUtils.TruncateAt.END).toString(), PAD, under + 16, label)
            for ((row, entries) in names.withIndex()) {
                var x = PAD
                val y = named + 12 + row * 22f + 9
                for ((i, name) in entries) {
                    canvas.swatch(x, y, look, i)
                    canvas.drawText(name, x + 19, y + 5, label)
                    x += label.measureText(name) + 38
                }
            }
            if (of.kind == DigitalKind.Pie) pie(canvas, look) else plot(canvas, look)
            if (of.rough) canvas.drawText(roughly, PAD, height - PAD + 2, small)
        }

        private fun plot(canvas: Canvas, look: DigitalLook) {
            val series = of.numeric.map(of::series)
            val values = series.flatten().filterNotNull()
            val bars = of.kind == DigitalKind.Bars
            // Bars are compared by their length, so they have to start at zero. Lines are not.
            val low = if (bars || values.min() in 0.0..values.max() / 2) minOf(0.0, values.min()) else values.min()
            val high = if (bars) maxOf(0.0, values.max()) else values.max()
            // An axis is only needed where the numbers do not stand on the bars themselves.
            val told = bars && labelsFit(series, (width - 2 * PAD) / of.rows.size)
            val marks = if (told) listOf(low, if (high > low) high else low + 1) else ticks(low, high)
            val left = if (told) PAD else PAD + marks.maxOf { small.measureText(short(it)) } + 12
            val right = width - PAD
            // Room for the number under a bar that hangs down.
            val bottom = top + PLOT_HEIGHT - if (told && low < 0) 18 else 0
            fun y(value: Double) = (bottom - (value - marks.first()) / (marks.last() - marks.first()) * (bottom - top)).toFloat()
            small.textAlign = Paint.Align.RIGHT
            for (mark in if (told) listOf(0.0) else marks) {
                val zero = mark == 0.0
                line.color = if (zero) look.line else look.soft
                line.alpha = if (zero) 255 else 90
                line.strokeWidth = 1.5f
                // Dotted like the paper of a canvas.
                line.pathEffect = if (zero) null else dots
                canvas.drawLine(left, y(mark), right, y(mark), line)
                if (!told) canvas.drawText(short(mark), left - 12, y(mark) + 4.5f, small)
            }
            line.pathEffect = null
            line.alpha = 255
            small.textAlign = Paint.Align.LEFT

            val count = of.rows.size
            val band = (right - left) / count
            // Where the names along the bottom are numbers, a line has to respect how far apart they are.
            val along = of.rows.map { numberOf(it[0]) }.takeIf { !bars && it.all { n -> n != null } }?.map { it!! }?.takeIf { n -> n.zipWithNext().all { (a, b) -> b > a } }
            fun x(i: Int) = if (along == null) left + (i + 0.5f) * band else left + 14 + ((along[i] - along[0]) / (along.last() - along[0]) * (right - left - 28)).toFloat()

            if (bars) bars(canvas, look, series, band, told, ::x, ::y) else lines(canvas, look, series, bottom, ::x, ::y)

            // As many names as fit beside each other.
            label.textAlign = Paint.Align.CENTER
            val widest = of.rows.maxOf { label.measureText(it[0]) }.coerceAtMost(100f) + 8
            val every = maxOf(1, kotlin.math.ceil(widest / band).toInt()).let { if (count <= 8) 1 else it }
            for (i in 0 until count step every) {
                val name = TextUtils.ellipsize(of.rows[i][0], label, maxOf(band * every - 4, 24f), TextUtils.TruncateAt.END).toString()
                canvas.drawText(name, x(i), top + PLOT_HEIGHT + 22, label)
            }
            label.textAlign = Paint.Align.LEFT
        }

        private val shape = Path()

        /** Numbers beside each other have the same number of decimals. */
        private val decimals = if (of.numeric.isEmpty()) 0 else of.numeric.flatMap(of::series).filterNotNull().maxOf { short(it).substringAfter('.', "").length }
        private fun told(number: Double) = short(number).let { if (decimals in 1..3) "%.${decimals}f".format(Locale.ROOT, number) else it }.replace('-', '\u2212')

        private fun gap(of: Int) = if (of == 1) 0f else 5f
        private fun thick(series: Int, band: Float) = minOf(if (series == 1) 64f else 46f, (band * 0.74f - gap(series) * (series - 1)) / series).coerceAtLeast(1f)

        private fun labelsFit(series: List<List<Double?>>, band: Float): Boolean {
            val room = if (series.size == 1) band - 4 else thick(series.size, band) + gap(series.size)
            return series.flatten().filterNotNull().all { value.measureText(told(it)) <= room }
        }

        private fun bars(canvas: Canvas, look: DigitalLook, series: List<List<Double?>>, band: Float, told: Boolean, x: (Int) -> Float, y: (Double) -> Float) {
            val thick = thick(series.size, band)
            val gap = if (thick < 6) minOf(2f, thick / 2) else gap(series.size)
            val all = series.size * thick + gap * (series.size - 1)
            val base = y(0.0)
            val bordered = thick >= 10
            // The border lies inside, so that a bar ends at its value.
            val edge = if (bordered) 1f else 0f
            value.textAlign = Paint.Align.CENTER
            for ((s, values) in series.withIndex()) for ((i, number) in values.withIndex()) {
                if (number == null) continue
                val from = x(i) - all / 2 + s * (thick + gap)
                val end = y(number)
                if (abs(end - base) > 2 * edge) {
                    val r = minOf(10f, thick / 3, abs(end - base) / 2)
                    val foot = minOf(3f, r)
                    // The end that says something is the round one.
                    val corners = if (number > 0) floatArrayOf(r, r, r, r, foot, foot, foot, foot) else floatArrayOf(foot, foot, foot, foot, r, r, r, r)
                    shape.rewind()
                    shape.addRoundRect(from + edge, minOf(base, end) + edge, from + thick - edge, maxOf(base, end) - edge, corners, Path.Direction.CW)
                    canvas.shape(shape, look, s, bordered)
                }
                if (told) canvas.drawText(told(number), from + thick / 2, if (number >= 0) end - 8 else end + 18, value)
            }
            value.textAlign = Paint.Align.LEFT
        }

        private fun traceCurve(path: Path, pts: List<Pair<Float, Float>>, moveFirst: Boolean, smooth: Boolean) {
            if (pts.isEmpty()) return
            if (moveFirst) path.moveTo(pts[0].first, pts[0].second) else path.lineTo(pts[0].first, pts[0].second)
            if (!smooth || pts.size < 3) {
                for (i in 1 until pts.size) path.lineTo(pts[i].first, pts[i].second)
                return
            }
            // Monotone cubic Hermite (Fritsch–Carlson) interpolation keeps peaks/troughs smooth without overshooting.
            val n = pts.size
            val dx = FloatArray(n - 1) { pts[it + 1].first - pts[it].first }
            val m = FloatArray(n - 1) { if (abs(dx[it]) < 1e-5f) 0f else (pts[it + 1].second - pts[it].second) / dx[it] }
            val tangents = FloatArray(n)
            tangents[0] = m[0]
            tangents[n - 1] = m[n - 2]
            for (i in 1 until n - 1) {
                tangents[i] = if (m[i - 1] * m[i] <= 0f) 0f else (m[i - 1] + m[i]) / 2f
            }
            for (i in 0 until n - 1) {
                if (abs(m[i]) < 1e-6f) {
                    tangents[i] = 0f
                    tangents[i + 1] = 0f
                } else {
                    val a = tangents[i] / m[i]
                    val b = tangents[i + 1] / m[i]
                    val s = a * a + b * b
                    if (s > 9f) {
                        val t = 3f / kotlin.math.sqrt(s)
                        tangents[i] = t * a * m[i]
                        tangents[i + 1] = t * b * m[i]
                    }
                }
            }
            for (i in 0 until n - 1) {
                val h = dx[i]
                val p0 = pts[i]
                val p1 = pts[i + 1]
                path.cubicTo(
                    p0.first + h / 3f, p0.second + tangents[i] * h / 3f,
                    p1.first - h / 3f, p1.second - tangents[i + 1] * h / 3f,
                    p1.first, p1.second,
                )
            }
        }

        private fun lines(canvas: Canvas, look: DigitalLook, series: List<List<Double?>>, bottom: Float, x: (Int) -> Float, y: (Double) -> Float) {
            val useSmooth = of.smooth
            // The dots of several lines would hide each other.
            val few = of.rows.size <= if (series.size == 1) 20 else 8
            val zeroY = y(0.0).coerceIn(top, bottom)
            if (series.size == 1) {
                // One line alone stands on a soft ground that fades out toward the zero baseline.
                val values = series[0]
                fill.shader = LinearGradient(0f, top, 0f, bottom, ColorUtils.setAlphaComponent(look.series[0], 64), ColorUtils.setAlphaComponent(look.series[0], 6), Shader.TileMode.CLAMP)
                var i = 0
                while (i < values.size) {
                    val from = i
                    while (i < values.size && values[i] != null) i++
                    if (i - from > 1) {
                        val pts = (from until i).map { k -> x(k) to y(values[k]!!) }
                        shape.rewind()
                        shape.moveTo(pts.first().first, zeroY)
                        traceCurve(shape, pts, moveFirst = false, smooth = useSmooth)
                        shape.lineTo(pts.last().first, zeroY)
                        shape.close()
                        fill.color = look.ink
                        canvas.drawPath(shape, fill)
                    }
                    i++
                }
                fill.shader = null
            }
            for ((s, values) in series.withIndex()) {
                shape.rewind()
                var i = 0
                while (i < values.size) {
                    val from = i
                    while (i < values.size && values[i] != null) i++
                    if (i > from) {
                        val pts = (from until i).map { k -> x(k) to y(values[k]!!) }
                        traceCurve(shape, pts, moveFirst = true, smooth = useSmooth)
                    }
                    i++
                }
                line.color = look.series[s]
                line.strokeWidth = 3f
                canvas.drawPath(shape, line)
                for ((idx, number) in values.withIndex()) {
                    // On smooth curves with many samples, keep only endpoints/isolated points dotted so the wave reads cleanly.
                    val isolated = values.getOrNull(idx - 1) == null && values.getOrNull(idx + 1) == null
                    if (number == null || (!isolated && (!few || (useSmooth && values.size > 10)))) continue
                    fill.color = look.paper
                    canvas.drawCircle(x(idx), y(number), 8f, fill)
                    fill.color = look.fills[s]
                    canvas.drawCircle(x(idx), y(number), 5f, fill)
                    line.strokeWidth = 2.5f
                    canvas.drawCircle(x(idx), y(number), 5f, line)
                }
            }
        }

        private fun pie(canvas: Canvas, look: DigitalLook) {
            val values = of.series(of.numeric[0]).map { it ?: 0.0 }
            val sum = values.sum()
            val high = height - top - PAD - if (of.rough) 24f else 0f
            val outer = PLOT_HEIGHT / 2 - 4
            val inner = outer * 0.58f
            val cx = PAD + outer + 2
            val cy = top + high / 2
            val around = RectF(cx - outer, cy - outer, cx + outer, cy + outer)
            val within = RectF(cx - inner, cy - inner, cx + inner, cy + inner)
            var from = -90f
            fun arcs(by: Float, sweep: Float) {
                // The space between two pieces is as wide inside as outside.
                val out = minOf(((GAP + by) / (outer - by) * 180 / PI).toFloat(), sweep * 0.4f)
                val inside = minOf(((GAP + by) / (inner + by) * 180 / PI).toFloat(), sweep * 0.4f)
                around.set(cx - outer + by, cy - outer + by, cx + outer - by, cy + outer - by)
                within.set(cx - inner - by, cy - inner - by, cx + inner + by, cy + inner + by)
                shape.rewind()
                shape.arcTo(around, from + out, sweep - 2 * out, true)
                shape.arcTo(within, from + sweep - inside, 2 * inside - sweep)
                shape.close()
            }
            for ((i, number) in values.withIndex()) {
                val sweep = (360 * number / sum).toFloat()
                if (sweep > 359f) {
                    shape.rewind()
                    shape.fillType = Path.FillType.EVEN_ODD
                    shape.addOval(around, Path.Direction.CW)
                    shape.addOval(within, Path.Direction.CW)
                    canvas.shape(shape, look, i)
                    shape.fillType = Path.FillType.WINDING
                } else if (sweep > 14) {
                    // A smaller piece with a thick round line about it has round corners.
                    val by = 7f
                    arcs(by, sweep)
                    line.color = look.series[i]
                    line.strokeWidth = 2 * by
                    canvas.drawPath(shape, line)
                    fill.color = look.fills[i]
                    canvas.drawPath(shape, fill)
                    line.color = look.fills[i]
                    line.strokeWidth = 2 * by - 4
                    canvas.drawPath(shape, line)
                } else if (sweep > 0) {
                    arcs(0f, sweep)
                    canvas.shape(shape, look, i, bordered = false)
                }
                from += sweep
            }
            val x = cx + outer + 34
            val step = 34f
            var y = cy - (values.size - 1) * step / 2
            for ((i, number) in values.withIndex()) {
                canvas.swatch(x, y, look, i)
                val share = if (abs(sum - 100) < 0.5) told(number) else "${told(number)} (${(100 * number / sum).roundToInt()}%)"
                val room = width - PAD - x - 21
                val name = TextUtils.ellipsize(of.rows[i][0], plain, room - strong.measureText(share) - 14, TextUtils.TruncateAt.END).toString()
                canvas.drawText(name, x + 21, y + 5, plain)
                strong.textAlign = Paint.Align.RIGHT
                canvas.drawText(share, width - PAD, y + 5, strong)
                strong.textAlign = Paint.Align.LEFT
                if (i < values.lastIndex) {
                    line.color = look.line
                    line.strokeWidth = 1f
                    canvas.drawLine(x, y + step / 2, width - PAD, y + step / 2, line)
                }
                y += step
            }
        }
    }
}
