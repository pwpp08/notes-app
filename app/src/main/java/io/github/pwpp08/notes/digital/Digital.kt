package io.github.pwpp08.notes.digital

import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** How the values are shown. Saved by name, and a name from a newer version is read as [Table]. */
enum class DigitalKind(private val said: String) { Table(english("Table")), Bars(english("Bars")), Lines(english("Lines")), Pie(english("Pie")); val label get() = tr(said) }

/**
 * A table or chart as text and numbers instead of a picture. Both are the same underneath: the
 * first of the [columns] names the rows, and in a chart every other one is a series.
 */
data class Digital(
    val kind: DigitalKind,
    val title: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    /** What the numbers of a chart are measured in. */
    val unit: String = "",
    /** Values were measured by eye off a picture, and the reader is told so. */
    val rough: Boolean = false,
    /** A table made by hand, whose empty rows and columns are there to be filled in. */
    val blank: Boolean = false,
    /** The least width of each column, for such a table, or of any table that was made wider or narrower. */
    val widths: List<Float> = emptyList(),
    /** Whether a [DigitalKind.Lines] chart connects points with a smooth curve instead of straight segments. */
    val smooth: Boolean = false,
) {
    /** The numbers of one series, null where there is none. */
    fun series(column: Int): List<Double?> = rows.map { numberOf(it.getOrElse(column) { "" }) }

    /** The columns that hold numbers. No more than there are colors that can be told apart. */
    val numeric: List<Int> = (1 until columns.size).filter { c -> series(c).let { n -> n.any { it != null } && n.count { it != null } >= rows.count { it.getOrElse(c) { "" }.isNotBlank() } } }.take(MOST_SERIES)

    /** True when a [DigitalKind.Lines] chart looks like a smooth wave or curved plot (changes slope smoothly). */
    fun looksSmoothCurve(): Boolean {
        if (kind != DigitalKind.Lines || numeric.isEmpty() || rows.size !in 3..30) return false
        return numeric.any { col ->
            val ys = series(col).filterNotNull()
            if (ys.size < 3) return@any false
            val diffs = ys.zipWithNext { a, b -> b - a }.filter { abs(it) > 1e-9 }
            // Turning points (crests/troughs) on rough picture-read curves indicate a wave or smooth curve.
            rough && diffs.zipWithNext().any { (d1, d2) -> (d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0) }
        }
    }

    /** The kinds that make sense for these values. */
    val kinds: List<DigitalKind> = buildList {
        add(DigitalKind.Table)
        if (numeric.isEmpty()) return@buildList
        add(DigitalKind.Bars)
        if (rows.size > 1) add(DigitalKind.Lines)
        if (numeric.size == 1 && rows.size in 2..MOST_SERIES && series(numeric[0]).all { it != null && it >= 0 } && series(numeric[0]).any { it!! > 0 }) add(DigitalKind.Pie)
    }

    /** As it can be shown: whatever is empty is left out, every row is as long as the others. */
    fun tidy(): Digital {
        if (blank) return copy(
            kind = DigitalKind.Table, title = title.trim(), columns = columns.map { it.trim() },
            rows = rows.map { row -> columns.indices.map { row.getOrElse(it) { "" }.trim() } },
            widths = columns.indices.map { widths.getOrElse(it) { WIDTH } },
            smooth = false,
        )
        val used = columns.indices.filter { c -> columns[c].isNotBlank() || rows.any { it.getOrElse(c) { "" }.isNotBlank() } }
        val kept = copy(
            title = title.trim(), unit = unit.trim(), columns = used.map { columns[it].trim() },
            rows = rows.filter { row -> row.any { it.isNotBlank() } }.map { row -> used.map { row.getOrElse(it) { "" }.trim() } },
        )
        val sized = kept.copy(widths = if (widths.isEmpty()) widths else used.map { widths.getOrElse(it) { WIDTH } })
        return if (sized.kind in sized.kinds) sized else sized.copy(kind = DigitalKind.Table)
    }

    val isEmpty get() = columns.isEmpty() || rows.isEmpty() && !blank

    fun json(): String = JSONObject().put("kind", kind.name).put("title", title).put("columns", JSONArray(columns))
        .put("rows", JSONArray(rows.map(::JSONArray))).put("unit", unit).put("rough", rough)
        .apply {
            if (kind == DigitalKind.Lines || smooth) put("smooth", smooth)
            if (blank) put("blank", true)
            if (blank || widths.isNotEmpty()) put("widths", JSONArray(widths.map { it.toDouble() }))
        }.toString()

    /** This table without one of its rows, or of its columns. The last one stays. */
    fun without(row: Int? = null, column: Int? = null) = copy(
        rows = rows.filterIndexed { i, _ -> i != row }.map { r -> r.filterIndexed { i, _ -> i != column } },
        columns = columns.filterIndexed { i, _ -> i != column },
        widths = widths.filterIndexed { i, _ -> i != column },
    ).takeIf { it.columns.isNotEmpty() } ?: this

    companion object {
        const val MOST_SERIES = 8

        /** How wide a column of a new table is, and between what it can be changed. */
        const val WIDTH = 110f
        val range = 50f..420f
        /** The same for a table that was read from something and then resized. Its text may be long. */
        val set = 24f..2000f

        /** An empty table. Its first row is the one with the names of the columns. */
        fun blank(rows: Int, columns: Int) = Digital(DigitalKind.Table, "", List(columns) { "" }, List(rows - 1) { List(columns) { "" } }, blank = true, widths = List(columns) { WIDTH })
        private const val MOST_ROWS = 60
        private const val MOST_COLUMNS = 16

        /** Null when it cannot be read. It may come from the AI or from another version of the app. */
        fun of(json: String): Digital? = try {
            val o = JSONObject(json)
            fun JSONArray.texts() = List(length()) { i -> if (isNull(i)) "" else get(i).toString() }
            val columns = o.getJSONArray("columns").texts().take(MOST_COLUMNS)
            val rows = o.getJSONArray("rows").let { all -> List(minOf(all.length(), MOST_ROWS)) { all.getJSONArray(it).texts() } }
            val blank = o.optBoolean("blank")
            val parsed = Digital(
                DigitalKind.entries.find { it.name.equals(o.optString("kind"), ignoreCase = true) } ?: DigitalKind.Table,
                o.optString("title"), columns + List((rows.maxOfOrNull { it.size } ?: 0).coerceIn(columns.size, maxOf(MOST_COLUMNS, columns.size)) - columns.size) { "" },
                rows, o.optString("unit"), o.optBoolean("rough"), blank,
                o.optJSONArray("widths")?.let { all -> List(all.length()) { all.optDouble(it, WIDTH.toDouble()).toFloat().let { w -> if (w.isFinite()) w.coerceIn(if (blank) range else set) else WIDTH } } }.orEmpty(),
                smooth = o.optBoolean("smooth", false),
            ).tidy()
            val final = if (!o.has("smooth") && parsed.looksSmoothCurve()) parsed.copy(smooth = true) else parsed
            final.takeIf { !it.isEmpty }
        } catch (_: JSONException) {
            null
        }
    }
}

