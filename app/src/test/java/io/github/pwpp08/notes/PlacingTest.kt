package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.ui.page.resized
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.shrunk
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Hold
import io.github.pwpp08.notes.ui.page.Loop
import io.github.pwpp08.notes.ui.page.Selection
import io.github.pwpp08.notes.ui.page.SelectionBox
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.holds
import io.github.pwpp08.notes.ui.page.placeFor
import io.github.pwpp08.notes.ui.page.placed
import io.github.pwpp08.notes.ui.page.sampleFor
import io.github.pwpp08.notes.ui.page.settledTurn
import io.github.pwpp08.notes.ui.page.spread
import io.github.pwpp08.notes.ui.page.turnOf
import io.github.pwpp08.notes.ui.page.turned
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class PlacingTest {
    private val quarter = PI.toFloat() / 2
    private val wide = Bounds(100f, 100f, 300f, 200f)

    private fun close(expected: Bounds, actual: Bounds) {
        assertEquals(expected.left, actual.left, 0.01f)
        assertEquals(expected.top, actual.top, 0.01f)
        assertEquals(expected.right, actual.right, 0.01f)
        assertEquals(expected.bottom, actual.bottom, 0.01f)
    }

    @Test fun aResizedItemKeepsTheCornerThatIsNotDragged() {
        val item = PlacedItem("a", "page", 1, ItemKind.Image, 100f, 100f, 200f, 100f, createdAt = 0)
        item.resized(300f, 80f, left = false).let { assertEquals(listOf(100f, 100f, 300f, 80f), listOf(it.x, it.y, it.width, it.height)) }
        item.resized(150f, 140f, left = true).let { assertEquals(listOf(150f, 100f), listOf(it.x, it.y)) }
        // Turned a quarter, its upper left corner is the upper right one on the screen.
        val turned = item.copy(turn = quarter)
        val wider = turned.resized(300f, 100f, left = false)
        assertEquals(100f, wider.x + wider.width / 2 - 100f, 0.01f)
        assertEquals(200f, wider.y + wider.height / 2, 0.01f)
    }

    @Test fun aTurnedBoxIsTouchedWhereItIsSeen() {
        close(Bounds(150f, 50f, 250f, 250f), wide.turned(quarter))
        assertTrue(wide.holds(200f, 60f, quarter))
        assertFalse(wide.holds(110f, 150f, quarter))
        assertTrue(wide.holds(110f, 150f, 0f))
    }

    @Test fun aLassoHoldsAnItemThatIsMostlyInside() {
        fun square(l: Float, t: Float, r: Float, b: Float) = Loop(floatArrayOf(l, t, r, t, r, b, l, b))
        assertTrue(square(90f, 90f, 260f, 210f).holds(wide.spread(0f)))
        assertFalse(square(90f, 90f, 200f, 210f).holds(wide.spread(0f)))
        assertFalse(square(90f, 90f, 310f, 210f).holds(wide.spread(quarter)))
        assertTrue(square(140f, 40f, 260f, 260f).holds(wide.spread(quarter)))
    }

    @Test fun changesMoveResizeAndTurn() {
        close(Bounds(110f, 120f, 310f, 220f), wide.placed(Affine.move(10f, 20f)))
        close(Bounds(100f, 100f, 500f, 300f), wide.placed(Affine.scale(2f, 100f, 100f)))
        val turn = Affine.rotate(1f, 200f, 150f)
        close(wide, wide.placed(turn))
        assertEquals(1f, turnOf(turn), 0.001f)
        assertEquals(quarter, settledTurn(0f, quarter + 0.03f), 0.0001f)
        assertEquals(-1f, settledTurn(1f, -1.02f), 0.0001f)
        assertEquals(0.5f, settledTurn(0f, 0.5f), 0f)
    }

    @Test fun aNewPictureFitsTheViewAndThePaper() {
        val view = Bounds(0f, 0f, 1000f, 500f)
        close(Bounds(300f, 100f, 700f, 400f), placeFor(4000, 3000, 500f, 250f, view, null))
        close(Bounds(450f, 225f, 550f, 275f), placeFor(100, 50, 500f, 250f, view, null))
        val paper = Bounds(400f, 240f, 800f, 900f)
        close(Bounds(440f, 240f, 800f, 420f), placeFor(2000, 1000, 1000f, 250f, view, paper))
    }

    @Test fun handlesFollowATurnedPicture() {
        val v = Viewport(2f, 0f, 0f)
        val upright = SelectionBox(Selection(setOf("a"), wide), v, 1f)
        assertEquals(Hold.Middle, upright.holdAt(400f, 300f))
        assertEquals(Hold.Corner(100f, 100f), upright.holdAt(612f, 412f))
        assertEquals(Hold.Corner(300f, 200f), upright.holdAt(190f, 190f))
        assertEquals(Hold.Knob, upright.holdAt(400f, 164f))
        assertNull(upright.holdAt(400f, 460f))

        // After a quarter to the right, the knob points right and the top left corner is at the top right.
        val turned = SelectionBox(Selection(setOf("a"), wide, quarter), v, 1f)
        assertEquals(Hold.Knob, turned.holdAt(536f, 300f))
        val anchor = turned.holdAt(508f, 92f) as Hold.Corner
        assertEquals(150f, anchor.anchorX, 0.01f)
        assertEquals(250f, anchor.anchorY, 0.01f)
        assertNull(turned.holdAt(220f, 300f))
    }

    @Test fun somethingSmallCanStillBeMoved() {
        val dot = SelectionBox(Selection(setOf("a"), Bounds(0f, 0f, 4f, 4f)), Viewport(1f, 100f, 100f), 1f)
        assertEquals(Hold.Middle, dot.holdAt(102f, 102f))
    }

    @Test fun picturesAreReadNoLargerThanNeeded() {
        assertEquals(1, sampleFor(4000, 4000f))
        assertEquals(1, sampleFor(4000, 2001f))
        assertEquals(2, sampleFor(4000, 2000f))
        assertEquals(16, sampleFor(4000, 200f))
        assertEquals(4096 to 3072, shrunk(8000, 6000))
        assertEquals(1200 to 900, shrunk(1200, 900))
        assertEquals(4096 to 1, shrunk(90_000, 3))
    }
}
