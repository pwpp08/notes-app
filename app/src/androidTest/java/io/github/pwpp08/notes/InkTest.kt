package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Orientation
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.settings.Pressure
import io.github.pwpp08.notes.settings.ToolbarSlots
import io.github.pwpp08.notes.ui.page.Edge
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.SHEET_GAP
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.SHEET_WIDTH
import io.github.pwpp08.notes.ui.page.SPen
import io.github.pwpp08.notes.ui.page.Tool
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.orientation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private typealias Point = Pair<Float, Float>

/** Draws with a pretend S Pen: real events, sent through Android to the open page. */
@RunWith(AndroidJUnit4::class)
class InkTest : TabletTest() {
    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView = find(compose.activity.window.decorView)!!

    private fun openDoc(name: String, theme: ThemeChoice = ThemeChoice.Light): LibraryStore {
        val library = show(sample(), theme)
        tap(name)
        awaitPage()
        return library
    }

    private fun awaitPage() {
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitForIdle()
        compose.waitUntil("the page to be laid out", 30_000) { page().width > 0 }
    }

    private fun strokes(doc: String): List<StrokeRow> = runBlocking { ink.open(doc).strokes }

    private fun awaitStrokes(doc: String, count: Int) {
        compose.waitUntil("$count strokes to be saved", 30_000) { strokes(doc).size == count }
    }

    /** From page units to pixels on the screen. */
    private fun Point.onScreen(): Point {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        return first * v.scale + v.x + at[0] to second * v.scale + v.y + at[1]
    }

