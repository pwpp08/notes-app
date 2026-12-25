package io.github.pwpp08.notes

import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalKind
import io.github.pwpp08.notes.digital.numberOf
import io.github.pwpp08.notes.digital.short
import io.github.pwpp08.notes.digital.ticks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitalTest {
    @Test fun numbersAreReadAsPeopleWriteThem() {
        for ((text, number) in mapOf(
            "12.5" to 12.5, "12,5" to 12.5, "1,234" to 1234.0, "0,125" to 0.125, "1.234,5" to 1234.5, "1,234.5" to 1234.5, "1 234 567" to 1234567.0,
            "1,234,567" to 1234567.0, "\u22123" to -3.0, "45%" to 45.0, "\u20AC 1 200" to 1200.0, "1200 Ft" to 1200.0, ".5" to 0.5, "~30" to 30.0,
        )) assertEquals(text, number, numberOf(text))
        for (text in listOf("", "Sun", "2020/21", "3 of 4", "Type 1", "-", "12:30")) assertNull(text, numberOf(text))
    }

    @Test fun axesHaveRoundNumbers() {
        assertEquals(listOf(0.0, 20.0, 40.0, 60.0, 80.0), ticks(0.0, 72.0))
        assertEquals(listOf(-10.0, 0.0, 10.0, 20.0, 30.0), ticks(-4.0, 27.0, 4))
        assertEquals("0.1, 0.2, 0.3", ticks(0.1, 0.3, 2).joinToString { short(it) })
        for ((a, b) in listOf(5.0 to 5.0, 0.0 to 0.0, 1e-7 to 3e-7, 1e12 to 4e12, -3.0 to -3.0)) ticks(a, b).let {
            assertTrue("$a to $b: $it", it.first() <= a && it.last() >= b && it.size in 2..9)
        }
    }

    private val chart = Digital(DigitalKind.Bars, "Energy", listOf("Source", "2020", "2025"), listOf(listOf("Sun", "12.5", "31"), listOf("Wind", "22.1", "")), "%", rough = true)

    @Test fun savedAndReadAgain() {
        assertEquals(chart, Digital.of(chart.json()))
        assertNull(Digital.of("no json"))
        assertNull(Digital.of("""{"kind":"none","columns":[],"rows":[]}"""))
        // Rows of any length, a kind from a later version, numbers that are not text.
        val odd = Digital.of("""{"kind":"Radar","columns":["a"],"rows":[["x",1,2.5],["y"],[null,""]]}""")!!
        assertEquals(DigitalKind.Table, odd.kind)
        assertEquals(listOf("a", "", ""), odd.columns)
        assertEquals(listOf(listOf("x", "1", "2.5"), listOf("y", "", "")), odd.rows)
    }

    @Test fun offersOnlyChartsThatFitTheValues() {
        assertEquals(listOf(DigitalKind.Table, DigitalKind.Bars, DigitalKind.Lines), chart.kinds)
        assertEquals(DigitalKind.entries, chart.copy(columns = listOf("", "Share"), rows = listOf(listOf("a", "1"), listOf("b", "2"))).kinds)
        val words = chart.copy(rows = listOf(listOf("Sun", "good", "bad")))
        assertEquals(listOf(DigitalKind.Table), words.kinds)
        assertEquals("a chart whose numbers were erased", DigitalKind.Table, words.tidy().kind)
    }

    @Test fun emptyRowsAndColumnsAreLeftOut() {
        val tidy = chart.copy(columns = chart.columns + "", rows = chart.rows + listOf(listOf("", " "))).tidy()
        assertEquals(chart, tidy)
    }
}
