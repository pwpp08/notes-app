package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.imports.MadeUpGoodnotes.ball
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.fountain
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.ink
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.page
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.paper
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.picture
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.stroke
import io.github.pwpp08.notes.imports.MadeUpGoodnotes.words
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.util.zip.ZipFile

class GoodnotesTest {
    @get:Rule val files = TemporaryFolder()

    private fun read(all: Map<String, ByteArray>) = files.newFile().zipOf(all).let { file ->
        assertEquals(NoteApp.Goodnotes, appOf(file))
        ZipFile(file).use { readGoodnotes(it) }
    }

    private val line = List(30) { 100.0 + 10 * it to 200.0 + it % 2 }

    @Test fun readsThePagesInTheirOrderWithWhatIsOnThem() {
        val note = read(
            mapOf(
                "index.events.pb" to Proto.list(
                    Proto(1 to "D", 30 to Proto(2 to Proto(1 to "Biology"))),
                    *paper(1, "b", "AA", null), *paper(2, "a", "AA", 1), *paper(3, "c", null, null, 500f, 400f),
                    // One that was thrown away later.
                    *paper(4, "d", null, null), Proto(1 to page(4), 163 to Proto(1 to "x")),
                ),
                ink(1) to Proto.list(
                    *stroke("S1", ball(line, 4f), red = 1f), *stroke("S2", ball(line, 30f), marker = true, moved = 5f to 50f), *stroke("S3", ball(line, 4f), erased = true),
                    *picture("P", "BB", 300f, 400f, 100f, 60f), *words("T", "In a box", 10f, 20f, 200f, 50f), Proto(1 to "U"), Proto(99 to Proto(1 to "new")),
                ),
                ink(2) to ByteArray(0), ink(3) to ByteArray(0),
                "attachments/AA" to ByteArray(3), "attachments/BB" to ByteArray(3),
            ),
        )
        assertEquals("Biology", note.title)
        assertEquals(1, note.leftOut)
        assertEquals(listOf(1, 0, null), note.pages.map { it.prints.singleOrNull()?.page })
        assertEquals(500 to 400, note.pages[2].width to note.pages[2].height)
        val page = note.pages[1]
        assertEquals(listOf(false, true), page.strokes.map { it.marker })
        val (first, second) = page.strokes
        assertEquals(0xFFFF0000.toInt(), first.color)
        assertEquals(11f / 3, first.size, 0.01f)
        assertNull(first.pressure)
        assertEquals(390f, first.x.last(), 0.01f)
        assertEquals(105f to 250f, second.x.first() to second.y.first())
        assertEquals(0x80, second.color ushr 24)
        assertEquals("attachments/BB" to Box(250.0, 370.0, 350.0, 430.0), page.pictures.single().run { file to at })
        assertEquals("In a box", page.texts.single().text)
    }

    @Test fun pressingHarderMakesInkThicker() {
        val points = List(40) { Triple(100.0 + 10 * it, 300.0, 2.0 + it % 20 * 0.2) }
        val stroke = read(mapOf("index.notes.pb" to Proto.list(Proto(1 to "A", 2 to "notes/A")), "notes/A" to Proto.list(*stroke("S", fountain(points))))).pages.single().strokes.single()
        fun thick(i: Int) = stroke.size * (0.5f + 1.1f * stroke.pressure!![i])
        assertEquals(2f, thick(0), 0.2f)
        assertEquals(5.8f, stroke.pressure!!.indices.maxOf(::thick), 0.1f)
    }

    /** From the description of LZ4: three letters, then nine more from three back, then two letters. */
    @Test fun unpacksWhatPointsBack() {
        val block = Little().u8(0x35).add("abc".toByteArray()).u16(3).u8(0x20).add("xy".toByteArray()).done()
        val all = Little().i32(0x31347662).i32(14).i32(block.size).add(block).i32(0x24347662).done()
        assertArrayEquals("abcabcabcabcxy".toByteArray(), unpackApple(Part(ByteBuffer.wrap(all))))
        assertThrows(ImportProblem::class.java) { unpackApple(Part(ByteBuffer.wrap(Little().i32(0x31347662).i32(9).i32(4).u8(0x01).u16(3).u8(0).done()))) }
    }

    @Test fun refusesWhatIsDamaged() {
        val file = files.newFile().zipOf(mapOf("index.events.pb" to ByteArray(20) { -1 }))
        assertThrows(ImportProblem::class.java) { ZipFile(file).use { readGoodnotes(it) } }
    }
}
