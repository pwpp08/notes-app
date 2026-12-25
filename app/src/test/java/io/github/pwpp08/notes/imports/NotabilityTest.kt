package io.github.pwpp08.notes.imports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

class NotabilityTest {
    @get:Rule val files = TemporaryFolder()

    private fun read(all: Map<String, ByteArray>, sizes: PdfSizes = { emptyList() }) = files.newFile().zipOf(all).let { file ->
        assertEquals(NoteApp.Notability, appOf(file))
        ZipFile(file).use { readNotability(it, sizes) }
    }

    private fun line(y: Double) = List(20) { 50.0 + 10 * it to y }

    @Test fun cutsTheLongSheetIntoPages() {
        val page = { n: Int -> mapOf("pdfFileName" to "slides.pdf", "pageNumber" to n) }
        val session = MadeUpNotability.session(
            // Pages of the PDF are 576 by 432 here, and what follows them is a usual one.
            listOf(MadeUpNotability.Ink(line(100.0), 2f, 0xFFFF0000.toInt()), MadeUpNotability.Ink(line(500.0), 20f, 0x80FFFF00.toInt(), marker = true), MadeUpNotability.Ink(line(900.0), 2f, 0xFF000000.toInt())),
            listOf(page(1), page(2)),
            listOf(
                mapOf("documentOrigin" to "{100, 450}", "unscaledContentSize" to "{200, 80}", "figure" to mapOf("name" to "Images/a.png")),
                mapOf("documentOrigin" to "{100, 50}", "unscaledContentSize" to "{200, 80}", "attributedString" to mapOf("stringKey" to "A caf\u00E9")),
            ),
            "Typed",
        )
        val note = read(mapOf("Biology/Session.plist" to session, "Biology/PDFs/slides.pdf" to ByteArray(3), "Biology/Images/a.png" to ByteArray(3))) { listOf(4f to 3f, 4f to 3f) }
        assertEquals("Biology" to "Typed", note.title to note.body?.text)
        assertEquals(0, note.leftOut)
        assertEquals(listOf(432, 432, 756), note.pages.map { it.height })
        assertEquals(listOf(0, 1, null), note.pages.map { it.prints.singleOrNull()?.page })
        assertEquals(listOf(false, true, false), note.pages.map { it.strokes.single().marker })
        val (first, second, third) = note.pages.map { it.strokes.single() }
        assertEquals(65f to 100f, first.x.first() to first.y.first())
        assertEquals(3f, first.size * 1.6f, 0.01f)
        assertEquals(68f, second.y.first(), 0.01f)
        assertEquals(36f, third.y.first(), 0.01f)
        assertEquals("Biology/Images/a.png" to 18.0, note.pages[1].pictures.single().run { file to at.top })
        assertEquals("A caf\u00E9", note.pages[0].texts.single().text)
    }

    @Test fun readsTheNewerFile() {
        val b = MadeUpNotability
        val bundle = b.bundle(
            b.about("Physics"),
            b.stroke(2, 0, line(100.0)), b.stroke(3, 0, line(200.0), marker = true), b.stroke(4, 1, line(300.0), cut = 10), b.stroke(5, 0, line(400.0)), b.erase(6, 5),
            // The same number again: it was moved.
            b.stroke(2, 0, line(150.0)),
        )
        val note = read(mapOf("noteBundle" to bundle))
        assertEquals("Physics", note.title)
        assertEquals(0, note.leftOut)
        assertEquals(listOf(600 to 800, 600 to 800), note.pages.map { it.width to it.height })
        assertEquals(listOf(200f to true, 150f to false), note.pages[0].strokes.map { it.y.first() to it.marker }.sortedByDescending { it.first })
        assertEquals(2, note.pages[1].strokes.size)
        assertEquals(150f, note.pages[1].strokes[0].x.last(), 0.5f)
        assertNull(note.pages[1].strokes[0].pressure)
        assertEquals(0xFF0000FF.toInt() to 4f, note.pages[0].strokes.first { !it.marker }.run { color to size })
    }

    @Test fun refusesWhatIsDamaged() {
        for (bad in listOf(mapOf("a/Session.plist" to "bplist00".toByteArray() + ByteArray(60)), mapOf("noteBundle" to ByteArray(50) { 7 }))) {
            assertThrows(ImportProblem::class.java) { read(bad) }
        }
    }
}
