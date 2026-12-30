package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.Edge
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Tools
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.cos
import kotlin.math.sin

/** Documents shown on a canvas, opening them from there, and the toolbar on each edge. */
@RunWith(AndroidJUnit4::class)
class PlacedDocTest : TabletTest() {
    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView = find(compose.activity.window.decorView)!!

    private fun openDoc(name: String, theme: ThemeChoice = ThemeChoice.Light) {
        show(sample(), theme)
        tap(name)
        awaitPage()
    }

    private fun awaitPage() {
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitForIdle()
        compose.waitUntil("the page to be laid out", 30_000) { page().width > 0 }
    }

    private fun awaitButton(name: String) = compose.waitUntil("the button $name", 30_000) { count(hasContentDescription(name)) > 0 }

    private fun back() {
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitForIdle()
    }

    private fun Spot.onScreen(): Spot {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        return first * v.scale + v.x + at[0] to second * v.scale + v.y + at[1]
    }

    private fun draw(points: List<Spot>, tool: Int) {
        val down = SystemClock.uptimeMillis()
        val path = points.map { it.onScreen() }
        path.forEachIndexed { i, (x, y) ->
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                path.lastIndex -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool }),
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 0.5f; size = 1f }),
                0, 0, 1f, 1f, 0, 0,
                if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
            SystemClock.sleep(6)
        }
        compose.waitForIdle()
    }

    private fun pen(points: List<Spot>) = draw(points, MotionEvent.TOOL_TYPE_STYLUS)

    private fun finger(points: List<Spot>) {
        SystemClock.sleep(700) // The pen has to be away first, or this would be a resting hand.
        draw(points, MotionEvent.TOOL_TYPE_FINGER)
    }

    private fun words(x: Float, y: Float, count: Int) {
        for (word in 0 until count) pen(List(50) { x + word * 140 + it * 2f + 7 * sin(it * 0.6f) to y + 16 * sin(it * 0.45f) * (0.6f + 0.4f * cos(it * 0.13f + word)) })
    }

    private fun items(doc: String): List<PlacedItem> = runBlocking { ink.open(doc).items }
    private fun strokes(doc: String) = runBlocking { ink.open(doc).strokes.size }

    private fun add(choice: String, to: String, count: Int): PlacedItem {
        press("Add notebook")
        await("Add to canvas")
        tap(choice)
        compose.waitUntil("$choice on the canvas", 30_000) { items(to).size == count }
        return items(to).last()
    }

    /** Whether there is ink in a box around this point. */
    private fun inkNear(spot: Spot, reach: Int): Boolean {
        val (x, y) = spot.onScreen()
        val image = device.takeScreenshot()
        return (-reach..reach).any { dy -> (-reach..reach).any { dx -> Color.luminance(image.getPixel(x.toInt() + dx, y.toInt() + dy)) < 0.2f } }
    }

    @Test fun aNotebookOnACanvasOpensAndComesBackChanged() {
        openDoc("Mind map")
        words(80f, 120f, 2)
        finger(List(20) { 500f - it * 4f to 400f + it * 2f })
        SystemClock.sleep(2000) // The page glides on after a flick.
        press("Add notebook")
        await("Add to canvas")
        shot("canvas-add")
        tap("Power series")
        compose.waitUntil("the card to be saved", 30_000) { items("b").size == 1 }
        val card = items("b").single()
        assertEquals(ItemKind.Document to "a", card.kind to card.shownDoc)
        awaitButton("Open Power series")
        // On the first line of the page the notebook is about to get, as it shows on the card.
        val written = card.x + card.width * 200 / 840 to card.y + card.width * (48f / 360 + 160f / 840)
        assertTrue("an empty page", !inkNear(written, 8))
        val left = page().viewport

        finger(listOf(card.x + card.width / 2 to card.y + card.height / 2).let { it + it })
        awaitButton("Back to Mind map")
        awaitPage()
        assertTrue("the notebook is open", page().viewport != left)
        pen(List(30) { 120f + it * 6 to 160f })
        words(120f, 240f, 4)
        words(120f, 310f, 3)
        shot("focus-mode")
        pen(List(30) { 120f + it * 6 to 380f })
        back() // At once, with the last line still on its way.
        compose.waitUntil("Back to Mind map to go", 30_000) { count(hasContentDescription("Back to Mind map")) == 0 }
        awaitPage()
        assertEquals("every line is kept", 9, strokes("a"))
        assertEquals("the canvas is where it was", left, page().viewport)
        compose.waitUntil("the new ink on the card", 30_000) { inkNear(written, 8) }
        shot("canvas-notebook")

        press("Undo")
        compose.waitUntil("the card to go", 30_000) { items("b").isEmpty() }
        assertEquals("the notebook itself stays", 9, strokes("a"))
        press("Redo")
        compose.waitUntil("the card to be back", 30_000) { items("b").size == 1 }

        // The button does the same as a tap, and so does the way back on the toolbar.
        press("Open Power series")
        awaitButton("Back to Mind map")
        awaitPage()
        press("Back to Mind map")
        compose.waitUntil("Back to Mind map to go", 30_000) { count(hasContentDescription("Back to Mind map")) == 0 }
        awaitPage()
        assertEquals(left, page().viewport)

        add("New notebook", "b", 2)
        awaitButton("Open Untitled Notebook")
        assertEquals(2, store().ready().docs.count { it.spaceId == "uni" && it.type.name == "Notebook" })
        assertEquals("kept after a restart", listOf("a"), items("b").map { it.shownDoc }.take(1))
    }

    @Test fun aDocumentNeverShowsItselfAndMayBeGone() {
        openDoc("Mind map")
        words(80f, 120f, 3)
        add("Untitled Canvas", "b", 1)
        awaitButton("Open Untitled Canvas")
        press("Open Untitled Canvas")
        awaitButton("Back to Mind map")
        awaitPage()
        add("Mind map", "c", 1)
        awaitButton("Open Mind map")
        shot("canvas-on-canvas")
        // Opening the first from the second leads back to it, not ever deeper.
        press("Open Mind map")
        compose.waitUntil("Back to Mind map to go", 30_000) { count(hasContentDescription("Back to Mind map")) == 0 }
        awaitPage()
        awaitButton("Open Untitled Canvas")
        shot("canvas-nested")

        press("Open Untitled Canvas")
        awaitButton("Back to Mind map")
        awaitPage()
        press("More")
        tap("Move to trash")
        await("Undo")
        compose.waitUntil("Back to Mind map to go", 30_000) { count(hasContentDescription("Back to Mind map")) == 0 }
        awaitPage()
        SystemClock.sleep(500)
        assertEquals("nothing to open", 0, count(hasContentDescription("Open Untitled Canvas")))
        shot("canvas-gone")
        tap("Undo")
        awaitButton("Open Untitled Canvas")
    }

    /** Drags the toolbar by its handle to the middle of an edge. */
    private fun dragTo(edge: Edge) {
        val page = page()
        val at = tools.toolbarAt
        val upright = tools.edge.upright
        val half = 29f * page.resources.displayMetrics.density
        val from = if (upright) Offset(at.center.x.toFloat(), at.top + half) else Offset(at.left + half, at.center.y.toFloat())
        val to = when (edge) {
            Edge.Left -> Offset(30f, page.height / 2f)
            Edge.Right -> Offset(page.width - 30f, page.height / 2f)
            Edge.Top -> Offset(page.width / 2f, 30f)
            Edge.Bottom -> Offset(page.width / 2f, page.height - 30f)
        }
        compose.onNodeWithContentDescription("Move toolbar").performTouchInput {
            down(center)
            repeat(20) { moveBy((to - from) / 20f) }
            up()
        }
        compose.waitUntil("the toolbar at the $edge", 30_000) { tools.edge == edge }
        compose.waitForIdle()
    }

    @Test fun theToolbarGoesToEveryEdgeAndStaysThere() {
        openDoc("Mind map")
        words(80f, 120f, 4)
        for (edge in listOf(Edge.Left, Edge.Top, Edge.Bottom, Edge.Right, Edge.Bottom)) {
            dragTo(edge)
            assertEquals("remembered", edge, Tools(context.getSharedPreferences("test-tools", 0)).edge)
            val at = tools.toolbarAt
            val page = page()
            assertTrue("$edge: $at", when (edge) {
                Edge.Left -> at.right < page.width / 4
                Edge.Right -> at.left > page.width * 3 / 4
                Edge.Top -> at.bottom < page.height / 4
                Edge.Bottom -> at.top > page.height * 3 / 4
            })
            shot("toolbar-${edge.name.lowercase()}")
        }
        press("Pen")
        await("Thickness")
        shot("toolbar-bottom-menu")
        back()
        awaitGone("Thickness")

        // The same in another document, and without dragging.
        back()
        tap("Power series")
        awaitPage()
        assertEquals(Edge.Bottom, tools.edge)
        shot("toolbar-bottom-notebook")
        press("Move toolbar")
        tap("To the left")
        compose.waitUntil("the toolbar on the left", 30_000) { tools.edge == Edge.Left }
    }

    @Test fun everyToolIsInReachInANarrowWindow() {
        turnUpright()
        tools.dock(Edge.Bottom)
        openDoc("Power series")
        compose.onNodeWithContentDescription("Side panel").performScrollTo().performClick()
        awaitButton("Close side panel")
        shot("toolbar-narrow")
        val at = tools.toolbarAt
        assertTrue("$at", at.left >= 0 && at.right <= page().width)
        fun inReach(tool: String) {
            val seen = compose.onNodeWithContentDescription(tool).fetchSemanticsNode().boundsInRoot
            assertEquals("$tool lies at $seen, the toolbar at $at", 44f, seen.width / page().resources.displayMetrics.density, 1f)
        }
        // By finger, from one end to the other and back.
        fun push(tool: String, by: Float) {
            compose.onNodeWithContentDescription(tool).performTouchInput {
                down(center)
                repeat(20) { moveBy(Offset(by * density / 20, 0f)) }
                up()
            }
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("Side panel").performScrollTo()
        inReach("Side panel")
        push("Side panel", 800f)
        inReach("Add widget")
        shot("toolbar-narrow-start")
        push("Add widget", -800f)
        inReach("Side panel")
        assertEquals(1, count(hasText("Add page")))
    }
}
