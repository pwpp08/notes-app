package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.Clump
import io.github.pwpp08.notes.reading.Mixup
import io.github.pwpp08.notes.reading.ReadLine
import io.github.pwpp08.notes.reading.Scrap
import io.github.pwpp08.notes.reading.find
import io.github.pwpp08.notes.reading.linesOf
import io.github.pwpp08.notes.reading.passes
import io.github.pwpp08.notes.reading.placeWords
import io.github.pwpp08.notes.reading.score
import io.github.pwpp08.notes.reading.scribbledOut
import io.github.pwpp08.notes.reading.spellings
import io.github.pwpp08.notes.ui.page.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ReadingTest {
    private var z = 0L

    /** A letter: a loop that fills this box. */
    private fun letter(id: String, x: Float, y: Float, wide: Float = 10f, tall: Float = 14f) = Scrap(
        id, z++,
        FloatArray(34) { i -> (i / 2 * PI / 8).let { a -> if (i % 2 == 0) x + wide / 2 * (1 + cos(a).toFloat()) else y + tall / 2 * (1 + sin(a).toFloat()) } },
    )

    /** Words of plain letters, with ids such as "a0", "a1". A space leaves a gap. */
    private fun write(name: String, text: String, x: Float, y: Float, climb: Float = 0f) =
        text.mapIndexedNotNull { i, c -> if (c == ' ') null else letter("$name$i", x + 12 * i, y - climb * i) }

    private fun zigzag(box: Bounds, times: Int) = FloatArray((times + 1) * 22) { i ->
        val step = i / 2 / 11
        val t = (i / 2 % 11) / 10f
        if (i % 2 == 0) (if (step % 2 == 0) t else 1 - t) * (box.right - box.left) + box.left
        else box.top + (box.bottom - box.top) * (step + t) / (times + 1)
    }

    /** Up and down while moving to the right, as some people cross out a long word. */
    private fun hatch(box: Bounds, times: Int) = FloatArray((times + 1) * 22) { i ->
        val step = i / 2 / 11
        val t = (i / 2 % 11) / 10f
        if (i % 2 == 0) box.left + (box.right - box.left) * (step + t) / (times + 1)
        else (if (step % 2 == 0) t else 1 - t) * (box.bottom - box.top) + box.top
    }

    @Test fun ruledLinesStayApart() {
        val lines = linesOf(write("a", "one two", 40f, 100f) + write("b", "three", 40f, 130f) + write("c", "four", 40f, 160f))
        assertEquals(listOf("a", "b", "c"), lines.map { it.scraps[0].id.take(1) })
        assertEquals(listOf(6, 5, 4), lines.map { it.scraps.size })
    }

    @Test fun aClimbingLineStaysTogether() =
        assertEquals(1, linesOf(write("a", "a line that climbs all the way up", 40f, 300f, climb = 1.5f)).size)

    @Test fun aWordAddedLaterGoesIntoItsLine() {
        val lines = linesOf(write("a", "one     two", 40f, 100f) + write("b", "next", 40f, 130f) + write("c", "and", 40f + 12 * 4, 100f))
        assertEquals(2, lines.size)
        assertTrue(lines[0].clumps.flatMap { it.strokes }.joinToString("").contains("a2c0c1c2a8"))
    }

    @Test fun dotsAndCommasGoToTheirLetter() {
        val text = write("a", "one two", 40f, 100f) + write("b", "three", 40f, 130f)
        val dot = letter("dot", 45f, 124f, 2f, 2f)
        val comma = letter("comma", 126f, 112f, 2f, 5f)
        val lines = linesOf(text + dot + comma)
        assertEquals(2, lines.size)
        assertTrue(lines[0].scraps.any { it.id == "comma" })
        assertTrue(lines[1].scraps.any { it.id == "dot" })
    }

    @Test fun drawingsAndRulesAreLeftOut() {
        val text = write("a", "a heading", 40f, 100f)
        val rule = Scrap("rule", z++, FloatArray(40) { if (it % 2 == 0) 40f + 6 * it / 2 else 118f })
        val circle = letter("circle", 300f, 200f, 200f, 200f)
        assertEquals(text.map { it.id }.toSet(), linesOf(text + rule + circle).flatMap { l -> l.scraps.map { it.id } }.toSet())
    }

    @Test fun columnsAreReadOneAfterTheOther() {
        val left = write("a", "left", 40f, 100f) + write("b", "more", 40f, 126f)
        val right = write("c", "right", 400f, 104f) + write("d", "side", 400f, 130f)
        assertEquals(listOf("a", "b", "c", "d"), linesOf(left + right).map { it.scraps[0].id.take(1) })
    }

    @Test fun smallAndLargeWritingOnOneCanvas() {
        val large = "big".mapIndexed { i, _ -> letter("l$i", 100f * i, 0f, 90f, 130f) }
        val lines = linesOf(large + write("s", "small words here", 0f, 400f))
        assertEquals(listOf(3, 14), lines.map { it.scraps.size })
    }

    private fun clumps(vararg edges: Pair<Int, Int>) = edges.mapIndexed { i, (l, r) -> Clump(Bounds(l.toFloat(), 0f, r.toFloat(), 14f), listOf("s$i")) }

    @Test fun wordsFallBetweenTheWidestGaps() {
        val words = placeWords("ab cd", clumps(0 to 10, 12 to 22, 32 to 42, 45 to 55))
        assertEquals(listOf(Bounds(0f, 0f, 22f, 14f), Bounds(32f, 0f, 55f, 14f)), words.map { it.box })
        assertEquals(listOf("s2", "s3"), words[1].strokes)
    }

    @Test fun wordsWithoutGapsShareTheLine() {
        val words = placeWords("abc d", clumps(0 to 50))
        assertEquals(30f, words[0].box.right, 0.1f)
        assertEquals(listOf("s0"), words[1].strokes)
    }

    @Test fun searchIgnoresAccentsAndRunsOverLines() {
        val lines = listOf(
            ReadLine(listOf("Az első mérés"), clumps(0 to 20, 30 to 60, 70 to 100)),
            ReadLine(listOf("hibája kicsi"), clumps(0 to 40, 50 to 90)),
        )
        assertEquals(listOf(Bounds(30f, 0f, 60f, 14f)), find(lines, spellings("ELSO")).single().boxes)
        assertEquals(2, find(lines, spellings("mérés hibája")).single().boxes.size)
        assertTrue(find(lines, spellings("second")).isEmpty())
        assertTrue(find(lines, spellings("  ")).isEmpty())
    }

    @Test fun otherGuessesAndMixupsAreFoundOnce() {
        val line = ReadLine(listOf("the modem", "the modern"), clumps(0 to 20, 30 to 60))
        assertEquals(1, find(listOf(line), spellings("modern")).size)
        assertEquals(1, find(listOf(line), spellings("mode")).size)
        val misread = ReadLine(listOf("matrlx"), clumps(0 to 60))
        assertTrue(find(listOf(misread), spellings("matrix")).isEmpty())
        assertEquals(1, find(listOf(misread), spellings("matrix", listOf(Mixup("i", "l")))).size)
    }

    // The handwriting test

    @Test fun aCopiedSentenceIsScored() {
        val score = score("Írj két modern példát", listOf("irj modem példát", "irj ket modern peldat"))
        assertEquals(listOf("irj", null, "modem", "példát"), score.words.map { it.read })
        assertEquals(1, score.exact)
        assertEquals(4, score.findable)
        assertEquals(listOf(Mixup("rn", "m")), score.mixups)
        assertEquals(0, score("one two", emptyList()).findable)
    }

    // Scribbling

    @Test fun aScribbleTakesTheWordUnderIt() {
        val words = write("a", "gone stays", 40f, 100f)
        val dot = letter("dot", 45f, 94f, 2f, 2f)
        val over = Bounds(36f, 96f, 90f, 118f)
        for (drawn in listOf(zigzag(over, 6), hatch(over, 9))) {
            assertEquals(setOf("a0", "a1", "a2", "a3", "dot"), scribbledOut(drawn, words + dot).map { it.id }.toSet())
        }
    }

    @Test fun writingOverInkDeletesNothing() {
        val word = write("a", "word", 40f, 100f)
        val over = Bounds(36f, 96f, 90f, 118f)
        assertTrue("a line through it", scribbledOut(floatArrayOf(36f, 107f, 60f, 107f, 70f, 107f, 80f, 107f, 85f, 107f, 90f, 107f), word).isEmpty())
        assertTrue("to and fro and to once more", scribbledOut(zigzag(over, 2), word).isEmpty())
        assertTrue("a ring around it", scribbledOut(letter("o", 30f, 90f, 80f, 40f).points, word).isEmpty())
    }

    @Test fun goingOverAWordAgainMakesItBolder() {
        val word = Scrap("m", 0, hatch(Bounds(40f, 100f, 100f, 114f), 7))
        assertTrue(scribbledOut(word.points.map { it + 0.3f }.toFloatArray(), listOf(word)).isEmpty())
    }

    @Test fun passesAreCounted() {
        assertEquals(1, passes(floatArrayOf(0f, 0f, 5f, 0f, 10f, 0f)))
        assertEquals(7, passes(zigzag(Bounds(0f, 0f, 100f, 20f), 6)))
    }
}
