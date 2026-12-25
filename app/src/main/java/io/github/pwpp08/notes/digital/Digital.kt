package io.github.pwpp08.notes.digital

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** How the values are shown. Saved by name, and a name from a newer version is read as [Table]. */
enum class DigitalKind(val label: String) { Table("Table"), Bars("Bars"), Lines("Lines"), Pie("Pie") }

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
) {
    /** The numbers of one series, null where there is none. */
    fun series(column: Int): List<Double?> = rows.map { numberOf(it.getOrElse(column) { "" }) }

    /** The columns that hold numbers. No more than there are colors that can be told apart. */
    val numeric: List<Int> = (1 until columns.size).filter { c -> series(c).let { n -> n.any { it != null } && n.count { it != null } >= rows.count { it.getOrElse(c) { "" }.isNotBlank() } } }.take(MOST_SERIES)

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
        val used = columns.indices.filter { c -> columns[c].isNotBlank() || rows.any { it.getOrElse(c) { "" }.isNotBlank() } }
        val kept = copy(
            title = title.trim(), unit = unit.trim(), columns = used.map { columns[it].trim() },
            rows = rows.filter { row -> row.any { it.isNotBlank() } }.map { row -> used.map { row.getOrElse(it) { "" }.trim() } },
        )
        return if (kept.kind in kept.kinds) kept else kept.copy(kind = DigitalKind.Table)
    }

    val isEmpty get() = columns.isEmpty() || rows.isEmpty()

    fun json(): String = JSONObject().put("kind", kind.name).put("title", title).put("columns", JSONArray(columns))
        .put("rows", JSONArray(rows.map(::JSONArray))).put("unit", unit).put("rough", rough).toString()

    companion object {
        const val MOST_SERIES = 8
        private const val MOST_ROWS = 60
        private const val MOST_COLUMNS = 16

        /** Null when it cannot be read. It may come from the AI or from another version of the app. */
        fun of(json: String): Digital? = try {
            val o = JSONObject(json)
            fun JSONArray.texts() = List(length()) { i -> if (isNull(i)) "" else get(i).toString() }
            val columns = o.getJSONArray("columns").texts().take(MOST_COLUMNS)
            val rows = o.getJSONArray("rows").let { all -> List(minOf(all.length(), MOST_ROWS)) { all.getJSONArray(it).texts() } }
            Digital(
                DigitalKind.entries.find { it.name.equals(o.optString("kind"), ignoreCase = true) } ?: DigitalKind.Table,
                o.optString("title"), columns + List((rows.maxOfOrNull { it.size } ?: 0).coerceIn(columns.size, maxOf(MOST_COLUMNS, columns.size)) - columns.size) { "" },
                rows, o.optString("unit"), o.optBoolean("rough"),
            ).tidy().takeIf { !it.isEmpty }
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
