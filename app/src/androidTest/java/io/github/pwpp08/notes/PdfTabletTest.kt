package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.PdfRefused
import io.github.pwpp08.notes.pdf.PdfText
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Goal
import io.github.pwpp08.notes.ui.page.PageView
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfTabletTest : TabletTest() {
    private val tests = InstrumentationRegistry.getInstrumentation().context

    private fun textbook(): File = File(files.root, "Linear algebra.pdf").also { to ->
        if (!to.exists()) tests.assets.open("linear-algebra.pdf").use { from -> to.outputStream().use { from.copyTo(it) } }
    }

    /** A page that takes long to draw: a scan under thousands of lines and words. */
    private fun heavy(scan: Boolean, count: Int = 1): File = File(files.root, "heavy-$scan-$count.pdf").also { to ->
        val random = java.util.Random(1)
        val document = android.graphics.pdf.PdfDocument()
        val paint = android.graphics.Paint()
        repeat(count) { n ->
            val page = document.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, n + 1).create())
            if (scan) {
                val picture = Bitmap.createBitmap(1654, 2339, Bitmap.Config.ARGB_8888)
                picture.setPixels(IntArray(1654 * 2339) { Color.WHITE - random.nextInt(40) * 0x010101 }, 0, 1654, 0, 0, 1654, 2339)
                page.canvas.drawBitmap(picture, null, android.graphics.Rect(0, 0, 595, 842), paint)
                picture.recycle()
            } else {
                paint.textSize = 7f
                repeat(6000) {
                    val x = random.nextInt(560).toFloat()
                    val y = random.nextInt(830).toFloat()
                    page.canvas.drawLine(x, y, x + random.nextInt(30), y + random.nextInt(10), paint)
                    page.canvas.drawText("word $it", x, y, paint)
                }
            }
            document.finishPage(page)
        }
        to.outputStream().use(document::writeTo)
        document.close()
    }

    @Test fun howLongAFirstOpenTakes() {
        PDFBoxResourceLoader.init(context)
        val big = File(files.root, "Textbook.pdf")
        PDDocument.load(textbook()).use { pdf ->
            val four = pdf.pages.toList()
            repeat(149) { for (page in four) pdf.addPage(PDPage(COSDictionary(page.cosObject))) }
            pdf.save(big)
        }
        val made = listOf(textbook(), big, heavy(scan = false), heavy(scan = true), heavy(scan = true, count = 40))
        val store = show(sample())
        for (file in made) {
            val name = file.nameWithoutExtension
            val start = SystemClock.uptimeMillis()
            store.take(file)
            Log.i("NotesTiming", "$name imported ${SystemClock.uptimeMillis() - start} ms")
            compose.waitForIdle()
            SystemClock.sleep(1500)
            val tap = SystemClock.uptimeMillis()
            tap(name)
            Log.i("NotesTiming", "$name tapped ${SystemClock.uptimeMillis() - tap} ms")
            var laid = false
            var rough = false
            var done = false
            while (!done) {
                compose.runOnUiThread {
                    val view = find(compose.activity.window.decorView)
                    if (view != null && view.width > 0 && !laid) { laid = true; Log.i("NotesTiming", "$name view ${SystemClock.uptimeMillis() - tap} ms") }
                    val pdf = view?.pdf
                    if (pdf != null && pdf.version > 0 && !rough) { rough = true; Log.i("NotesTiming", "$name rough ${SystemClock.uptimeMillis() - tap} ms") }
                    if (pdf != null && pdf.idle) done = true
                }
                assertTrue(SystemClock.uptimeMillis() - tap < 90_000)
                SystemClock.sleep(5)
            }
            Log.i("NotesTiming", "$name sharp ${SystemClock.uptimeMillis() - tap} ms")
            device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            compose.waitForIdle()
            SystemClock.sleep(1500)
        }
    }

    private fun LibraryStore.take(file: File): Doc = runBlocking {
        val library = ready()
        val sample = library.space("uni") != null
        addPdf(pdfs.import(Uri.fromFile(file)), if (sample) "uni" else library.spaces.first().id, if (sample) "ma" else null)
    }

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView = find(compose.activity.window.decorView)!!

    private fun awaitPage() {
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitUntil("the page to be laid out", 30_000) { page().width > 0 }
        compose.waitUntil("the PDF to be read", 30_000) { page().pdf != null }
        settle()
    }

    /** Sharp pieces come once the zoom has been left alone for a moment. */
    private fun settle() {
        compose.waitForIdle()
        SystemClock.sleep(2500)
    }

    private fun openTextbook(theme: ThemeChoice = ThemeChoice.Light): Pair<LibraryStore, Doc> {
        val store = show(sample(), theme)
        val doc = store.take(textbook())
        tap("Linear algebra")
        awaitPage()
        return store to doc
    }

    private fun Spot.onScreen(): Spot {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        return first * v.scale + v.x + at[0] to second * v.scale + v.y + at[1]
    }

    private fun drag(points: List<Spot>, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) {
        // A touch outside the window would be refused.
        val area = Bounds(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second })
        compose.runOnUiThread { page().reveal(area, glide = false) }
        compose.waitForIdle()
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

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float) = List(21) { x0 + (x1 - x0) * it / 20 to y0 + (y1 - y0) * it / 20 }

    private fun scribble(x: Float, y: Float, words: Int) {
        for (word in 0 until words) drag(List(40) { x + word * 62 + it * 1.2f + 4 * sin(it * 0.7f) to y + 8 * sin(it * 0.5f) })
    }

    private fun awaitStrokes(doc: Doc, count: Int) =
        compose.waitUntil("$count strokes", 30_000) { runBlocking { ink.open(doc.id).strokes.size } == count }

    private fun pages(doc: Doc) = runBlocking { ink.open(doc.id).pages }

    private fun wordsOf(store: LibraryStore, doc: Doc): PdfText = store.pdfs.text(doc.pdf!!).also { text ->
        text.start()
        runBlocking { while (text.state == PdfText.State.Reading) delay(50) }
        assertEquals(PdfText.State.Done, text.state)
    }

    /** Where words stand, in the measure of the document. */
    private fun PdfText.where(words: String, index: Int = 0): Bounds {
        val box = search(words)[index].boxes.first()
        return Bounds(box.left * 840, box.top * 1188, box.right * 840, box.bottom * 1188)
    }

    @Test fun readsAndWritesOnAPdf() {
        val (store, doc) = openTextbook()
        shot("pdf-page")
        val text = wordsOf(store, doc)
        press("Highlighter")
        for (words in listOf("linear equation", "A solution is a list of numbers", "infinitely many")) {
            val b = text.where(words)
            drag(line(b.left, b.centerY, b.right, b.centerY))
        }
        press("Pen")
        scribble(70f, 760f, 3)
        awaitStrokes(doc, 6)
        press("Paper")
        tap("Amber")
        tap("Wide")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil("the margins", 30_000) { pages(doc).all { it.margin == 300f } }
        settle()
        scribble(-270f, 180f, 4)
        scribble(-270f, 215f, 3)
        awaitStrokes(doc, 13)
        press("Side panel")
        settle()
        shot("pdf-margins")

        compose.onNodeWithContentDescription("Page 1 options").performClick()
        // Below the page of an upright tablet the pages are in a row.
        val row = compose.activity.window.decorView.run { height > width }
        tap(if (row) "Move right" else "Move down")
        compose.waitUntil("the first two pages to change places", 30_000) { pages(doc).map { it.pdfPage } == listOf(1, 0, 2, 3) }
        press("Undo")
        compose.waitUntil("the old order", 30_000) { pages(doc).map { it.pdfPage } == listOf(0, 1, 2, 3) }
        compose.onNodeWithContentDescription("Page 1").performTouchInput {
            down(center)
            advanceEventTime(800)
            repeat(20) {
                moveBy(if (row) Offset(width * 0.05f, 0f) else Offset(0f, height * 0.05f))
                advanceEventTime(16)
            }
            up()
        }
        compose.waitUntil("the dragged page to stay", 30_000) { pages(doc).map { it.pdfPage } == listOf(1, 0, 2, 3) }
    }

    @Test fun readsInTheDarkAndOnCards() {
        openTextbook(ThemeChoice.Dark)
        press("Highlighter")
        drag(line(110f, 260f, 500f, 260f))
        press("Pen")
        scribble(110f, 500f, 3)
        settle()
        shot("pdf-dark")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        await("Recents")
        settle()
        shot("pdf-home-dark")
    }

    @Test fun findsWordsAndStepsThroughThem() {
        openTextbook()
        press("Search in PDF")
        compose.onNode(hasSetTextAction()).performTextInput("ROW operations")
        compose.waitUntil("finds", 30_000) { count(hasText("1 of", substring = true)) > 0 }
        settle()
        shot("pdf-search")
        val at = page().viewport.y
        press("Next")
        await("2 of 2")
        compose.onNode(hasSetTextAction()).performTextReplacement("square matrix")
        await("1 of 1")
        settle()
        assertTrue("the page with the words is shown", page().viewport.y < at && page().current == 3)
        compose.onNode(hasSetTextAction()).performTextReplacement("zebra")
        await("Not found")
        press("Close search")
        compose.waitForIdle()
        assertEquals(0, page().finds.size)
    }

    @Test fun aSnapshotKnowsWhereItCameFrom() {
        val (_, doc) = openTextbook()
        press("Snapshot")
        val finger = MotionEvent.TOOL_TYPE_FINGER
        drag(line(120f, 560f, 720f, 780f), finger)
        await("Snapshot copied. Tap Paste here or in any other note.")
        shot("pdf-snapshot")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        tap("Power series")
        compose.waitUntil("the notebook", 30_000) { count(hasContentDescription("Paste")) > 0 }
        compose.waitUntil("the notebook to be laid out", 30_000) { page().width > 0 }
        press("Paste")
        compose.waitUntil("the picture to be saved", 30_000) { runBlocking { ink.open("a").items.size } == 1 }
        compose.waitForIdle()
        val item = runBlocking { ink.open("a").items.single() }
        assertEquals(600f, item.width, 8f)
        assertEquals(doc.id, item.sourceDoc)
        val picture = File(ImageFiles.folder(context), item.image!!)
        assertTrue(picture.length() > 1000)
        keep("pdf-snapshot-picture", BitmapFactory.decodeFile(picture.path))
        shot("pdf-snapshot-pasted")

        val goal = Goal.of(item)!!
        assertEquals(560f, goal.area!!.top, 8f)
        press("Go to source")
        press("More tools")
        press("Show header")
        await("Linear algebra")
        awaitPage()
        assertNull(tools.goal)
        val y = page().viewport.run { goal.area.centerY * scale + y }
        assertTrue("the place is on screen", y > 0 && y < page().height)
    }

    @Test fun aPdfShowsItsPageOnACanvas() {
        val store = show(sample())
        val doc = store.take(textbook())
        val first = pages(doc)[0].id
        ink.save(
            doc.id,
            InkChange(
                added = listOf(
                    stroke(first, line(110f, 266f, 400f, 266f), 0x66FFD60A, 26f, StrokeKind.Highlighter),
                    stroke(first, line(110f, 330f, 500f, 330f), 0xFFFF383C.toInt(), 4f),
                ),
            ),
        )
        tap("Mind map")
        compose.waitUntil("the canvas", 30_000) { count(hasContentDescription("Add notebook")) > 0 }
        press("Add notebook")
        await("Add to canvas")
        tap("Linear algebra")
        compose.waitUntil("the card", 30_000) { count(hasContentDescription("Open Linear algebra")) > 0 }
        settle()
        shot("pdf-on-canvas")
        press("Open Linear algebra")
        awaitPage()
        assertNotNull(page().pdf)
    }

    private fun stroke(pageId: String, points: List<Spot>, color: Int, size: Float, kind: StrokeKind = StrokeKind.Pen): StrokeRow {
        val batch = MutableStrokeInputBatch()
        points.forEachIndexed { i, (x, y) -> batch.add(InputToolType.STYLUS, x, y, i * 8L) }
        val bytes = ByteArrayOutputStream().also { batch.toImmutable().encode(it) }.toByteArray()
        return StrokeRow(newId(), pageId, SystemClock.uptimeMillis(), kind, color, size, Affine(), bytes, 1)
    }

    private fun keep(name: String, bitmap: Bitmap) {
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** All pages as Android's own PDF reader shows them, [scale] pixels to the point. */
    private fun rendered(file: File, scale: Float): List<Bitmap> =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            List(pdf.pageCount) { i ->
                pdf.openPage(i).use { page ->
                    Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }

    private fun near(bitmap: Bitmap, x: Float, y: Float, match: (Int) -> Boolean) =
        (-3..3).any { dx -> (-3..3).any { dy -> match(bitmap.getPixel((x + dx).toInt(), (y + dy).toInt())) } }

    private fun isRed(c: Int) = Color.red(c) > 180 && Color.green(c) < 90 && Color.blue(c) < 90

    @Test fun anExportedPdfHasTheInkAndKeepsItsWords() {
        val store = store()
        store.ready()
        val doc = store.take(textbook())
        val pages = pages(doc)
        val moved = listOf(pages[1], pages[0], pages[2]).mapIndexed { i, p -> p.copy(position = i, margin = 300f) }
        val blank = Page(newId(), doc.id, 3, 1, margin = 300f)
        val ink = this.ink
        ink.save(
            doc.id,
            InkChange(
                pagesRemoved = pages, pagesAdded = moved + blank,
                added = listOf(
                    stroke(pages[0].id, line(100f, 400f, 500f, 400f), 0xFFFF0000.toInt(), 6f),
                    stroke(pages[0].id, line(-250f, 200f, -50f, 260f), 0xFFFF0000.toInt(), 6f),
                    stroke(pages[0].id, line(110f, 266f, 600f, 266f), 0x66FFD60A, 26f, StrokeKind.Highlighter),
                    stroke(blank.id, List(100) { 100f + it * 5 to 300 + 60 * sin(it * 0.2f) }, StrokeRow.AUTO, 4f),
                ),
            ),
        )
        val contents = runBlocking { ink.open(doc.id) }
        fun export(margins: Boolean) = File(files.root, "out-$margins.pdf").also { runBlocking { store.pdfs.export(doc, contents, margins, Uri.fromFile(it)) } }

        val wide = export(true)
        val images = rendered(wide, 1.5f)
        keep("pdf-exported", images[1])
        keep("pdf-exported-blank", images[3])
        assertEquals(4, images.size)
        val unit = images[1].width / 1440f
        assertEquals(1440f / 1188, images[1].width / images[1].height.toFloat(), 0.01f)
        assertTrue("ink on the page", near(images[1], (300 + 300) * unit, 400 * unit, ::isRed))
        assertTrue("ink in the margin", near(images[1], (300 - 150) * unit, 230 * unit, ::isRed))
        assertTrue("dark ink on an added page", near(images[3], 400 * unit, 300 * unit) { Color.luminance(it) < 0.2f })

        val slim = rendered(export(false), 1.5f)
        assertEquals(840f / 1188, slim[1].width / slim[1].height.toFloat(), 0.01f)
        assertTrue(near(slim[1], 300 * unit, 400 * unit, ::isRed))

        // The words come along, in the new order.
        val again = store.take(wide)
        assertEquals(1, wordsOf(store, again).search("Several such equations").single().pdfPage)
    }

    @Test fun turnedAndCroppedPagesGetTheirInkInTheRightPlace() {
        PDFBoxResourceLoader.init(context)
        val file = File(files.root, "turned.pdf")
        PDDocument().use { pdf ->
            for (turn in listOf(0, 90, 180, 270)) pdf.addPage(PDPage(PDRectangle(50f, 40f, 500f, 700f)).apply {
                cropBox = PDRectangle(80f, 90f, 400f, 600f)
                rotation = turn
            })
            pdf.save(file)
        }
        val store = store()
        store.ready()
        val doc = store.take(file)
        val pages = pages(doc)
        val out = File(files.root, "out.pdf")
        val strokes = pages.map { stroke(it.id, line(60f, 100f, 260f, 100f), 0xFFFF0000.toInt(), 8f) }
        ink.save(doc.id, InkChange(added = strokes))
        for (margin in listOf(0f, 140f)) {
            ink.save(doc.id, InkChange(pagesRemoved = pages, pagesAdded = pages.map { it.copy(margin = margin) }))
            runBlocking { store.pdfs.export(doc, ink.open(doc.id), true, Uri.fromFile(out)) }
            rendered(out, 1f).forEachIndexed { i, image ->
                val unit = image.width / (pages[i].width!! + 2 * margin)
                assertTrue("page ${i + 1} is seen upright", abs(image.height / unit - pages[i].height!!) < 4)
                assertTrue("ink on page ${i + 1} with margin $margin", near(image, (margin + 200) * unit, 100 * unit, ::isRed))
                assertTrue("none elsewhere", !near(image, (margin + 100) * unit, 300 * unit, ::isRed))
            }
        }
    }

    @Test fun aTextbookOpensQuickly() {
        PDFBoxResourceLoader.init(context)
        val file = File(files.root, "Textbook.pdf")
        PDDocument.load(textbook()).use { pdf ->
            val four = pdf.pages.toList()
            repeat(74) { for (page in four) pdf.addPage(PDPage(COSDictionary(page.cosObject))) }
            pdf.save(file)
        }
        val store = show(sample())
        val start = SystemClock.uptimeMillis()
        val doc = store.take(file)
        val imported = SystemClock.uptimeMillis()
        assertEquals(300, pages(doc).size)
        tap("Textbook")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitUntil("the PDF to be read", 30_000) { page().pdf?.version?.let { it > 0 } == true }
        val opened = SystemClock.uptimeMillis()
        compose.runOnUiThread { page().goTo(299) }
        SystemClock.sleep(600)
        settle()
        shot("pdf-textbook-end")
        assertEquals(299, page().current)
        val reading = SystemClock.uptimeMillis()
        wordsOf(store, doc)
        val read = SystemClock.uptimeMillis()
        Log.i("PdfTabletTest", "import ${imported - start} ms, open ${opened - imported} ms, words ${read - reading} ms")
        assertTrue("import took ${imported - start} ms", imported - start < 15_000)
        assertTrue("opening took ${opened - imported} ms", opened - imported < 5_000)

        // Opening it again goes back to where reading stopped.
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        tap("Textbook")
        awaitPage()
        assertEquals(299, page().current)
    }

    @Test fun whatIsNotAPdfIsRefused() {
        val store = store()
        val fake = File(files.root, "fake.pdf").apply { writeText("not a PDF") }
        val refused = runBlocking { withContext(Dispatchers.IO) { runCatching { store.pdfs.import(Uri.fromFile(fake)) } } }.exceptionOrNull()
        assertNotNull(refused as? PdfRefused)
        assertEquals(0, File(files.root, "pdfs").listFiles()!!.size)
    }
}
