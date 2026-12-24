package io.github.pwpp08.notes

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Types in the side panel of the app as it is installed: its own activity, with its own window. */
@RunWith(AndroidJUnit4::class)
class KeyboardTest {
    init {
        if (InstrumentationRegistry.getArguments().getString("upright") == "true") standUp()
    }

    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> =
        if (node == null) emptyList() else listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }

    private fun <T : Any> await(what: String, get: () -> T?): T {
        val end = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < end) {
            get()?.let { return it }
            SystemClock.sleep(200)
        }
        throw AssertionError("waited too long for $what; there is ${nodes(device.rootInActiveWindow).mapNotNull { it.text ?: it.contentDescription }}")
    }

    private fun named(name: String): AccessibilityNodeInfo? {
        // What this process remembers of the window goes stale after the change of size.
        if (Build.VERSION.SDK_INT >= 34) device.clearCache()
        return nodes(device.rootInActiveWindow).lastOrNull { "${it.text}" == name || "${it.contentDescription}" == name }
    }

    private fun tap(name: String) {
        await(name) {
            var node = named(name)
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)?.takeIf { it }
        }
    }

    private fun touch(name: String) {
        await(name) { named(name) }
        SystemClock.sleep(1_000) // It may still be on its way to its place.
        val at = Rect().also { named(name)!!.getBoundsInScreen(it) }
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.exactCenterX(), at.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            device.injectInputEvent(event, true)
            event.recycle()
        }
    }

    private fun shot(name: String) {
        SystemClock.sleep(1500)
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(folder, "$name.png").outputStream().use { device.takeScreenshot()?.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theLineBeingTypedIsRightAboveTheKeyboard() {
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            // Somebody new is welcomed first.
            await("the welcome or Home") { named("Start") ?: named("New Notebook") }
            if (named("Start") != null) tap("Start")
            tap("New Notebook")
            tap("Create")
            // From here on with a finger. After the change of size a click through the accessibility service does nothing.
            touch("Side panel")
            await("the panel") { named("Tutor") }
            touch("Tutor")
            shot("keyboard-tutor")
            touch("Ask anything")
            await("the keyboard") {
                var up = false
                app.onActivity { up = it.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime()) }
                up.takeIf { it }
            }
            shot("keyboard")
            val field = Rect().also { named("Ask anything")!!.getBoundsInScreen(it) }
            app.onActivity {
                val window = it.window.decorView
                val keyboard = window.height - window.rootWindowInsets.getInsets(WindowInsets.Type.ime()).bottom
                assertTrue("$field above $keyboard", field.top > 0 && field.bottom in keyboard - 200..keyboard)
            }
        }
    }
}