/**
 * The number in a cell, with whatever is around it such as a sign for percent or money, or null.
 * A comma can stand before the decimals, as in Hungarian, or part the thousands, as in English.
 */
fun numberOf(text: String): Double? {
    val plain = text.trim().replace('\u2212', '-').replace('\u2013', '-').replace(Regex("[\\s\u00A0\u202F']"), "")
    val found = Regex("^[^\\d.,+-]{0,3}([+-]?[\\d.,]*\\d)[^\\d]{0,4}$").find(plain)?.groupValues?.get(1) ?: return null
    val comma = found.lastIndexOf(',')
    val point = found.lastIndexOf('.')
    return when {
        comma >= 0 && point >= 0 -> if (comma > point) found.replace(".", "").replace(',', '.') else found.replace(",", "")
        found.count { it == ',' } > 1 -> found.replace(",", "")
        found.count { it == '.' } > 1 -> found.replace(".", "")
        // "1,000" is a thousand and "0,125" an eighth.
        comma >= 0 -> if (Regex("[+-]?[1-9]\\d{0,2},\\d{3}").matches(found)) found.replace(",", "") else found.replace(',', '.')
        else -> found
    }.toDoubleOrNull()
}

/** Round numbers for an axis that holds [from] to [to], about [about] of them. The first and last enclose all values. */
fun ticks(from: Double, to: Double, about: Int = 5): List<Double> {
    val span = if (to > from) to - from else abs(to).takeIf { it > 0 } ?: 1.0
    val raw = span / about
    val ten = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * ten >= raw * 0.999 } * ten
    val first = floor(from / step + 1e-9).toLong()
    val last = maxOf(ceil(to / step - 1e-9).toLong(), first + 1)
    return (first..last).map { it * step }
}

/** Without the tail that binary fractions leave. */
fun short(value: Double): String =
    java.math.BigDecimal(value).round(java.math.MathContext(6)).stripTrailingZeros().let { if (abs(value) >= 1e9 || value != 0.0 && abs(value) < 1e-5) it.toString() else it.toPlainString() }

/**
 * True when selected ink strokes look like a drawn graph, plot, table, or diagram rather than
 * plain lines of handwriting.
 */
fun looksLikeDiagram(boxes: List<io.github.pwpp08.notes.ui.page.Bounds>): Boolean {
    if (boxes.size < 2) return false
    val overall = boxes.reduce { a, b -> a + b }
    val ow = overall.right - overall.left
    val oh = overall.bottom - overall.top
    if (maxOf(ow, oh) < 110f || minOf(ow, oh) < 40f) return false
    val heights = boxes.map { it.bottom - it.top }.filter { it > 0f }.sorted()
    val medH = heights.getOrElse(heights.size / 2) { 1f }.coerceAtLeast(1f)
    var graphic = 0
    var axisLike = 0
    for (b in boxes) {
        val w = b.right - b.left
        val h = b.bottom - b.top
        val hAxis = w >= 0.45f * ow && w >= 65f && h <= maxOf(22f, 0.25f * w)
        val vAxis = h >= 0.45f * oh && h >= 50f && w <= maxOf(22f, 0.25f * h)
        val bigCurve = w >= 0.40f * ow && h >= 0.35f * oh && w >= 60f && h >= 40f
        val tallMark = h > 3.5f * medH && h >= 45f
        if (hAxis || vAxis) axisLike++
        if (hAxis || vAxis || bigCurve || tallMark) graphic++
    }
    return graphic >= 2 || (axisLike >= 1 && graphic >= 1 && minOf(ow, oh) >= 55f)
}
