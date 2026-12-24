package io.github.pwpp08.notes

import io.github.pwpp08.notes.pdf.ImportedPdf
import io.github.pwpp08.notes.pdf.PageSize
import io.github.pwpp08.notes.pdf.PageText
import io.github.pwpp08.notes.pdf.PageTextMaker
import io.github.pwpp08.notes.pdf.toPdf
import io.github.pwpp08.notes.ui.page.Bounds
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class PdfTest {
    /** Letters a hundredth of the page wide, one line below the other. */
    private fun page(vararg lines: String) = PageTextMaker().run {
        lines.forEachIndexed { row, line ->
            line.forEachIndexed { i, c -> add(c.toString(), i * 0.01f, row * 0.1f, (i + 1) * 0.01f, row * 0.1f + 0.05f) }
            gap()
        }
        done()
    }

    @Test fun findsWordsWhateverTheirCapitalsAndAccents() {
        assertEquals(1, page("Az Árvíztűrő gép").find("arvizturo").size)
        assertEquals(2, page("Row by row").find("row").size)
        assertTrue(page("Row by row").find("column").isEmpty())
        assertTrue(page("Row").find("").isEmpty())
    }

    @Test fun ligaturesAreTakenApart() {
        val text = PageTextMaker().apply {
            add("\uFB01", 0.1f, 0f, 0.12f, 0.05f)
            add("n", 0.12f, 0f, 0.13f, 0.05f)
        }.done()
        val box = text.find("fin").single().single()
        assertEquals(0.1f, box.left, 0.001f)
        assertEquals(0.13f, box.right, 0.001f)
    }

    @Test fun aFindOverTwoLinesHasABoxOnEach() {
        val (first, second) = page("every linear", "system has").find("linear system").single()
        assertEquals(0.06f, first.left, 0.001f)
        assertEquals(0.12f, first.right, 0.001f)
        assertEquals(0f, second.left, 0.001f)
        assertEquals(0.1f, second.top, 0.001f)
    }

    @Test fun textSurvivesBeingKept() {
        val page = page("kept", "for later")
        val bytes = ByteArrayOutputStream().also { page.write(DataOutputStream(it)) }.toByteArray()
        val again = PageText.read(DataInputStream(ByteArrayInputStream(bytes)))
        assertEquals(page.text, again.text)
        assertEquals(page.find("later"), again.find("later"))
    }

    @Test fun everyCornerOfATurnedPageIsFound() {
        // A page of 200 by 100 page units, on a crop 50 wide and 100 high (or the other way round) that starts at (10, 20).
        fun corner(crop: Bounds, turn: Int, x: Float, y: Float) = toPdf(crop, turn, 200f, 100f).let { floatArrayOf(it.x(x, y), it.y(x, y)) }
        val lying = Bounds(10f, 20f, 110f, 70f)
        val standing = Bounds(10f, 20f, 60f, 120f)
        // Top left and bottom right as seen.
        assertArrayEquals(floatArrayOf(10f, 70f), corner(lying, 0, 0f, 0f), 0.01f)
        assertArrayEquals(floatArrayOf(110f, 20f), corner(lying, 0, 200f, 100f), 0.01f)
        assertArrayEquals(floatArrayOf(10f, 20f), corner(standing, 90, 0f, 0f), 0.01f)
        assertArrayEquals(floatArrayOf(60f, 120f), corner(standing, 90, 200f, 100f), 0.01f)
        assertArrayEquals(floatArrayOf(110f, 20f), corner(lying, 180, 0f, 0f), 0.01f)
        assertArrayEquals(floatArrayOf(10f, 70f), corner(lying, 180, 200f, 100f), 0.01f)
        assertArrayEquals(floatArrayOf(60f, 120f), corner(standing, -90, 0f, 0f), 0.01f)
        assertArrayEquals(floatArrayOf(10f, 20f), corner(standing, 270, 200f, 100f), 0.01f)
        // Going right as seen, on a page turned a quarter clockwise, is going up in the file.
        assertArrayEquals(floatArrayOf(10f, 120f), corner(standing, 90, 200f, 0f), 0.01f)
    }

    @Test fun mostPagesDecideTheScale() {
        val a4 = PageSize(595, 842)
        assertEquals(1188f / 842, ImportedPdf("f", "n", listOf(PageSize(1200, 2000), a4, a4)).scale, 0.001f)
    }
}
