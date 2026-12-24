package io.github.pwpp08.notes

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.Edge
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Tool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.cos
import kotlin.math.sin

/** The app on a phone without a pen. Skipped on a tablet. */
@RunWith(AndroidJUnit4::class)
class PhoneTest : TabletTest() {
    @Before fun onlyOnAPhone() = assumeTrue(tools.phone)

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView = find(compose.activity.window.decorView)!!

    private fun openDoc(name: String, theme: ThemeChoice = ThemeChoice.Light) {
        show(sample(), theme)
        // Below the edge of a phone that lies on its side.
        if (tools.sideways) compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        tap(name)
        compose.waitUntil("the page to open", 60_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitUntil("the page to be laid out", 60_000) { page().width > 0 }
        compose.waitForIdle()
    }

    private fun strokes(doc: String) = runBlocking { ink.open(doc).strokes.size }

    private fun awaitStrokes(doc: String, count: Int) = compose.waitUntil("$count strokes to be saved", 30_000) { strokes(doc) == count }

    private fun send(action: Int, at: List<Spot>, down: Long) {
        val event = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, at.size,
            Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } },
            Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].first; y = at[i].second; pressure = 1f; size = 1f } },
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        assertTrue(device.injectInputEvent(event, true))
        event.recycle()
    }

    /** Points in parts of the page's width, from its middle, to pixels of the screen. */
    private fun Spot.onScreen(): Spot {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }
        return at[0] + v.width * first to at[1] + v.height * .3f + v.width * second
    }

    /** Draws with [fingers] side by side. */
    private fun finger(path: List<Spot>, fingers: Int = 1) {
        val down = SystemClock.uptimeMillis()
        fun at(p: Spot) = p.onScreen().let { (x, y) -> List(fingers) { x + 150f * it to y } }
        send(MotionEvent.ACTION_DOWN, at(path[0]).take(1), down)
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), at(path[0]), down)
        for (p in path.drop(1)) {
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, at(p), down)
        }
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_UP or (1 shl 8), at(path.last()), down)
        send(MotionEvent.ACTION_UP, at(path.last()).take(1), down)
        compose.waitForIdle()
    }

    private fun wave(y: Float) = List(40) { .2f + it * .012f to y + .03f * sin(it * .6f) }
    private fun ring(x: Float, y: Float, r: Float) = List(41) { x + r * cos(it * .157f) to y + r * sin(it * .157f) }

    @Test fun findingTheWay() {
        show(sample())
        shot("phone-home")
        press("Open sidebar")
        await("Pinned")
        shot("phone-sidebar")
        tap("University")
        compose.waitUntil("the sidebar to close", 30_000) { count(hasText("Pinned")) == 0 }
        tap("Year 1")
        await("Mind map")
        shot("phone-folder")
        tap("New")
        shot("phone-menu")
        tap("Notebook")
        await("Create Notebook")
        shot("phone-create")
    }

    @Test fun otherScreens() {
        show(sample(), ThemeChoice.Dark)
        press("Open sidebar")
        tap("Flashcards")
        await("Daily review")
        shot("phone-cards")
        press("Open sidebar")
        tap("AI Tutors")
        await("New tutor")
        shot("phone-tutors")
        press("Open sidebar")
        tap("Settings")
        await("How dark the dark theme is")
        shot("phone-settings")
    }

    @Test fun oneFingerWritesAndTwoMove() {
        openDoc("Power series")
        assertEquals(Edge.Bottom, tools.edge)
        assertTrue("the whole page is in view", page().whole)
        finger(wave(0f))
        awaitStrokes("a", 1)
        finger(wave(.15f))
        awaitStrokes("a", 2)
        shot("phone-page")

        // At first the page fits the screen and has nowhere to go.
        compose.runOnUiThread { page().run { lookAt(viewport.moved(0f, 0f, 2f, width / 2f, 0f, 0f..100f)) } }
        val before = page().viewport
        finger(List(20) { .4f to .3f - it * .02f }, fingers = 2)
        assertTrue("two fingers move the page", page().viewport.y < before.y)
        assertEquals("and leave no ink", 2, strokes("a"))

        press("Move the page")
        assertTrue(tools.moving)
        val there = page().viewport
        finger(List(20) { .4f to it * .01f })
        assertTrue("the hand moves the page with one finger", page().viewport.y > there.y)
        assertEquals(2, strokes("a"))
        press("Eraser")
        assertFalse("any other tool puts the hand away", tools.moving)

        press("Side panel")
        await("Add page")
        shot("phone-pages")
        press("Tutor")
        compose.onNodeWithText("Sign in").assertIsDisplayed()
        shot("phone-tutor")
        compose.onNodeWithContentDescription("Ask anything").performClick()
        compose.waitUntil("the keyboard", 30_000) {
            compose.runOnUiThread { compose.activity.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime()) }
        }
        SystemClock.sleep(1_000)
        shot("phone-tutor-typing")
        compose.onNodeWithContentDescription("Ask anything").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.window.insetsController!!.hide(WindowInsets.Type.ime()) }
        SystemClock.sleep(1_000)
        press("Make side panel larger")
        shot("phone-tutor-tall")
        press("Close side panel")
        press("Search in Notebook")
        shot("phone-search")
    }

    @Test fun theCanvasHasItsToolsToo() {
        openDoc("Mind map", ThemeChoice.Dark)
        finger(wave(0f))
        awaitStrokes("b", 1)
        press("Lasso")
        finger(ring(.45f, 0f, .32f))
        compose.waitUntil("the selection", 30_000) { count(hasContentDescription("Duplicate")) > 0 }
        shot("phone-selection")
        press("Add widget")
        shot("phone-widgets")
        tap("Calculator")
        compose.waitUntil("the calculator", 30_000) { count(hasContentDescription("Calculator widget")) > 0 }
        shot("phone-calculator")
        press("Hide Calculator")
        press("Ask the tutor")
        assertEquals(Tool.Ask, tools.tool)
        await("Circle first")
        shot("phone-ask")
        press("Pen")
        press("Pen")
        await("Thickness")
        shot("phone-pen")
    }

    @Test fun onItsSide() {
        // Before anything is shown, since turning starts the test's activity anew.
        compose.runOnUiThread { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil("the screen to turn", 30_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        openDoc("Power series")
        assertEquals(Edge.Right, tools.edge)
        finger(wave(0f))
        awaitStrokes("a", 1)
        shot("phone-landscape")
        press("Side panel")
        press("Tutor")
        shot("phone-landscape-tutor")
        press("Close side panel")
        press("Ask the tutor")
        shot("phone-landscape-ask")
    }
}
