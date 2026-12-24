package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Crop
import io.github.pwpp08.notes.ui.page.Hold
import io.github.pwpp08.notes.ui.page.cropped
import io.github.pwpp08.notes.ui.page.cutFrom
import io.github.pwpp08.notes.ui.page.turning
import io.github.pwpp08.notes.ui.page.wholeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI

class CroppingTest {
    private val whole = Bounds(100f, 100f, 500f, 400f)
    private fun item(crop: Crop) = PlacedItem("i", "p", 1, ItemKind.Image, 0f, 0f, 1f, 1f, crop = crop.text(), createdAt = 1)

    @Test fun aCropCanBeOpenedUpAgain() {
        val part = whole.cropped(whole, Hold.Edge(-1, 1), 100f, -75f, least = 20f)
        assertEquals(Bounds(200f, 100f, 500f, 325f), part)
        val crop = Crop.of(part, whole)
        assertEquals(Crop(0.25f, 0f, 1f, 0.75f), Crop.of(crop.text()))
        assertEquals(whole, item(crop).wholeOf(part))
        val again = part.cropped(whole, Hold.Edge(-1, 1), -900f, 900f, least = 20f)
        assertEquals(whole, again)
        assertNull("nothing is cut off any more", Crop.of(again, whole).text())
    }

    @Test fun anEdgeStopsBeforeTheOther() {
        assertEquals(Bounds(480f, 100f, 500f, 400f), whole.cropped(whole, Hold.Edge(-1, 0), 900f, 50f, least = 20f))
        // One that is smaller already does not jump.
        val thin = Bounds(200f, 100f, 210f, 400f)
        assertEquals(thin, thin.cropped(whole, Hold.Edge(1, 0), -50f, 0f, least = 20f))
    }

    @Test fun aTurnedPictureStaysWhereItIsSeen() {
        val turn = PI.toFloat() / 5
        val part = Bounds(200f, 150f, 420f, 380f)
        val new = part.cutFrom(whole, turn)
        val before = turning(whole, turn)
        val after = turning(new, turn)
        for ((a, b) in listOf((part.left to part.top) to (new.left to new.top), (part.right to part.bottom) to (new.right to new.bottom))) {
            assertEquals(before.x(a.first, a.second), after.x(b.first, b.second), 0.01f)
            assertEquals(before.y(a.first, a.second), after.y(b.first, b.second), 0.01f)
        }
    }

    @Test fun nonsenseShowsAllOfIt() {
        for (text in listOf(null, "", "a,b,c,d", "0,0,1", "0.5,0,0.5,1", "-1,0,1,1")) assertEquals(Crop.Whole, Crop.of(text))
    }
}
