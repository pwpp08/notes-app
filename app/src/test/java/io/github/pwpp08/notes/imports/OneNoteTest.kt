package io.github.pwpp08.notes.imports

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class OneNoteTest {
    private val ink = List(200) { 1270 + 40 * it to 2540 - 30 * (it % 5) }
    private val section = MadeUpOneNote().write(
        mapOf(2 to MadeUpOneNote.page("The heart", ink, ByteArray(9) { it.toByte() }), 3 to MadeUpOneNote.page("The lungs", ink, ByteArray(4))),
    )

    @Test fun readsThePagesOfASectionWithWhatIsOnThem() {
        assertTrue(isOneNote(section.copyOf(16)))
        val read = readOneNote(ByteBuffer.wrap(section))
        assertEquals(0, read.note.leftOut)
        assertEquals(listOf("The heart", "The lungs"), read.note.pages.map { it.texts.single().text })
        val page = read.note.pages.first()
        // 8.5 inches wide, in steps of a two-hundredth of an inch.
        assertEquals(1700, page.width)
        val stroke = page.strokes.single()
        assertEquals(300f to 600f, stroke.x[0] to stroke.y[0])
        assertEquals(300f + 199 * 40 / 12.7f, stroke.x.last(), 0.1f)
        assertEquals(0xFFFF0000.toInt() to 10f, stroke.color to stroke.size)
        val picture = page.pictures.single()
        assertEquals(Box(300.0, 800.0, 700.0, 1000.0), picture.at)
        assertArrayEquals(ByteArray(9) { it.toByte() }, read.open(picture.file)!!.readBytes())
    }

    @Test fun refusesWhatIsDamaged() {
        for (size in listOf(500, 2000, section.size / 2)) assertThrows(ImportProblem::class.java) { readOneNote(ByteBuffer.wrap(section.copyOf(size))) }
        // Whatever is broken, it is said in words and does not hang.
        for (i in section.indices step 7) {
            val broken = section.clone().also { it[i] = (it[i] + 77).toByte() }
            try {
                readOneNote(ByteBuffer.wrap(broken))
            } catch (_: ImportProblem) {
            }
        }
    }

    @Test fun saysWhatToDoWithAWholeNotebook() {
        assertTrue(refusal("MSCF".toByteArray())!!.contains("one by one"))
        assertEquals(null, refusal("%PDF-1.7".toByteArray()))
    }
}
