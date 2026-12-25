package io.github.pwpp08.notes

import androidx.compose.ui.geometry.Offset
import io.github.pwpp08.notes.data.WidgetColor
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Hold
import io.github.pwpp08.notes.ui.widgets.Address
import io.github.pwpp08.notes.ui.widgets.Calculator
import io.github.pwpp08.notes.ui.widgets.Formula
import io.github.pwpp08.notes.ui.widgets.Frame
import io.github.pwpp08.notes.ui.widgets.Pomodoro
import io.github.pwpp08.notes.ui.widgets.drawn
import io.github.pwpp08.notes.ui.widgets.holdAt
import io.github.pwpp08.notes.ui.widgets.movedIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.math.sqrt

class WidgetTest {
    @Test fun theFrameOfASnapshotStaysOnTheWidget() {
        val all = Bounds(0f, 0f, 400f, 300f)
        val frame = Bounds(100f, 100f, 200f, 200f)
        assertEquals(Hold.Middle, frame.holdAt(150f, 150f, 24f))
        assertEquals(Hold.Edge(-1, -1), frame.holdAt(90f, 95f, 24f))
        assertEquals(Hold.Edge(1, 0), frame.holdAt(205f, 150f, 24f))
        assertEquals(null, frame.holdAt(300f, 150f, 24f))
        assertEquals(Bounds(300f, 0f, 400f, 100f), frame.movedIn(all, 900f, -900f))
        assertEquals("drawn towards the corner above", Bounds(0f, 50f, 120f, 200f), drawn(Offset(120f, 200f), Offset(-30f, 50f), all, 32f))
        assertEquals("a tap at the edge", Bounds(368f, 268f, 400f, 300f), drawn(Offset(400f, 300f), Offset(400f, 300f), all, 32f))
    }

    private fun after(keys: String, degrees: Boolean = true) =
        Calculator().apply { this.degrees = degrees; keys.split(' ').forEach(::press) }.display

    @Test fun sums() {
        assertEquals("14", after("2 + 3 × 4 ="))
        assertEquals("0.3", after(". 1 + . 2 ="))
        assertEquals("a second operator replaces the first", "6", after("2 + × 3 ="))
        assertEquals("= again repeats", "11", after("5 + 3 = ="))
        assertEquals("55", after("5 0 + 1 0 % ="))
        assertEquals("0.1", after("1 0 %"))
        assertEquals("-7", after("7 ±"))
        assertEquals("1", after("1 2 ⌫"))
        assertEquals("512", after("2 ^ 3 ^ 2 ="))
        assertEquals("-1", after("2 − 3 ="))
        assertEquals("1e15", after("1 0 ^ 1 5 ="))
        assertEquals("0.333333333333", after("1 ÷ 3 ="))
    }

    @Test fun functionsOnTheCalculator() {
        assertEquals("0.5", after("3 0 sin"))
        assertEquals("0", after("1 8 0 sin"))
        assertEquals("1", after("4 5 tan"))
        assertEquals("0", after("π sin", degrees = false))
        assertEquals("120", after("5 x!"))
        assertEquals("3", after("9 √"))
        assertEquals("a function works on the second number too", "5", after("2 + 9 √ ="))
    }

    @Test fun whatCannotBeWorkedOutIsAnErrorUntilTheNextKey() {
        assertEquals(Calculator.ERROR, after("1 ÷ 0 ="))
        assertEquals(Calculator.ERROR, after("9 0 tan"))
        assertEquals(Calculator.ERROR, after("1 ± √"))
        assertEquals("4", after("1 ÷ 0 = 4"))
    }

    private fun value(formula: String, x: Double) = requireNotNull(Formula.read(formula)) { formula }(x)

    @Test fun formulas() {
        assertEquals(2 * sin(1.0), value("y = 2 sin(x)", 1.0), 1e-12)
        assertEquals(sin(2.0), value("sin 2x", 1.0), 1e-12)
        assertEquals("the sign comes after the power", -9.0, value("-x^2", 3.0), 1e-12)
        assertEquals(8.0, value("(x+1)(x-1)", 3.0), 1e-12)
        assertEquals(sin(1.0) * sin(1.0), value("sin^2(x)", 1.0), 1e-12)
        assertEquals(0.25, value("2^-x", 2.0), 1e-12)
        assertEquals(sqrt(5.0) + 1.5, value("sqrt(x)+1,5", 5.0), 1e-12)
        assertEquals(3.0, value("|x|", -3.0), 1e-12)
        assertEquals(Math.E * Math.PI, value("f(x) = e·π", 0.0), 1e-12)
        assertEquals(9.0, value("x²", 3.0), 1e-12)
        for (bad in listOf("", "y =", "2+", "sin", "(x", "x)", "hello", "1.2.3")) assertNull(bad, Formula.read(bad))
    }

