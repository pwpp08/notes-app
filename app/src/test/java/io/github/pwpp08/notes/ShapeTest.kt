package io.github.pwpp08.notes

import io.github.pwpp08.notes.ui.page.Shape
import io.github.pwpp08.notes.ui.page.Spot
import io.github.pwpp08.notes.ui.page.shapeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Shapes drawn by a hand that wobbles, overshoots and trembles while it waits at the end. */
class ShapeTest {
    private fun at(vararg xy: Int) = xy.toList().chunked(2).map { (x, y) -> Spot(x.toFloat(), y.toFloat()) }

    private fun hand(corners: List<Spot>, seed: Int, wobble: Float = 2.5f): FloatArray {
        val chance = Random(seed)
        val out = ArrayList<Float>()
        val (a, b) = List(2) { chance.nextFloat() * 6f }
        fun put(p: Spot, far: Float) {
            out += p.x + wobble * sin(a + far / 40) + chance.nextFloat() * 0.6f
            out += p.y + wobble * sin(b + far / 31) + chance.nextFloat() * 0.6f
        }
        var far = 0f
        for ((from, to) in corners.zipWithNext()) {
            val steps = maxOf(1, ((to - from).length / 3).toInt())
            for (i in 0 until steps) put(from + (to - from) * (i / steps.toFloat()), far + 3 * i)
            far += (to - from).length
        }
        repeat(120) { put(corners.last(), far) }
        return out.toFloatArray()
    }

    private fun ring(wide: Float, tall: Float, from: Float = 0.3f, round: Float = 1f, turn: Float = 0f) = List(81) {
        val t = from + round * 2 * PI.toFloat() * it / 80
        val (x, y) = wide * cos(t) to tall * sin(t)
        Spot(300 + x * cos(turn) - y * sin(turn), 300 + x * sin(turn) + y * cos(turn))
    }

    private fun shape(corners: List<Spot>, seed: Int) = shapeOf(hand(corners, seed), 24f)

    private fun corners(corners: List<Spot>, count: Int, closed: Boolean = true, check: (List<Spot>) -> Unit = {}) = repeat(20) { seed ->
        val found = shape(corners, seed) as? Shape.Corners
        assertEquals("corners, hand $seed", count, found?.at?.size)
        assertEquals("closed, hand $seed", closed, found!!.closed)
        check(found.at)
    }

    @Test fun aRingBecomesACircle() {
        for (round in listOf(0.93f, 1f, 1.08f)) for (tall in listOf(100f, 88f)) repeat(20) { seed ->
            val found = shape(ring(100f, tall, round = round), seed) as Shape.Oval
            assertTrue("round", found.round)
            assertEquals(300f, found.middle.x, 6f)
            assertEquals(300f, found.middle.y, 6f)
            assertEquals(94f + (tall - 88) / 2, found.across.length, 6f)
        }
    }

    @Test fun aLongRingStaysLongAndLiesLevel() = repeat(20) { seed ->
        val found = shape(ring(140f, 70f, turn = 0.1f), seed) as Shape.Oval
        assertTrue(!found.round)
        assertEquals(140f, found.across.length, 7f)
        assertEquals("level", 0f, found.across.y, 0.01f)
    }

    @Test fun aLineBecomesStraightAndLevelWhenItNearlyIs() {
        corners(at(100, 100, 400, 108), 2, closed = false) { (a, b) -> assertEquals(a.y, b.y, 0.01f) }
        corners(at(100, 100, 300, 250), 2, closed = false) { (a, b) -> assertEquals(0.64f, (b - a).angle, 0.05f) }
    }

    @Test fun fourCornersBecomeARectangleWithRightAngles() {
        corners(at(100, 100, 402, 108, 396, 260, 104, 254, 101, 104), 4) { c ->
            for (i in 0..3) {
                val way = c[(i + 1) % 4] - c[i]
                assertTrue("level or upright: $way", minOf(abs(way.x), abs(way.y)) < 0.01f)
            }
        }
        corners(at(100, 100, 210, 104, 206, 212, 98, 206, 100, 98), 4) { c -> assertEquals("a square", (c[1] - c[0]).length, (c[2] - c[1]).length, 0.01f) }
        corners(at(200, 100, 296, 196, 204, 300, 102, 202, 198, 98), 4) { c -> assertTrue("on its tip", minOf(abs(c[0].x - c[2].x), abs(c[0].y - c[2].y)) < 0.01f) }
    }

    @Test fun otherShapesKeepTheirCorners() {
        corners(at(200, 100, 300, 270, 98, 274, 200, 104), 3)
        fun corner(i: Int, of: Int, far: Float) = (2 * PI * i / of - PI / 2).toFloat().let { Spot(300 + far * cos(it), 300 + far * sin(it)) }
        corners(List(6) { corner(it, 5, 110f) }, 5)
        corners(List(7) { corner(it, 6, 110f) }, 6)
        corners(List(6) { corner(2 * it, 5, 120f) }, 5)
        corners(List(11) { corner(it, 10, if (it % 2 == 0) 130f else 60f) }, 10)
        corners(at(100, 300, 340, 300, 290, 262, 338, 302, 292, 340), 5, closed = false)
        corners(at(100, 100, 100, 300, 320, 300), 3, closed = false) { (a, b, c) ->
            assertEquals("upright", a.x, b.x, 0.01f)
            assertEquals("level", b.y, c.y, 0.01f)
        }
    }

    @Test fun writingAndScribblesStayAsTheyAre() {
        assertNull("too small", shape(at(100, 100, 115, 100, 115, 112, 100, 112, 100, 100), 1))
        assertNull("a scribble", shape(List(9) { Spot(if (it % 2 == 0) 100f else 260f, 100f + 5 * it) }, 1))
        assertNull("a wave", shape(List(90) { Spot(100f + 3 * it, 200f + 40 * sin(it * 0.21f)) }, 1))
        assertNull("a loop", shape(List(100) { Spot(100f + 2.2f * it - 70 * sin(it * 0.0628f), 200f + 60 * cos(it * 0.0628f)) }, 1))
        assertNull("a dot", shapeOf(floatArrayOf(5f, 5f, 5f, 5f), 24f))
    }

    @Test fun thePenPullsTheShape() {
        val line = Shape.Corners(at(0, 0, 100, 0), false).pulled(Spot(98f, 3f), Spot(98f, 83f)) as Shape.Corners
        assertEquals(Spot(0f, 0f), line.at[0])
        assertEquals(80f, line.at[1].y, 0.01f)
        val circle = Shape.Oval(Spot(0f, 0f), Spot(50f, 0f), Spot(0f, 50f)).pulled(Spot(50f, 0f), Spot(100f, 0f)) as Shape.Oval
        assertEquals(100f, circle.across.length, 0.01f)
        assertEquals(Spot(0f, 0f), circle.middle)
    }

    @Test fun aCleanShapeIsDrawnWithoutGaps() {
        val box = Shape.Corners(at(0, 0, 90, 0, 90, 50, 0, 50), true).stretches()
        assertEquals(4, box.size)
        assertEquals(box.first().first(), box.last().last())
        for (stretch in box + Shape.Oval(Spot(0f, 0f), Spot(80f, 0f), Spot(0f, 40f)).stretches()) {
            assertTrue(stretch.zipWithNext { a, b -> (b - a).length }.all { it in 0.5f..5f })
        }
    }
}
