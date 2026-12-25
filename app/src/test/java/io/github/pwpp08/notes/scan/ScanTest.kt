package io.github.pwpp08.notes.scan

import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.reading.InkLine
import io.github.pwpp08.notes.reading.Scrap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class ScanTest {
    private val paper = MadeUpHand()
    private val blue = 0x2040C0
    private val red = 0xD02828
    private val black = 0x202024

    /** Two lines of writing, a frame, a red line and a highlighted word, as wide as the app's own pages twice over. */
    private val first = paper.words("the current in a loop", 200f, 380f, 34f)
    private val second = paper.words("water boils", 200f, 560f, 34f)
    private val underline = FloatArray(80) { if (it % 2 == 0) 200f + it * 6f else 410f }
    private val frame = floatArrayOf(300f, 800f, 900f, 806f, 896f, 1200f, 304f, 1196f, 300f, 800f)

    private fun sheet(ruled: Boolean) = MadeUpSheet(1400, 1900).apply {
        if (ruled) ruled(245, 90)
        write(first, 5f, blue).write(second, 5f, black)
        line(underline, 5f, red)
        line(frame, 5f, black)
        line(floatArrayOf(700f, 1450f, 1050f, 1452f), 44f, 0xFFEE50, marker = true)
        write(paper.words("mark", 720f, 1468f, 34f), 5f, black)
    }

    private val traced by lazy { trace(sheet(ruled = false).photo(), 700f) }

    /** The share of the points of [ink], in pixels, that a traced line runs past. */
    private fun TracedPage.covers(ink: List<FloatArray>, wanted: (TracedLine) -> Boolean = { true }): Float {
        val dots = lines.filter(wanted).flatMap { l ->
            (0 until l.points.size - 2 step 2).flatMap { i -> List(8) { k -> l.points[i] + (l.points[i + 2] - l.points[i]) * k / 8 to l.points[i + 1] + (l.points[i + 3] - l.points[i + 1]) * k / 8 } }
        }
        val points = ink.flatMap { p -> (p.indices step 2).map { p[it] / 2 to p[it + 1] / 2 } }
        return points.count { (x, y) -> dots.any { hypot(it.first - x, it.second - y) < 2.5f } } / points.size.toFloat()
    }

    private fun InkedWord.ink() = tracks.map { it.points }

    private fun redness(color: Int?) = if (color == null) 0 else (color shr 16 and 0xFF) - (color and 0xFF)

    @Test fun inkStaysWhereItWasAndKeepsItsColor() {
        assertEquals(700f, traced.width, 0f)
        assertEquals(950f, traced.height, 1f)
        assertEquals(Paper.Blank, traced.paper)
        assertTrue("the blue line", traced.covers(first.flatMap { it.ink() }) { redness(it.color) < -40 } > 0.93f)
        assertTrue("the red line", traced.covers(listOf(underline)) { redness(it.color) > 60 } > 0.93f)
        assertTrue("dark ink follows the theme", traced.covers(second.flatMap { it.ink() } + frame) { it.color == null && !it.marker } > 0.93f)
        // Thinning is known for splitting lines, and hairs would make the page hard to edit.
        assertTrue("${traced.lines.size} lines", traced.lines.size in 25..60)
        assertTrue(traced.lines.filter { !it.marker }.all { it.width in 1.5f..4f })
    }

    @Test fun aHighlighterBecomesOneAndTheWordOnItStaysInk() {
        val marker = traced.lines.single { it.marker }
        assertTrue("${marker.width}", marker.width in 16f..28f)
        assertEquals(350f, marker.points[0], 12f)
        val color = marker.color!!
        assertTrue("it can be seen, and seen through", color ushr 24 in 0x60..0xA0)
        assertTrue("yellow", (color shr 16 and 0xFF) > 200 && (color shr 8 and 0xFF) > 180 && (color and 0xFF) < 60)
        assertTrue(traced.covers(MadeUpHand().words("mark", 720f, 1468f, 34f).flatMap { it.ink() }) { !it.marker } > 0.8f)
    }

    @Test fun printedLinesBecomeThePaperAndNotInk() {
        val page = trace(sheet(ruled = true).photo(), 700f)
        assertEquals(Paper.Lines, page.paper)
        assertTrue(page.lines.none { l -> l.color != null && redness(l.color) < 0 && l.points.let { p -> abs(p[p.size - 2] - p[0]) } > 150 })
        assertTrue(page.covers(first.flatMap { it.ink() }) > 0.9f)
    }

    @Test fun anEmptySheetHasNoInk() {
        assertEquals(0, trace(MadeUpSheet(900, 1200).photo(), 700f).lines.size)
    }

    private val mine = MadeUpHand(lean = 0.35f, wide = 0.75f, seed = 3)
    private val notes = listOf("the current in a loop", "water boils at a point", "every matrix has a form", "ask about the exam", "currents and volts sum", "boil the lamp at home", "quick notes on power")
    private val hand by lazy { Hand.learn(notes.mapIndexed { i, t -> mine.words(t, 40f, 100f + 60 * i, 14f) }) }

    @Test fun aHandIsLearnedFromNotesAndWritesNewWords() {
        assertTrue("${hand.known}", hand.known.containsAll("aeioutnrslm".toList()))
        val made = hand.write("stone", 1)!!
        // In the measure of small letters, standing on 0.
        assertEquals(0f, made.maxOf { it.bottom }, 0.35f)
        assertTrue(made.minOf { it.top } < -1.1f)
        assertTrue(made.maxOf { it.right } - made.minOf { it.left } in 2.5f..6f)
        assertNull("a letter nobody ever wrote", hand.write("7\u03A9", 1))
        assertTrue(Hand.learn(emptyList()).isEmpty)
    }

    @Test fun wordsAreRewrittenInPlaceAndTheRestStays() {
        fun box(words: List<InkedWord>, text: String) = words.flatMap { it.tracks }.let { t ->
            PaperText(text, t.minOf { it.left } / 1400, t.minOf { it.top } / 1900, t.maxOf { it.right } / 1400, t.maxOf { it.bottom } / 1900)
        }
        val texts = traced.inkOf(listOf(box(first, "the current in a loop"), box(second, "water boils")))
        assertEquals(listOf("the current in a loop", "water boils"), texts.map { it.text })
        val new = traced.rewritten(texts, hand)
        assertEquals(7 to 7, new.words to new.all)
        assertTrue("the frame", new.page.covers(listOf(frame)) > 0.93f)
        assertTrue("the red line", new.page.covers(listOf(underline)) { redness(it.color) > 60 } > 0.93f)
        assertEquals(1, new.page.lines.count { it.marker })
        // The new words are blue too, and stand where the old ones did.
        val old = first.flatMap { it.tracks }
        val written = new.page.lines.filter { redness(it.color) < -40 }
        assertEquals(old.minOf { it.left } / 2, written.minOf { l -> Track(l.points).left }, 10f)
        assertEquals(old.maxOf { it.right } / 2, written.maxOf { l -> Track(l.points).right }, 25f)
        assertTrue("it is no longer the ink of the paper", new.page.covers(first.flatMap { it.ink() }) { redness(it.color) < -40 } < 0.9f)
    }

    @Test fun aSentenceCopiedOverTwoLinesIsSharedOutAmongThem() {
        fun line(words: List<InkedWord>) = InkLine(words.flatMap { it.tracks }.mapIndexed { i, t -> Scrap("$i", i.toLong(), t.points) })
        val lines = listOf(line(mine.words("the current in", 40f, 100f, 14f)), line(mine.words("a loop is zero", 40f, 160f, 14f)))
        val shared = copied("the current in a loop is zero", lines)
        assertEquals(listOf("the current in", "a loop is zero"), shared.map { l -> l.joinToString(" ") { it.text } })
    }
}
