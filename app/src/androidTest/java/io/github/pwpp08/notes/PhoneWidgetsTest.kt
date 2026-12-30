package io.github.pwpp08.notes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Widgets on a phone, which are simpler than on a tablet. Skipped on a tablet. */
@RunWith(AndroidJUnit4::class)
class PhoneWidgetsTest : TabletTest() {
    @Before fun onlyOnAPhone() = assumeTrue(tools.phone)

    private fun awaitNode(label: String) =
        compose.waitUntil("\"$label\" to show", 30_000) { count(hasContentDescription(label)) > 0 }

    private fun saved() = runBlocking { widgets.open("b").rows }

    @Test fun widgetsStayPlain() {
        show(sample())
        compose.onNodeWithText("Mind map").performScrollTo()
        tap("Mind map")
        press("Add widget")
        tap("Calculator")
        awaitNode("Resize Calculator")
        shot("phone-widget")
        val row = saved().single()
        assertEquals(12f, row.x)
        assertTrue(row.width <= 360f)

        // The tablet's floating windows are not for the phone.
        assertEquals(0, count(hasContentDescription("All widgets")))
        val density = compose.activity.resources.displayMetrics.density
        compose.onNodeWithContentDescription("Calculator options").performTouchInput { swipe(center, center + Offset(200 * density, -60 * density), 400) }
        compose.waitUntil("the move to be saved", 30_000) { saved().single().y < row.y - 30 }
        assertTrue("still on the page", saved().single().shown)
        compose.onNodeWithContentDescription("Resize Calculator").performTouchInput { swipe(center, center + Offset(-200 * density, -330 * density), 400) }
        compose.waitUntil("the size to be saved", 30_000) { saved().single().width < row.width }
        assertEquals("no smaller than it works", 260f, saved().single().width, .5f)
        assertEquals(0, count(hasContentDescription("Enlarge Calculator")))
    }
}
