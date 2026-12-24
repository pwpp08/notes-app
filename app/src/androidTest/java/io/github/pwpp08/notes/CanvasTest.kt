package io.github.pwpp08.notes

import android.graphics.Color
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performTouchInput
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Viewport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Collections
import kotlin.math.cos
import kotlin.math.sin

/** A canvas with ten thousand strokes on it, looked at from near and far. */
@RunWith(AndroidJUnit4::class)
class CanvasTest : TabletTest() {
    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private val page get() = find(compose.activity.window.decorView)!!
    private val dp get() = context.resources.displayMetrics.density

    private fun say(what: String) = Log.i("NotesTiming", what)

    /** Words of joined-up loops in blocks of eight by eight, with a line of highlighter behind each block's top. */
    private fun scribbles(pageId: String): List<StrokeRow> {
        val shapes = List(40) { n -> encoded(List(40) { word(n, it) }) }
        val marker = encoded(List(30) { it * 14f to 3 * sin(it * 0.2f) })
        val colors = listOf(StrokeRow.AUTO, StrokeRow.AUTO, 0xFF0088FF.toInt(), 0xFFFF383C.toInt(), 0xFF34C759.toInt())
        return List(10_000) { i ->
            val block = i / 65
            val left = block % 13 * 560f
            val top = block / 13 * 420f
            val n = i % 65
            if (n == 64) StrokeRow("m$i", pageId, i.toLong(), StrokeKind.Highlighter, 0x66FFD60A, 18f, Affine.move(left + 40, top + 50), marker, 1)
            else StrokeRow("s$i", pageId, i.toLong(), StrokeKind.Pen, colors[block % 5], 2.5f, Affine.move(left + 40 + n % 8 * 58, top + 50 + n / 8 * 42), shapes[i % 40], 1)
        }
    }

    private fun word(n: Int, i: Int) = i * 1.2f + 5 * sin(i * 0.7f + n) to 10 * sin(i * 0.55f + n * 0.7f) * (0.6f + 0.4f * cos(i * 0.21f + n))

    private fun encoded(points: List<Pair<Float, Float>>) = ByteArrayOutputStream().also { out ->
        val inputs = MutableStrokeInputBatch()
        points.forEachIndexed { i, (x, y) -> inputs.add(InputToolType.STYLUS, x, y, 8L * i, pressure = 0.4f + 0.2f * sin(i * 0.3f)) }
        inputs.encode(out)
    }.toByteArray()

    private fun open(many: Boolean) {
        show(sample())
        if (many) runBlocking {
            val start = SystemClock.uptimeMillis()
            ink.save("b", InkChange(added = scribbles(ink.open("b").pages[0].id)))
            ink.finishWriting()
            say("saving 10,000 strokes: ${SystemClock.uptimeMillis() - start} ms")
        }
        val start = SystemClock.uptimeMillis()
        tap("Mind map")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitUntil("the page to be laid out", 30_000) { page.width > 0 }
        say("the page is there after ${SystemClock.uptimeMillis() - start} ms")
        settle()
        val took = SystemClock.uptimeMillis() - start
        say("opening: $took ms, ${page.cache.recorded} strokes recorded")
        assertTrue("opened in $took ms", took < 15_000)
    }

    private fun settle() {
        compose.waitForIdle()
        SystemClock.sleep(200)
        compose.waitUntil("everything to be drawn", 30_000) { page.cache.settled }
    }

    private fun look(scale: Float, x: Float, y: Float) {
        compose.runOnUiThread { page.run { lookAt(Viewport(scale, width / 2f - x * scale, height / 2f - y * scale)) } }
        val start = SystemClock.uptimeMillis()
        settle()
        say("sharp at ${scale / dp} after ${SystemClock.uptimeMillis() - start} ms")
    }

    private fun onScreen(x: Float, y: Float): Pair<Float, Float> {
        val at = IntArray(2)
        val v = page.also { it.getLocationOnScreen(at) }.viewport
        return x * v.scale + v.x + at[0] to y * v.scale + v.y + at[1]
    }

