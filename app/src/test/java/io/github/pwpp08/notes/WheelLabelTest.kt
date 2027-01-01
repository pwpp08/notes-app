package io.github.pwpp08.notes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import io.github.pwpp08.notes.ui.page.WheelBand
import io.github.pwpp08.notes.ui.page.arcAngleDeg
import io.github.pwpp08.notes.ui.page.backAt
import io.github.pwpp08.notes.ui.page.safeWheelCenter
import io.github.pwpp08.notes.ui.page.subArcRange
import io.github.pwpp08.notes.ui.page.wheelArcRange
import io.github.pwpp08.notes.ui.page.wheelLabelAt
import io.github.pwpp08.notes.ui.page.wheelRadiusFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sizes are those of the wheel in dp, as on a screen with one pixel for each. */
class WheelLabelTest {
    private val tablet = Size(1480f, 925f)

    private fun check(screen: Size, tools: Int, over: Int, options: Int, label: Size, tapped: Offset) {
        val radius = wheelRadiusFor(tools, 94f, 54f)
        val (from, to) = wheelArcRange(tools, radius, 54f)
        val center = safeWheelCenter(tapped, screen.width, screen.height, radius, radius + 64, 58f, 16f, from, to, labelPx = 36f)
        val main = WheelBand(radius, 58f, from, to)
        val sub = if (options == 0) null else subArcRange(arcAngleDeg(over, tools, from, to), options, radius + 64, 48f).let { WheelBand(radius + 64, 54f, it.first, it.second) }
        val box = Rect(wheelLabelAt(label, center, listOfNotNull(main, sub), screen, 8f), label)
        val case = "$tools tools, over $over with $options, tapped at $tapped, label at $box"
        assertFalse("on the wheel: $case", main.meets(box, center))
        assertFalse("on the options: $case", sub?.meets(box, center) == true)
        assertFalse("on the close button: $case", box.overlaps(Rect(center, 19f)))
        assertTrue("off the screen: $case", box.left >= 0 && box.top >= 0 && box.right <= screen.width && box.bottom <= screen.height)
    }

    @Test fun theLabelIsClearOfTheWheelWhereverItOpens() {
        val taps = listOf(0f, 0.5f, 1f).flatMap { x -> listOf(0f, 0.5f, 1f).map { y -> Offset(x, y) } }
        for (tools in 3..12) for (over in 0 until tools) for (options in listOf(0, 2, 4, 5)) for (width in listOf(40f, 110f, 220f)) for (tap in taps) {
            check(tablet, tools, over, options, Size(width, 26f), Offset(tap.x * tablet.width, tap.y * tablet.height))
        }
    }

    @Test fun bandsKnowWhatLiesOnThem() {
        val band = WheelBand(94f, 58f, 106f, 304f)
        assertTrue("where the label used to be", band.meets(Rect(Offset(-55f, 46f), Size(110f, 26f)), Offset.Zero))
        assertFalse("the open side", band.meets(Rect(Offset(70f, -10f), Size(40f, 20f)), Offset.Zero))
    }

    @Test fun theBackButtonKeepsClearOfTheToolbar() = with(Density(1f)) {
        val corner = IntOffset(16, 16)
        assertEquals(corner, backAt(IntRect.Zero, true))
        assertEquals("on the right", corner, backAt(IntRect(1406, 100, 1464, 800), true))
        assertEquals("in the middle of the top", corner, backAt(IntRect(400, 16, 1000, 74), false))
        assertEquals("a short one on the left", corner, backAt(IntRect(16, 200, 74, 700), true))
        assertEquals("a long one on the left", IntOffset(82, 16), backAt(IntRect(16, 16, 74, 900), true))
        assertEquals("a long one at the top", IntOffset(16, 82), backAt(IntRect(16, 16, 784, 74), false))
    }
}
