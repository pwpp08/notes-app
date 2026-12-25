package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Extra
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.stacking
import io.github.pwpp08.notes.data.typedIn
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.reading.Clump
import io.github.pwpp08.notes.reading.ReadLine
import io.github.pwpp08.notes.reading.Sum
import io.github.pwpp08.notes.reading.converted
import io.github.pwpp08.notes.reading.sumOf
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Ruler
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.lengthName
import io.github.pwpp08.notes.ui.page.webAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Typed words, tape, sticky notes, links, tables, the ruler and sums, as far as they need no screen. */
class ThingsOnPageTest {
    private val all = listOf(
        Words("Hello\n\"world\" őű", 24f, bold = true, color = -65536), Words("on a note", on = "n"), Tape(NoteColor.Pink),
        Sticky(NoteColor.Blue, folded = true, width = 300f, height = 150f), Sticky(NoteColor.Yellow), Link(), Link("n"),
    )

    @Test fun whatIsOnAPageIsReadAsItWasWritten() {
        for (extra in all) assertEquals(extra, Extra.of(extra.json()))
    }

    @Test fun noneOfThemIsTakenForATable() {
        for (extra in all) assertNull("$extra", Digital.of(extra.json()))
        assertNull(Extra.of(Digital.blank(3, 3).json()))
    }

    @Test fun dataFromANewerVersionIsReadAsFarAsItGoes() {
        assertEquals(Tape(NoteColor.Yellow), Extra.of("""{"kind":"tape","color":"plaid","pattern":"dots"}"""))
        assertEquals(Words("a"), Extra.of("""{"kind":"text","text":"a","size":-4}"""))
        assertNull(Extra.of("""{"kind":"hologram"}"""))
        assertNull(Extra.of("nonsense"))
    }

    private fun item(id: String, z: Long, extra: Extra?) = PlacedItem(id, "p", z, ItemKind.Image, 0f, 0f, 1f, 1f, data = extra?.json(), createdAt = 0)

    @Test fun tapeLiesOverNotesAndNotesOverPictures() {
        val items = listOf(item("tape", 1, Tape(NoteColor.Pink)), item("link", 2, Link()), item("note", 3, Sticky(NoteColor.Pink)), item("text", 4, Words("a")), item("picture", 5, null))
        assertEquals(listOf("text", "picture", "note", "link", "tape"), items.sortedWith(stacking).map { it.id })
        assertNull(items.last().extra)
    }

    @Test fun anEmptyTableStaysATable() {
        val table = Digital.of(Digital.blank(3, 3).json())
        assertNotNull(table)
        assertEquals(3, table!!.columns.size)
        assertEquals(2, table.rows.size)
        assertEquals(listOf(110f, 110f, 110f), table.widths)
        val filled = table.copy(rows = listOf(listOf("a", "b", "c"), listOf("d", "e", "f")), widths = listOf(60f, 70f, 80f))
        val less = Digital.of(filled.without(column = 1).without(row = 0).json())!!
        assertEquals(listOf(listOf("d", "f")), less.rows)
        assertEquals(listOf(60f, 80f), less.widths)
        assertEquals(1, Digital.of(Digital.blank(1, 1).without(column = 0).json())!!.columns.size)
        assertEquals("a single row is only its names", 0, Digital.of(Digital.blank(1, 4).json())!!.rows.size)
        // One that was read off a picture is tidied as before.
        assertNull(Digital.of("""{"kind":"Table","columns":["",""],"rows":[["",""]]}"""))
    }

    @Test fun typedWordsAreFoundInTextAndTables() {
        assertEquals(listOf("one", "two"), typedIn(Words("one\n\ntwo").json()))
        assertEquals(listOf("x", "7"), typedIn(Digital.blank(2, 2).copy(columns = listOf("x", ""), rows = listOf(listOf("", "7"))).json()))
        assertEquals(emptyList<String>(), typedIn(Tape(NoteColor.Pink).json()))
    }

