package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr

/** A page as it will be here: the part [area] of a page in the other app, on one page of a PDF or on plain paper. */
class OtherSheet(
    val area: Box,
    val print: OtherPrint?,
    val paper: OtherPaper?,
    val dark: Boolean,
    val strokes: List<OtherStroke>,
    val pictures: List<OtherPicture>,
    val texts: List<OtherText>,
)

private class Placed(val top: Double, val bottom: Double, val stroke: OtherStroke? = null, val picture: OtherPicture? = null, val text: OtherText? = null) {
    val middle get() = (top + bottom) / 2
}

/**
 * Cuts a page where one page of a PDF ends and the next begins, because Samsung Notes can keep a
 * whole PDF on one long page. What was written below or between them gets plain paper.
 * [printed] tells which PDF pages can be shown as paper; others are left to the caller.
 */
fun OtherPage.sheets(printed: (OtherPrint) -> Boolean): List<OtherSheet> {
    val things = strokes.map { Placed(it.y.min().toDouble(), it.y.max().toDouble(), stroke = it) } +
        pictures.map { Placed(it.at.top, it.at.bottom, picture = it) } + texts.map { Placed(it.at.top, it.at.bottom, text = it) }
    fun sheet(area: Box, print: OtherPrint?, on: List<Placed>) = OtherSheet(
        area, print, paper, color?.let(::isDark) == true,
        on.mapNotNull { it.stroke }, on.mapNotNull { it.picture }, on.mapNotNull { it.text },
    )

    val papers = prints.filter { printed(it) && it.at.width > 0 && it.at.height > 0 }.sortedBy { it.at.top }
    if (papers.isEmpty()) {
        // A page without an end is saved far longer than what is on it. Pages twice as tall as wide are of that size.
        val used = things.maxOfOrNull { it.bottom } ?: 0.0
        val usual = width * LONG
        val long = if (height > 2.5 * width) (used + 0.1 * width).coerceIn(usual, maxOf(usual, height.toDouble())) else height.toDouble()
        return listOf(sheet(Box(0.0, 0.0, width.toDouble(), long), null, things))
    }

    val near = 0.03 * width
    val on = papers.associateWith { ArrayList<Placed>() }
    val between = sortedMapOf<Int, ArrayList<Placed>>()
    for (t in things) {
        val at = papers.firstOrNull { t.middle >= it.at.top - near && t.middle <= it.at.bottom + near }
        if (at != null) on.getValue(at) += t else between.getOrPut(papers.count { it.at.top < t.middle }) { ArrayList() } += t
    }
    return buildList {
        for (i in 0..papers.size) {
            between[i]?.let { loose ->
                val top = if (i == 0) 0.0 else papers[i - 1].at.bottom
                val bottom = if (i < papers.size) papers[i].at.top else maxOf(top + width * LONG, loose.maxOf { it.bottom } + 0.1 * width)
                add(sheet(Box(0.0, top, width.toDouble(), maxOf(bottom, top + 1)), null, loose))
            }
            papers.getOrNull(i)?.let { add(sheet(it.at, it, on.getValue(it))) }
        }
    }
}

/** An A4 page is this much taller than wide. */
private const val LONG = 1.414

internal fun isDark(color: Int) = (color shr 16 and 0xFF) * 0.3 + (color shr 8 and 0xFF) * 0.59 + (color and 0xFF) * 0.11 < 90

/** Ink that is black on light paper, or white on dark paper, rather than of a color of its own. */
internal fun isPlainInk(color: Int, darkPaper: Boolean): Boolean {
    val parts = listOf(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF)
    if (color ushr 24 != 0xFF || parts.max() - parts.min() > 16) return false
    return if (darkPaper) parts.min() >= 0xC8 else parts.max() <= 0x40
}

/** A name for the document from that of its file. Samsung Notes ends it with the date and the time. */
internal fun nameFrom(file: String) = file.substringAfterLast('/').replace(Regex("\\.(sdocx|goodnotes|note|ntb|nbn|one|zip)$", RegexOption.IGNORE_CASE), "")
    .replace(Regex("_\\d{6}_\\d{6}( ?\\(\\d+\\))?$"), "").trim().ifEmpty { tr("Imported note") }
