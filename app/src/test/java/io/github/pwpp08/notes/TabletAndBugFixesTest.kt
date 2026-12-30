package io.github.pwpp08.notes

import android.view.KeyEvent
import android.view.MotionEvent
import io.github.pwpp08.notes.ui.page.DocLayer
import io.github.pwpp08.notes.ui.page.Hold
import io.github.pwpp08.notes.ui.page.LayerStore
import io.github.pwpp08.notes.ui.page.ORDINARY
import io.github.pwpp08.notes.ui.page.SPen
import io.github.pwpp08.notes.ui.page.Selection
import io.github.pwpp08.notes.ui.page.SelectionBox
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.isStylusKey
import io.github.pwpp08.notes.ui.page.pressedBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class TabletAndBugFixesTest {
    @Test
    fun pressureGuardsNonFiniteValues() {
        assertEquals(ORDINARY, pressedBy(1.6f, Float.NaN), 1e-5f)
        assertEquals(ORDINARY, pressedBy(1.0f, Float.POSITIVE_INFINITY), 1e-5f)
        assertEquals(0f, pressedBy(1.0f, -2f), 1e-5f)
        assertEquals(1f, pressedBy(1.0f, 3f), 1e-5f)
    }

    @Test
    fun smallSelectionBoxStaysDraggableInsideWhileResizingOutside() {
        // A tiny dot on an 'i' (2x2 page units -> grown by 8dp each side = 18x18 dp screen box).
        val selection = Selection(
            ids = setOf("dot"),
            frame = Bounds(100f, 100f, 102f, 102f),
            hasInk = true,
            onlyInk = true,
        )
        val box = SelectionBox(selection, Viewport(1f, 0f, 0f), dp = 1f)
        // Clicking near the inside corner of a tiny box must drag, not resize.
        assertEquals(Hold.Middle, box.holdAt(box.box.left + 2f, box.box.top + 2f))
        assertEquals(Hold.Middle, box.holdAt(box.box.centerX, box.box.centerY))
        // Grabbing outside a corner still resizes.
        assertTrue(box.holdAt(box.box.left - 8f, box.box.top - 8f) is Hold.Corner)
    }

    @Test
    fun layerStorePersistsAtomicallyWithoutLeavingTmpFile() {
        val dir = createTempDirectory("layer-test").toFile()
        try {
            val target = File(dir, "doc1.json")
            val store = LayerStore(target)
            val added = store.addLayer("Notes")
            store.assignStroke("s1", added.id)
            assertTrue(target.exists())
            assertFalse(File(dir, "doc1.json.tmp").exists())
            val reloaded = LayerStore(target)
            assertEquals(2, reloaded.layers.size)
            assertEquals(added.id, reloaded.layerOfStroke("s1").id)
            assertEquals(DocLayer.BASE_ID, reloaded.layerOfStroke("other").id)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun stylusKeyCodesCoverMajorAndroidPens() {
        assertTrue(KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY.isStylusKey())
        assertTrue(KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY.isStylusKey())
        assertTrue(KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY.isStylusKey())
        assertTrue(KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL.isStylusKey())
        assertFalse(KeyEvent.KEYCODE_VOLUME_UP.isStylusKey())
        assertTrue(SPen.buttonHeld(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.BUTTON_STYLUS_PRIMARY))
        assertFalse(SPen.buttonHeld(MotionEvent.TOOL_TYPE_FINGER, MotionEvent.BUTTON_STYLUS_PRIMARY))
    }
}