    @Test fun onlyPagesOfTheWebAreOpened() {
        assertEquals("https://example.com/a?b=c", webAddress(" example.com/a?b=c "))
        assertEquals("http://example.com", webAddress("HTTP://example.com"))
        assertEquals("https://example.com:8080/x", webAddress("example.com:8080/x"))
        for (bad in listOf("", "hello", "javascript:alert(1)", "intent://x.y/#Intent;end", "file:///sdcard/a.b", "tel:123", "content://a.b/c", "two words.com", "https://", "https://.com"))
            assertNull(bad, webAddress(bad))
    }

    // The ruler

    @Test fun aShakyLineAlongTheRulerIsStraight() {
        val turn = (14 * PI / 180).toFloat()
        val v = Viewport(2f, 30f, -50f)
        val ruler = Ruler(400f, 300f, turn)
        val guide = ruler.guide(400 * 2 + 30 - sin(turn) * 40 * 2, 300 * 2 - 50 + cos(turn) * 40 * 2, v, 2f, 5f)!!
        val points = List(30) { i -> guide.move(700f + 10 * i, 680f + 2.4f * i + 9 * sin(i * 1.7f)) }
        for (p in points) {
            val across = (p.y - (300 * 2 - 50)) * cos(turn) - (p.x - (400 * 2 + 30)) * sin(turn)
            assertEquals("on the edge, by half the line's thickness beside it", 36 * 2 + 2.5f, across, 0.05f)
        }
        assertNull("far from it nothing is guided", ruler.guide(100f, 1500f, v, 2f, 5f))
    }

    @Test fun theRulerSettlesAtRoundAngles() {
        fun degrees(at: Float) = Ruler(0f, 0f, (at * PI / 180).toFloat()).degrees
        assertEquals(0, degrees(0.7f))
        assertEquals(45, degrees(-44.3f))
        assertEquals(166, degrees(14f))
        assertEquals(172, degrees(8f))
        assertEquals("21 mm", lengthName(84f))
        assertEquals("21.0 cm", lengthName(840f))
    }

    // Sums

    @Test fun writtenSumsAreSolved() {
        assertEquals(Sum("12 × 8 + 4 =", "100"), sumOf("12 x 8 + 4 ="))
        assertEquals("100", sumOf("12·8+4=")?.answer)
        assertEquals("0.3", sumOf("0.1 + 0.2 =")?.answer)
        assertEquals("0,3", sumOf("0,1 + 0,2 =")?.answer)
        assertEquals("−5", sumOf("3 – 8 =")?.answer)
        assertEquals("4", sumOf("12 : 3 =")?.answer)
        assertEquals("30", sumOf("200 × 15% =")?.answer)
        assertEquals("21", sumOf("(3 + 4) X 3 =")?.answer)
        assertEquals("8", sumOf("2^3 =")?.answer)
        assertEquals("−10", sumOf("2 × -5 =")?.answer)
    }

    @Test fun whatIsNotPlainlyASumGetsNoAnswer() {
        for (line in listOf(
            "", "=", "12 =", "x =", "x + 4 =", "a = b =", "3 + 4", "3 + 4 = 7", "3 + 4 = 7 =", "total 3 + 4 =", "12 8 + 4 =", "1 000 + 1 =", "5 / 0 =", "0 : 0 =",
            "3 + =", "3 + + =", "200 + 10% =", "2 ( 3 + 4 ) =", "(3 + 4 =", "1,000 + 1 =", "1.2.3 + 4 =", "2^3^2 =", "F = m x a =", "-5 =", "9^999 =", "3 %4 =",
        )) assertNull("\"$line\"", sumOf(line))
    }

    // Handwriting to text

    @Test fun circledWordsKeepTheirLines() {
        fun clump(x: Float, y: Float, id: String) = Clump(Bounds(x, y, x + 40, y + 20), listOf(id))
        val lines = listOf(
            ReadLine(listOf("one two three", "ane two three"), listOf(clump(0f, 0f, "a"), clump(60f, 0f, "b"), clump(120f, 0f, "c"))),
            ReadLine(listOf("four five"), listOf(clump(0f, 40f, "d"), clump(60f, 40f, "e"))),
        )
        val found = converted(lines, setOf("b", "c", "d", "drawing"))!!
        assertEquals("two three\nfour", found.text)
        assertEquals(setOf("b", "c", "d"), found.strokes)
        assertTrue(abs(found.tall - 20) < 0.01f)
        assertNull(converted(lines, setOf("drawing")))
    }
}
