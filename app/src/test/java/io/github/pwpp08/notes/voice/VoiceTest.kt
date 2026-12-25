package io.github.pwpp08.notes.voice

import io.github.pwpp08.notes.ui.page.Bounds
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class VoiceTest {
    @Test fun framesComeBackAsWrittenAndACutOneIsLeftOut() {
        val frames = listOf(ByteArray(5) { 1 }, ByteArray(3000) { it.toByte() }, ByteArray(300) { 3 })
        val bytes = ByteArrayOutputStream().also { to -> frames.forEach { Adts.write(to, it, 44_100) } }.toByteArray()
        fun read(from: ByteArray) = mutableListOf<ByteArray>().also { all -> Adts.read(ByteArrayInputStream(from)) { frame, rate -> assertEquals(44_100, rate); all += frame } }
        read(bytes).zip(frames).forEach { (got, given) -> assertArrayEquals(given, got) }
        assertEquals(3, read(bytes).size)
        assertEquals(2, read(bytes.copyOf(bytes.size - 1)).size)
        assertEquals(2, read(bytes.copyOf(bytes.size - 304)).size)
        // AAC-LC, 44100 a second, one channel.
        assertArrayEquals(byteArrayOf(0x12, 0x08), Adts.config(44_100))
    }

    /** Letters 14 wide and 20 high, 3 apart, one every 400 ms. */
    private fun letters(count: Int, x: Float, y: Float, at: Long, id: String) =
        List(count) { i -> Written("$id$i", at + 400L * i, Bounds(x + 17 * i, y, x + 17 * i + 14, y + 20)) }

    private fun word(touched: Written, all: List<Written>) = wordOf(touched, all).map { it.id }.sorted()

    @Test fun aWordIsWhatStandsCloseAndWasWrittenTogether() {
        val one = letters(4, 0f, 0f, 1_000, "a")
        val two = letters(3, 85f, 0f, 3_000, "b")
        val below = letters(4, 0f, 32f, 5_000, "c")
        val all = one + two + below
        assertEquals(listOf("a0", "a1", "a2", "a3"), word(one[3], all))
        assertEquals(1_000L, wordOf(one[3], all).minOf { it.at })
        assertEquals(listOf("b0", "b1", "b2"), word(two[0], all))
        assertEquals(listOf("c0", "c1", "c2", "c3"), word(below[1], all))
    }

    @Test fun aDotJoinsItsLetterButALaterAdditionDoesNot() {
        val letters = letters(3, 0f, 0f, 1_000, "a")
        val dot = Written("dot", 3_000, Bounds(20f, -9f, 22f, -7f))
        val later = Written("later", 600_000, Bounds(52f, 0f, 66f, 20f))
        val all = letters + dot + later
        assertTrue("dot" in word(letters[0], all))
        assertEquals(word(letters[0], all), word(dot, all))
        assertEquals(listOf("later"), word(later, all))
    }

    @Test fun aPlayerGoesBesideTheWordWhereThereIsRoom() {
        val paper = Bounds(0f, 0f, 840f, 1188f)
        val word = Bounds(100f, 300f, 180f, 330f)
        fun place(word: Bounds, vararg ink: Bounds) = besides(word, paper) { box -> (ink.toList() + word).any { it.touches(box) } }
        assertEquals("above", Bounds(100f, 224f, 380f, 288f), place(word))
        val before = Bounds(90f, 250f, 400f, 280f)
        assertEquals("right of it, when there are lines above", 192f, place(word, before)!!.left)
        val row = Bounds(100f, 300f, 800f, 330f)
        assertTrue("under it, when the line is full", place(row, before, Bounds(90f, 100f, 400f, 240f))!!.top >= 330)
        val edge = place(Bounds(780f, 300f, 820f, 330f))!!
        assertTrue("on the paper: $edge", edge.right <= 840)
        assertTrue(place(Bounds(100f, 10f, 180f, 40f))!!.top >= 0)
        assertNull("a full page", place(word, paper))
    }

    @Test fun distanceIsToTheLineAndNotOnlyToItsPoints() {
        val line = floatArrayOf(0f, 0f, 100f, 0f)
        assertEquals(3f, distance(50f, 3f, line), 0.001f)
        assertEquals(5f, distance(103f, 4f, line), 0.001f)
        assertEquals(5f, distance(3f, 4f, floatArrayOf(0f, 0f)), 0.001f)
    }

    @Test fun stretchesCoverAllAndLeaveNoCrumbs() {
        val ten = Voice.STRETCH
        for (length in listOf(1L, 60_000, ten, ten + 1, ten * 4 / 3, ten * 4 / 3 + 1, ten * 2, ten * 9 + 77)) {
            val all = Voice.stretches(length)
            assertEquals(0L, all.first().first)
            assertEquals(length, all.last().last + 1)
            all.zipWithNext().forEach { (a, b) -> assertEquals(a.last + 1, b.first) }
            assertTrue("$length", all.all { it.last - it.first < 14 * 60_000 })
        }
        assertEquals(1, Voice.stretches(ten + 60_000).size)
        assertEquals(2, Voice.stretches(ten * 2).size)
    }

    @Test fun wordsKeepTheirPlaceInAPassage() {
        val words = listOf(Word(0, 300, "\u00C1rv\u00EDz."), Word(400, 700, "Then"), Word(9_000, 9_200, "more"))
        assertEquals(words, wordsOf(words.toJson()))
        assertEquals(emptyList<Word>(), wordsOf("not json"))
        val (first, second) = Passage.of(words)
        assertEquals("\u00C1rv\u00EDz. Then", first.text)
        assertEquals("\u00C1rv\u00EDz.", first.wordAt(0).text)
        assertEquals("Then", first.wordAt(7).text)
        assertEquals("Then", first.wordAt(first.text.length).text)
        assertEquals(1, first.saidAt(650))
        assertEquals(9_000L, second.start)
        assertEquals(emptyList<Passage>(), Passage.of(emptyList()))
    }
}