    private fun send(action: Int, at: List<Point>, tool: Int, down: Long, buttons: Int = 0, pressure: Float = 0.5f) {
        val event = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, at.size,
            Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = tool } },
            Array(at.size) { i ->
                MotionEvent.PointerCoords().apply {
                    x = at[i].first
                    y = at[i].second
                    this.pressure = pressure
                    size = 1f
                }
            },
            0, buttons, 1f, 1f, 0, 0,
            if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        assertTrue(device.injectInputEvent(event, true))
        event.recycle()
    }

    private fun pen(points: List<Point>, buttons: Int = 0, cancel: Boolean = false) {
        val down = SystemClock.uptimeMillis()
        val path = points.map { it.onScreen() }
        val pen = MotionEvent.TOOL_TYPE_STYLUS
        send(MotionEvent.ACTION_DOWN, path.take(1), pen, down, buttons)
        path.drop(1).forEachIndexed { i, p ->
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, listOf(p), pen, down, buttons, 0.3f + 0.6f * i / path.size)
        }
        send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, path.takeLast(1), pen, down, buttons)
        compose.waitForIdle()
    }

    /** Draws, then keeps the pen where it is until [held] has run. */
    private fun penAndHold(points: List<Point>, held: (down: Long) -> Unit = {}): Unit = points.map { it.onScreen() }.let { path ->
        val down = SystemClock.uptimeMillis()
        val pen = MotionEvent.TOOL_TYPE_STYLUS
        send(MotionEvent.ACTION_DOWN, path.take(1), pen, down)
        for (p in path.drop(1)) {
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, listOf(p), pen, down)
        }
        SystemClock.sleep(1200)
        held(down)
        send(MotionEvent.ACTION_UP, path.takeLast(1), pen, down)
        compose.waitForIdle()
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, steps: Int = 20) =
        List(steps + 1) { x0 + (x1 - x0) * it / steps to y0 + (y1 - y0) * it / steps }

    private fun ring(x: Float, y: Float, radius: Float) =
        List(41) { x + radius * cos(it * 0.157f) to y + radius * sin(it * 0.157f) }

    private fun fingerTap(fingers: Int) {
        SystemClock.sleep(700) // The pen has to be away first, or this would be a resting hand.
        val down = SystemClock.uptimeMillis()
        val at = List(fingers) { (300f + 60 * it to 400f).onScreen() }
        val finger = MotionEvent.TOOL_TYPE_FINGER
        send(MotionEvent.ACTION_DOWN, at.take(1), finger, down)
        for (i in 1 until fingers) send(MotionEvent.ACTION_POINTER_DOWN or (i shl 8), at.take(i + 1), finger, down)
        for (i in fingers - 1 downTo 1) send(MotionEvent.ACTION_POINTER_UP or (i shl 8), at.take(i + 1), finger, down)
        send(MotionEvent.ACTION_UP, at.take(1), finger, down)
        compose.waitForIdle()
    }

    private fun darkAt(point: Point): Boolean {
        val (x, y) = point.onScreen()
        val image = device.takeScreenshot()
        return (-3..3).any { Color.luminance(image.getPixel(x.toInt(), y.toInt() + it)) < 0.3f }
    }

    /** Taps close behind each other, as a hand does; the app is not waited for in between. */
    private fun penTaps(at: Point, times: Int) {
        val on = listOf(at.onScreen())
        repeat(times) {
            val down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, on, MotionEvent.TOOL_TYPE_STYLUS, down)
            send(MotionEvent.ACTION_UP, on, MotionEvent.TOOL_TYPE_STYLUS, down)
            SystemClock.sleep(60)
        }
        compose.waitForIdle()
    }

    @Test fun twoTapsSelectAWordAndThreeItsSentence() {
        openDoc("Mind map")
        val before = strokes("b").size
        // Two words of three strokes with a full stop after them, and the start of another sentence.
        for (x in listOf(100f, 200f)) repeat(3) { pen(line(x + it * 17, 400f, x + it * 17 + 14, 430f)) }
        pen(line(256f, 428f, 258f, 430f, 2))
        repeat(3) { pen(line(300f + it * 17, 400f, 314f + it * 17, 430f)) }
        awaitStrokes("b", before + 10)
        press("Lasso")
        val chosen = { page().editor.selection?.ids.orEmpty().size }

        penTaps(124f to 415f, 2)
        compose.waitUntil("the word to be selected", 30_000) { chosen() == 3 }
        shot("page-word-selected")
        SystemClock.sleep(600)
        penTaps(224f to 415f, 3)
        compose.waitUntil("the sentence to be selected", 30_000) { chosen() == 7 }
        shot("page-sentence-selected")
        assertEquals(before + 10, strokes("b").size)
    }

    @Test fun inkLandsUnderThePenAndSurvivesARestart() {
        openDoc("Mind map")
        pen(line(100f, 200f, 400f, 200f))
        awaitStrokes("b", 1)
        shot("page-first-line")
        assertTrue("ink where the pen was", darkAt(250f to 200f))
        assertTrue("clean paper below it", !darkAt(250f to 230f))

        store()
        val saved = strokes("b").single()
        val box = Mark.of(saved, Color.BLACK).bounds!!
        assertEquals(250f, box.centerX, 4f)
        assertEquals(200f, box.centerY, 4f)
    }

    /**
     * Android strips the device from injected events, and Ink takes pressure only from a device
     * that can feel it. So these go straight to the page, as if from the tablet's own pen.
     */
    private fun press(points: List<Point>, then: () -> Unit = {}, pressure: (Float) -> Float) {
        val (id, source) = InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice)
            .firstNotNullOf { it.getMotionRange(MotionEvent.AXIS_PRESSURE)?.source?.let { source -> it.id to source } }
        compose.runOnUiThread {
            val page = page()
            val down = SystemClock.uptimeMillis()
            points.forEachIndexed { i, (x, y) ->
                val action = when (i) {
                    0 -> MotionEvent.ACTION_DOWN
                    points.lastIndex -> MotionEvent.ACTION_UP
                    else -> MotionEvent.ACTION_MOVE
                }
                val at = MotionEvent.PointerCoords().apply {
                    this.x = page.viewport.run { x * scale + this.x }
                    this.y = page.viewport.run { y * scale + this.y }
                    this.pressure = pressure(i / points.lastIndex.toFloat())
                }
                val event = MotionEvent.obtain(
                    down, down + 8 * i, action, 1,
                    arrayOf(MotionEvent.PointerProperties().apply { this.id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                    arrayOf(at), 0, 0, 1f, 1f, id, 0, source, 0,
                )
                page.dispatchTouchEvent(event)
                event.recycle()
            }
            then()
        }
        compose.waitForIdle()
    }

    @Test fun pressingHarderMakesAThickerLine() {
        openDoc("Mind map")
        press(line(100f, 100f, 600f, 100f, 60)) { 0.1f }
        press(line(100f, 140f, 600f, 140f, 60)) { 0.45f }
        press(line(100f, 180f, 600f, 180f, 60)) { 1f }
        awaitStrokes("b", 3)
        val marks = strokes("b").map { Mark.of(it, Color.BLACK) }
        assertTrue("pressure is saved", marks.all { it.stroke.inputs.hasPressure() })
        val (light, normal, heavy) = marks.map { it.bounds!!.bottom - it.bounds!!.top }
        assertTrue("$light, $normal, $heavy", normal > 1.4f * light && heavy > 1.4f * normal)

        // For the picture: a swell, a fade, and loops that lean into each downstroke.
        press(line(100f, 230f, 600f, 230f, 60)) { sin(it * Math.PI.toFloat()) }
        press(line(100f, 270f, 600f, 270f, 60)) { 1 - it }
        press(List(201) { 120f + it * 2.3f + 22 * sin(it * 0.25f) to 370f - 42 * cos(it * 0.25f) }) {
            0.5f + 0.45f * sin(it * 50f)
        }
        shot("page-pressure")
    }

    /** A ring as a hand draws it: neither round nor closed. */
    private fun wobblyRing(x: Float, y: Float, radius: Float) = List(75) {
        val far = radius * (1 + 0.05f * sin(it * 0.25f) + 0.03f * cos(it * 0.43f))
        x + far * cos(it * 0.08f - 1.4f) to y + 0.93f * far * sin(it * 0.08f - 1.4f)
    }

    private fun wobbly(vararg corners: Point) = corners.toList().zipWithNext().flatMap { (a, b) ->
        line(a.first, a.second, b.first, b.second, 24).dropLast(1).mapIndexed { i, (x, y) -> x + 3 * sin(i * 0.5f) to y + 3 * cos(i * 0.4f) }
    }

    @Test fun holdingThePenMakesACleanShape() {
        openDoc("Mind map")
        pen(wobblyRing(180f, 220f, 80f))
        awaitStrokes("b", 1)
        penAndHold(wobblyRing(400f, 220f, 80f)) { shot("shape-held") }
        awaitStrokes("b", 2)
        val circle = Mark.of(strokes("b").last(), Color.BLACK).bounds!!
        assertEquals("round", circle.right - circle.left, circle.bottom - circle.top, 0.5f)
        assertEquals(400f, circle.centerX, 5f)

        press("Undo")
        awaitStrokes("b", 2)
        val drawn = Mark.of(strokes("b").last(), Color.BLACK).bounds!!
        assertTrue("undoing brings the drawing back", drawn.right - drawn.left - (drawn.bottom - drawn.top) > 2f)
        press("Redo")
        compose.waitUntil("the circle again", 30_000) {
            strokes("b").size == 2 && Mark.of(strokes("b").last(), Color.BLACK).bounds!!.let { it.right - it.left - (it.bottom - it.top) } in -0.5f..0.5f
        }

        // The rest is for the picture: each drawing as it was, and what it becomes.
        val shapes = listOf(
            arrayOf(100f to 350f, 250f to 354f, 247f to 440f, 98f to 436f, 101f to 352f),
            arrayOf(180f to 480f, 255f to 590f, 98f to 594f, 178f to 484f),
            arrayOf(600f to 200f, 755f to 208f),
            arrayOf(600f to 330f, 750f to 310f, 725f to 292f, 749f to 312f, 732f to 337f),
        )
        // An upright tablet has room for the last two only below the others.
        val upright = page().height > page().width
        for (at in shapes) {
            val corners = if (upright && at[0].first == 600f) Array(at.size) { at[it].first - 500 to at[it].second + 450 } else at
            pen(wobbly(*corners))
            penAndHold(wobbly(*corners.map { (x, y) -> x + 220f to y }.toTypedArray()))
        }
        awaitStrokes("b", 10)
        shot("shape-all")
        val box = Mark.of(strokes("b")[3], Color.BLACK)
        val path = box.path
        assertTrue("four sharp corners", box.bounds!!.let { b ->
            listOf(b.left to b.top, b.right to b.top, b.left to b.bottom, b.right to b.bottom).all { (x, y) ->
                path.indices.step(2).any { hypot(path[it] - x, path[it + 1] - y) < 3f }
            }
        })
    }

    @Test fun aHeldPenPullsTheShapeAndTheSettingTurnsItOff() {
        openDoc("Mind map")
        val path = line(100f, 200f, 300f, 206f)
        penAndHold(path) { down ->
            // From here on the pen moves the end of the line. The test lifts it where it was, at the old end.
            for (p in line(300f, 206f, 400f, 300f)) send(MotionEvent.ACTION_MOVE, listOf(p.onScreen()), MotionEvent.TOOL_TYPE_STYLUS, down)
            compose.waitForIdle()
            shot("shape-pulled")
        }
        awaitStrokes("b", 1)
        val pulled = Mark.of(strokes("b").single(), Color.BLACK).bounds!!
        assertTrue("the end followed the pen: $pulled", pulled.right > 370f && pulled.bottom > 270f)

        compose.runOnUiThread { tools.choices.holdShapes = false }
        penAndHold(wobblyRing(400f, 500f, 80f))
        awaitStrokes("b", 2)
        val ring = Mark.of(strokes("b").last(), Color.BLACK).bounds!!
        assertTrue("still as drawn", ring.right - ring.left - (ring.bottom - ring.top) > 2f)
    }

    @Test fun readingModeLeavesThePageAsItIs() {
        openDoc("Mind map")
        pen(line(100f, 200f, 400f, 200f))
        awaitStrokes("b", 1)
        press("More tools")
        tap("Reading mode")
        compose.waitUntil("the pens to be put away", 30_000) { count(hasContentDescription("Eraser")) == 0 && count(hasText("Sticky note")) == 0 }
        compose.waitForIdle()
        SystemClock.sleep(500)
        shot("reading-mode")

        val before = page().viewport
        pen(line(300f, 400f, 300f, 300f))
        compose.waitUntil("the pen to move the page", 30_000) { page().viewport != before }
        assertEquals("and to write nothing", 1, strokes("b").size)

        press("Stop reading")
        awaitPage()
        SystemClock.sleep(500)
        pen(line(100f, 260f, 400f, 260f))
        awaitStrokes("b", 2)
    }

    @Test fun aCanceledStrokeLeavesNothing() {
        openDoc("Mind map")
        pen(line(100f, 200f, 400f, 200f), cancel = true)
        pen(line(100f, 300f, 400f, 300f))
        awaitStrokes("b", 1)
    }

    @Test fun theSettingsChangeWhatPenAndFingersDo() {
        openDoc("Mind map")
        compose.runOnUiThread {
            tools.choices.pressure = Pressure.Strong
            tools.choices.penButton = PenButton.Select
            tools.choices.twoFingersUndo = false
        }
        pen(line(200f, 200f, 300f, 200f))
        awaitStrokes("b", 1)
        assertTrue("the line lies where the pen went", darkAt(250f to 200f))
        fingerTap(2)
        pen(ring(250f, 200f, 90f), buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
        compose.waitUntil("the line to be selected", 30_000) { count(hasContentDescription("Copy")) > 0 }
        assertEquals("neither undone, nor erased, nor written over", 1, strokes("b").size)

        compose.runOnUiThread { tools.choices.twoFingersUndo = true }
        fingerTap(2)
        awaitStrokes("b", 0)
    }

    @Test fun aNotebookHasItsOwnPenButton() {
        val library = openDoc("Power series")
        val held = MotionEvent.BUTTON_STYLUS_PRIMARY
        fun doc(id: String) = library.ready().docs.single { it.id == id }
        fun choose(label: String, name: String?) {
            press("Paper")
            val labelText = if (doc("a").penButton == null) "As in Settings" else "Only here"
            val rowMatcher = androidx.compose.ui.test.hasText(labelText) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())
            compose.waitUntil("\"$labelText\" in Paper menu", 30_000) { count(rowMatcher) > 0 }
            compose.onAllNodes(rowMatcher).onFirst().performScrollTo().performClick()
            await("Hold it while the pen touches the page. This is for this document only.")
            tap(label)
            compose.waitUntil("$label to be saved", 30_000) { doc("a").penButton == name }
            shot("pen-button-${name ?: "settings"}")
            device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            awaitGone("Hold it while the pen touches the page. This is for this document only.")
        }

        choose("Pen 2", "Pen2")
        pen(line(200f, 200f, 300f, 200f))
        pen(line(200f, 240f, 300f, 240f), buttons = held)
        awaitStrokes("a", 2)
        assertEquals("the second pen writes, and only while the button is held", tools.pens.take(2).map { it.color }, strokes("a").map { it.color })

        choose("Undo", "Undo")
        pen(line(250f, 300f, 250f, 300f), buttons = held)
        awaitStrokes("a", 1)

        choose("Move page", "Move")
        val before = page().viewport
        val still = 250f to 500f
        pen(line(still.first, still.second, still.first, still.second - 100f), buttons = held)
        compose.waitUntil("the page to move", 30_000) { page().viewport.y < before.y - 20 }
        assertEquals("nothing is written", 1, strokes("a").size)

        choose("Snapshot", "Snapshot")
        pen(line(180f, 400f, 380f, 500f), buttons = held)
        await("Snapshot copied. Tap Paste here or in any other note.")

        choose("Ask tutor", "Ask")
        pen(ring(300f, 500f, 60f), buttons = held)
        await("Send whole page")
        assertEquals(Tool.Ask, tools.tool)
        shot("pen-button-ask")
        press("Pen")

        choose("Use Settings: Erase", null)
        assertEquals("the others keep what the settings say", null, doc("b").penButton)
        assertEquals(PenButton.Erase, tools.choices.penButton)
    }

    /** The test has its own activity, so what [io.github.pwpp08.notes.MainActivity] would pass on is handed over here. */
    private fun pressTwice() = compose.runOnUiThread {
        val start = SystemClock.uptimeMillis()
        listOf(0, MotionEvent.BUTTON_STYLUS_PRIMARY, 0, MotionEvent.BUTTON_STYLUS_PRIMARY, 0).forEachIndexed { i, buttons ->
            val event = MotionEvent.obtain(
                start, start + 100 * i, MotionEvent.ACTION_HOVER_MOVE, 1,
                arrayOf(MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_STYLUS }), arrayOf(MotionEvent.PointerCoords()),
                0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            SPen.read(event)
            event.recycle()
        }
    }.also { compose.waitForIdle() }

    @Test fun pressingTheButtonTwiceSwapsTheTool() {
        openDoc("Mind map")
        pressTwice()
        assertEquals("nothing until it is chosen", Tool.Pen, tools.tool)

        compose.runOnUiThread { tools.choices.penButtonTwice = PenButton.Erase }
        pen(line(200f, 200f, 300f, 200f))
        awaitStrokes("b", 1)
        pressTwice()
        assertEquals(Tool.Eraser, tools.tool)
        pen(line(250f, 150f, 250f, 250f))
        awaitStrokes("b", 0)
        pressTwice()
        assertEquals("and back", Tool.Pen, tools.tool)

        compose.runOnUiThread { tools.choices.penButtonTwice = PenButton.Pen3 }
        pressTwice()
        assertEquals(2, tools.pen)
        pressTwice()
        assertEquals("back to the pen before", 0, tools.pen)

        compose.runOnUiThread { tools.choices.penButtonTwice = PenButton.Undo }
        pressTwice()
        awaitStrokes("b", 1)
    }

    @Test fun theWheelNamesAToolBesideItself() {
        openDoc("Mind map")
        compose.runOnUiThread { tools.choices.penButton = PenButton.Erase }
        pen(List(2) { 500f to 400f }, buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
        fun names(tool: String, picture: String) {
            compose.waitUntil("$tool on the wheel", 30_000) { count(hasContentDescription(tool)) > 0 }
            compose.onNodeWithContentDescription(tool).performMouseInput { moveTo(center) }
            await(tool)
            shot(picture)
            // Merged, the name is part of the whole overlay, which closes the wheel when tapped.
            val label = compose.onNodeWithText(tool, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (other in listOf("Pen 1", "Highlighter", "Eraser", "Lasso", "Ask tutor", "Cancel", "Next", "Find", "Explain", "Check", "Black or white", "Fountain pen", "Pencil")) {
                for (button in compose.onAllNodes(hasContentDescription(other) and hasClickAction()).fetchSemanticsNodes()) {
                    assertFalse("\"$tool\" lies on $other", label.overlaps(button.boundsInRoot))
                }
            }
        }
        names("Ask tutor", "wheel-label-ask")
        names("Pen 1", "wheel-label-pen")
        names("Black or white", "wheel-label-color")
    }

    @Test fun aHiddenHeaderLeavesAWayBack() {
        tools.choices.toolbarTools = ToolbarSlots.DEFAULT
        openDoc("Power series")
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        shot("back-button")
        compose.runOnUiThread { tools.dock(Edge.Left) }
        compose.waitForIdle()
        shot("back-button-toolbar-left")
        press("Back")
        await("Recents")
    }

    @Test fun paperCanStayWhiteInTheDark() {
        compose.runOnUiThread {
            tools.choices.whitePaper = true
            tools.choices.darkness = 1f
        }
        openDoc("Power series", ThemeChoice.Dark)
        pen(line(200f, 200f, 300f, 200f))
        awaitStrokes("a", 1)
        assertTrue("dark ink", darkAt(250f to 200f))
        assertFalse("on white paper", darkAt(250f to 230f))
        shot("white-paper-dark")
    }

    @Test fun theButtonErasesAndTwoFingersUndo() {
        openDoc("Mind map")
        pen(line(100f, 200f, 400f, 200f))
        pen(line(100f, 300f, 400f, 300f))
        awaitStrokes("b", 2)

        pen(line(250f, 150f, 250f, 250f), buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
        awaitStrokes("b", 1)
        fingerTap(2)
        awaitStrokes("b", 2)
        fingerTap(3)
        awaitStrokes("b", 1)
        press("Undo")
        awaitStrokes("b", 2)
        press("Undo")
        press("Undo")
        awaitStrokes("b", 0)
    }

    @Test fun undoTakesBackWhatWasDoneLastEvenRightAfterwards() {
        openDoc("Mind map")
        press(line(100f, 200f, 400f, 200f)) { 0.5f }
        awaitStrokes("b", 1)
        // In the same moment as the pen lifts, before its line has reached the page.
        press(line(100f, 300f, 400f, 300f), then = { tools.undo(page().editor) }) { 0.5f }
        compose.waitForIdle()
        SystemClock.sleep(500)
        assertEquals("the first line stays", 200f, Mark.of(strokes("b").single(), Color.BLACK).bounds!!.centerY, 4f)

        // While the eraser is still on the page.
        compose.runOnUiThread {
            val editor = page().editor
            editor.rub(250f, 150f, 250f, 250f, 9f)
            assertEquals("rubbed out", 0, editor.visible.size)
            tools.undo(editor)
            assertEquals("back again", 1, editor.visible.size)
            editor.finishRubbing(keep = true)
            assertEquals("and it stays", 1, editor.visible.size)
        }
        assertEquals(1, strokes("b").size)
    }

    @Test fun aShapeInThePensHandIsKeptWhenThePageIsLeft() {
        openDoc("Mind map")
        penAndHold(wobblyRing(400f, 220f, 80f)) {
            // What every way out of a page does first, here with the pen still down.
            compose.runOnUiThread { tools.finishWriting() }
            awaitStrokes("b", 1)
        }
        SystemClock.sleep(500)
        val circle = Mark.of(strokes("b").single(), Color.BLACK).bounds!!
        assertEquals("round", circle.right - circle.left, circle.bottom - circle.top, 0.5f)
        pen(line(100f, 400f, 400f, 400f))
        awaitStrokes("b", 2)
    }

    @Test fun aFingerMovesThePageButDoesNotWrite() {
        openDoc("Mind map")
        val before = page().viewport
        val down = SystemClock.uptimeMillis()
        val path = line(300f, 300f, 420f, 380f).map { it.onScreen() }
        val finger = MotionEvent.TOOL_TYPE_FINGER
        send(MotionEvent.ACTION_DOWN, path.take(1), finger, down)
        for (p in path.drop(1)) send(MotionEvent.ACTION_MOVE, listOf(p), finger, down)
        send(MotionEvent.ACTION_UP, path.takeLast(1), finger, down)
        compose.waitForIdle()
        SystemClock.sleep(2500) // The page glides on after a flick.
        assertTrue(page().viewport.x > before.x && page().viewport.y > before.y)
        assertEquals(0, strokes("b").size)

        // Ink still lands under the pen after the page has moved.
        pen(line(200f, 200f, 300f, 200f))
        awaitStrokes("b", 1)
        assertEquals(250f, Mark.of(strokes("b").single(), Color.BLACK).bounds!!.centerX, 4f)
    }

    @Test fun circledInkBecomesAFlashcard() {
        openDoc("Mind map")
        pen(List(121) { 160f + it * 1.6f to 300f - 30 * sin(it * 0.2f) })
        pen(List(121) { 160f + it * 1.6f to 520f - 30 * cos(it * 0.4f) })
        awaitStrokes("b", 2)
        press("Lasso")
        pen(ring(255f, 300f, 130f))
        compose.waitUntil("the menu", 30_000) { count(hasContentDescription("Flashcard")) > 0 }
        press("Flashcard")
        await("New deck: Mind map")
        compose.waitUntil("the picture", 30_000) { count(hasContentDescription("Picture")) == 1 }
        shot("lasso-card-question")
        tap("Circle the answer")
        await("Circle the answer, then tap Flashcard")
        pen(ring(255f, 520f, 130f))
        compose.waitUntil("the menu", 30_000) { count(hasContentDescription("Flashcard")) > 0 }
        press("Flashcard")
        await("Add card")
        compose.waitUntil("both pictures", 30_000) { count(hasContentDescription("Picture")) == 2 }
        shot("lasso-card-both")
        tap("Add card")
        compose.waitUntil("the card to be saved", 30_000) { cards.study.value!!.decks.singleOrNull()?.let { cards.study.value!!.cardsIn(it.id).size } == 1 }
        val deck = cards.study.value!!.decks.single()
        assertEquals("Mind map", deck.name)
        val card = cards.study.value!!.cardsIn(deck.id).single()
        val picture = BitmapFactory.decodeFile(File(cards.pictures, card.frontPicture!!).path)
        assertTrue("clear ground", Color.alpha(picture.getPixel(0, 0)) == 0)
        val inked = (0 until picture.width step 2).sumOf { x -> (0 until picture.height step 2).count { y -> Color.alpha(picture.getPixel(x, y)) > 200 } }
        assertTrue("ink in it: $inked", inked > 200)
        assertTrue(File(cards.pictures, card.backPicture!!).exists() && card.backPicture != card.frontPicture)
        // The notes themselves stay as they were.
        assertEquals(2, strokes("b").size)
    }

    @Test fun lassoMovesRecolorsCopiesAndDeletes() {
        openDoc("Mind map")
        pen(line(200f, 300f, 300f, 300f))
        pen(line(200f, 500f, 300f, 500f))
        awaitStrokes("b", 2)
        press("Lasso")
        pen(ring(250f, 300f, 90f))
        compose.waitUntil("the menu", 30_000) { count(hasContentDescription("Copy")) > 0 }
        shot("page-lasso")

        pen(line(250f, 300f, 350f, 340f))
        compose.waitUntil("the move to be saved", 30_000) { strokes("b").first().place.c in 98f..102f }
        assertEquals(40f, strokes("b").first().place.f, 2f)

        press("Copy")
        press("Paste")
        awaitStrokes("b", 3)
        press("Delete")
        awaitStrokes("b", 2)
        press("Undo")
        awaitStrokes("b", 3)
        assertEquals("the stroke outside the loop is untouched", 0f, strokes("b")[1].place.c)
    }

    @Test fun highlighterLiesUnderInkAndPresetsLast() {
        openDoc("Power series")
        press("Highlighter")
        press("Highlighter")
        press("Green")
        shot("page-highlighter-menu")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil("the menu to close", 30_000) { count(hasContentDescription("Green")) == 0 }
        pen(line(200f, 200f, 400f, 200f))
        awaitStrokes("a", 1)
        val drawn = strokes("a").single()
        assertEquals(StrokeKind.Highlighter to 0x6634C759, drawn.kind to drawn.color)
        val later = Tools(context.getSharedPreferences("test-tools", 0))
        assertEquals(0x6634C759, later.current(StrokeKind.Highlighter).color)
    }

    /** Drags one finger up the middle of the page, over and over, until the page is at its end and lets go of a pull. */
    private fun pullUp() {
        val x = page().width / 2f
        repeat(9) {
            val down = SystemClock.uptimeMillis()
            val at = IntArray(2).also(page()::getLocationOnScreen)
            val path = List(21) { at[0] + x to at[1] + page().height * (0.9f - 0.04f * it) }
            val finger = MotionEvent.TOOL_TYPE_FINGER
            send(MotionEvent.ACTION_DOWN, path.take(1), finger, down)
            for (p in path.drop(1)) {
                SystemClock.sleep(10)
                send(MotionEvent.ACTION_MOVE, listOf(p), finger, down)
            }
            if (page().pull == 1f) {
                shot("notebook-pull")
                SystemClock.sleep(750)
            }
            send(MotionEvent.ACTION_UP, path.takeLast(1), finger, down)
            SystemClock.sleep(1500)
            if (runBlocking { ink.open("a").pages.size } > 1) return
        }
    }

    @Test fun addPageFromPanelAndUndo() {
        openDoc("Power series")
        fun pages() = runBlocking { ink.open("a").pages }
        pen(List(80) { 120f + it * 7f to 200f + 14 * sin(it * 0.45f) })
        awaitStrokes("a", 1)

        press("Side panel")
        compose.waitUntil("the panel", 30_000) { count(hasContentDescription("Page 1")) > 0 }
        shot("notebook-next-page-panel")
        tap("Add page")
        compose.waitUntil("a page from the panel", 30_000) { pages().size == 2 }
        press("Undo")
        compose.waitUntil("one step back", 30_000) { pages().size == 1 }
    }

    /** Along points of the page's view, whatever lies there. */
    private fun touch(points: List<Spot>, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) {
        val at = IntArray(2).also(page()::getLocationOnScreen)
        val path = points.map { (x, y) -> x + at[0] to y + at[1] }
        val down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, path.take(1), tool, down)
        for (p in path.drop(1)) {
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, listOf(p), tool, down)
        }
        send(MotionEvent.ACTION_UP, path.takeLast(1), tool, down)
        compose.waitForIdle()
    }

    /** One finger moves the notebook, slowly enough at the end that it does not glide on. */
    private fun drag(from: Spot, to: Spot) {
        touch(List(20) { from.first to from.second + (to.second - from.second) * minOf(1f, it / 14f) }, MotionEvent.TOOL_TYPE_FINGER)
        SystemClock.sleep(500)
    }

    @Test fun aNotebookGrowsAndShrinks() {
        openDoc("Power series")
        fun pages() = runBlocking { ink.open("a").pages }
        for (row in 0..3) pen(List(80) { 120f + it * 7f to 200f + row * 60 + 14 * sin(it * 0.45f) })
        pullUp()
        compose.waitUntil("a second page", 30_000) { pages().size == 2 }
        SystemClock.sleep(500)

        // Ink lands on the page it was written on, measured from that page's own top.
        pen(line(200f, SHEET_HEIGHT + SHEET_GAP + 100f, 500f, SHEET_HEIGHT + SHEET_GAP + 100f))
        awaitStrokes("a", 5)
        val second = strokes("a").last()
        assertEquals(pages()[1].id, second.pageId)
        assertEquals(100f, Mark.of(second, Color.BLACK).bounds!!.centerY, 4f)

        press("Side panel")
        compose.waitUntil("the panel", 30_000) { count(hasContentDescription("Page 2")) > 0 }
        press("Paper")
        tap("Sky")
        shot("notebook-paper-menu")
        tap("Lined")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil("the menu to close", 30_000) { count(hasText("Lined")) == 0 }
        compose.waitUntil("lined paper", 30_000) { pages().all { it.paper == Paper.Lines } }
        shot("notebook-sky")

        press("Page 1 options")
        tap("Delete page")
        compose.waitUntil("one page left", 30_000) { pages().size == 1 }
        assertEquals("what was on the page goes with it", 1, strokes("a").size)
        press("Undo")
        compose.waitUntil("the page back", 30_000) { pages().size == 2 && strokes("a").size == 5 }
        assertEquals(second.pageId, pages()[1].id)
    }

    @Test fun pagesTurnAndTheirInkStaysOnThem() {
        openDoc("Power series")
        fun pages() = runBlocking { ink.open("a").pages }
        fun turn(way: Orientation) {
            press("Paper")
            tap(way.label)
            compose.waitUntil(way.label, 30_000) { pages().all { it.orientation == way } }
            shot("notebook-${way.label.lowercase()}-menu")
            device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            compose.waitUntil("the menu to close", 30_000) { count(hasText(way.label)) == 0 }
        }
        turn(Orientation.Landscape)
        SystemClock.sleep(500)
        // Pages share one middle line, so a wide one begins left of 0.
        for (row in 0..3) pen(List(100) { -80f + it * 10f to 200f + row * 60 + 14 * sin(it * 0.45f) })
        awaitStrokes("a", 4)
        fun right() = strokes("a").maxOf { Mark.of(it, Color.BLACK).bounds!!.right }
        val wide = right()
        assertTrue("written where an upright page has no paper: $wide", wide > 1000f)

        turn(Orientation.Portrait)
        compose.waitUntil("the ink to fit", 30_000) { right() < SHEET_WIDTH + 1 }
        shot("notebook-turned")
        press("Undo")
        compose.waitUntil("one step back", 30_000) { pages().single().orientation == Orientation.Landscape && right() == wide }
    }

    @Test fun thePanelOpensAndClosesRightAfterWriting() {
        openDoc("Power series")
        repeat(10) {
            pen(line(150f, 200f + it * 30, 500f, 200f + it * 30))
            press("Side panel")
        }
        awaitStrokes("a", 10)
        assertEquals("ink stays where the pen was", 200f, Mark.of(strokes("a").first(), Color.BLACK).bounds!!.centerY, 4f)
    }

    private fun handwriting(theme: ThemeChoice, name: String) {
        openDoc("Power series", theme)
        press("Highlighter")
        pen(line(120f, 214f, 420f, 214f))
        press("Pen")
        for (row in 0..3) for (word in 0..3) {
            val x = 110f + word * 150
            val y = 210f + row * 70
            pen(List(60) { x + it * 1.8f + 7 * sin(it * 0.6f) to y + 14 * sin(it * 0.45f) * (0.6f + 0.4f * cos(it * 0.13f + word)) })
        }
        awaitStrokes("a", 17)
        shot(name)
    }

    @Test fun handwritingLight() = handwriting(ThemeChoice.Light, "page-light")

    @Test fun handwritingDark() = handwriting(ThemeChoice.Dark, "page-dark")
}
