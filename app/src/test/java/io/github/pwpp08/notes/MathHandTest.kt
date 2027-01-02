package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.Scrap
import io.github.pwpp08.notes.reading.answerId
import io.github.pwpp08.notes.reading.atPowers
import io.github.pwpp08.notes.reading.saysAll
import io.github.pwpp08.notes.reading.layOut
import io.github.pwpp08.notes.reading.learnFrom
import io.github.pwpp08.notes.reading.shortId
import io.github.pwpp08.notes.reading.signBoxes
import io.github.pwpp08.notes.reading.sourcesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathHandTest {
    private fun stroke(z: Long, vararg points: Float) = Scrap("s$z", z, floatArrayOf(*points))

    // 1 + 1 =, with a digit 40 high standing at 100.
    private val sum = listOf(
        stroke(1, 0f, 70f, 12f, 60f, 10f, 100f),
        stroke(2, 40f, 80f, 60f, 80f), stroke(3, 50f, 70f, 50f, 90f),
        stroke(4, 90f, 70f, 102f, 60f, 100f, 100f),
        stroke(5, 130f, 76f, 154f, 76f), stroke(6, 131f, 88f, 155f, 88f),
    )

    @Test fun strokesThatOverlapAreOneSign() = assertEquals(listOf(1, 2, 1, 2), signBoxes(sum).map { it.size })

    // 5 x² - 1: a figure 40 high, a smaller x, its power, a minus and a one.
    private val square = listOf(
        stroke(1, 0f, 60f, 20f, 100f), stroke(2, 40f, 76f, 60f, 100f), stroke(3, 60f, 76f, 40f, 100f),
        stroke(4, 58f, 50f, 70f, 74f), stroke(5, 90f, 82f, 110f, 82f), stroke(6, 130f, 60f, 132f, 100f),
    )

    @Test fun aRaisedFigureIsAPower() {
        val parts = atPowers(square)
        assertEquals(listOf(false, true, false), parts.map { it.raised })
        assertEquals(listOf("s4"), parts[1].scraps.map { it.id })
        assertEquals(listOf(false), atPowers(sum).map { it.raised })
    }

    @Test fun aReadingThatLeftASignOutIsNotBelieved() {
        assertTrue(saysAll("1 + 1 =", sum))
        assertTrue(!saysAll("11 =", sum))
    }

    @Test fun theAnswerIsWrittenWithTheirOwnSigns() {
        val (writing, signs) = learnFrom("1 + 1 =", sum)
        assertEquals(100f, writing.base, 0.01f)
        assertEquals(40f, writing.height, 0.01f)
        assertEquals(setOf('1', '+', '='), signs.keys)
        val (strokes, _) = layOut("1", signs::get)!!
        // Their one, with its flag, stands on the line and is a digit high.
        assertEquals(3, strokes.single().size)
        assertEquals(-1f, strokes.single().minOf { it.second }, 0.01f)
        assertEquals(0f, strokes.single().maxOf { it.second }, 0.01f)
    }

    @Test fun inkThatDoesNotMatchTheTextTeachesNothing() = assertTrue(learnFrom("12 + 1 =", sum).second.isEmpty())

    @Test fun whatWasNeverSeenIsDrawn() {
        assertNotNull(layOut("x\u2081 = (1 \u00B1 \u221A5)/2, \u221212.5\u00B2") { null })
        assertNull(layOut("y") { null })
    }

    @Test fun anAnswerSaysWhatItAnswers() {
        val id = answerId(listOf("aaaaaaaa-1111-2222-3333-444444444444", "b"), "own")
        assertEquals(listOf(shortId("aaaaaaaa-1111-2222-3333-444444444444"), "b"), sourcesOf(id))
        assertTrue(sourcesOf("aaaaaaaa-1111").isEmpty())
    }
}
