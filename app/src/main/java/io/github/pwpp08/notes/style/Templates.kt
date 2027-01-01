package io.github.pwpp08.notes.style

import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

/** The groups the paper of a page is chosen from. */
enum class PaperGroup(private val said: String) {
    Basic(english("Basic")), Academic(english("Academic")), Planners(english("Planners")), Journals(english("Journals"));

    val label get() = tr(said)
}

/**
 * A printed page beyond the four plain papers, saved in pages.template by [key]. A version that
 * does not know the key, or not the column, shows [base] instead.
 */
enum class Template(val key: String, private val said: String, val group: PaperGroup, val base: Paper) {
    Narrow("narrow", english("Lined (narrow)"), PaperGroup.Basic, Paper.Lines),
    Wide("wide", english("Lined (wide)"), PaperGroup.Basic, Paper.Lines),
    Fine("fine", english("Squared (small)"), PaperGroup.Basic, Paper.Grid),
    Margin("margin", english("Margin"), PaperGroup.Academic, Paper.Lines),
    Cornell("cornell", english("Cornell"), PaperGroup.Academic, Paper.Lines),
    Columns("columns", english("Two columns"), PaperGroup.Academic, Paper.Lines),
    Graph("graph", english("Graph paper"), PaperGroup.Academic, Paper.Grid),
    Music("music", english("Music"), PaperGroup.Academic, Paper.Blank),
    Daily("daily", english("Day plan"), PaperGroup.Planners, Paper.Blank),
    Weekly("weekly", english("Week plan"), PaperGroup.Planners, Paper.Blank),
    Monthly("monthly", english("Month plan"), PaperGroup.Planners, Paper.Blank),
    Todo("todo", english("To-do list"), PaperGroup.Planners, Paper.Lines),
    Gratitude("gratitude", english("Gratitude"), PaperGroup.Journals, Paper.Blank),
    Reading("reading", english("Reading log"), PaperGroup.Journals, Paper.Blank),
    Habits("habits", english("Habits"), PaperGroup.Journals, Paper.Blank),
    Meeting("meeting", english("Meeting"), PaperGroup.Journals, Paper.Blank);

    val label get() = tr(said)

    companion object {
        fun of(key: String?) = entries.find { it.key == key }
    }
}

/** One thing printed on a template, in page units from the page's own corner. */
sealed interface Print {
    /** [strong] lines divide, the others only guide the pen. */
    data class Line(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val strong: Boolean = false) : Print

    /** A tinted area, such as the head of a table. */
    data class Shade(val left: Float, val top: Float, val right: Float, val bottom: Float) : Print

    /** Words, with their baseline at [y]. */
    class Words(val text: String, val x: Float, val y: Float, val size: Float) : Print
}

private class Sheet(val w: Float, val h: Float) {
    val out = ArrayList<Print>()
    val edge = w * 0.06f

    fun line(x0: Float, y0: Float, x1: Float, y1: Float, strong: Boolean = false) = out.add(Print.Line(x0, y0, x1, y1, strong))

    fun rows(from: Float, to: Float, apart: Float, left: Float = 0f, right: Float = w) {
        var y = from
        while (y < to) {
            line(left, y, right, y)
            y += apart
        }
    }

    fun squares(apart: Float, strongEvery: Int = 0) {
        var i = 1
        while (i * apart < h) {
            line(0f, i * apart, w, i * apart, strongEvery > 0 && i % strongEvery == 0)
            i++
        }
        i = 1
        while (i * apart < w) {
            line(i * apart, 0f, i * apart, h, strongEvery > 0 && i % strongEvery == 0)
            i++
        }
    }

    fun words(text: String, x: Float, y: Float, size: Float = 20f) = out.add(Print.Words(text, x, y, size))

    /** A headline with a rule under it. */
    fun head(text: String, y: Float = 70f) {
        words(text, edge, y, 30f)
        line(edge, y + 18, w - edge, y + 18, strong = true)
    }

    /** A named block with writing lines in it. */
    fun part(text: String, left: Float, top: Float, right: Float, bottom: Float, apart: Float = 34f) {
        out.add(Print.Shade(left, top, right, top + 34))
        words(text, left + 10, top + 24, 18f)
        rows(top + 34 + apart, bottom, apart, left, right)
    }

