package io.github.pwpp08.notes.imports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SamsungTest {
    @get:Rule val files = TemporaryFolder()

    private fun MadeUpNote.read() = readSamsung(writeTo(files.newFile()))
    private fun line(y: Double) = List(20) { 100.0 + 10 * it to y + it % 3 }

    /** From github.com/bxff/samsung-notes-format (MIT), saved by a real tablet. */
    @Test fun readsTheInkOfARealNote() {
        val note = readSamsung(File("src/androidTest/assets/ThisIsTheTitle_251009_042302.sdocx"))
        assertEquals("ThisIsTheTitle", note.title)
        assertEquals(0, note.leftOut)
        val page = note.pages.single()
        assertEquals(1440 to 4072, page.width to page.height)
        assertEquals(3, page.strokes.size)
        for (s in page.strokes) {
            assertEquals(0xFF335FFF.toInt(), s.color)
            assertEquals(0.41f * 10.2f, s.size, 0.01f)
            assertTrue(s.x.all { it in 0f..1440f } && s.y.all { it in 0f..4072f })
            assertTrue(s.pressure!!.all { it in 0f..1f })
            assertEquals(s.time.sorted(), s.time.toList())
        }
        // Long and nearly empty, so it becomes one usual page.
        assertEquals(1.414, page.sheets { false }.single().area.run { height / width }, 0.001)
    }

    @Test fun readsEverythingOnAPage() {
        val at = Box(50.0, 60.0, 350.0, 260.0)
        val note = MadeUpNote("Heart", "Typed", mapOf("a.png" to ByteArray(3))).page(1000, 1414, paper = 2) {
            ink(line(300.0), 0xFF000000.toInt(), 8f)
            ink(line(400.0), 0x80FFEE00.toInt(), 30f, marker = true)
            picture("a.png", at)
            text("In a box", at)
            unknown()
        }.read()
        assertEquals("Heart", note.title)
        assertEquals("Typed", note.body?.text)
        assertEquals(1, note.leftOut)
        val page = note.pages.single()
        assertEquals(OtherPaper.Lines, page.paper)
        assertEquals(listOf(false, true), page.strokes.map { it.marker })
        assertNull(page.strokes[1].pressure)
        assertEquals(290f, page.strokes[0].x.last(), 0.01f)
        assertEquals("media/a.png" to at, page.pictures.single().run { file to this.at })
        assertEquals("In a box", page.texts.single().text)
    }

    @Test fun aLongPageIsCutWhereThePagesOfThePdfEnd() {
        val places = List(2) { Box(0.0, 1414.0 * it, 1000.0, 1414.0 * (it + 1)) }
        val page = MadeUpNote("Slides", media = mapOf("a.pdf" to ByteArray(3))).page(1000, 9000, pdf = "a.pdf", prints = places) {
            ink(line(100.0), 0xFF000000.toInt(), 8f)
            ink(line(1500.0), 0xFF000000.toInt(), 8f)
            ink(line(3000.0), 0xFF000000.toInt(), 8f)
        }.read().pages.single()
        val sheets = page.sheets { true }
        assertEquals(listOf(0, 1, null), sheets.map { it.print?.page })
        assertEquals(listOf(1, 1, 1), sheets.map { it.strokes.size })
        assertEquals(2828.0, sheets[2].area.top, 0.01)
        assertEquals(1, page.sheets { false }.size)
    }

    @Test fun aTallPageKeepsItsSize() {
        val (first, second) = MadeUpNote("Tall").page(1440, 2880) { ink(line(100.0), 0xFF000000.toInt(), 8f) }.page(1440, 2880).read().pages
        assertEquals(2880.0, first.sheets { false }.single().area.height, 0.01)
        assertEquals(listOf(false, true), listOf(first.isEmpty, second.isEmpty))
    }

    @Test fun refusesWhatIsNotANote() {
        val file = files.newFile()
        file.writeText("PK but no zip")
        assertThrows(ImportProblem::class.java) { readSamsung(file) }
        val whole = MadeUpNote("Cut").page(1000, 1414) { ink(line(1.0), 0, 8f) }
        whole.writeTo(file)
        file.writeBytes(file.readBytes().let { it.copyOf(it.size / 2) })
        assertThrows(ImportProblem::class.java) { readSamsung(file) }
        // Overflowing UTF-16 character count or negative slice size must fail as ImportProblem.
        assertThrows(ImportProblem::class.java) { Bytes(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F)).longWords() }
        assertThrows(ImportProblem::class.java) { Bytes(ByteArray(4)).part(-1) }
    }

    @Test fun plainInkFollowsTheTheme() {
        assertTrue(isPlainInk(0xFF000000.toInt(), false))
        assertTrue(isPlainInk(0xFFFFFFFF.toInt(), true))
        assertFalse(isPlainInk(0xFF000000.toInt(), true))
        assertFalse(isPlainInk(0xFF335FFF.toInt(), false))
    }

    @Test fun theNameLosesItsDate() {
        assertEquals("Biology 2", nameFrom("Biology 2_251009_042302.sdocx"))
        assertEquals("Biology", nameFrom("Biology_251009_042302 (1).sdocx"))
        assertEquals("Imported note", nameFrom("_251009_042302.sdocx"))
    }
}
