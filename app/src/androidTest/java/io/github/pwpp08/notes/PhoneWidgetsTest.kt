package io.github.pwpp08.notes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Widgets on a phone, which behave like its floating windows. Skipped on a tablet. */
@RunWith(AndroidJUnit4::class)
class PhoneWidgetsTest : TabletTest() {
    @Before fun onlyOnAPhone() = assumeTrue(tools.phone)

    private fun awaitNode(label: String) =
        compose.waitUntil("\"$label\" to show", 30_000) { count(hasContentDescription(label)) > 0 }

    private fun saved() = runBlocking { widgets.open("b").rows }

    @Test fun widgetsGoToTheSidesAndShrink() {
        show(sample())
        tap("Mind map")
        press("All widgets")
        awaitNode("Open Calculator")
        shot("phone-widget-strip")
        press("Open Calculator")
        awaitNode("Calculator widget")
        shot("phone-widget-new")
        val row = saved().single()
        assertEquals(12f, row.x)
        assertTrue(row.width <= 360f)

        val density = compose.activity.resources.displayMetrics.density
        val header = compose.onNodeWithContentDescription("Calculator options")
        header.performTouchInput { down(center); repeat(20) { moveBy(Offset(10 * density, 0f), 16) } }
        shot("phone-widget-going-away")
        header.performTouchInput { up() }
        awaitNode("Bring back Calculator")
        assertFalse(saved().single().shown)
        shot("phone-widget-tab")
        compose.waitUntil("the tab to slide away", 30_000) { count(hasContentDescription("Widgets put away")) > 0 }
        press("Widgets put away")
        press("Bring back Calculator")

        awaitNode("Resize Calculator from the left")
        compose.onNodeWithContentDescription("Resize Calculator from the left")
            .performTouchInput { swipe(center, center + Offset(200 * density, -330 * density), 400) }
        awaitNode("Enlarge Calculator")
        shot("phone-widget-mini")
        press("Enlarge Calculator")
        awaitNode("Resize Calculator")
    }
}