    /** A little box to tick. */
    fun tick(x: Float, y: Float, side: Float = 16f) {
        line(x, y, x + side, y, true)
        line(x, y + side, x + side, y + side, true)
        line(x, y, x, y + side, true)
        line(x + side, y, x + side, y + side, true)
    }

    fun table(left: Float, top: Float, right: Float, bottom: Float, columns: FloatArray, rows: Int) {
        val high = (bottom - top) / rows
        for (i in 0..rows) line(left, top + i * high, right, top + i * high, i == 0 || i == 1 || i == rows)
        for (share in columns) line(left + share * (right - left), top, left + share * (right - left), bottom, true)
        line(left, top, left, bottom, true)
        line(right, top, right, bottom, true)
    }
}

/** All that is printed on a page of this size. The same for the screen and for a PDF. */
fun prints(template: Template, w: Float, h: Float): List<Print> = Sheet(w, h).apply {
    val right = w - edge
    val foot = h - edge
    val mid = w / 2
    when (template) {
        Template.Narrow -> rows(24f, h, 24f)
        Template.Wide -> rows(46f, h, 46f)
        Template.Fine -> squares(16f)
        Template.Margin -> {
            rows(96f, h, 32f)
            line(w * 0.13f, 0f, w * 0.13f, h, true)
        }
        Template.Cornell -> {
            val summary = h * 0.8f
            words(tr("Cues"), edge, 60f)
            words(tr("Notes"), w * 0.3f + 14, 60f)
            line(0f, 80f, w, 80f, true)
            line(w * 0.3f, 0f, w * 0.3f, summary, true)
            rows(112f, summary - 8, 32f, w * 0.3f, w)
            line(0f, summary, w, summary, true)
            words(tr("Summary"), edge, summary + 30)
            rows(summary + 64, h - 12, 32f)
        }
        Template.Columns -> {
            rows(96f, h, 32f)
            line(mid, 64f, mid, h, true)
            line(0f, 64f, w, 64f, true)
        }
        Template.Graph -> squares(12f, strongEvery = 5)
        Template.Music -> {
            var top = 80f
            while (top + 40 < h - 40) {
                for (i in 0..4) line(edge, top + i * 10, right, top + i * 10, true)
                line(edge, top, edge, top + 40, true)
                line(right, top, right, top + 40, true)
                top += 100
            }
        }
        Template.Daily -> {
            head(tr("Day plan"))
            words(tr("Date"), w * 0.66f, 70f)
            part(tr("Schedule"), edge, 120f, mid - 10, foot, 38f)
            for (i in 0..(((foot - 192) / 38).toInt()).coerceAtMost(15)) words("${6 + i}", edge + 4, 182f + i * 38, 14f)
            part(tr("Priorities"), mid + 10, 120f, right, h * 0.36f)
            part(tr("To do"), mid + 10, h * 0.39f, right, h * 0.7f)
            part(tr("Notes"), mid + 10, h * 0.73f, right, foot)
        }
        Template.Weekly -> {
            head(tr("Week plan"))
            val days = listOf(tr("Monday"), tr("Tuesday"), tr("Wednesday"), tr("Thursday"), tr("Friday"), tr("Saturday"), tr("Sunday"), tr("Notes"))
            val high = (foot - 110) / 4
            for ((i, day) in days.withIndex()) {
                val left = if (i % 2 == 0) edge else mid + 8
                val top = 110 + (i / 2) * high
                part(day, left, top, left + mid - edge - 8, top + high - 10, 30f)
            }
        }
        Template.Monthly -> {
            head(tr("Month plan"))
            val days = listOf(tr("Mon"), tr("Tue"), tr("Wed"), tr("Thu"), tr("Fri"), tr("Sat"), tr("Sun"))
            val wide = (right - edge) / 7
            out.add(Print.Shade(edge, 110f, right, 144f))
            for ((i, day) in days.withIndex()) words(day, edge + i * wide + 8, 134f, 16f)
            val bottom = minOf(foot, 144 + 6 * wide * 1.3f)
            val high = (bottom - 144) / 6
            for (i in 0..6) line(edge, 144 + i * high, right, 144 + i * high, true)
            for (i in 0..7) line(edge + i * wide, 110f, edge + i * wide, bottom, true)
            if (foot - bottom > 80) part(tr("Notes"), edge, bottom + 20, right, foot)
        }
        Template.Todo -> {
            head(tr("To-do list"))
            var y = 140f
            while (y < foot) {
                tick(edge, y - 22)
                line(edge + 30, y, right, y)
                y += 40
            }
        }
        Template.Gratitude -> {
            head(tr("Gratitude"))
            words(tr("Date"), w * 0.66f, 70f)
            part(tr("I am grateful for"), edge, 120f, right, h * 0.4f, 40f)
            part(tr("What went well today"), edge, h * 0.43f, right, h * 0.7f, 40f)
            part(tr("Tomorrow I will"), edge, h * 0.73f, right, foot, 40f)
        }
        Template.Reading -> {
            head(tr("Reading log"))
            out.add(Print.Shade(edge, 120f, right, 160f))
            words(tr("Title"), edge + 8, 146f, 16f)
            words(tr("Author"), edge + 0.45f * (right - edge) + 8, 146f, 16f)
            words(tr("Rating"), edge + 0.8f * (right - edge) + 8, 146f, 16f)
            table(edge, 120f, right, foot, floatArrayOf(0.45f, 0.8f), ((foot - 120) / 44).toInt().coerceAtLeast(2))
        }
        Template.Habits -> {
            head(tr("Habits"))
            words(tr("Month"), w * 0.66f, 70f)
            val rows = ((foot - 150) / 30).toInt().coerceIn(2, 32)
            val names = edge + (right - edge) * 0.14f
            val wide = (right - names) / 8
            val high = (foot - 150) / rows
            for (i in 0..rows) line(edge, 150 + i * high, right, 150 + i * high, i == 0 || i == rows)
            for (i in 0..8) line(names + i * wide, 120f, names + i * wide, foot, true)
            line(edge, 150f, edge, foot, true)
            words(tr("Day"), edge + 6, 142f, 16f)
            for (i in 1 until rows) words("$i", edge + 8, 150 + i * high + high * 0.7f, 14f)
        }
        Template.Meeting -> {
            head(tr("Meeting"))
            words(tr("Date"), w * 0.66f, 70f)
            part(tr("Who was there"), edge, 120f, right, h * 0.2f)
            part(tr("Notes"), edge, h * 0.23f, right, h * 0.68f)
            part(tr("To do"), edge, h * 0.71f, right, foot)
        }
    }
}.out

