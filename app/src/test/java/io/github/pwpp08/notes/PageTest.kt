package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.History
import io.github.pwpp08.notes.ui.page.Loop
import io.github.pwpp08.notes.ui.page.Viewport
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
}
