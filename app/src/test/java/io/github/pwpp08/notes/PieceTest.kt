package io.github.pwpp08.notes

import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Stencil
import io.github.pwpp08.notes.ui.page.landing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceTest {
    private val page = Bounds(0f, 0f, 840f, 1188f)

    /** A paragraph, then a chart with bars, an axis and names below it, then another paragraph. */
    private val paragraph = List(4) { Bounds(100f, 100f + 20 * it, 740f, 113f + 20 * it) }
    private val chart = listOf(
        Bounds(150f, 220f, 152f, 400f), Bounds(150f, 398f, 500f, 400f), Bounds(200f, 260f, 240f, 398f), Bounds(300f, 300f, 340f, 398f),
        Bounds(195f, 407f, 245f, 417f), Bounds(295f, 407f, 345f, 417f), Bounds(400f, 230f, 460f, 240f),
    )
    private val below = List(3) { Bounds(100f, 450f + 20 * it, 740f, 463f + 20 * it) }
    private val stencil = Stencil.of(paragraph + chart + below, page)

    private fun assertBox(l: Float, t: Float, r: Float, b: Float, box: Bounds?) {
        for ((wanted, is_) in listOf(l to box!!.left, t to box.top, r to box.right, b to box.bottom)) assertEquals("$box", wanted, is_, 4f)
    }

    @Test fun findsWhatIsMeantByTheSpaceAroundIt() {
        assertBox(100f, 100f, 740f, 173f, stencil.at(400f, 130f))
        // On a bar, on the empty space between two of them, and on a word that stands alone inside.
        for ((x, y) in listOf(220f to 300f, 270f to 330f, 430f to 235f)) assertBox(150f, 220f, 500f, 417f, stencil.at(x, y))
        assertBox(100f, 450f, 740f, 503f, stencil.at(500f, 455f))
    }

    @Test fun emptyPaperIsNothing() {
        assertNull(stencil.at(600f, 900f))
        assertNull(Stencil.of(emptyList(), page).at(10f, 10f))
        // Just beside something still means it.
        assertBox(150f, 220f, 500f, 417f, stencil.at(505f, 399f))
    }

    @Test fun linesHoldTheRowsOfATableTogether() {
        val rows = List(4) { r -> listOf(Bounds(120f, 600f + 40 * r, 180f, 612f + 40 * r), Bounds(300f, 600f + 40 * r, 340f, 612f + 40 * r)) }.flatten()
        val lines = List(4) { Bounds(100f, 624f + 40 * it, 400f, 625f + 40 * it) }
        assertBox(100f, 600f, 400f, 745f, Stencil.of(paragraph + rows + lines, page).at(320f, 686f))
        assertBox(120f, 640f, 180f, 652f, Stencil.of(paragraph + rows, page).at(150f, 646f))
    }

    @Test fun aChartOnAGridKeepsItsNames() {
        val grid = List(5) { Bounds(150f, 640f + 40 * it, 500f, 641f + 40 * it) }
        val bars = List(3) { Bounds(190f + 110 * it, 700f, 230f + 110 * it, 800f) }
        val names = List(3) { Bounds(190f + 110 * it, 813f, 230f + 110 * it, 822f) } + Bounds(128f, 612f, 208f, 621f)
        val numbers = List(5) { Bounds(128f, 636f + 40 * it, 142f, 645f + 40 * it) }
        val text = Bounds(150f, 840f, 480f, 852f)
        assertBox(128f, 612f, 500f, 822f, Stencil.of(paragraph + grid + bars + numbers + names + text, page).at(210f, 750f))
    }

    @Test fun aFrameAroundThePageIsNotMeant() {
        val frame = listOf(Bounds(20f, 20f, 820f, 22f), Bounds(20f, 1160f, 820f, 1162f), Bounds(20f, 20f, 22f, 1162f), Bounds(818f, 20f, 820f, 1162f))
        assertBox(150f, 220f, 500f, 417f, Stencil.of(paragraph + chart + below + frame, page).at(220f, 300f))
    }

    @Test fun paperNeedNotBeWhite() {
        val wide = 84
        val high = 119
        val dark = 0xFF223344.toInt()
        val pixels = IntArray(wide * high) { i -> if (i % wide in 20..40 && i / wide in 30..50) -1 else dark + i % 3 }
        assertBox(200f, 300f, 410f, 510f, Stencil.of(pixels, wide, high, page).at(300f, 400f))
    }

    @Test fun aPieceLandsUnderTheFingerAndOnThePaper() {
        val piece = Bounds(0f, 2000f, 200f, 2100f)
        assertEquals(Bounds(250f, 475f, 450f, 575f), landing(piece, 300f, 500f, 0.25f, 0.25f, 1f, page))
        assertEquals("at the edge", Bounds(640f, 0f, 840f, 100f), landing(piece, 839f, 2f, 0.5f, 0.5f, 1f, page))
        val large = landing(Bounds(0f, 0f, 1680f, 400f), 420f, 500f, 0.5f, 0.5f, 1f, page)
        assertEquals("never wider than the paper", 756f, large.right - large.left, 0.1f)
        assertTrue(large.left >= 0 && large.right <= 840)
        assertEquals("a canvas has no edges", Bounds(-400f, -200f, 0f, 0f), landing(piece, -200f, -100f, 0.5f, 0.5f, 2f, null))
    }
}
