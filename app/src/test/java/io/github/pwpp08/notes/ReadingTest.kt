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

    private fun line(id: String, vararg points: Float) = Scrap(id, 0, points)

    /** What is left out of [ink] by this scribble. */
    private fun gone(drawn: FloatArray, vararg ink: Scrap) = scribbledOut(drawn, ink.toList()).map { it.id }.toSet()

    @Test fun aScribbleAcrossALongLineTakesAllOfIt() {
        val clean = line("line", 0f, 200f, 600f, 200f)
        val byHand = Scrap("line", 0, FloatArray(400) { i -> if (i % 2 == 0) i * 1.5f else 200f + 2 * sin(i / 30f) })
        val slanted = line("line", 200f, 100f, 400f, 300f)
        for (ink in listOf(clean, byHand, slanted)) {
            assertEquals("up and down", setOf("line"), gone(hatch(Bounds(280f, 185f, 330f, 215f), 7), ink))
        }
        assertEquals("from side to side", setOf("line"), gone(zigzag(Bounds(285f, 180f, 315f, 220f), 7), line("line", 300f, 0f, 300f, 500f)))
        assertEquals("a line that is all under it", setOf("line"), gone(hatch(Bounds(280f, 185f, 330f, 215f), 7), line("line", 285f, 200f, 325f, 200f)))
    }

    @Test fun aScribbleAcrossOneSideTakesTheShape() {
        val box = line("box", 100f, 100f, 400f, 100f, 400f, 300f, 100f, 300f, 100f, 100f)
        val round = Scrap("round", 0, letter("round", 100f, 100f, 200f, 200f).points)
        assertEquals(setOf("box"), gone(hatch(Bounds(220f, 85f, 270f, 115f), 7), box))
        assertEquals(setOf("round"), gone(hatch(Bounds(175f, 85f, 225f, 115f), 7), round))
        assertEquals("only the one", setOf("box"), gone(hatch(Bounds(220f, 85f, 270f, 115f), 7), box, line("far", 100f, 130f, 400f, 130f)))
    }

    @Test fun shadingAndWavesKeepTheirLines() {
        val box = line("box", 100f, 100f, 200f, 100f, 200f, 180f, 100f, 180f, 100f, 100f)
        assertEquals("inside", emptySet<String>(), gone(hatch(Bounds(103f, 103f, 197f, 177f), 20), box))
        assertEquals("a little over the edge", emptySet<String>(), gone(hatch(Bounds(103f, 94f, 197f, 186f), 20), box))
        val floor = line("floor", 0f, 180f, 400f, 180f)
        val roof = line("roof", 0f, 100f, 400f, 100f)
        assertEquals("filled up to its edges, over a line in it", emptySet<String>(), gone(hatch(Bounds(100f, 102f, 200f, 178f), 15), floor, roof, line("middle", 0f, 140f, 400f, 140f)))
        val wave = FloatArray(400) { i -> if (i % 2 == 0) 50f + i else 200f + 30 * sin(i / 400f * 12 * PI).toFloat() }
        assertTrue(passes(wave) >= 5)
        for (end in listOf(460f, 600f, 1500f)) assertEquals("a wave on its axis", emptySet<String>(), gone(wave, line("axis", 40f, 200f, end, 200f)))
    }

    @Test fun aCurveLeavesItsAxesAndTheirMarks() {
        val axes = listOf(line("x", 40f, 200f, 700f, 200f), line("y", 100f, 40f, 100f, 360f)) +
            (1..6).map { line("mark$it", 100f + 40 * it, 195f, 100f + 40 * it, 205f) }
        // Height and length of a wave, from a plain sine to one as steep as a loose scribble.
        for ((high, long) in listOf(40f to 251f, 80f to 126f, 60f to 63f, 120f to 126f, 90f to 63f)) for (times in listOf(2.5f, 3f, 4f)) {
            val curve = FloatArray((times * long / 2).toInt() * 2) { i ->
                val along = i / 2 * 2f
                if (i % 2 == 0) 100f + along else 200f - high * sin(along / long * 2 * PI).toFloat()
            }
            assertEquals("$times waves, $high high and $long long", emptySet<String>(), gone(curve, *axes.toTypedArray()))
            val upright = FloatArray(curve.size) { curve[if (it % 2 == 0) it + 1 else it - 1] }
            assertEquals("the same upright", emptySet<String>(), gone(upright, line("x", 200f, 40f, 200f, 700f), line("mark", 195f, 140f, 205f, 140f)))
        }
    }

    @Test fun aLooseScribbleStillTakesALineOrAWord() {
        fun loose(high: Float, long: Float) = FloatArray((3 * long).toInt() * 2) { i ->
            val along = i / 2 * 1f
            if (i % 2 == 0) 100f + along else 200f - high * sin(along / long * 2 * PI).toFloat()
        }
        assertEquals("a line", setOf("line"), gone(loose(15f, 16f), line("line", 0f, 200f, 600f, 200f)))
        val word = Scrap("word", 0, FloatArray(200) { i -> if (i % 2 == 0) 102f + 0.45f * i else 200f + 12 * sin(i / 5f) })
        assertEquals("a word in one stroke", setOf("word"), gone(loose(20f, 32f), word))
    }

    @Test fun aLineMadeBolderStays() {
        val over = FloatArray(6 * 22) { i ->
            val t = (i / 2 % 11) / 10f
            if (i % 2 == 0) 100f + 100 * (if (i / 22 % 2 == 0) t else 1 - t) else 200f + if (i / 22 % 2 == 0) 0.6f - t else t - 0.5f
        }
        assertEquals(emptySet<String>(), gone(over, line("line", 0f, 200f, 600f, 200f)))
    }

    @Test fun aWordGoesWithoutTheLineItStandsOn() {
        val word = write("a", "gone", 40f, 100f)
        val over = hatch(Bounds(36f, 96f, 90f, 118f), 9)
        for (y in listOf(107f, 115f)) {
            assertEquals(setOf("a0", "a1", "a2", "a3"), gone(over, *word.toTypedArray(), line("line", 0f, y, 600f, y)))
        }
    }

    @Test fun passesAreCounted() {
        assertEquals(1, passes(floatArrayOf(0f, 0f, 5f, 0f, 10f, 0f)))
        assertEquals(7, passes(zigzag(Bounds(0f, 0f, 100f, 20f), 6)))
    }

    @Test fun spacedTwoLineSentenceKeepsReadingOrder() {
        val line1 = write("a", "Az almafa minden", 40f, 100f)
        val line2 = write("b", "evben 185 almat termel", 40f, 150f)
        val rows = io.github.pwpp08.notes.reading.linesOf(line1 + line2)
        assertEquals(2, rows.size)
        assertTrue("top line comes first", rows[0].box.top < rows[1].box.top)
        assertEquals(line1.size, rows[0].scraps.size)
        assertEquals(line2.size, rows[1].scraps.size)
    }

    @Test fun spellcheckAcceptsCommonEnglishAndHungarianWords() {
        io.github.pwpp08.notes.reading.InkSpellcheck.load { java.io.File("src/main/assets/$it").inputStream() }
        for (word in listOf("apple", "recognize", "recognise", "alma", "almafa", "minden", "évben", "almát", "termel")) {
            assertTrue("should accept $word", io.github.pwpp08.notes.reading.InkSpellcheck.suggest(word).isEmpty())
        }
        val typo = io.github.pwpp08.notes.reading.InkSpellcheck.suggest("recobnise")
        assertTrue("suggests recognise/recognize: $typo", typo.contains("recognise") || typo.contains("recognize"))
    }

    @Test fun personalTypefaceRendersSinglePointDots() {
        val face = io.github.pwpp08.notes.reading.PersonalTypeface(
            mapOf(
                "i" to io.github.pwpp08.notes.reading.HandGlyph(
                    "i",
                    listOf(
                        io.github.pwpp08.notes.reading.GlyphStroke(listOf(0.5f to 0.45f, 0.5f to 0.75f)),
                        io.github.pwpp08.notes.reading.GlyphStroke(listOf(0.5f to 0.3f)),
                    ),
                ),
            ),
        )
        val strokes = face.render("i", 10f, 100f, 40f)
        assertEquals(2, strokes.size)
        assertTrue("dot stroke expanded into visible polygon", strokes[1].size >= 2)
    }
}