/** The colors a page can be, saved in pages.paperTint by [key]. Null there is the theme's own paper. */
enum class PaperTint(val key: String, private val said: String, val paper: Int, val line: Int, val dot: Int) {
    White("white", english("White"), 0xFFFFFFFF.toInt(), 0xFFE9EDF3.toInt(), 0xFFD9D9D9.toInt()),
    Cream("cream", english("Cream"), 0xFFFAF3E0.toInt(), 0xFFE8DFC8.toInt(), 0xFFD5CBB3.toInt()),
    Gray("gray", english("Gray"), 0xFFE6E6E8.toInt(), 0xFFD4D4D8.toInt(), 0xFFBDBDC2.toInt()),
    Peach("peach", english("Peach"), 0xFFFBE9DA.toInt(), 0xFFEED6C2.toInt(), 0xFFDDBFA6.toInt()),
    Rose("rose", english("Rose"), 0xFFF9E1E6.toInt(), 0xFFEBCBD2.toInt(), 0xFFD9B0BA.toInt()),
    Blue("blue", english("Blue"), 0xFFE0EEF6.toInt(), 0xFFCADDE9.toInt(), 0xFFAFC8D8.toInt()),
    Mint("mint", english("Mint"), 0xFFE2F1E4.toInt(), 0xFFCBE0CE.toInt(), 0xFFAECBB2.toInt()),
    Dark("dark", english("Dark"), 0xFF1E1E22.toInt(), 0xFF2D2E34.toInt(), 0xFF42444C.toInt()),
    Black("black", english("Black"), 0xFF000000.toInt(), 0xFF1D1D20.toInt(), 0xFF333338.toInt());

    val label get() = tr(said)
    val night get() = this == Dark || this == Black

    companion object {
        fun of(key: String?) = entries.find { it.key == key }
    }
}

/** Which way the pages of a notebook follow each other, saved in docs.layout by [key]. */
enum class PageFlow(val key: String?, private val said: String) {
    Down(null, english("Vertical")), Across("across", english("Horizontal")), Pairs("pairs", english("2-page horizontal"));

    val label get() = tr(said)

    companion object {
        fun of(key: String?) = entries.find { it.key == key } ?: Down
    }
}
