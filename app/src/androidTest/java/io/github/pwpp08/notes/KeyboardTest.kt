package io.github.pwpp08.notes

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.WindowInsets
import android.view.WindowManager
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

    private fun named(name: String) = nodes(device.rootInActiveWindow).lastOrNull { "${it.text}" == name || "${it.contentDescription}" == name }

    private fun tap(name: String) {
        await(name) {
            var node = named(name)
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)?.takeIf { it }
        }
    }

    private fun shot(name: String) {
        SystemClock.sleep(1500)
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(folder, "$name.png").outputStream().use { device.takeScreenshot()?.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theLineBeingTypedIsRightAboveTheKeyboard() {
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            tap("New Notebook")
            tap("Create")
            tap("Side panel")
            tap("Tutor")
            fun look(name: String): String {
                tap("Ask anything")
                await("the keyboard") {
                    var up = false
                    app.onActivity { up = it.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime()) }
                    up.takeIf { it }
                }
                shot(name)
                val field = Rect().also { named("Ask anything")!!.getBoundsInScreen(it) }
                var says = ""
                app.onActivity {
                    val window = it.window.decorView
                    val keyboard = window.height - window.rootWindowInsets.getInsets(WindowInsets.Type.ime()).bottom
                    says = "$name: field $field, keyboard from $keyboard, mode ${it.window.attributes.softInputMode.toString(16)}, ${if (field.top > 0 && field.bottom in keyboard - 200..keyboard) "good" else "bad"}"
                }
                return says
            }
            val real = look("keyboard-real")
            app.onActivity {
                it.window.insetsController!!.hide(WindowInsets.Type.ime())
                it.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            }
            SystemClock.sleep(1500)
            val other = look("keyboard-nothing")
            assertTrue("$real\n$other", false)
        }
    }
}
