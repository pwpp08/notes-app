package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StoredImage
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Pictures
import io.github.pwpp08.notes.ui.page.SHEET_GAP
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.SnapshotSource
import io.github.pwpp08.notes.ui.page.placeImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val sky = Color.rgb(150, 200, 240)
private val grass = Color.rgb(90, 150, 80)

/** Pictures on pages, with a picture made here and a pretend S Pen. */
@RunWith(AndroidJUnit4::class)
class PicturesTest : TabletTest() {
    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView = find(compose.activity.window.decorView)!!

    private fun openDoc(name: String) {
        tap(name)
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitForIdle()
        compose.waitUntil("the page to be laid out", 30_000) { page().width > 0 }
    }

    private fun items(doc: String): List<PlacedItem> = runBlocking { ink.open(doc).items }
    private fun strokes(doc: String): List<StrokeRow> = runBlocking { ink.open(doc).strokes }

    private fun awaitItems(doc: String, what: String, right: (List<PlacedItem>) -> Boolean): List<PlacedItem> {
        compose.waitUntil(what, 30_000) { right(items(doc)) }
        return items(doc)
    }

    private fun awaitStrokes(doc: String, count: Int) =
        compose.waitUntil("$count strokes to be saved", 30_000) { strokes(doc).size == count }