    private fun send(action: Int, at: Pair<Float, Float>, tool: Int, down: Long, buttons: Int = 0) {
        val event = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool }),
            arrayOf(MotionEvent.PointerCoords().apply { x = at.first; y = at.second; pressure = 0.5f; size = 1f }),
            0, buttons, 1f, 1f, 0, 0,
            if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        assertTrue(device.injectInputEvent(event, true))
        event.recycle()
    }

    /** A drag in pixels of the screen that ends at rest, so that nothing glides on. */
    private fun drag(path: List<Pair<Float, Float>>, tool: Int = MotionEvent.TOOL_TYPE_STYLUS, buttons: Int = 0, each: () -> Unit = {}) {
        val down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, path[0], tool, down, buttons)
        for (at in path.drop(1) + List(12) { path.last() }) {
            SystemClock.sleep(11)
            send(MotionEvent.ACTION_MOVE, at, tool, down, buttons)
            each()
        }
        send(MotionEvent.ACTION_UP, path.last(), tool, down, buttons)
        compose.waitForIdle()
    }

    private fun pen(vararg corners: Pair<Float, Float>, buttons: Int = 0) = drag(
        corners.toList().zipWithNext { (x0, y0), (x1, y1) -> List(21) { onScreen(x0 + (x1 - x0) * it / 20, y0 + (y1 - y0) * it / 20) } }.flatten(),
        buttons = buttons,
    )

    /** Moves the page by a finger's drag and gives the most strokes recorded for any one step of it, and for all. */
    private fun pan(name: String, dx: Float): Pair<Int, Int> {
        val frames = Collections.synchronizedList(ArrayList<FrameMetrics>())
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> frames += FrameMetrics(m) }
        val thread = HandlerThread("frames").apply { start() }
        val window = compose.activity.window
        compose.runOnUiThread { window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        SystemClock.sleep(700) // The pen has to be away first, or this would be a resting hand.
        val start = page.cache.recorded
        var before = start
        var most = 0
        val from = (if (dx < 0) 0.7f else 0.45f) * context.resources.displayMetrics.widthPixels
        drag(List(61) { from + dx * it / 60 to 700f }, MotionEvent.TOOL_TYPE_FINGER) {
            most = maxOf(most, page.cache.recorded - before)
            before = page.cache.recorded
        }
        settle()
        compose.runOnUiThread { window.removeOnFrameMetricsAvailableListener(listener) }
        thread.quitSafely()
        val all = page.cache.recorded - start
        val seen = synchronized(frames) { frames.toList() }
        fun times(metric: Int) = seen.map { it.getMetric(metric) / 1000 }.sorted().let { "${it[it.size / 2]} (90% ${it[it.size * 9 / 10]})" }
        say(
            "$name: ${seen.size} frames, median us: draw ${times(FrameMetrics.DRAW_DURATION)}, sync ${times(FrameMetrics.SYNC_DURATION)}, " +
                "issue ${times(FrameMetrics.COMMAND_ISSUE_DURATION)}, total ${times(FrameMetrics.TOTAL_DURATION)}; at most $most strokes a step, $all in all",
        )
        return most to all
    }

    private fun darkAt(x: Float, y: Float, below: Float = 0.3f): Boolean {
        val (sx, sy) = onScreen(x, y)
        val image = device.takeScreenshot()
        return (-3..3).any { Color.luminance(image.getPixel(sx.toInt(), sy.toInt() + it)) < below }
    }

    /** The middle of a word that is dark: number [n] of the strokes. */
    private fun at(n: Int): Pair<Float, Float> {
        val (x, y) = word(n % 40, 20)
        val i = n % 65
        val block = n / 65
        return block % 13 * 560f + 40 + i % 8 * 58 + x to block / 13 * 420f + 50 + i / 8 * 42 + y
    }

    private fun assertDark(n: Int) = at(n).let { (x, y) -> assertTrue("stroke $n", darkAt(x, y)) }

    @Test fun tenThousandStrokes() {
        open(many = true)
        for (n in listOf(0, 27, 63, 65 + 9)) assertDark(n)
        shot("canvas-many")

        val (step, all) = pan("pan to new ink", -500f)
        assertTrue("$step strokes recorded in one step, $all in all", step < 400 && all < 1500)
        assertDark(65 + 9)
        val (_, again) = pan("pan back", 500f)
        assertEquals("nothing is recorded twice", 0, again)
        for (n in listOf(0, 27, 63)) assertDark(n)

        // A new stroke and a rubbed out one record few others again, and nothing else goes missing.
        val before = page.cache.recorded
        pen(520f to 100f, 520f to 300f)
        settle()
        assertTrue("new ink", darkAt(520f, 200f))
        val (x, y) = at(27)
        pen(x to y - 2, x + 1 to y + 2, buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
        settle()
        assertTrue("rubbed out", !darkAt(x, y))
        compose.onNodeWithContentDescription("Undo").performClick()
        settle()
        for (n in listOf(0, 27, 63)) assertDark(n)
        val redone = page.cache.recorded - before
        say("a stroke, an eraser and undo: $redone strokes recorded")
        assertTrue("$redone strokes recorded", redone < 1200)

        look(0.05f * dp, 3600f, 2400f)
        shot("canvas-far")
        look(0.3f * dp, 1200f, 1200f)
        shot("canvas-third")
        assertTrue("ink from afar", darkAt(x, y, below = 0.6f))
        pan("pan at 30%", -500f)
        look(30 * dp, x, y)
        assertTrue("ink from close by", darkAt(x, y))
        shot("canvas-close")
        // From here a pen is as fine as the eye is near.
        pen(x - 12 to y - 6, x + 10 to y - 6)
        compose.waitUntil("the stroke to be saved", 30_000) { runBlocking { ink.open("b").strokes.size } == 10_002 }
        assertEquals(0.25f, runBlocking { ink.open("b").strokes }.last().size, 0.01f)
        settle()
        assertTrue("fine ink", darkAt(x, y - 6))
    }

    @Test fun farOutInkStaysTrueAndTheMapLeadsBack() {
        open(many = false)
        pan("pan an empty canvas", -500f)
        pan("and back", 500f)
        pen(300f to 200f, 700f to 200f)
        // Too far for ordinary numbers to tell pixels apart at this zoom, were it not for places nearby.
        look(20 * dp, 90_000f, -50_000f)
        pen(90_000f to -50_000f, 90_010f to -50_000f)
        settle()
        assertTrue("ink far out", darkAt(90_005f, -50_000f))
        val far = runBlocking { ink.open("b").strokes }.last()
        assertEquals(-50_000f, Mark.of(far, Color.BLACK).bounds!!.centerY, 0.1f)
        assertTrue("measured from nearby", Mark.of(far, Color.BLACK).trace.points[0] in 0f..4096f)
        compose.onNodeWithContentDescription("Undo").performClick()

        look(dp, 6000f, 4000f)
        compose.waitUntil("the map", 30_000) { count(hasContentDescription("Map")) > 0 }
        compose.mainClock.advanceTimeBy(3000)
        shot("canvas-map")
        assertTrue("the map stays while no ink is in sight", count(hasContentDescription("Map")) > 0)
        compose.onNodeWithContentDescription("Map").performTouchInput {
            down(center)
            moveTo(percentOffset(0.09f, 0.09f))
            up()
        }
        settle()
        val seen = page.viewport.seen(page.width, page.height)
        assertTrue("$seen", seen.contains(500f, 200f))
        assertTrue("the line is back", darkAt(500f, 200f))
        compose.waitUntil("the map to fade", 30_000) { count(hasContentDescription("Map")) == 0 }
    }

    @Test fun aWholePageStaysWholeBesideThePanel() {
        show(sample())
        tap("Power series")
        compose.waitUntil("the page to be laid out", 30_000) { count(hasContentDescription("Eraser")) > 0 && page.width > 0 }
        fun sheet() = page.run { viewport.toScreen(editor.leaves[0].bounds) }
        fun whole() = page.width.toFloat().let { sheet().left >= 0 && sheet().right <= it }
        val before = page.width
        val high = page.height
        val below = page.rootView.run { height > width }
        val scale = page.viewport.scale
        assertTrue("${sheet()}", whole())
        press("Side panel")
        press("Tutor")
        // Below an upright page the panel lies over its end; beside it, the page gets narrower.
        fun place(name: String = "Resize side panel") = compose.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
        compose.waitUntil("room for the panel", 30_000) { if (below) count(hasContentDescription("Resize side panel")) == 1 else page.width < before }
        settle()
        shot("page-beside-panel")
        assertTrue("${sheet()} of ${page.width}", whole())
        if (below) assertEquals("the notes keep their size", scale, page.viewport.scale, 0.01f)

        // Dragged by its edge it changes its size, and stays as large as it was left.
        val by = 120 * page.resources.displayMetrics.density
        fun resize(name: String, x: Float, y: Float) {
            compose.onNodeWithContentDescription(name).performTouchInput {
                down(center)
                repeat(20) { moveBy(Offset(x / 20, y / 20), 16) }
                up()
            }
            settle()
        }
        fun size() = if (below) -place().top else place().right
        val small = size()
        resize("Resize side panel", if (below) 0f else by, if (below) -by else 0f)
        shot("panel-larger")
        assertEquals(small + by, size(), by / 5)
        if (below) {
            val right = place("Resize side panel sideways").right
            resize("Resize side panel sideways", -2 * by, 0f)
            shot("panel-narrower")
            assertEquals(right - 2 * by, place("Resize side panel sideways").right, by / 5)
            resize("Resize side panel both ways", by, by)
            assertEquals(right - by, place("Resize side panel sideways").right, by / 3)
            assertEquals(small, size(), by / 3)
        }
        val left = size()
        press("Close side panel")
        compose.waitUntil("the panel to close", 30_000) { count(hasContentDescription("Resize side panel")) == 0 }
        press("Side panel")
        compose.waitUntil("the panel again", 30_000) { count(hasContentDescription("Resize side panel")) == 1 }
        settle()
        assertEquals("the same size", left, size(), 2f)
        resize("Resize side panel", if (below) 0f else -20 * by, if (below) 20 * by else 0f)
        shot("panel-smallest")
        assertTrue("small, but still there", size() < left && count(hasContentDescription("Close side panel")) == 1)
        press("Close side panel")
        compose.waitUntil("all the room again", 30_000) { page.width == before && page.height == high }
        assertEquals(scale, page.viewport.scale, 0.01f)
    }

    @Test fun aDraggedSelectionLeavesNothingBehind() {
        open(many = false)
        pen(400f to 200f, 600f to 200f)
        pen(400f to 400f, 600f to 400f)
        compose.onNodeWithContentDescription("Lasso").performClick()
        pen(350f to 150f, 650f to 150f, 650f to 250f, 350f to 250f, 350f to 150f)
        val path = List(21) { onScreen(500f, 200f + 5 * it) }
        var during = false
        var left = true
        var steps = 0
        drag(path) {
            if (++steps == 28) {
                during = darkAt(520f, 300f)
                left = darkAt(520f, 200f)
            }
        }
        assertTrue("it follows the pen", during)
        assertTrue("and has left its old place", !left)
        settle()
        assertTrue(darkAt(520f, 300f) && !darkAt(520f, 200f) && darkAt(520f, 400f))
        compose.onNodeWithContentDescription("Undo").performClick()
        settle()
        assertTrue(!darkAt(520f, 300f) && darkAt(520f, 200f) && darkAt(520f, 400f))
    }
}
