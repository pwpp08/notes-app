package io.github.pwpp08.notes

import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalKind
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageView
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A PDF beside the notes, and pieces of it that are dragged over. */
@RunWith(AndroidJUnit4::class)
class BesideTest : TabletTest() {
    private lateinit var book: Doc

    private fun all(view: View): List<PageView> = when (view) {
        is PageView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { all(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun view(reader: Boolean) = compose.runOnUiThread { all(compose.activity.window.decorView).find { (it.contentDescription != "Page") == reader } }
    private val notes get() = view(reader = false)!!
    private val reader get() = view(reader = true)!!

    /** Opens the notes with the book beside them, in the side panel. */
    private fun open(theme: ThemeChoice = ThemeChoice.Light) {
        val store = show(sample(), theme)
        book = runBlocking {
            val file = File(files.root, "Energy.pdf")
            InstrumentationRegistry.getInstrumentation().context.assets.open("charts.pdf").use { from -> file.outputStream().use { from.copyTo(it) } }
            store.ready()
            store.addPdf(store.pdfs.import(Uri.fromFile(file)), "uni", "ma")
        }
        runBlocking { store.attach(store.ready().doc("a")!!, listOf(book)) }
        tap("Power series")
        compose.waitUntil("the notes", 30_000) { view(reader = false)?.let { it.width > 0 } == true }
        press("Side panel")
        press("Read beside")
        tap("Energy")
        awaitReader()
    }

    private fun awaitReader() {
        compose.waitUntil("the book beside the notes", 30_000) { view(reader = true)?.let { it.width > 0 && it.pdf != null } == true }
        settle()
    }

    /** Long enough for the PDF to be drawn sharply. */
    private fun settle() {
        compose.waitForIdle()
        SystemClock.sleep(2000)
        compose.waitForIdle()
    }

    /** Where a point of a document is on the screen. */
    private fun PageView.at(x: Float, y: Float): Spot = compose.runOnUiThread {
        val corner = IntArray(2).also(::getLocationOnScreen)
        x * viewport.scale + viewport.x + corner[0] to y * viewport.scale + viewport.y + corner[1]
    }

    private fun touch(path: List<Spot>, pen: Boolean = false, held: Boolean = false, during: () -> Unit = {}) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, p: Spot) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = if (pen) MotionEvent.TOOL_TYPE_STYLUS else MotionEvent.TOOL_TYPE_FINGER }),
                arrayOf(MotionEvent.PointerCoords().apply { x = p.first; y = p.second; pressure = 0.5f; size = 1f }),
                0, 0, 1f, 1f, 0, 0, if (pen) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, path[0])
        // Waiting this way lets the app work on, which it does not while a test merely sleeps.
        if (held) compose.waitUntil("the piece in the hand", 15_000) { count(hasContentDescription("Piece being moved")) == 1 }
        for ((a, b) in path.zipWithNext()) for (i in 1..15) {
            SystemClock.sleep(12)
            send(MotionEvent.ACTION_MOVE, a.first + (b.first - a.first) * i / 15 to a.second + (b.second - a.second) * i / 15)
        }
        during()
        send(MotionEvent.ACTION_UP, path.last())
        compose.waitForIdle()
    }

    /** Scrolls the book to a height on its page. An upright tablet shows only a part of the page. */
    private fun bring(y: Float) {
        compose.runOnUiThread { reader.run { lookAt(viewport.copy(y = height / 2 - y * viewport.scale)) } }
        settle()
    }

    private fun awaitItems(count: Int): List<PlacedItem> {
        compose.waitUntil("$count pieces on the page", 15_000) { compose.runOnUiThread { notes.editor.items.size } == count }
        settle()
        return runBlocking { ink.open("a").items }
    }

    private fun source(item: PlacedItem) = item.sourceArea!!.split(',').map { it.toFloat() }.let { (l, t, r, b) -> Bounds(l, t, r, b) }

    /** Between two bars. The chart is from 260 to 530 page units down, the table from 670 to 800. */
    private val chart = 420f to 480f

    @Test fun aHeldChartIsDraggedOver() {
        open()
        shot("beside-open")
        bring(420f)
        val goal = notes.at(420f, 300f)
        touch(listOf(reader.at(chart.first, chart.second), goal), held = true) {
            shot("beside-dragging")
        }
        val item = awaitItems(1).single()
        assertEquals(0, count(hasContentDescription("Piece being moved")))
        shot("beside-dropped")
        assertEquals(book.id, item.sourceDoc)
        source(item).let {
            assertTrue("all of the chart: $it", it.left < 110 && it.right > 570 && it.top < 280 && it.bottom > 515)
            assertTrue("and nothing else: $it", it.top > 215 && it.bottom < 580)
            assertEquals("as large as in the book", it.right - it.left, item.width, 1f)
        }
        assertTrue("under the finger: $item", 420f in item.x..item.x + item.width && 300f in item.y..item.y + item.height)
        assertEquals("the book stays as it was", 0, runBlocking { ink.open(book.id).run { items.size + strokes.size } })
        assertTrue(compose.runOnUiThread { notes.editor.history.canUndo })
        // What was dropped can be moved right away, and leads back to its place.
        assertEquals(setOf(item.id), compose.runOnUiThread { notes.editor.selection?.ids })
        assertEquals(1, count(hasContentDescription("Go to source")))
        tutorServer.figure = """{"kind":"Bars","title":"Electricity in a year","unit":"GWh","columns":["Season","GWh"],"rows":[["Winter","72"],["Spring","40"],["Summer","30"],["Autumn","56"]],"rough":true}"""
        assertEquals("nothing is asked by itself", 0, tutorServer.asked.size)
        tap("Make digital")
        await("Replace the picture")
        tap("Replace the picture")
        settle()
        shot("digital-light")
        assertEquals(DigitalKind.Bars, Digital.of(awaitItems(1).single().data!!)!!.kind)
    }

    @Test fun thePenMarksAPiece() {
        open()
        bring(730f)
        touch(listOf(reader.at(75f, 660f), reader.at(330f, 805f)), pen = true)
        settle()
        val area = compose.runOnUiThread { reader.piece!!.area }
        assertEquals(75f, area.left, 4f)
        assertEquals(805f, area.bottom, 4f)
        shot("beside-marked")
        // Its edge can be pulled, and then all of it be taken along.
        touch(listOf(reader.at(330f, 730f), reader.at(400f, 730f)), pen = true)
        assertEquals(400f, compose.runOnUiThread { reader.piece!!.area.right }, 8f)
        touch(listOf(reader.at(230f, 730f), notes.at(300f, 500f)), pen = true)
        val item = awaitItems(1).single()
        assertEquals(325f, item.width, 10f)
        assertNull(compose.runOnUiThread { reader.piece })
        assertEquals("nothing was written", 0, runBlocking { ink.open("a").strokes.size + ink.open(book.id).strokes.size })

        bring(480f)
        // Let go of over the book, nothing happens. The button does the same without dragging.
        touch(listOf(reader.at(chart.first, chart.second), reader.at(300f, 600f)), held = true)
        settle()
        assertEquals(1, compose.runOnUiThread { notes.editor.items.size })
        touch(listOf(reader.at(chart.first, chart.second)), pen = true)
        compose.waitUntil("the chart to be marked", 10_000) { count(hasContentDescription("Add to page")) > 0 }
        press("Add to page")
        awaitItems(2)
        // A finger that moves at once turns the pages.
        val before = compose.runOnUiThread { reader.viewport.y }
        touch(listOf(reader.at(420f, 560f), reader.at(420f, 420f)))
        settle()
        assertTrue(compose.runOnUiThread { reader.viewport.y } < before)
        assertEquals(2, compose.runOnUiThread { notes.editor.items.size })
    }

    @Test fun aTableBecomesDigital() {
        open(ThemeChoice.Dark)
        bring(730f)
        touch(listOf(reader.at(150f, 712f), notes.at(300f, 260f)), held = true)
        val picture = awaitItems(1).single()
        tutorServer.problem = TutorProblem("The tutor is busy. Try again in a minute.")
        tap("Make digital")
        await("The tutor is busy. Try again in a minute.")
        tutorServer.problem = null
        tap("Try again")
        await("Replace the picture")
        val asked = tutorServer.asked.last()
        assertEquals("figure", asked.getString("action"))
        assertTrue("the print goes along: $asked", asked.getString("context").contains("22.1"))
        assertTrue("and only that of the piece", !asked.getString("context").contains("Households"))
        shot("digital-values")
        compose.onNodeWithContentDescription("Row 1, column 3").performScrollTo().performTextReplacement("32")
        tap("Replace the picture")
        settle()
        shot("digital-table")
        val table = awaitItems(1).single()
        assertEquals("the picture is kept", picture.image, table.image)
        assertEquals("32", Digital.of(table.data!!)!!.rows[0][2])

        press("Edit values")
        tap("Bars")
        shot("digital-preview")
        tap("Save")
        settle()
        shot("digital-chart")
        assertEquals(DigitalKind.Bars, Digital.of(awaitItems(1).single().data!!)!!.kind)

        compose.runOnUiThread { notes.editor.undo() }
        settle()
        assertEquals(DigitalKind.Table, Digital.of(awaitItems(1).single().data!!)!!.kind)
        compose.runOnUiThread { notes.editor.selectItem(table.id) }
        press("Edit values")
        tap("Show the picture again")
        settle()
        val again = awaitItems(1).single()
        assertNull(again.data)
        assertEquals("with its own shape", picture.height / picture.width, again.height / again.width, 0.03f)
    }

    @Test fun anotherDocumentCanBeChosen() {
        open()
        // The name is on the tab over the page as well.
        compose.onNode(SemanticsMatcher("chooses the document") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Choose another document" }).performClick()
        await("Read a document beside this one, and drag pieces of it over.")
        shot("beside-choose")
        tap("Mind map")
        compose.waitUntil("the canvas beside the notes", 20_000) { view(reader = true)?.contentDescription == "Page of Mind map" }
        // Remembered with the notebook.
        press("Close side panel")
        assertNull(view(reader = true))
        press("Side panel")
        compose.waitUntil("the canvas again", 20_000) { view(reader = true)?.contentDescription == "Page of Mind map" }
        assertNotNull(tools.beside("a"))
    }
}
