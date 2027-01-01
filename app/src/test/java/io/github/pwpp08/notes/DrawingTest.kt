package io.github.pwpp08.notes

import io.github.pwpp08.notes.sync.isFileName
import io.github.pwpp08.notes.ui.draw.DRAWING_SUFFIX
import io.github.pwpp08.notes.ui.draw.DrawingData
import io.github.pwpp08.notes.ui.draw.DrawnLine
import io.github.pwpp08.notes.ui.draw.drawingIn
import io.github.pwpp08.notes.ui.draw.isDrawing
import io.github.pwpp08.notes.ui.draw.withDrawing
import io.github.pwpp08.notes.voice.Voice
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingTest {
    /** The signature of a PNG and its last chunk, which is all that the drawing's own chunk needs. */
    private val png = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        write(ByteArray(4))
        write("IEND".toByteArray())
        val check = CRC32().apply { update("IEND".toByteArray()) }.value.toInt()
        write(byteArrayOf((check ushr 24).toByte(), (check ushr 16).toByte(), (check ushr 8).toByte(), check.toByte()))
    }.toByteArray()

    @Test fun aDrawingIsReadBackFromItsPicture() {
        val made = DrawingData(1280f, 800f, 10f, 20f, 300f, 200f, listOf(DrawnLine("pencil", -1, 5f, byteArrayOf(1, 2, 3)), DrawnLine("eraser", 0, 32f, ByteArray(0))))
        val file = withDrawing(png, made.bytes())
        assertArrayEquals("the end of the PNG stays its end", png.copyOfRange(8, png.size), file.copyOfRange(file.size - 12, file.size))
        val read = DrawingData.of(drawingIn(file)!!)!!
        assertEquals(listOf(1280f, 800f, 10f, 20f, 300f, 200f), listOf(read.wide, read.high, read.left, read.top, read.shownWide, read.shownHigh))
        assertEquals(listOf("pencil", "eraser"), read.lines.map { it.tool })
        assertArrayEquals(byteArrayOf(1, 2, 3), read.lines[0].inputs)
    }

    @Test fun whatIsNoDrawingIsLeftAlone() {
        assertNull(drawingIn(png))
        assertNull(drawingIn(ByteArray(3)))
        assertNull(DrawingData.of(byteArrayOf(1, 2, 3)))
        assertNull("cut off", DrawingData.of(DrawingData(1f, 1f).bytes().copyOf(12)))
    }

    @Test fun thePictureCanBeSynced() {
        val name = "0b8e9d2c-1111-2222-3333-444455556666$DRAWING_SUFFIX"
        assertTrue(isFileName(name))
        assertTrue(isDrawing(name))
        assertFalse(isDrawing("photo.png"))
        assertFalse(isDrawing(null))
    }

    @Test fun onlySomeSoundCanBeWrittenOut() {
        assertTrue(Voice.canBeWritten("a.m4a"))
        assertFalse(Voice.canBeWritten("a.mp3"))
    }
}
