package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.voice.Recording
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** PDFs at hand in a notebook. */
@RunWith(AndroidJUnit4::class)
class AttachedTest : TabletTest() {
    private fun LibraryStore.pdf(name: String): Doc = runBlocking {
        val file = File(files.root, "$name.pdf")
        InstrumentationRegistry.getInstrumentation().context.assets.open("linear-algebra.pdf").use { from -> file.outputStream().use { from.copyTo(it) } }
        ready()
        addPdf(pdfs.import(Uri.fromFile(file)), "uni", "ma")
    }

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView? = compose.runOnUiThread { find(compose.activity.window.decorView) }

    private fun awaitPage(type: DocType): PageView {
        var found: PageView? = null
        fun there() = compose.waitUntil("a $type on the screen", 30_000) {
            found = page()?.takeIf { it.type == type && it.width > 0 && (type != DocType.Pdf || it.pdf != null) }
            found != null
        }
        there()
        compose.waitForIdle()
        // After several quick switches the first one seen may only have been on its way out.
        there()
        return found!!
    }

    /** Long enough for the PDF to be drawn sharply. */
    private fun settle() {
        compose.waitForIdle()
        SystemClock.sleep(2500)
    }

    private fun turnTo(index: Int) {
        compose.runOnUiThread { page()!!.goTo(index) }
        settle()
        assertEquals(index, compose.runOnUiThread { page()!!.current })
    }

    /** The name of an open PDF stands in the path at the top as well; the attached switcher sits last. */
    private fun tab(name: String) = compose.onAllNodes(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).onLast()

    private fun openWithTwo(theme: ThemeChoice = ThemeChoice.Light): LibraryStore {
        val store = show(sample(), theme)
        val books = listOf(store.pdf("Linear algebra"), store.pdf("Solutions"))
        runBlocking { store.attach(store.ready().doc("a")!!, books) }
        tap("Power series")
        awaitPage(DocType.Notebook)
        return store
    }

    @Test fun recordingsOfTheNotebookAndItsPdfsAreInOneList() {
        val store = openWithTwo()
        val book = runBlocking { store.ready() }.docs.first { it.name == "Linear algebra" }
        runBlocking {
            database.voice().put(Recording("r1", "a", "First lecture", "r1.m4a", 65_000, createdAt = 1))
            database.voice().put(Recording("r2", book.id, "Reading together", "r2.m4a", 125_000, createdAt = 2))
        }
        fun listed() {
            await("First lecture")
            await("Reading together")
            assertEquals(1, count(hasText("02:05 \u00B7 Linear algebra")))
            assertEquals(1, count(hasText("01:05")))
        }
        press("Side panel")
        press("Recordings")
        listed()
        shot("attached-recordings")
        tab("Linear algebra").performClick()
        awaitPage(DocType.Pdf)
        if (count(hasText("First lecture")) == 0) {
            press("Side panel")
            compose.waitForIdle()
            if (count(hasText("First lecture")) == 0) press("Recordings")
        }
        listed()
    }

    /** Logs how long it takes from a tap on a tab until the page is sharp. */
    @Test fun howLongASwitchTakes() {
        openWithTwo()
        settle()
        for (round in 1..4) for (name in listOf("Linear algebra", "Solutions")) {
            val start = SystemClock.uptimeMillis()
            tab(name).performClick()
            compose.waitUntil("$name sharp", 60_000) { page()?.let { it.type == DocType.Pdf && it.pdf?.let { pdf -> compose.runOnUiThread { pdf.idle } } == true } == true }
            Log.i("NotesTiming", "Round $round, $name sharp after ${SystemClock.uptimeMillis() - start} ms")
            tab("Notes").performClick()
            awaitPage(DocType.Notebook)
        }
    }

