package io.github.pwpp08.notes

import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.ink.strokes.StrokeInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tom_roush.pdfbox.pdmodel.PDDocument
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Extra
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalKind
import io.github.pwpp08.notes.pdf.PdfExport
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Tool
import io.github.pwpp08.notes.ui.page.Trace
import io.github.pwpp08.notes.ui.page.pictureOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Sticky notes, tape, text boxes, links, tables, the ruler and sums on a page. */
@RunWith(AndroidJUnit4::class)
class ThingsOnPageTabletTest : PenTest() {
    /** Takes something from the menu, which has to be gone before the page feels the pen. */
    private fun pick(name: String) {
        press("More tools")
        tap(name)
        if (name != "Table") closed()
    }

    private fun closed() {
        compose.waitUntil("the menu to close", 30_000) { count(hasText("Sticky note")) == 0 }
        compose.waitForIdle()
        SystemClock.sleep(500)
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, steps: Int = 20) =
        List(steps + 1) { x0 + (x1 - x0) * it / steps to y0 + (y1 - y0) * it / steps }

    private fun ring(x: Float, y: Float, wide: Float, high: Float) = List(41) { x + wide * cos(it * 0.157f) to y + high * sin(it * 0.157f) }

    private fun items(doc: String): List<PlacedItem> = runBlocking { ink.open(doc).items }

    private fun awaitItem(doc: String, what: String, fits: (PlacedItem) -> Boolean): PlacedItem {
        compose.waitUntil(what, 30_000) { items(doc).any(fits) }
        return items(doc).first(fits)
    }

    private fun <T> onScreen(block: () -> T): T {
        var out: T? = null
        compose.runOnUiThread { out = block() }
        compose.waitForIdle()
        return out!!
    }

    private fun put(extra: Extra, box: Bounds, with: PlacedItem.() -> PlacedItem = { this }) = onScreen { page().editor.put(extra, box, with) }

