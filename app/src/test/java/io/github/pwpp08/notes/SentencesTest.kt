package io.github.pwpp08.notes

import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.ReflowStroke
import io.github.pwpp08.notes.ui.page.writtenAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentencesTest {
    private val strokes = mutableListOf<ReflowStroke>()

    private fun stroke(id: String, left: Float, top: Float, wide: Float, tall: Float) {
        strokes += ReflowStroke(id, Bounds(left, top, left + wide, top + tall))
    }

    /** Three letters, 20 high and together 50 wide, standing on [line]. */
    private fun word(name: String, x: Float, line: Float) = repeat(3) { stroke("$name$it", x + it * 17, line - 20, 15f, 20f) }

    private fun dot(id: String, x: Float, line: Float) = stroke(id, x, line - 3, 3f, 3f)

    private fun ids(vararg words: String, more: List<String> = emptyList()) =
        (words.flatMap { w -> List(3) { "$w$it" } } + more).toSet()

    private fun at(x: Float, y: Float, sentence: Boolean) = writtenAt(strokes, x, y, sentence, slop = 8f)

    @Test fun twoTapsTakeTheWordAndThreeTheSentenceUpToItsStop() {
        word("a", 0f, 100f)
        word("b", 80f, 100f)
        dot("stop", 132f, 100f)
        word("c", 170f, 100f)
        word("d", 250f, 100f)
        assertEquals(ids("a"), at(20f, 90f, sentence = false))
        assertEquals(ids("b", more = listOf("stop")), at(100f, 90f, sentence = false))
        assertEquals(ids("a", "b", more = listOf("stop")), at(20f, 90f, sentence = true))
        assertEquals(ids("c", "d"), at(270f, 90f, sentence = true))
        assertNull(at(20f, 300f, sentence = false))
    }

    @Test fun aSentenceRunsOverLinesAndStopsAtABlankOne() {
        word("a", 0f, 100f)
        word("b", 80f, 100f)
        word("c", 0f, 140f)
        word("d", 0f, 260f)
        assertEquals(ids("a", "b", "c"), at(20f, 130f, sentence = true))
        assertEquals(ids("d"), at(20f, 250f, sentence = true))
    }

    @Test fun aCommaAColonAndADotOverAnIEndNothing() {
        word("a", 0f, 100f)
        stroke("comma", 52f, 97f, 3f, 9f)
        word("b", 80f, 100f)
        dot("low", 132f, 100f)
        dot("high", 132f, 88f)
        word("c", 170f, 100f)
        dot("tittle", 207f, 76f)
        word("d", 250f, 100f)
        assertEquals(12 + 4, at(20f, 90f, sentence = true)!!.size)
    }

    @Test fun questionAndExclamationMarksEndASentence() {
        word("a", 0f, 100f)
        stroke("mark", 53f, 78f, 4f, 15f)
        dot("under", 54f, 100f)
        word("b", 90f, 100f)
        assertEquals(ids("a", more = listOf("mark", "under")), at(20f, 90f, sentence = true))
    }

    @Test fun anUnderlineDoesNotTieWordsTogether() {
        word("a", 0f, 100f)
        word("b", 80f, 100f)
        stroke("underline", 0f, 101f, 130f, 2f)
        assertEquals(ids("a"), at(20f, 90f, sentence = false))
    }
}