    @Test fun switchesAndKeepsEachPlace() {
        val store = openWithTwo()
        settle()
        shot("attached-notes")
        compose.runOnUiThread { page()!!.editor.addPage() }
        compose.waitUntil("the new page to be undoable", 10_000) { page()!!.editor.history.canUndo }

        tap("Linear algebra")
        awaitPage(DocType.Pdf)
        turnTo(1)
        shot("attached-pdf")
        assertEquals("the number on the tab", 1, count(hasText("Linear algebra") and hasText("2")))
        val before = compose.runOnUiThread { page()!!.viewport }

        tap("Notes")
        val notes = awaitPage(DocType.Notebook)
        assertEquals(2, notes.editor.leaves.size)
        assertTrue("what was done can still be undone", notes.editor.history.canUndo)
        val start = SystemClock.uptimeMillis()
        tap("Linear algebra")
        awaitPage(DocType.Pdf)
        Log.i("NotesTiming", "To an attached PDF and at rest: ${SystemClock.uptimeMillis() - start} ms")
        val after = compose.runOnUiThread { page()!!.viewport }
        assertEquals(before.scale, after.scale, 0.001f)
        assertEquals(before.x, after.x, 0.1f)
        assertEquals(before.y, after.y, 0.1f)

        // What the pen's button uses: there and back, to the PDF that was open last.
        repeat(6) {
            compose.runOnUiThread { tools.flip!!() }
            // Two within one frame would both go to the same place, and nobody presses that fast.
            compose.waitForIdle()
        }
        awaitPage(DocType.Pdf)
        compose.runOnUiThread { tools.flip!!() }
        awaitPage(DocType.Notebook)
        tap("Solutions")
        awaitPage(DocType.Pdf)
        compose.waitForIdle()
        compose.runOnUiThread { tools.flip!!() }
        awaitPage(DocType.Notebook)
        compose.runOnUiThread { tools.flip!!() }
        awaitPage(DocType.Pdf)
        assertTrue(tab("Solutions").fetchSemanticsNode().config[SemanticsProperties.Selected])

        // Back leads to the notes, and then out of them.
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        awaitPage(DocType.Notebook)
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        await("Recents")
        assertNull(tools.flip)
        assertEquals("on the next start as well", 2, tools.pageNumber(store.ready().docs.first { it.name == "Linear algebra" }.id))
        // On its own a book has no tabs, and opens where it was left.
        tap("Linear algebra")
        awaitPage(DocType.Pdf)
        assertEquals(0, count(hasText("Notes")))
        assertEquals(1, compose.runOnUiThread { page()!!.current })
    }

    /** A touch in the middle of the page with the button held. */
    private fun touchWithButton() = compose.runOnUiThread {
        val page = page()!!
        val at = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(
                at, at + 50 * action, action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(MotionEvent.PointerCoords().apply { x = page.width / 2f; y = page.height / 2f }),
                0, MotionEvent.BUTTON_STYLUS_PRIMARY, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            page.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test fun thePensButtonSwitchesThereAndBack() {
        val store = openWithTwo()
        press("Paper")
        compose.onAllNodes(androidx.compose.ui.test.hasText("As in Settings") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())).onFirst().performScrollTo().performClick()
        tap("Switch PDF")
        compose.waitUntil("the choice to be saved", 30_000) { store.ready().doc("a")!!.penButton == "Flip" }
        await("Hold it while the pen touches the page. This is for this notebook and its PDFs.")
        shot("pen-button-flip")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        awaitGone("Switch PDF")
        touchWithButton()
        awaitPage(DocType.Pdf)
        touchWithButton()
        awaitPage(DocType.Notebook)
    }

    @Test fun holdingTheNotesTabOnlyLooks() {
        openWithTwo()
        tab("Linear algebra").performClick()
        awaitPage(DocType.Pdf)
        tab("Notes").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1000)
        awaitPage(DocType.Notebook)
        settle()
        shot("attached-peek")
        tab("Notes").performTouchInput { up() }
        awaitPage(DocType.Pdf)
    }

