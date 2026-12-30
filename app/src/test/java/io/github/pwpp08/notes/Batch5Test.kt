package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.InkAutocomplete
import io.github.pwpp08.notes.reading.InkSpellcheck
import io.github.pwpp08.notes.reading.parseMathLine
import io.github.pwpp08.notes.reading.toLatex
import io.github.pwpp08.notes.ui.page.refinePoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch5Test {
    @Test fun refinePointsSmoothsJitterAndKeepsCornersAndEndpoints() {
        val raw = listOf(0f to 0f, 10f to 4f, 20f to 0f, 30f to 4f, 40f to 0f)
        val out = refinePoints(raw)
        assertEquals(raw.first(), out.first())
        assertEquals(raw.last(), out.last())
        assertEquals(raw.size, out.size)

        // Sharp 90-degree corner stays exact.
        val corner = listOf(0f to 0f, 20f to 0f, 20f to 20f)
        val refinedCorner = refinePoints(corner)
        assertEquals(20f, refinedCorner[1].first, 0.001f)
        assertEquals(0f, refinedCorner[1].second, 0.001f)
    }

    @Test fun spellcheckFlagsMisspellingsAndSkipsValidOrIgnoredWords() {
        assertTrue(InkSpellcheck.suggest("electrons").isEmpty())
        assertTrue(InkSpellcheck.suggest("a").isEmpty())
        assertTrue(InkSpellcheck.suggest("DNA").isEmpty())
        assertTrue(InkSpellcheck.suggest("mediom", ignored = setOf("mediom")).isEmpty())

        val suggestions = InkSpellcheck.suggest("mediom")
        assertTrue("medium" in suggestions)

        val cap = InkSpellcheck.suggest("Equaton")
        assertTrue("Equation" in cap)
    }

    @Test fun mathAssistParsesSumsGraphableFunctionsAndLatex() {
        val sum = parseMathLine("12 x 8 =")
        assertNotNull(sum)
        assertEquals("96", sum?.answer)
        assertNull(sum?.graphableFormula)
        assertTrue(sum?.latex?.contains("\\cdot") == true)

        val fn = parseMathLine("f(x) = x^2 + 3*x + 2")
        assertNotNull(fn)
        assertNull(fn?.answer)
        assertEquals("x^2 + 3*x + 2", fn?.graphableFormula)

        assertEquals("a \\cdot b - \\sqrt{x}", toLatex("a × b − sqrt(x)"))
        assertNull(parseMathLine("just a normal sentence"))
    }

    @Test fun autocompletePredictsFromPhrasesAndDocumentContext() {
        assertEquals("example", InkAutocomplete.predict("for", emptyList()))
        assertEquals("electrons", InkAutocomplete.predict("releases", emptyList()))
        assertEquals("voltage", InkAutocomplete.predict("measure the", listOf("measure the voltage carefully")))
        assertNull(InkAutocomplete.predict("", emptyList()))
    }
}