    @Test fun aPulledCornerShrinksTheWholeWidgetBelowItsLeastSize() {
        val from = Frame(500f, 20f, 300f, 400f)
        fun pull(dx: Float, dy: Float, left: Boolean) = from.pulled(dx, dy, left, 1000f, 700f, 200f, 300f)
        pull(-50f, -60f, false).let {
            assertEquals(Frame(500f, 20f, 250f, 340f), it.seen)
            assertEquals(false, it.mini)
        }
        assertEquals("the right side stays", Frame(450f, 20f, 350f, 400f), pull(-50f, 0f, true).seen)
        pull(200f, -250f, true).let {
            assertEquals(Frame(700f, 20f, 100f, 150f), it.seen)
            assertEquals(200f, it.width)
            assertEquals(300f, it.height)
            assertEquals(true, it.mini)
        }
        assertEquals("not over the edge", 1000f, pull(900f, 0f, false).seen.right)
    }

    @Test fun miniWidgetsGoToTheSideWithoutCoveringEachOther() {
        val mini = Frame(0f, 0f, 300f, 400f).mini()
        assertEquals(168f, mini.height, .01f)
        assertEquals(126f, mini.width, .01f)
        val first = mini.copy(x = 700f, y = 30f).aside(emptyList(), 1000f, 700f)
        assertEquals(1000f - 126 - 12, first.x, .01f)
        val second = mini.copy(x = 700f, y = 60f).aside(listOf(first), 1000f, 700f)
        assertEquals(30f + 168 + 12, second.y, .01f)
        assertEquals(12f, mini.copy(x = 100f).aside(listOf(first), 1000f, 700f).x)
    }

    @Test fun aWidgetHangsOverTheSide() {
        assertEquals(0f, Frame(0f, 0f, 200f, 100f).outside(1000f))
        assertEquals(.25f, Frame(-50f, 0f, 200f, 100f).outside(1000f))
        assertEquals(.5f, Frame(900f, 0f, 200f, 100f).outside(1000f))
    }

    @Test fun framesSnapIntoCornersAndStayInside() {
        assertEquals(Frame(12f, 12f, 200f, 100f), Frame(30f, 0f, 200f, 100f).snapped(1000f, 700f))
        assertEquals(Frame(788f, 588f, 200f, 100f), Frame(770f, 560f, 200f, 100f).snapped(1000f, 700f))
        val loose = Frame(400f, 300f, 200f, 100f)
        assertEquals(loose, loose.snapped(1000f, 700f))
        assertEquals(Frame(800f, 0f, 200f, 100f), Frame(1500f, -80f, 200f, 100f).within(1000f, 700f))
        assertEquals("larger than the screen", Frame(0f, 0f, 300f, 200f), Frame(50f, 50f, 900f, 900f).within(300f, 200f))
        assertEquals("beside the keyboard", Frame(50f, 0f, 200f, 380f), Frame(50f, 90f, 200f, 520f).within(1000f, 300f, 200f, 380f))
    }

    @Test fun newWidgetsTakeFreeCorners() {
        val taken = mutableListOf<Frame>()
        repeat(4) { taken += Frame.free(300f, 260f, taken, 1000f, 700f) }
        for (a in taken) for (b in taken) if (a !== b) assertFalse(a.overlaps(b))
        assertEquals("a gap between them", Frame(324f, 12f, 300f, 600f), Frame.free(300f, 600f, taken, 1000f, 700f))
        taken += Frame(324f, 12f, 340f, 600f)
        val fifth = Frame.free(300f, 260f, taken, 1000f, 700f)
        assertTrue(fifth !in taken && fifth.right <= 1000 && fifth.bottom <= 700)
    }

    @Test fun aTimerCountsWhileNobodyLooks() {
        val minute = 60_000L
        var row = WidgetRow("t", "d", WidgetKind.Timer, WidgetColor.Blue, 0f, 0f, 0f, 0f, 1, createdAt = 0)
        assertEquals("25:00", Pomodoro.clock(Pomodoro(row).left(0)))
        row = Pomodoro(row).toggled(1000)
        assertEquals(15 * minute, Pomodoro(row).left(1000 + 10 * minute))
        row = Pomodoro(row).toggled(1000 + 10 * minute)
        assertEquals("standing still", 15 * minute, Pomodoro(row).left(99 * minute))
        row = Pomodoro(row).toggled(100 * minute)
        assertEquals(0, Pomodoro(row).left(200 * minute))

        val turns = List(8) { Pomodoro(row).let { t -> row = t.next(); t.label to t.length / minute } }
        assertEquals(listOf("focus 1/4" to 25L, "break" to 5L, "focus 2/4" to 25L), turns.take(3))
        assertEquals("long break" to 15L, turns.last())
        assertEquals("focus 1/4", Pomodoro(row).label)
        assertFalse(Pomodoro(row).running)
    }

    @Test fun addressesAndSearches() {
        assertEquals("https://en.wikipedia.org/wiki/Ink", Address.of(" en.wikipedia.org/wiki/Ink ", false))
        assertEquals("http://example.com", Address.of("http://example.com", false))
        assertEquals("https://www.google.com/search?q=row+operations", Address.of("row operations", false))
        assertEquals("https://www.google.com/search?q=3.14", Address.of("3.14", false))
        assertEquals("https://m.youtube.com/results?search_query=fourier+%26+laplace", Address.of("fourier & laplace", true))
        assertEquals("https://youtu.be/abc", Address.of("youtu.be/abc", true))
        assertEquals("google.com", Address.site("https://www.google.com/search?q=x"))
    }
}
