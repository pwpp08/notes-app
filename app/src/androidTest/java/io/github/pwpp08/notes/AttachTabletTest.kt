package io.github.pwpp08.notes

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.draw.DRAWING_SUITE
import io.github.pwpp08.notes.ui.draw.DrawingData
import io.github.pwpp08.notes.ui.draw.isDrawing
import io.github.pwpp08.notes.ui.draw.readDrawing
import io.github.pwpp08.notes.ui.page.lengthOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The attach menu, and the drawing suite that it opens. */
@RunWith(AndroidJUnit4::class)
class AttachTabletTest : PenTest() {
    private fun items(): List<PlacedItem> = runBlocking { ink.open("a").items }

    /** A pen stroke across the screen, which the drawing suite covers. Places are shares of the screen. */
    private fun draw(x0: Float, y0: Float, x1: Float, y1: Float, wave: Float = 0f) {
        val screen = compose.activity.window.decorView
        val (w, h) = screen.width.toFloat() to screen.height.toFloat()
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, t: Float) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(
                    MotionEvent.PointerCoords().apply {
                        x = (x0 + (x1 - x0) * t) * w
                        y = (y0 + (y1 - y0) * t) * h + kotlin.math.sin(t * 12.6f) * wave * h
                        pressure = 0.3f + 0.5f * kotlin.math.sin(t * 3.14f)
                        size = 1f
                    },
                ),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 0f)
        for (i in 1..30) {
            SystemClock.sleep(4)
            send(MotionEvent.ACTION_MOVE, i / 30f)
        }
        send(MotionEvent.ACTION_UP, 1f)
        compose.waitForIdle()
        SystemClock.sleep(150)
    }

    private fun drawingOf(item: PlacedItem): DrawingData = readDrawing(context, item.image!!)!!

    private fun awaitDrawing(what: String, fits: (DrawingData) -> Boolean): PlacedItem {
        compose.waitUntil(what, 30_000) { items().singleOrNull()?.let { isDrawing(it.image) && fits(drawingOf(it)) } == true }
        return items().single()
    }

    private fun openSuite() {
        press("Attach")
        tap("Drawing")
        compose.waitUntil("the drawing suite", 30_000) { count(hasText("Done")) > 0 }
        compose.waitForIdle()
        SystemClock.sleep(700)
    }

    /** Presses a button of the drawing suite. The page under it has a pen, an eraser and an undo of its own. */
    private fun inSuite(button: String) {
        val here = hasContentDescription(button) and hasAnyAncestor(hasTestTag(DRAWING_SUITE))
        compose.waitUntil("the button \"$button\"", 30_000) { count(here) > 0 }
        val node = compose.onNode(here)
        if (count(here and hasAnyAncestor(hasScrollAction())) > 0) node.performScrollTo()
        node.performClick()
        compose.waitForIdle()
    }

    @Test fun theMenuHoldsAllThatCanBeAttached() {
        openDoc("Power series")
        press("Attach")
        for (name in listOf("PDF", "Voice recording", "Image", "Camera", "Document scan", "Audio file", "Drawing", "Sticky note", "Table")) {
            assertTrue(name, count(hasText(name)) > 0)
        }
        shot("attach-menu")
        tap("Sticky note")
        compose.waitUntil("a note", 30_000) { items().size == 1 }
    }

    @Test fun aDrawingIsPutOnThePageAndOpenedAgain() {
        openDoc("Power series")
        openSuite()
        draw(0.2f, 0.35f, 0.7f, 0.35f, wave = 0.04f)
        val tools = listOf("Pen", "Fountain", "Calligraphy", "Brush", "Watercolor", "Crayon", "Marker")
        val paints = listOf("Blue", "Red", "Violet", "Green", "Orange", "Brown", "Yellow")
        for (i in tools.indices) {
            inSuite(tools[i])
            inSuite(paints[i])
            val y = 0.43f + i * 0.055f
            draw(0.25f, y, 0.65f, y, wave = 0.015f)
        }
        inSuite("Eraser")
        draw(0.45f, 0.4f, 0.45f, 0.8f)
        shot("drawing-suite")
        inSuite("Undo")
        inSuite("Redo")
        tap("Done")
        val item = awaitDrawing("the drawing on the page") { it.lines.size == 9 }
        assertEquals("eraser", drawingOf(item).lines.last().tool)
        assertEquals("the picture keeps its shape", drawingOf(item).shownWide / drawingOf(item).shownHigh, item.width / item.height, 0.02f)
        awaitPage()
        shot("drawing-on-page")

        // Selected, it offers to be drawn on again, and what was there stays as large.
        press("Edit drawing")
        compose.waitUntil("the drawing suite", 30_000) { count(hasText("Done")) > 0 }
        compose.waitForIdle()
        SystemClock.sleep(700)
        inSuite("Pencil")
        inSuite("Black")
        draw(0.75f, 0.3f, 0.85f, 0.8f)
        tap("Done")
        val again = awaitDrawing("the changed drawing") { it.lines.size == 10 }
        assertEquals(item.id, again.id)
        assertTrue("wider", again.width > item.width)
        assertEquals(item.width / drawingOf(item).shownWide, again.width / drawingOf(again).shownWide, 0.01f)
        press("Undo")
        awaitDrawing("the drawing as it was") { it.lines.size == 9 }
        // The page was hidden under the suite, and takes the pen again.
        draw(0.15f, 0.8f, 0.3f, 0.85f)
        compose.waitUntil("a stroke on the page", 30_000) { runBlocking { ink.open("a").strokes.isNotEmpty() } }
    }

    @Test fun aDrawingThatWasNotFinishedIsStillThere() {
        openDoc("Power series", ThemeChoice.Dark)
        openSuite()
        draw(0.3f, 0.5f, 0.6f, 0.5f)
        shot("drawing-suite-dark")
        val draft = File(context.noBackupFilesDir, "drawing-a")
        compose.waitUntil("the draft", 30_000) { draft.exists() && DrawingData.of(draft.readBytes())?.lines?.size == 1 }
        inSuite("Discard drawing")
        tap("Discard")
        compose.waitUntil("the draft to go", 30_000) { !draft.exists() }
        assertTrue(items().isEmpty())
    }

    @Test fun anAudioFileBecomesARecording() {
        openDoc("Power series")
        // A second of silence as a WAV file.
        val rate = 8000
        val wav = ByteBuffer.allocate(44 + rate * 2).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + rate * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(rate * 2).array()
        val made = runBlocking { voice.bring("a", "Lecture", "wav", wav.inputStream(), ::lengthOf) }
        assertNotNull(made)
        assertEquals(1000f, made!!.length!!.toFloat(), 100f)
        assertEquals("nothing is kept of what is no sound", null, runBlocking { voice.bring("a", "Text", "mp3", "hello".byteInputStream(), ::lengthOf) })
        // The camera is another app, which is handed a place in the cache to put the photo.
        val photo = File(context.cacheDir, "camera/photo-1.jpg").apply { parentFile!!.mkdirs() }
        assertNotNull(FileProvider.getUriForFile(context, context.packageName + ".camera", photo))
    }

    @Test fun aTableIsAttachedByItsSize() {
        openDoc("Power series")
        press("Attach")
        tap("Table")
        press("2 by 3")
        tap("Add")
        compose.waitUntil("a table", 30_000) { items().singleOrNull()?.data != null }
        assertEquals(0, count(hasContentDescription("2 by 3")))
    }
}
