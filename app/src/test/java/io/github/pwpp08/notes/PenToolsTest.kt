package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.settings.Palette
import io.github.pwpp08.notes.ui.page.Hsv
import io.github.pwpp08.notes.ui.page.Level
import io.github.pwpp08.notes.ui.page.Preset
import io.github.pwpp08.notes.ui.page.Spot
import io.github.pwpp08.notes.ui.page.Steady
import io.github.pwpp08.notes.ui.page.Stretch
import io.github.pwpp08.notes.ui.page.codeOf
import io.github.pwpp08.notes.ui.page.colorOf
import io.github.pwpp08.notes.ui.page.grain
import io.github.pwpp08.notes.ui.page.lengthOf
import io.github.pwpp08.notes.ui.page.spared
import io.github.pwpp08.notes.ui.page.vanishes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class PenToolsTest {
    /** Along a level line, with a point every 10. */
    private val line = FloatArray(22) { if (it % 2 == 0) it * 5f else 0f }

    private fun assertLeft(left: List<Stretch>, vararg wanted: Pair<Double, Double>) {
        assertEquals("$left", wanted.size, left.size)
        for ((i, w) in wanted.withIndex()) {
            assertEquals("$left", w.first, left[i].from, 1e-3)
            assertEquals("$left", w.second, left[i].to, 1e-3)
        }
    }

    @Test fun theEraserCutsBetweenThePoints() {
        assertLeft(spared(line, 50f, -20f, 50f, 20f, 3f), 0.0 to 4.7, 5.3 to 10.0)
        assertLeft(spared(line, 0f, 0f, 0f, 0f, 4f), 0.4 to 10.0)
        assertLeft(spared(line, 100f, -4f, 120f, -4f, 5f), 0.0 to 9.7)
        assertLeft(spared(line, 30f, 9f, 70f, 9f, 5f), 0.0 to 10.0)
        assertLeft(spared(line, -5f, 0f, 105f, 0f, 3f))
        // Along the line, not only across it.
        assertLeft(spared(line, 32f, 0f, 58f, 0f, 2f), 0.0 to 3.0, 6.0 to 10.0)
    }

    @Test fun aDotGoesWhole() {
        val dot = floatArrayOf(5f, 5f)
        assertLeft(spared(dot, 0f, 0f, 1f, 1f, 2f), 0.0 to 0.0)
        assertLeft(spared(dot, 4f, 4f, 6f, 6f, 2f))
    }

    @Test fun whatIsLeftNeverReachesIntoWhatWasRubbed() {
        val wild = FloatArray(80) { if (it % 2 == 0) it * 3f else 40f * kotlin.math.sin(it * 0.7f) }
        for (n in 0 until 40) {
            val x = n * 6f
            val r = 2f + n % 7
            for (part in spared(wild, x, -30f, x + 15, 30f, r)) {
                var at = part.from
                while (at <= part.to) {
                    val i = minOf(at.toInt(), 38)
                    val px = wild[2 * i] + (at - i) * (wild[2 * i + 2] - wild[2 * i])
                    val py = wild[2 * i + 1] + (at - i) * (wild[2 * i + 3] - wild[2 * i + 1])
                    val along = (((px - x) * 15 + (py + 30) * 60) / (15 * 15 + 60 * 60)).coerceIn(0.0, 1.0)
                    val far = hypot(px - x - along * 15, py + 30 - along * 60)
                    assertTrue("$far is under $r", far > r - 0.01)
                    at += 0.05
                }
            }
        }
    }

    @Test fun lengthsAreMeasuredBetweenThePointsToo() {
        assertEquals(26.0, line.lengthOf(Stretch(0.7, 3.3)), 1e-4)
        assertEquals(0.0, line.lengthOf(Stretch(10.0, 10.0)), 0.0)
        assertEquals(0.0, floatArrayOf(1f, 1f).lengthOf(Stretch(0.0, 0.0)), 0.0)
    }

    @Test fun movingAndMovingBackIsNothing() {
        val turned = Affine.rotate(0.7f, 30f, 40f).then(Affine.scale(2.5f, 5f, 5f)).then(Affine.move(100f, -20f))
        val back = turned.then(turned.inverse()!!)
        assertEquals(12f, back.x(12f, 34f), 0.001f)
        assertEquals(34f, back.y(12f, 34f), 0.001f)
        assertNull(Affine(0f, 0f, 0f, 0f, 0f, 0f).inverse())
    }

    @Test fun aShakingHandDrawsASteadierLine() {
        val steady = Steady(0f, 0f, Steady.LONGEST)
        var most = 0f
        // Two to each side of a level line, after a start that pulls the string tight.
        for (i in 1..300) steady.move(i.toFloat(), if (i % 8 < 4) 2f else -2f).let { if (i > 30) most = maxOf(most, abs(it.y)) }
        assertTrue("strays $most", most < 1f)
        assertEquals("ends where the pen is", Spot(301f, 2f), steady.end(301f, 2f))
    }

    @Test fun aLevelLineStaysLevel() {
        val level = Level(40f)
        for (i in 0..50) assertEquals(Spot(i * 3f, 40f), level.move(i * 3f, 40f + i))
    }

    @Test fun aPresetSurvivesBeingSaved() {
        for (look in listOf(null) + Look.entries) Preset(0x660088FF, 2.5f, look).let { assertEquals(it, Preset.of(it.toString())) }
        assertEquals("written by an older version", Preset(0, 4f), Preset.of("0,4.0"))
        assertEquals("by a newer one", Preset(0, 4f), Preset.of("0,4.0,chalk,7"))
        assertNull(Preset.of("blue,4"))
        assertNull(Preset.of("0"))
    }

    @Test fun aPaletteHoldsTwelveColorsOnce() {
        var mine = Palette()
        for (i in 1..20) mine = mine + i + i
        assertEquals((1..12).toList(), mine.colors)
        assertTrue(mine.isFull)
        assertFalse((mine - 4).isFull)
        assertEquals(mine, Palette.of(mine.toString()))
        assertEquals(Palette(), Palette.of(""))
        assertEquals(listOf(5, 7), Palette.of("5,x,5,7").colors)
    }

    @Test fun colorsHaveCodes() {
        assertEquals(0xFF4D7EA8.toInt(), colorOf(" #4d7EA8 "))
        assertEquals("#4D7EA8", codeOf(0x664D7EA8))
        for (wrong in listOf("", "#", "4D7EA", "4D7EAG", "+12345", "4D7EA88")) assertNull(wrong, colorOf(wrong))
        for (color in listOf(0xFF4D7EA8, 0xFF000000, 0xFFFFFFFF, 0xFFFF0000, 0xFF00FF01, 0xFF123456).map { it.toInt() }) {
            assertEquals(codeOf(color), codeOf(Hsv.of(color).argb()))
        }
    }

    @Test fun whatCannotBeSeenOnOneOfThePapersIsKnown() {
        assertTrue(vanishes(0xFF101010.toInt()))
        assertTrue(vanishes(0xFFFAFAFA.toInt()))
        assertFalse(vanishes(0xFF4D7EA8.toInt()))
        assertFalse(vanishes(0xFF0000FF.toInt()))
    }

    @Test fun aLookFromANewerVersionIsTheOrdinaryPen() {
        assertNull(Look.of("chalk"))
        assertNull(Look.of(null))
        for (look in Look.entries) assertEquals(look, Look.of(look.key))
    }

    @Test fun theGrainIsRoughAndItsEdgesMeet() {
        val side = 64
        val grain = grain(side)
        assertTrue("bare spots", grain.count { it < 90 } > grain.size / 20)
        assertTrue("full spots", grain.count { it > 220 } > grain.size / 20)
        fun jump(a: Int, b: Int) = abs(grain[a] - grain[b])
        val across = (0 until side).sumOf { jump(it * side, it * side + side - 1) } / side
        val inside = (0 until side).sumOf { jump(it * side + 30, it * side + 31) } / side
        assertTrue("the edge jumps by $across, the middle by $inside", across < inside * 2)
    }
}