    /** Fingers that go along these ways, in the measure of the document. */
    private fun fingers(vararg ways: List<Spot>) {
        SystemClock.sleep(700) // The pen has to be away first, or this would be a resting hand.
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        val paths = ways.map { way -> way.map { (x, y) -> x * v.scale + v.x + at[0] to y * v.scale + v.y + at[1] } }
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, count: Int, step: Int) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, count,
                Array(count) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } },
                Array(count) { MotionEvent.PointerCoords().apply { x = paths[it][step].first; y = paths[it][step].second; pressure = 1f; size = 1f } },
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
        }
        val second = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        send(MotionEvent.ACTION_DOWN, 1, 0)
        if (paths.size > 1) send(second, 2, 0)
        for (step in 1 until paths[0].size) {
            SystemClock.sleep(6)
            send(MotionEvent.ACTION_MOVE, paths.size, step)
        }
        if (paths.size > 1) send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, paths[0].lastIndex)
        send(MotionEvent.ACTION_UP, 1, paths[0].lastIndex)
        compose.waitForIdle()
    }

    private fun touch(x: Float, y: Float) = fingers(listOf(x to y))

    /** The color on the screen at a point of the document. */
    private fun seen(x: Float, y: Float): Int {
        compose.waitForIdle()
        Thread.sleep(500)
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        val picture = checkNotNull(generateSequence(0) { it + 1 }.take(5).firstNotNullOfOrNull { if (it > 0) Thread.sleep(1000); device.takeScreenshot() })
        return picture.getPixel((x * v.scale + v.x + at[0]).toInt(), (y * v.scale + v.y + at[1]).toInt())
    }

    private fun near(expected: Int, was: Int) = assertTrue(
        "${Integer.toHexString(expected)} was ${Integer.toHexString(was)}",
        abs(Color.red(expected) - Color.red(was)) + abs(Color.green(expected) - Color.green(was)) + abs(Color.blue(expected) - Color.blue(was)) < 24,
    )

    private val dark = 0xFF111111.toInt()

    // Sticky notes

    @Test fun aStickyNoteTakesItsInkAlong() {
        openDoc("Mind map")
        press("More tools")
        shot("more-tools")
        tap("Sticky note")
        closed()
        val note = awaitItem("b", "the note") { it.extra is Sticky }
        val (x, y) = note.x to note.y
        pen(line(x + 40, y + 100, x + 160, y + 100))
        pen(line(x - 100, y + 40, x - 40, y + 40))
        awaitStrokes("b", 2)
        assertEquals(listOf(note.id, null), strokes("b").sortedBy { it.z }.map { it.onItem })
        near(NoteColor.Yellow.light, seen(x + 60, y + 60))
        near(dark, seen(x + 100, y + 100))
        shot("sticky-note")

        // Selected by a tap of the lasso and dragged by its middle.
        press("Lasso")
        pen(listOf(x + 60 to y + 60))
        pen(line(x + 60, y + 60, x + 160, y + 90))
        val moved = awaitItem("b", "the note to move") { it.id == note.id && it.x > x + 60 }
        val by = moved.x - x
        val ink = strokes("b").first { it.onItem == note.id }
        assertEquals(by, ink.place.c - 0f, 1f)
        near(dark, seen(x + 100 + by, y + 100 + moved.y - y))

        press("Duplicate")
        compose.waitUntil("two notes", 30_000) { items("b").count { it.extra is Sticky } == 2 }
        assertEquals("each note has its own line", items("b").map { it.id }.toSet(), strokes("b").mapNotNull { it.onItem }.toSet())
        press("Undo")
        press("Undo")
        compose.waitUntil("the note to be back", 30_000) { items("b").single().let { abs(it.x - x) < 0.5f } }
        awaitStrokes("b", 2)

        compose.runOnUiThread { page().editor.removeItem(note.id) }
        awaitStrokes("b", 1)
        press("Undo")
        awaitStrokes("b", 2)
    }

    @Test fun aNoteFoldsAwayByItsCorner() {
        openDoc("Mind map")
        val note = put(Sticky(NoteColor.Pink), Bounds(200f, 200f, 400f, 400f))
        pen(line(230f, 330f, 300f, 330f))
        awaitStrokes("b", 1)
        touch(393f, 207f)
        val folded = awaitItem("b", "the note to fold") { (it.extra as? Sticky)?.folded == true }
        assertEquals(32f, folded.width, 0.01f)
        assertEquals("its corner stays", 400f, folded.x + folded.width, 0.01f)
        assertEquals(200f, folded.y, 0.01f)
        shot("sticky-folded")
        assertTrue("nobody can select what is folded away", page().editor.marksIn(Bounds(200f, 300f, 400f, 400f)).isEmpty())
        press("Eraser")
        pen(line(250f, 300f, 250f, 360f))
        assertEquals(1, strokes("b").size)
        touch(384f, 216f)
        val open = awaitItem("b", "the note to open") { (it.extra as? Sticky)?.folded == false }
        assertEquals(note.copy(changedAt = 0), open.copy(changedAt = 0))
        near(dark, seen(260f, 330f))
    }

    @Test fun theInkOfALowerNoteStaysUnderTheUpperOne() {
        openDoc("Mind map")
        put(Sticky(NoteColor.Yellow), Bounds(200f, 200f, 400f, 400f))
        pen(line(220f, 350f, 390f, 350f))
        awaitStrokes("b", 1)
        put(Sticky(NoteColor.Blue), Bounds(300f, 250f, 500f, 450f))
        near(dark, seen(250f, 350f))
        near(NoteColor.Blue.light, seen(350f, 350f))
        // The eraser on the upper one leaves the line under it alone.
        press("Eraser")
        pen(line(350f, 330f, 350f, 370f))
        assertEquals(1, strokes("b").size)
    }

    @Test fun aStrokeWhoseNoteIsGoneIsSeen() {
        openDoc("Mind map")
        put(Sticky(NoteColor.Yellow), Bounds(200f, 200f, 400f, 400f))
        pen(line(220f, 350f, 390f, 350f))
        awaitStrokes("b", 1)
        // Another tablet deleted the note and did not know of the line.
        runBlocking { database.ink().dropItems(items("b").map { it.id }) }
        compose.runOnUiThread { page().editor.run { assertTrue(takeOver(leaves.map { it.page }, marks.map { it.row }, emptyList(), version)) } }
        near(dark, seen(300f, 350f))
        press("Eraser")
        pen(line(300f, 330f, 300f, 370f))
        awaitStrokes("b", 0)
    }

    // Tape

    @Test fun tapeHidesUntilItIsTapped() {
        openDoc("Mind map", ThemeChoice.Dark)
        pen(line(200f, 300f, 400f, 300f))
        awaitStrokes("b", 1)
        pick("Tape")
        pen(line(180f, 302f, 420f, 310f))
        val tape = awaitItem("b", "the tape") { it.extra is Tape }
        assertEquals("a level strip", 30f, tape.height, 0.01f)
        near(NoteColor.Yellow.dark, seen(300f, 300f))
        shot("tape-dark")
        val before = items("b")
        touch(300f, 300f)
        assertTrue(Color.luminance(seen(300f, 300f)) > 0.5f)
        assertEquals("looking changes nothing", before, items("b"))
        shot("tape-open-dark")
        tap("Cover all")
        near(NoteColor.Yellow.dark, seen(300f, 300f))
        // The pen does not write where nobody sees it.
        compose.runOnUiThread { tools.tool = Tool.Pen }
        pen(line(220f, 295f, 380f, 305f))
        awaitStrokes("b", 2)
        assertTrue(tape.id in page().editor.open)
        // Pictures for the tutor and exports show what is under it.
        compose.runOnUiThread { page().editor.coverAll() }
        val picture = runBlocking { withContext(Dispatchers.Main) { pictureOf(page(), Bounds(180f, 280f, 420f, 320f)) } }
        assertTrue(Color.luminance(picture.getPixel(picture.width / 2, picture.height / 2)) < 0.2f)
    }

    // Text

    private fun type(text: String) {
        compose.waitUntil("a field to type in", 30_000) { count(hasContentDescription("Text") and hasSetTextAction()) > 0 }
        compose.onNodeWithContentDescription("Text").performTextInput(text)
    }

    @Test fun whatIsTypedIsKeptAndIsOneStep() {
        openDoc("Mind map")
        pick("Text")
        pen(listOf(200f to 200f))
        type("The quick brown fox jumps over the lazy dog and runs on")
        shot("text-typing")
        press("Bold")
        press("Larger text")
        // Long before the end it is saved already.
        awaitItem("b", "the text to be saved") { (it.extra as? Words)?.bold == true }
        press("Done")
        val item = awaitItem("b", "the picture for older versions") { it.image != null }
        assertEquals(Words("The quick brown fox jumps over the lazy dog and runs on", 24f, bold = true), item.extra)
        shot("text-done")
        press("Undo")
        compose.waitUntil("the text to go", 30_000) { items("b").isEmpty() }
        press("Redo")
        awaitItem("b", "the text to be back") { it.extra is Words }
        touch(260f, 210f)
        type("!")
        press("Undo")
        press("Done")
        assertFalse((items("b").single().extra as Words).text.contains("!"))
    }

    @Test fun textSurvivesLeavingInTheMiddleOfAWord() {
        openDoc("Mind map")
        compose.runOnUiThread { tools.tool = Tool.Text }
        pen(listOf(200f to 200f))
        type("Half a wo")
        press("Home")
        compose.waitUntil("Home", 30_000) { count(hasText("Recents")) > 0 }
        assertEquals("Half a wo", (awaitItem("b", "the text") { true }.extra as Words).text)
        press("Search")
        compose.onNode(hasSetTextAction()).performTextReplacement("HALF a")
        await("Half a wo")
    }

    @Test fun anEmptyBoxLeavesNothing() {
        openDoc("Mind map")
        compose.runOnUiThread { tools.tool = Tool.Text }
        pen(listOf(200f to 200f))
        compose.waitUntil("a field to type in", 30_000) { count(hasContentDescription("Text")) > 0 }
        pen(listOf(500f to 500f))
        compose.waitUntil("the field to go", 30_000) { count(hasContentDescription("Text") and hasSetTextAction()) == 0 }
        assertTrue(items("b").isEmpty())
        assertFalse(page().editor.history.canUndo)
    }

    // Links

    @Test fun aLinkLeadsToAPageAndMovesWithItsWord() {
        openDoc("Power series")
        val leaf = page().editor.leaves[0]
        onScreen { page().editor.addPage() }
        pen(line(leaf.left + 200, leaf.top + 200, leaf.left + 300, leaf.top + 200))
        awaitStrokes("a", 1)
        press("Lasso")
        pen(ring(leaf.left + 250, leaf.top + 200, 90f, 50f))
        press("Link")
        compose.onNode(hasSetTextAction()).performTextReplacement("2")
        shot("link-dialog")
        tap("Link to this page")
        val link = awaitItem("a", "the link") { it.extra is Link }
        assertEquals(page().editor.leaves[1].page.id, link.sourcePage)
        shot("link")
        pen(ring(leaf.left + 250, leaf.top + 200, 90f, 50f))
        assertEquals("the word and its link", 2, page().editor.selection!!.ids.size)
        onScreen { page().editor.place(Affine.move(40f, 60f)) }
        awaitItem("a", "the link to move") { abs(it.x - link.x - 40) < 0.1f && abs(it.y - link.y - 60) < 0.1f }
        onScreen { page().editor.deselect() }
        compose.runOnUiThread { tools.tool = Tool.Pen }
        touch(leaf.left + 290, leaf.top + 262)
        compose.waitUntil("page 2", 30_000) { page().current == 1 }
        // Its page goes away, and it says so.
        onScreen { page().editor.deletePage(1) }
        compose.waitUntil("page 1", 30_000) { page().editor.leaves.size == 1 }
        SystemClock.sleep(600)
        onScreen { page().show(io.github.pwpp08.notes.ui.page.Goal("a", leaf.page.id, null), glide = false) }
        touch(leaf.left + 290, leaf.top + 262)
        await("The page this leads to is no longer there.")
    }

    // Tables

    @Test fun anEmptyTableStaysAndTakesWords() {
        openDoc("Mind map")
        pick("Table")
        shot("table-size")
        press("3 by 3")
        tap("Add")
        val table = awaitItem("b", "the table with its picture") { it.image != null }
        assertEquals(3, Digital.of(table.data!!)!!.columns.size)
        shot("table-empty")
        press("Edit values")
        compose.onNodeWithContentDescription("Row 1, column 2").performTextReplacement("Voltage")
        shot("table-dialog")
        tap("Save")
        awaitItem("b", "the word in the table") { it.data!!.contains("Voltage") }
        shot("table-filled")
    }

    @Test fun theFootSetsTheGapBetweenLines() {
        openDoc("Mind map")
        for (y in listOf(200f, 300f)) for (x in listOf(200f, 300f)) pen(line(x, y, x + 30, y + 30))
        awaitStrokes("b", 4)
        press("Lasso")
        pen(ring(265f, 265f, 130f, 120f))
        compose.waitForIdle()
        val frame = checkNotNull(page().editor.selection).frame
        val foot = frame.bottom + 8 * compose.activity.resources.displayMetrics.density / page().viewport.scale
        shot("line-gap")
        pen(line(frame.centerX, foot, frame.centerX, foot + 60))
        compose.waitUntil("the lower line to move", 30_000) { strokes("b").count { it.place.f > 30 } == 2 }
        val after = strokes("b")
        assertEquals("the upper line stays", 2, after.count { abs(it.place.f) < 0.5f })
        assertTrue("nothing goes sideways", after.all { abs(it.place.c) < 0.5f })
        shot("line-gap-opened")
    }

    @Test fun aDigitalTableIsMadeNarrowerAndItsWordsGoOn() {
        openDoc("Mind map")
        val read = Digital(
            DigitalKind.Table, "", listOf("Planet", "What it is like"),
            listOf(listOf("Mercury", "Small and rocky, with no air to hold the warmth, so nights are cold and days hot."), listOf("Jupiter", "A giant of gas with many moons.")),
        )
        val before = onScreen { page().editor.addTable(read.json(), Bounds(100f, 100f, 560f, 300f)).also { page().editor.selectItem(it.id) } }
        shot("table-selected")
        // By the handle at the middle of its right side.
        val beside = 8 * compose.activity.resources.displayMetrics.density / onScreen { page().viewport.scale }
        val x = before.x + before.width + beside
        val y = before.y + before.height / 2
        pen(line(x, y, x - 140f, y))
        val after = awaitItem("b", "the narrower table") { it.id == before.id && it.width < before.width - 80 }
        assertEquals(before.x, after.x, 1f)
        assertTrue("its words did not go on in new lines", after.height > before.height)
        shot("table-narrower")
        onScreen { tools.undo(page().editor) }
        awaitItem("b", "the table as it was") { it.id == before.id && abs(it.width - before.width) < 1 }
    }

    // Handwriting to text and sums

    @Test fun handwritingBecomesText() {
        val count = count("hello")
        recogniser.says = mapOf(count to listOf("hello"))
        openDoc("Mind map")
        write("hello", 200f, 200f, 5f)
        awaitStrokes("b", count)
        press("Lasso")
        pen(ring(265f, 225f, 130f, 70f))
        press("To text")
        compose.waitUntil("what was read", 30_000) { count(hasText("hello") and hasSetTextAction()) > 0 }
        shot("to-text")
        tap("Replace")
        awaitStrokes("b", 0)
        assertEquals("hello", (awaitItem("b", "the text") { true }.extra as Words).text)
        shot("to-text-done")
        press("Undo")
        awaitStrokes("b", count)
        compose.waitUntil("the text to go", 30_000) { items("b").isEmpty() }
    }

    @Test fun aWrittenSumIsSolved() {
        recogniser.says = mapOf(3 to listOf("12 x 8 + 4 ="))
        openDoc("Mind map")
        for (i in 0 until 3) pen(line(200f + 50 * i, 200f, 230f + 50 * i, 230f))
        awaitStrokes("b", 3)
        compose.waitUntil("the answer", 30_000) { count(hasContentDescription("Keep the answer 100")) > 0 }
        assertEquals("it is only shown", 3, strokes("b").size)
        shot("sum")
        press("Keep the answer 100")
        // Three digits in ink, not typed.
        compose.waitUntil("the answer in ink", 30_000) { strokes("b").size > 3 }
        assertTrue(items("b").isEmpty())
        assertEquals(0, count(hasContentDescription("Keep the answer 100")))
        shot("sum-kept")
        press("Undo")
        awaitStrokes("b", 3)
    }

    @Test fun anEquationIsSolvedAndTheAnswerGoesWithIt() {
        recogniser.says = mapOf(7 to listOf("5x - 3 = 12"))
        openDoc("Mind map")
        for (i in 0 until 7) pen(line(150f + 50 * i, 200f, 180f + 50 * i, 240f))
        awaitStrokes("b", 7)
        compose.waitUntil("the steps", 30_000) { count(hasContentDescription("Keep the answer x = 3")) > 0 }
        shot("equation")
        press("Keep the answer x = 3")
        compose.waitUntil("the steps in ink", 30_000) { strokes("b").size > 7 }
        // Long enough for the line to be read again: what is answered gets no second offer.
        SystemClock.sleep(3_000)
        compose.waitForIdle()
        assertEquals(0, count(hasContentDescription("Keep the answer x = 3")))
        val heavy = strokes("b").map { row -> Trace.of(row).inputs.let { it.populate(it.size / 2, StrokeInput()).pressure } }
        assertTrue("as heavy as what was written: $heavy", heavy.all { abs(it - heavy.first()) < 0.01f })
        shot("equation-kept")
        // The equation is changed: its answer goes, and the new one is written without being asked for.
        val first = strokes("b").minBy { it.z }.id
        recogniser.says = mapOf(7 to listOf("5x - 3 = 12"), 8 to listOf("15x - 3 = 22"))
        compose.runOnIdle { page().editor.let { e -> e.replaceStrokes(setOf(e.marks.minBy { it.row.z }.row.id), emptyList()) } }
        awaitStrokes("b", 6)
        pen(line(150f, 200f, 180f, 240f))
        pen(line(500f, 200f, 530f, 240f))
        compose.waitUntil("the new answer", 30_000) { strokes("b").size > 8 }
        assertTrue(strokes("b").none { it.id == first })
        shot("equation-changed")
    }

    // The ruler

    @Test fun linesFollowTheRuler() {
        openDoc("Mind map")
        pick("Ruler")
        val start = page().ruler!!
        // Two fingers on it turn it, and the page stays where it is.
        val v = page().viewport
        fun turned(by: Float) = listOf(-1, 1).map { side -> start.x + side * 100 * cos(by) to start.y + side * 100 * sin(by) }
        val ways = List(21) { turned(-0.4f * it / 20) }
        fingers(ways.map { it[0] }, ways.map { it[1] })
        val ruler = page().ruler!!
        assertEquals(v, page().viewport)
        assertTrue("turned to ${ruler.turn}", ruler.turn < -0.2f)
        val (dx, dy) = cos(ruler.turn) to sin(ruler.turn)
        // Just above its upper edge, with a hand that shakes.
        val half = 42f
        pen(List(41) { i -> (i - 20) * 8f to 5 * sin(i * 1.3f) - half }.map { (along, off) -> ruler.x + along * dx - off * dy to ruler.y + along * dy + off * dx })
        shot("ruler")
        awaitStrokes("b", 1)
        val row = strokes("b").single()
        val points = Trace.of(row).points
        val across = (points.indices step 2).map { i ->
            val x = row.place.x(points[i], points[i + 1]) - ruler.x
            val y = row.place.y(points[i], points[i + 1]) - ruler.y
            y * dx - x * dy
        }
        assertTrue("strays by ${across.max() - across.min()}", across.max() - across.min() < 0.5f)
        pick("Ruler")
        assertNull(page().ruler)
    }

    // PDF

    @Test fun aPdfHasNotesAndWordsButNoTape() {
        openDoc("Power series")
        val leaf = page().editor.leaves[0]
        fun box(l: Float, t: Float, r: Float, b: Float) = Bounds(leaf.left + l, leaf.top + t, leaf.left + r, leaf.top + b)
        put(Sticky(NoteColor.Green), box(100f, 100f, 300f, 300f))
        pen(line(leaf.left + 120, leaf.top + 200, leaf.left + 250, leaf.top + 200))
        awaitStrokes("a", 1)
        put(Words("Typed"), box(400f, 100f, 600f, 140f))
        put(Link(), box(400f, 200f, 500f, 220f)) { copy(sourceUrl = "https://example.com") }
        put(Tape(NoteColor.Pink), box(100f, 400f, 300f, 430f))
        shot("all-on-a-page")
        compose.waitUntil("all of it", 30_000) { items("a").size == 4 }
        val file = File(files.root, "out.pdf")
        runBlocking { file.outputStream().use { PdfExport(context, File(context.filesDir, "images")).write(ink.open("a"), null, margins = false, Paper.Blank, it) } }
        PDDocument.load(file).use { assertEquals(1, it.numberOfPages) }
        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            pdf.openPage(0).use { sheet ->
                val picture = android.graphics.Bitmap.createBitmap(840, 1188, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                sheet.render(picture, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                near(NoteColor.Green.light, picture.getPixel(150, 150))
                assertTrue("ink on the note", Color.luminance(picture.getPixel(180, 200)) < 0.4f)
                near(Color.WHITE, picture.getPixel(200, 415))
                near(0xFF0088FF.toInt(), picture.getPixel(450, 219))
                assertTrue("typed words", (400 until 480).any { x -> (105 until 135).any { y -> Color.luminance(picture.getPixel(x, y)) < 0.4f } })
            }
        }
        assertNotNull(items("a").first { it.extra is Words })
    }
}