    /** Sky over grass, with a sun on the left: enough to tell which way is up. */
    private fun landscape(width: Int = 800, height: Int = 600) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.drawColor(sky)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grass }
        canvas.drawRect(0f, height * 0.6f, width.toFloat(), height.toFloat(), paint)
        paint.color = Color.rgb(255, 210, 60)
        canvas.drawCircle(width * 0.2f, height * 0.25f, height * 0.12f, paint)
    }

    private fun place(source: SnapshotSource? = null): PlacedItem {
        val kept: StoredImage = runBlocking { ImageFiles(context).add(landscape()) }
        lateinit var item: PlacedItem
        compose.runOnUiThread { item = page().placeImage(kept, source) }
        compose.waitForIdle()
        return item
    }

    private fun box(item: PlacedItem) = page().editor.boundsOf(item)

    private fun Spot.onScreen(): Spot {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        return first * v.scale + v.x + at[0] to second * v.scale + v.y + at[1]
    }

    private fun send(action: Int, at: Spot, tool: Int, down: Long, buttons: Int = 0) {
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

    private fun touch(points: List<Spot>, tool: Int = MotionEvent.TOOL_TYPE_STYLUS, buttons: Int = 0, rest: Long = 0) {
        val down = SystemClock.uptimeMillis()
        val path = points.map { it.onScreen() }
        send(MotionEvent.ACTION_DOWN, path.first(), tool, down, buttons)
        SystemClock.sleep(rest)
        for (p in path.drop(1)) {
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, p, tool, down, buttons)
        }
        send(MotionEvent.ACTION_UP, path.last(), tool, down, buttons)
        compose.waitForIdle()
    }

    private fun line(from: Spot, to: Spot, steps: Int = 24) =
        List(steps + 1) { from.first + (to.first - from.first) * it / steps to from.second + (to.second - from.second) * it / steps }

    private fun around(b: Bounds) = listOf(b.left to b.top, b.right to b.top, b.right to b.bottom, b.left to b.bottom, b.left to b.top)
        .zipWithNext { a, c -> line(a, c, 12) }.flatten()

    private fun colorAt(point: Spot): Int {
        val (x, y) = point.onScreen()
        return device.takeScreenshot().getPixel(x.toInt(), y.toInt())
    }

    private fun near(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 30

    private fun awaitColor(what: String, point: Spot, color: Int) =
        compose.waitUntil(what, 20_000) { near(colorAt(point), color).also { if (!it) SystemClock.sleep(200) } }

    private fun letGo() {
        SystemClock.sleep(700) // The pen has to be away first, or this would be a resting hand.
        touch(listOf(20f to 20f, 20f to 20f), MotionEvent.TOOL_TYPE_FINGER)
        assertNull(page().editor.selection)
    }

    @Test fun aPictureIsPlacedMovedResizedAndReopened() {
        show(sample())
        openDoc("Mind map")
        press("More tools")
        assertEquals(1, count(hasText("Image")))
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil("the menu to close", 30_000) { count(hasText("Image")) == 0 }
        val placed = place(SnapshotSource(doc = "a", area = Bounds(1f, 2f, 3f, 4f)))
        assertEquals("1.0,2.0,3.0,4.0", awaitItems("b", "the picture to be saved") { it.size == 1 }.single().sourceArea)
        assertEquals(setOf(placed.id), page().editor.selection!!.ids)
        val b = box(placed)
        assertEquals(page().viewport.toPageX(page().width / 2f), b.centerX, 0.5f)
        assertEquals(4f / 3, placed.width / placed.height, 0.01f)
        awaitColor("the sky", b.centerX to b.top + 60, sky)
        awaitColor("the grass", b.centerX to b.bottom - 20, grass)
        shot("image-selected")

        touch(line(b.centerX to b.centerY, b.centerX - 60 to b.centerY + 40))
        val moved = awaitItems("b", "the move") { it.single().x != placed.x }.single()
        assertEquals(placed.x - 60, moved.x, 2f)
        assertEquals(placed.y + 40, moved.y, 2f)
        assertEquals(placed.width, moved.width, 0.01f)

        val m = box(moved)
        touch(line(m.right + 8 to m.bottom + 8, m.right - 112 to m.bottom - 82))
        val smaller = awaitItems("b", "the new size") { it.single().width != placed.width }.single()
        assertEquals("the opposite corner stays", moved.x, smaller.x, 0.5f)
        assertEquals(moved.y, smaller.y, 0.5f)
        assertEquals(4f / 3, smaller.width / smaller.height, 0.01f)
        assertEquals(moved.width - 118, smaller.width, 15f)

        press("Undo")
        awaitItems("b", "the old size") { it.single().width == moved.width }
        press("Undo")
        press("Undo")
        awaitItems("b", "no picture") { it.isEmpty() }
        repeat(3) { press("Redo") }
        awaitItems("b", "all of it again") { it.singleOrNull()?.width == smaller.width }

        page().let { compose.runOnUiThread { it.editor.selectItem(placed.id) } }
        compose.waitForIdle()
        press("Delete")
        awaitItems("b", "the picture to go") { it.isEmpty() }
        press("Undo")
        awaitItems("b", "the picture back") { it.size == 1 }

        device.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        await("Recents")
        openDoc("Mind map")
        val s = box(smaller)
        awaitColor("the picture after opening again", s.centerX to s.bottom - 20, grass)
        shot("image-placed")
        store()
        assertEquals(smaller.copy(changedAt = 0), items("b").single().copy(changedAt = 0))
    }

    /** Sync brings the row first and the file after it. */
    @Test fun aPictureShowsByItselfOnceItsFileArrives() {
        show(sample())
        val kept = runBlocking { ImageFiles(context).add(landscape()) }
        val file = File(ImageFiles.folder(context), kept.name)
        val away = File(files.root, "away").apply { writeBytes(file.readBytes()) }
        file.delete()
        val item = runBlocking {
            val page = ink.open("b").pages.single()
            PlacedItem("late", page.id, 1, ItemKind.Image, 100f, 100f, 400f, 300f, image = kept.name, createdAt = 1)
                .also { ink.save("b", InkChange(itemsAdded = listOf(it))) }
        }
        openDoc("Mind map")
        SystemClock.sleep(4000)
        val b = box(item)
        assertFalse(near(colorAt(b.centerX to b.bottom - 20), grass))
        away.copyTo(file)
        awaitColor("the picture", b.centerX to b.bottom - 20, grass)
    }

    @Test fun thePenWritesOverAPictureAndTheLassoTakesBoth() {
        show(sample())
        openDoc("Mind map")
        val placed = place()
        val b = box(placed)
        letGo()
        awaitColor("the picture", b.centerX to b.top + 60, sky)
        fun wave(y: Float) = List(80) { b.left + 60 + it * 5f to y + 18 * sin(it * 0.4f) }
        touch(wave(b.centerY - 40))
        touch(wave(b.centerY + 60))
        awaitStrokes("b", 2)
        assertEquals(placed.x, items("b").single().x, 0f)
        shot("image-with-ink")
        assertTrue("ink lies on the picture", (-6..6).any { Color.luminance(colorAt(b.left + 60 to b.centerY - 40 + it)) < 0.1f })

        touch(line(b.left - 20 to b.centerY + 60, b.right + 20 to b.centerY + 60), buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
        awaitStrokes("b", 1)
        assertEquals("the eraser leaves the picture", 1, items("b").size)

        press("Lasso")
        touch(listOf(b.left + 100 to b.bottom - 30, b.left + 101 to b.bottom - 30))
        assertEquals("a tap picks the picture alone", setOf(placed.id), page().editor.selection?.ids)
        touch(listOf(20f to 20f, 21f to 20f))
        assertNull(page().editor.selection)
        touch(around(b.grown(12f)))
        assertEquals(setOf(placed.id, strokes("b").single().id), page().editor.selection?.ids)
        shot("image-lasso-both")

        touch(line(b.centerX to b.bottom - 60, b.centerX - 80 to b.bottom - 30))
        val moved = awaitItems("b", "the move") { it.single().x != placed.x }.single()
        assertEquals(placed.x - 80, moved.x, 2f)
        assertEquals("ink goes along", -80f, strokes("b").single().place.c, 2f)
        press("Undo")
        awaitItems("b", "one step back") { it.single().x == placed.x }
        assertEquals("ink too", 0f, strokes("b").single().place.c, 0.01f)

        // The other finger's way: resting on the picture picks it up and drags it.
        press("Pen")
        SystemClock.sleep(700)
        touch(line(b.centerX to b.bottom - 60, b.centerX + 50 to b.bottom - 60), MotionEvent.TOOL_TYPE_FINGER, rest = 800)
        awaitItems("b", "the picture to follow the finger") { abs(it.single().x - placed.x - 50) < 2 }
        assertEquals(0f, strokes("b").single().place.c, 0.01f)
        // A pen that taps beside it only lets go.
        touch(listOf(20f to 40f, 21f to 40f))
        assertNull(page().editor.selection)
        SystemClock.sleep(500)
        assertEquals(1, strokes("b").size)
    }

    @Test fun picturesTurnAreCopiedAndGoToOtherPages() {
        show(sample())
        openDoc("Power series")
        press("Side panel")
        compose.waitUntil("the panel", 30_000) { count(hasContentDescription("Page 1")) > 0 }
        compose.runOnUiThread { page().editor.addPage() }
        compose.waitForIdle()
        val placed = place()
        val b = box(placed)
        awaitColor("the grass", b.centerX to b.bottom - 20, grass)

        // The knob is 36dp above the picture; a quarter turn brings it to the right.
        val reach = (b.bottom - b.top) / 2 + 36 * page().resources.displayMetrics.density / page().viewport.scale
        touch(List(31) { (it * PI / 60).toFloat() }.map { b.centerX + reach * sin(it) to b.centerY - reach * cos(it) })
        val turned = awaitItems("a", "the turn") { it.single().turn != 0f }.single()
        assertEquals(PI.toFloat() / 2, turned.turn, 0.001f)
        awaitColor("the grass on the left", b.centerX - b.height() / 2 + 20 to b.centerY, grass)
        shot("image-turned")

        press("Duplicate")
        val copy = awaitItems("a", "a copy") { it.size == 2 }.last()
        assertNotEquals(placed.id, copy.id)
        assertEquals(turned.x + 24, copy.x, 0.5f)
        assertEquals(turned.image to turned.turn, copy.image to copy.turn)

        compose.runOnUiThread { page().editor.place(Affine.move(0f, SHEET_HEIGHT + SHEET_GAP)) }
        val pages = runBlocking { ink.open("a").pages }
        val away = awaitItems("a", "the copy on page 2") { it.last().pageId == pages[1].id }.last()
        assertEquals(copy.y, away.y, 0.5f)
        awaitThumbnail(2)
        shot("image-thumbnails")

        press("Lasso")
        press("Copy")
        press("Paste")
        val pasted = awaitItems("a", "a pasted copy") { it.size == 3 }.last()
        assertEquals("pasted into the view, on page 1", pages[0].id, pasted.pageId)
        press("Undo")
        awaitItems("a", "the paste undone") { it.size == 2 }
    }

    private fun Bounds.height() = bottom - top

    private fun awaitThumbnail(number: Int) {
        val at = IntArray(2)
        page().getLocationOnScreen(at)
        val area = compose.onNodeWithContentDescription("Page $number").fetchSemanticsNode().boundsInWindow
        compose.waitUntil("the picture on thumbnail $number", 20_000) {
            val image = device.takeScreenshot()
            var found = 0
            for (x in area.left.toInt() until area.right.toInt() step 4) for (y in area.top.toInt() until area.bottom.toInt() step 4) {
                if (near(image.getPixel(x, y), grass)) found++
            }
            (found > 50).also { if (!it) SystemClock.sleep(200) }
        }
    }

    @Test fun whatCannotBeDrawnKeepsItsPlace() {
        show(sample())
        openDoc("Mind map")
        compose.runOnUiThread {
            page().editor.run {
                addItem(leaves[0]) { page, z -> PlacedItem("gone", page, z, ItemKind.Image, 200f, 200f, 300f, 200f, image = "gone.png", createdAt = 1) }
                addItem(leaves[0]) { page, z -> PlacedItem("doc", page, z, ItemKind.Document, 560f, 200f, 300f, 200f, shownDoc = "a", createdAt = 1) }
            }
        }
        compose.waitForIdle()
        awaitItems("b", "both to be saved") { it.size == 2 }
        compose.waitUntil("a quiet box", 20_000) { !near(colorAt(350f to 312f), colorAt(150f to 312f)).also { if (it) SystemClock.sleep(200) } }
        shot("image-missing")
    }

    @Test fun aNewPictureCanBeCroppedUntilATapElsewhere() {
        show(sample())
        openDoc("Mind map")
        val file = File(context.cacheDir, "new.png").apply { outputStream().use { landscape().compress(Bitmap.CompressFormat.PNG, 100, it) } }
        lateinit var placed: PlacedItem
        val view = page()
        runBlocking { withContext(Dispatchers.Main) { placed = view.placeImage(Uri.fromFile(file))!! } }
        compose.waitForIdle()
        awaitItems("b", "the picture to be saved") { it.size == 1 }
        assertTrue("cropping starts by itself", page().editor.cropping)
        val b = box(placed)
        awaitColor("the sky", b.centerX to b.top + 60, sky)
        shot("crop-1-added")

        // The sun is in the left half, the grass at the bottom.
        val half = b.centerX
        touch(line(b.left to b.centerY, half to b.centerY), MotionEvent.TOOL_TYPE_FINGER)
        val narrow = awaitItems("b", "the crop") { it.single().crop != null }.single()
        assertEquals(placed.width / 2, narrow.width, 3f)
        assertEquals(placed.height, narrow.height, 0.01f)
        assertEquals("the right edge stays", placed.x + placed.width, narrow.x + narrow.width, 0.5f)
        val low = b.top + 0.5f * (b.bottom - b.top)
        touch(line(b.right to b.bottom, b.right to low))
        val small = awaitItems("b", "the second crop") { it.single().height < placed.height - 1 }.single()
        assertEquals(placed.height / 2, small.height, 3f)
        assertTrue("still cropping", page().editor.cropping)
        shot("crop-2-cropped")

        press("Undo")
        awaitItems("b", "the first crop again") { it.single().height == placed.height }
        assertTrue(page().editor.cropping)
        press("Redo")
        awaitItems("b", "the second crop again") { it.single().height == small.height }

        SystemClock.sleep(700)
        touch(listOf(20f to 20f, 20f to 20f), MotionEvent.TOOL_TYPE_FINGER)
        assertNull(page().editor.selection)
        assertFalse(page().editor.cropping)
        assertEquals(0, strokes("b").size)
        val s = box(small)
        awaitColor("only sky is left", s.centerX to s.bottom - 5, sky)
        val paper = colorAt(b.left - 7 to b.top - 7)
        awaitColor("nothing where the sun was", b.left + 7 to b.top + 7, paper)
        shot("crop-3-done")

        // The whole picture is still there to go back to.
        compose.runOnUiThread { page().editor.selectItem(placed.id) }
        compose.waitForIdle()
        press("Crop")
        touch(line(s.left to s.centerY, s.left - 900 to s.centerY))
        touch(line(b.centerX to s.bottom, b.centerX to s.bottom + 900))
        val whole = awaitItems("b", "all of it again") { it.single().crop == null }.single()
        assertEquals(placed.width, whole.width, 0.5f)
        assertEquals(placed.height, whole.height, 0.5f)
        assertEquals(placed.x, whole.x, 0.5f)
    }

    @Test fun aPictureIsPastedFromAnotherApp() {
        show(sample())
        openDoc("Mind map")
        val shared = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "notes-test.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            },
        )!!
        try {
            context.contentResolver.openOutputStream(shared)!!.use { landscape().compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertEquals(0, count(hasContentDescription("Paste")))
            compose.runOnUiThread {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newUri(context.contentResolver, "Picture", shared))
            }
            compose.waitUntil("Paste to be offered", 30_000) { count(hasContentDescription("Paste")) > 0 }
            press("Paste")
            val item = awaitItems("b", "the picture") { it.size == 1 }.single()
            assertTrue(File(ImageFiles.folder(context), item.image!!).length() > 0)
        } finally {
            context.contentResolver.delete(shared, null, null)
            compose.runOnUiThread { context.getSystemService(ClipboardManager::class.java).clearPrimaryClip() }
        }
    }

    @Test fun picturesAreKeptUprightAndNotTooLarge() = runBlocking {
        val photo = File(files.root, "photo.jpg")
        photo.outputStream().use { landscape(1000, 500).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(photo.path).run {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val store = ImageFiles(context)
        val upright = store.add(photo)!!
        assertEquals(500 to 1000, upright.width to upright.height)

        val wide = File(files.root, "wide.png")
        wide.outputStream().use { landscape(6000, 300).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val shrunk = store.add(wide)!!
        assertEquals(4096 to 205, shrunk.width to shrunk.height)

        val broken = File(files.root, "broken.jpg").apply { writeText("not a picture") }
        assertNull(store.add(broken))
        assertNull(store.add(File(files.root, "nothing.jpg")))

        // Two megabytes hold it only at half its size.
        val pictures = Pictures(ImageFiles.folder(context), 2L shl 20)
        val large = store.add(landscape(1600, 1000))
        fun settled(name: String, wanted: Float): Bitmap? {
            var last: Bitmap? = null
            val end = SystemClock.uptimeMillis() + 3000
            while (last == null && SystemClock.uptimeMillis() < end) {
                last = pictures.get(name, wanted) {}
                SystemClock.sleep(50)
            }
            return last
        }
        assertEquals(400, settled(large.name, 300f)!!.width)
        settled(large.name, 1600f)
        SystemClock.sleep(1000)
        assertEquals(800, pictures.get(large.name, 1600f) {}!!.width)
        assertNull("a missing file is no accident", settled("gone.png", 300f))
        assertNotNull(pictures.get(large.name, 300f) {})
        Unit
    }
}
