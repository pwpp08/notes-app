package io.github.pwpp08.notes

import io.github.pwpp08.notes.settings.ToolWheelSlots
import io.github.pwpp08.notes.settings.WheelTool
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Calipers
import io.github.pwpp08.notes.ui.page.InkAlign
import io.github.pwpp08.notes.ui.page.InkSpacing
import io.github.pwpp08.notes.ui.page.ReflowPlan
import io.github.pwpp08.notes.ui.page.ReflowStroke
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.isFlickUp
import io.github.pwpp08.notes.ui.page.wheelSliceAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch3Test {
    @Test fun calipersMeasureHitAndDrag() {
        val c = Calipers(100f, 100f, 300f, 100f)
        assertEquals(200f, c.distance, 0.001f)
        assertEquals(0, c.degrees)
        assertEquals("50 mm", c.label)

        val v = Viewport(1f, 0f, 0f)
        assertEquals(Calipers.Handle.Jaw1, c.hit(105f, 100f, v, 1f))
        assertEquals(Calipers.Handle.Jaw2, c.hit(295f, 100f, v, 1f))
        assertEquals(Calipers.Handle.Body, c.hit(200f, 108f, v, 1f))
        assertNull(c.hit(200f, 200f, v, 1f))

        val movedBody = c.drag(Calipers.Handle.Body, 20f, -10f)
        assertEquals(120f, movedBody.x1, 0.001f)
        assertEquals(320f, movedBody.x2, 0.001f)
        assertEquals(90f, movedBody.y1, 0.001f)

        val shrunk = c.drag(Calipers.Handle.Jaw1, 198f, 0f)
        assertEquals("clamped minimum span keeps old jaw", c, shrunk)
    }

    @Test fun flickUpAndWheelSliceMapping() {
        assertTrue(isFlickUp(0f, -50f, 1f))
        assertTrue(isFlickUp(15f, -50f, 1f))
        assertFalse("too short", isFlickUp(0f, -15f, 1f))
        assertFalse("too horizontal", isFlickUp(60f, -40f, 1f))
        assertFalse("downward", isFlickUp(0f, 60f, 1f))

        assertNull("dead zone", wheelSliceAt(100f, 100f, 105f, 105f, 4, 20f))
        assertEquals(0, wheelSliceAt(100f, 100f, 100f, 40f, 4, 20f)) // top (12 o'clock)
        assertEquals(1, wheelSliceAt(100f, 100f, 160f, 100f, 4, 20f)) // right (3 o'clock)
        assertEquals(2, wheelSliceAt(100f, 100f, 100f, 160f, 4, 20f)) // bottom (6 o'clock)
        assertEquals(3, wheelSliceAt(100f, 100f, 40f, 100f, 4, 20f)) // left (9 o'clock)
    }

    @Test fun curvedArcHitTestingFindsMainAndSubOptions() {
        val cx = 300f
        val cy = 300f
        val mainR = 88f
        val subR = 142f
        val count = 6

        // Point directly over slot 2 on the main curved arc.
        val slot2Deg = io.github.pwpp08.notes.ui.page.arcAngleDeg(2, count)
        val slot2Rad = Math.toRadians(slot2Deg.toDouble())
        val mainHit = io.github.pwpp08.notes.ui.page.arcHitTest(
            cx, cy,
            cx + (kotlin.math.cos(slot2Rad) * mainR).toFloat(),
            cy + (kotlin.math.sin(slot2Rad) * mainR).toFloat(),
            mainR, 28f, subR, 28f, count, hoveredMain = null, subCount = 0,
        )
        assertEquals(2, mainHit.main)
        assertNull(mainHit.sub)

        // Point over middle sub-option (index 1 of 3) on the outer concentric arc.
        val (s0, s1) = io.github.pwpp08.notes.ui.page.subArcRange(slot2Deg, 3, subR, 44f)
        val sub1Rad = Math.toRadians(io.github.pwpp08.notes.ui.page.arcAngleDeg(1, 3, s0, s1).toDouble())
        val subHit = io.github.pwpp08.notes.ui.page.arcHitTest(
            cx, cy,
            cx + (kotlin.math.cos(sub1Rad) * subR).toFloat(),
            cy + (kotlin.math.sin(sub1Rad) * subR).toFloat(),
            mainR, 28f, subR, 28f, count, hoveredMain = 2, subCount = 3,
            subStartDeg = s0, subEndDeg = s1,
        )
        assertEquals(2, subHit.main)
        assertEquals(1, subHit.sub)

        // Inside dead zone clears selection.
        val dead = io.github.pwpp08.notes.ui.page.arcHitTest(
            cx, cy, cx + 5f, cy + 5f,
            mainR, 28f, subR, 28f, count, hoveredMain = 2, subCount = 3,
            subStartDeg = s0, subEndDeg = s1,
        )
        assertNull(dead.main)
        assertNull(dead.sub)
    }

    @Test fun toolWheelSlotsRoundTripAndRespectBounds() {
        val raw = ToolWheelSlots.DEFAULT.toString()
        assertEquals(ToolWheelSlots.DEFAULT, ToolWheelSlots.of(raw))
        assertNull("fewer than MIN rejected", ToolWheelSlots.of("Pen1,Eraser"))

        var slots = ToolWheelSlots.of("Pen1,Eraser,Lasso")!!
        assertEquals(slots, slots.toggle(WheelTool.Pen1)) // cannot shrink below MIN
        slots = slots.toggle(WheelTool.Ruler)
        assertTrue(WheelTool.Ruler in slots.slots)
        assertEquals(4, slots.slots.size)

        val replaced = slots.replace(WheelTool.Eraser, WheelTool.Calipers)
        assertEquals(WheelTool.Calipers, replaced.slots[1])
        assertFalse(WheelTool.Eraser in replaced.slots)

        val moved = replaced.moveTo(WheelTool.Ruler, 0)
        assertEquals(WheelTool.Ruler, moved.slots.first())

        val r6 = io.github.pwpp08.notes.ui.page.wheelRadiusFor(6, 88f, 50f)
        val r12 = io.github.pwpp08.notes.ui.page.wheelRadiusFor(12, 88f, 50f)
        val (s6a, s6b) = io.github.pwpp08.notes.ui.page.wheelArcRange(6, r6, 50f)
        val (s12a, s12b) = io.github.pwpp08.notes.ui.page.wheelArcRange(12, r12, 50f)
        assertTrue("12 tools expand the arc span", (s12b - s12a) > (s6b - s6a))
        assertTrue("12 tools expand the radius instead of cramming", r12 > r6)
    }

    @Test fun reflowSupportsCenterRightAlignmentAndSpacing() {
        val s1 = ReflowStroke("w1", Bounds(0f, 0f, 100f, 20f))
        val s2 = ReflowStroke("w2", Bounds(0f, 40f, 40f, 60f))
        val plan = ReflowPlan.of(listOf(s1, s2))

        val centered = plan.layout(targetWidth = 100f, align = InkAlign.Center, spacing = InkSpacing.Normal)
        val w2CenteredLeft = centered.lines[1].single().bounds.left
        assertEquals(30f, w2CenteredLeft, 0.5f)

        val right = plan.layout(targetWidth = 100f, align = InkAlign.Right, spacing = InkSpacing.Normal)
        val w2RightLeft = right.lines[1].single().bounds.left
        assertEquals(60f, w2RightLeft, 0.5f)

        val compact = plan.layout(targetWidth = 100f, align = InkAlign.Left, spacing = InkSpacing.Compact)
        val wide = plan.layout(targetWidth = 100f, align = InkAlign.Left, spacing = InkSpacing.Wide)
        assertTrue(wide.lines[1].single().bounds.top > compact.lines[1].single().bounds.top)
    }
}
