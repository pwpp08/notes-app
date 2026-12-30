package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalKind
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.History
import io.github.pwpp08.notes.ui.page.Loop
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.pathTouches
import io.github.pwpp08.notes.ui.page.segmentTouches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class PageTest {
    private fun Affine.of(x: Float, y: Float) = x(x, y) to y(x, y)

    private fun close(expected: Pair<Float, Float>, actual: Pair<Float, Float>) {
        assertEquals(expected.first, actual.first, 0.001f)
        assertEquals(expected.second, actual.second, 0.001f)
    }

    private fun page(id: String, position: Int = 0) = Page(id, "doc", position, 0)

    private fun item(id: String, pageId: String, x: Float, y: Float, w: Float = 80f, h: Float = 40f, data: String? = null) =
        PlacedItem(id, pageId, 1, ItemKind.Image, x, y, w, h, data = data, createdAt = 0)

    @Test fun changesHappenInOrder() {
        close(23f to 40f, Affine.move(1.5f, 0f).then(Affine.scale(2f, 0f, 0f)).of(10f, 20f))
        close(5f to 9f, Affine.scale(3f, 5f, 9f).of(5f, 9f))
        close(10f to 20f, Affine.rotate(PI.toFloat() / 2, 10f, 10f).of(20f, 10f))
    }

    @Test fun zoomKeepsThePointUnderTheFingers() {
        val before = Viewport(2f, 30f, 40f)
        val after = before.moved(0f, 0f, 1.5f, 200f, 100f, 0.5f..10f)
        assertEquals(before.toPageX(200f), after.toPageX(200f), 0.001f)
        assertEquals(before.toPageY(100f), after.toPageY(100f), 0.001f)
        assertEquals(10f, before.moved(0f, 0f, 99f, 0f, 0f, 0.5f..10f).scale, 0f)
    }

    @Test fun aSheetCannotBeLost() {
        val sheet = Bounds(0f, 0f, 100f, 1000f)
        val far = Viewport(1f, 900f, -5000f).keeping(sheet, 400f, 300f, 20f)
        assertEquals(150f, far.x, 0.001f) // narrower than the screen, so centered
        assertEquals(280f, far.toScreen(sheet).bottom, 0.001f)
        assertEquals(20f, Viewport(1f, 0f, 700f).keeping(sheet, 400f, 300f, 20f).y, 0.001f)
    }

    @Test fun aLoopHoldsWhatIsMostlyInside() {
        val loop = Loop(floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f))
        assertTrue(loop.holds(floatArrayOf(10f, 10f, 50f, 50f, 90f, 90f, 120f, 50f)))
        assertFalse(loop.holds(floatArrayOf(10f, 10f, 150f, 50f, 190f, 90f)))
        assertNull(Loop(floatArrayOf(1f, 1f)).bounds)
    }

    @Test fun undoAndRedoWalkBackAndForth() {
        fun row(id: String) = StrokeRow(id, "p", 1, StrokeKind.Pen, 0, 2f, Affine(), ByteArray(0), 0)
        val history = History(limit = 2)
        for (id in listOf("a", "b", "c")) history.record(InkChange(emptyList(), listOf(row(id))))
        assertEquals("c", history.undo()!!.removed.single().id)
        assertEquals("c", history.redo()!!.added.single().id)
        history.undo()
        assertEquals("b", history.undo()!!.removed.single().id)
        assertNull("only two steps are kept", history.undo())
        history.record(InkChange(emptyList(), listOf(row("d"))))
        assertFalse("a new stroke ends redo", history.canRedo)
    }

    @Test fun strokeRowSameNoticesRecordingChanges() {
        val base = StrokeRow("a", "p", 1, StrokeKind.Pen, 0, 2f, Affine(), byteArrayOf(1, 2), 10, recording = "r1", recordedAt = 100)
        assertTrue(base.same(base.copy(changedAt = 10)))
        assertFalse(base.same(base.copy(changedAt = 10, recordedAt = 200)))
        assertFalse(base.same(StrokeRow("a", "p", 1, StrokeKind.Pen, 0, 2f, Affine(), byteArrayOf(1, 2), 10, recording = "r2", recordedAt = 100)))
    }

    @Test fun onlyTapeRubbingRemovesTouchedTapeAndUndoesInOneStep() {
        val tape1 = item("t1", "p1", 10f, 10f, 80f, 30f, Tape(NoteColor.Yellow).json())
        val tape2 = item("t2", "p1", 120f, 10f, 80f, 30f, Tape(NoteColor.Blue).json())
        val tapeFar = item("t3", "p1", 400f, 400f, 80f, 30f, Tape(NoteColor.Pink).json())
        val image = item("img", "p1", 10f, 10f, 80f, 30f)
        val saved = mutableListOf<InkChange>()
        val editor = PageEditor(listOf(page("p1")), emptyList(), listOf(tape1, tape2, tapeFar, image), 0) { saved += it }

        // Rubbing across tape1 and tape2 (and image underneath) stages only the two touched tapes.
        editor.rub(0f, 25f, 150f, 25f, 5f, onlyTape = true)
        assertEquals(setOf("t3", "img"), editor.itemsIn(Bounds(0f, 0f, 600f, 600f)).map { it.id }.toSet())
        assertEquals(0, saved.size)

        // Canceling restores them without recording a change.
        editor.finishRubbing(keep = false)
        assertEquals(4, editor.items.size)
        assertEquals(0, saved.size)

        // Rubbing again and keeping commits both tapes in one undoable step.
        editor.rub(0f, 25f, 150f, 25f, 5f, onlyTape = true)
        editor.finishRubbing(keep = true)
        assertEquals(setOf("t3", "img"), editor.items.map { it.id }.toSet())
        assertEquals(1, saved.size)
        assertEquals(setOf("t1", "t2"), saved.single().itemsRemoved.map { it.id }.toSet())

        editor.undo()
        assertEquals(setOf("t1", "t2", "t3", "img"), editor.items.map { it.id }.toSet())
    }

    @Test fun clearPageRemovesOnlyThatPageAndUndoesInOneStep() {
        val p1 = page("p1", 0)
        val p2 = page("p2", 1)
        val a = item("a", "p1", 10f, 10f)
        val b = item("b", "p1", 100f, 10f, data = Words("hi").json())
        val other = item("c", "p2", 10f, 10f)
        val saved = mutableListOf<InkChange>()
        val editor = PageEditor(listOf(p1, p2), emptyList(), listOf(a, b, other), 0) { saved += it }

        editor.clearPage("p1")
        assertEquals(listOf("c"), editor.items.map { it.id })
        assertEquals(1, saved.size)

        // Clearing an already-empty page is a no-op.
        editor.clearPage("p1")
        assertEquals(1, saved.size)

        editor.undo()
        assertEquals(setOf("a", "b", "c"), editor.items.map { it.id }.toSet())
    }

    @Test fun rectangularSelectionAndFiltersRespectItemKinds() {
        val img = item("img", "p1", 20f, 20f, 40f, 40f)
        val text = item("txt", "p1", 80f, 20f, 40f, 40f, Words("hello").json())
        val sticky = item("stk", "p1", 140f, 20f, 40f, 40f, Sticky(NoteColor.Yellow).json())
        val tape = item("tap", "p1", 200f, 20f, 40f, 40f, Tape(NoteColor.Green).json())
        val link = item("lnk", "p1", 260f, 20f, 40f, 40f, Link().json())
        val table = item("tbl", "p1", 320f, 20f, 40f, 40f, Digital(DigitalKind.Table, "T", listOf("A"), listOf(listOf("1"))).json())
        val outside = item("out", "p1", 600f, 600f, 40f, 40f)
        val editor = PageEditor(listOf(page("p1")), emptyList(), listOf(img, text, sticky, tape, link, table, outside), 0) {}

        val rect = Bounds(0f, 0f, 400f, 100f)
        val loop = Loop(floatArrayOf(0f, 0f, 400f, 0f, 400f, 100f, 0f, 100f))

        // All enabled: selects everything inside rect, excludes outside.
        editor.selectRect(rect)
        assertEquals(setOf("img", "txt", "stk", "tap", "lnk", "tbl"), editor.selection?.ids)

        // Only images
        editor.selectRect(rect, ink = false, images = true, text = false, extras = false)
        assertEquals(setOf("img"), editor.selection?.ids)

        // Only text boxes
        editor.selectRect(rect, ink = false, images = false, text = true, extras = false)
        assertEquals(setOf("txt"), editor.selection?.ids)

        // Only notes & tape (sticky, tape, link, digital table)
        editor.selectRect(rect, ink = false, images = false, text = false, extras = true)
        assertEquals(setOf("stk", "tap", "lnk", "tbl"), editor.selection?.ids)

        // Freehand loop respects the same filters
        editor.select(loop, ink = false, images = true, text = false, extras = false)
        assertEquals(setOf("img"), editor.selection?.ids)
        editor.select(loop, ink = false, images = false, text = true, extras = false)
        assertEquals(setOf("txt"), editor.selection?.ids)
        editor.select(loop, ink = false, images = false, text = false, extras = true)
        assertEquals(setOf("stk", "tap", "lnk", "tbl"), editor.selection?.ids)
        editor.select(loop, ink = false, images = false, text = false, extras = false)
        assertNull(editor.selection)
    }

    @Test fun segmentAndPathIntersectionWithBox() {
        val box = Bounds(10f, 10f, 50f, 50f)
        assertTrue(segmentTouches(0f, 30f, 100f, 30f, box)) // passes right through
        assertTrue(segmentTouches(20f, 20f, 30f, 30f, box)) // inside
        assertFalse(segmentTouches(0f, 0f, 100f, 0f, box)) // above
        assertTrue(pathTouches(floatArrayOf(0f, 0f, 0f, 30f, 100f, 30f), box))
        assertFalse(pathTouches(floatArrayOf(0f, 0f, 100f, 0f, 100f, 5f), box))
    }

    @Test fun itemSelectionIsNotOnlyInkAndReflowNoOps() {
        val img = item("img", "p1", 20f, 20f, 40f, 40f)
        val saved = mutableListOf<InkChange>()
        val editor = PageEditor(listOf(page("p1")), emptyList(), listOf(img), 0) { saved += it }
        editor.selectItem("img")
        assertFalse(editor.selection!!.onlyInk)
        editor.reflow(mapOf("img" to Affine.move(10f, 10f)))
        assertEquals(0, saved.size)
    }

    @Test fun addPageKeepsPaperTintAndSetPaperTintUpdatesNonPdfPages() {
        val first = Page("p1", "doc", 0, 0, paperTint = "cream")
        val pdfPage = Page("p2", "doc", 1, 0, pdfPage = 0, paperTint = null)
        val editor = PageEditor(listOf(first, pdfPage), emptyList(), emptyList(), 0) {}

        editor.addPage(after = 0)
        assertEquals("cream", editor.leaves[1].page.paperTint)
        assertEquals(null, editor.leaves[2].page.paperTint)

        editor.setPaperTint("dark")
        assertEquals("dark", editor.leaves[0].page.paperTint)
        assertEquals("dark", editor.leaves[1].page.paperTint)
        assertNull("PDF pages keep their own background", editor.leaves[2].page.paperTint)

        editor.undo()
        assertEquals("cream", editor.leaves[0].page.paperTint)
        assertEquals("cream", editor.leaves[1].page.paperTint)
        assertNull(editor.leaves[2].page.paperTint)
    }
}