    private fun hold(name: String) {
        tab(name).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1000)
        tab(name).performTouchInput { up() }
        await("Detach")
    }

    @Test fun holdingAPdfsTabHidesOrDetachesIt() {
        val store = openWithTwo()
        hold("Linear algebra")
        shot("attached-menu")
        tap("Hide")
        awaitGone("Detach")
        assertEquals(0, count(hasText("Linear algebra")))
        assertEquals("it stays attached", 2, store.ready().run { attached(doc("a")!!) }.size)
        // And comes back from the list behind the plus.
        press("Attached PDFs")
        await("Hidden")
        shot("attach-dialog-hidden")
        press("Show Linear algebra")
        awaitGone("Hidden")
        tap("Done")
        hold("Solutions")
        tap("Detach")
        compose.waitUntil("one", 10_000) { store.ready().run { attached(doc("a")!!) }.map { it.name } == listOf("Linear algebra") }
        assertNotNull("it stays in the library", store.ready().docs.find { it.name == "Solutions" })
    }

    private fun pages(): List<PageView> {
        fun all(view: View): List<PageView> = when (view) {
            is PageView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { all(view.getChildAt(it)) }
            else -> emptyList()
        }
        return compose.runOnUiThread { all(compose.activity.window.decorView) }
    }

    /** A short line with the pen across the middle of a page. */
    private fun write(page: PageView) {
        val corner = compose.runOnUiThread { IntArray(2).also(page::getLocationOnScreen) }
        val x = corner[0] + page.width / 2f
        val y = corner[1] + page.height / 2f
        val down = SystemClock.uptimeMillis()
        for (i in 0..20) {
            val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; 20 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x + 6 * i; this.y = y + 2 * i; pressure = 0.5f; size = 1f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
            SystemClock.sleep(8)
        }
        compose.waitForIdle()
    }

    @Test fun theScreenSplitsAndBothPagesAreWrittenOn() {
        val store = openWithTwo()
        val book = runBlocking { store.ready() }.docs.first { it.name == "Linear algebra" }
        press("Notes and PDF side by side")
        compose.waitUntil("two pages", 30_000) { pages().let { p -> p.size == 2 && p.all { it.width > 0 } && p.any { it.pdf != null } } }
        settle()
        val (notes, pdf) = pages().let { p -> p.first { it.type == DocType.Notebook } to p.first { it.type == DocType.Pdf } }
        write(notes)
        compose.waitUntil("the line on the notes", 15_000) { compose.runOnUiThread { notes.editor.marks.size } == 1 }
        write(pdf)
        compose.waitUntil("the line on the PDF", 15_000) { compose.runOnUiThread { pdf.editor.marks.size } == 1 }
        settle()
        shot("split-screen")
        // The toolbar works on the page touched last.
        press("Undo")
        compose.waitUntil("taken back from the PDF", 10_000) { compose.runOnUiThread { pdf.editor.marks.size } == 0 }
        assertEquals(1, compose.runOnUiThread { notes.editor.marks.size })
        press("Redo")
        write(notes)
        press("Undo")
        compose.waitUntil("taken back from the notes", 10_000) { compose.runOnUiThread { notes.editor.marks.size } == 1 }
        assertEquals(1, compose.runOnUiThread { pdf.editor.marks.size })
        // Another PDF takes the second half.
        tab("Solutions").performClick()
        compose.waitUntil("the other book", 30_000) { pages().let { p -> p.size == 2 && p.none { it === pdf } && p.any { it.pdf != null } } }
        settle()
        press("Notes and PDF side by side")
        compose.waitUntil("one page again", 10_000) { pages().size == 1 }
        tab("Linear algebra").performClick()
        awaitPage(DocType.Pdf)
        settle()
        assertEquals("what was written on the split screen is there", 1, runBlocking { ink.open(book.id).strokes.size })
        assertEquals(1, runBlocking { ink.open("a").strokes.size })
    }

    @Test fun attachesAndTakesOff() {
        val store = show(sample(), ThemeChoice.Dark)
        store.pdf("Linear algebra")
        store.pdf("Solutions")
        tap("Power series")
        awaitPage(DocType.Notebook)
        assertEquals(0, count(hasText("Notes")))
        press("Attach a PDF")
        await("From your library")
        shot("attach-dialog")
        tap("Solutions")
        await("Done")
        tap("Linear algebra")
        compose.waitUntil("both", 10_000) { store.ready().run { attached(doc("a")!!) }.map { it.name } == listOf("Solutions", "Linear algebra") }
        compose.waitForIdle()
        shot("attach-dialog-two")
        tap("Done")
        tap("Solutions")
        awaitPage(DocType.Pdf)
        settle()
        shot("attached-dark")
        press("Attached PDFs")
        press("Take Solutions off")
        awaitPage(DocType.Notebook)
        compose.waitUntil("one", 10_000) { store.ready().run { attached(doc("a")!!) }.size == 1 }
        assertNotNull("it stays in the library", store.ready().docs.find { it.name == "Solutions" })
    }
}
