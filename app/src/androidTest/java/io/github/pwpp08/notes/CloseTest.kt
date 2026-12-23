package io.github.pwpp08.notes

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.data.*
import io.github.pwpp08.notes.ui.NotesApp
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Tools
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** Closes the window with a page open, without Compose's test clock in the way. */
@RunWith(AndroidJUnit4::class)
class CloseTest {
    @get:Rule val files = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun <T : Any> eventually(what: String, get: () -> T?): T {
        val end = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < end) {
            get()?.let { return it }
            SystemClock.sleep(100)
        }
        error("no $what")
    }

    private fun rounds(write: Boolean) {
        val db = NotesDatabase.open(context, File(files.root, "n.db").path)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        runBlocking {
            db.library().save(Rows(listOf(Space("s", "Space", createdAt = 1)), emptyList(), listOf(Doc("b", "s", null, "Mind map", DocType.Canvas, 5))))
        }
        val ink = InkStore(db.ink(), scope)
        val store = LibraryStore(context, db.library(), context.getSharedPreferences("test", 0), OldLibraryFile(File(files.root, "o")), File(files.root, "p"), scope)
        store.setYou("Jo", ThemeChoice.Light)
        val tools = Tools(context.getSharedPreferences("test-tools", 0))
        fun all(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> =
            if (node == null) emptyList() else listOf(node) + (0 until node.childCount).flatMap { all(node.getChild(it)) }
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { it.setContent { NotesApp(store, ink, tools) } }
        for (i in 1..60) {
            eventually("card") {
                var node: AccessibilityNodeInfo? = all(device.rootInActiveWindow).lastOrNull { it.text?.toString() == "Mind map" }
                while (node != null && !node.isClickable) node = node.parent
                node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)?.takeIf { it }
            }
            val at = IntArray(2)
            eventually("page") {
                var there = false
                scenario.onActivity { a -> find(a.window.decorView)?.let { if (it.width > 0) { it.getLocationOnScreen(at); there = true } } }
                there.takeIf { it }
            }
            SystemClock.sleep(150)
            val down = SystemClock.uptimeMillis()
            if (write) for (s in 0..20) {
                val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), if (s == 0) 0 else if (s == 20) 1 else 2, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }), arrayOf(MotionEvent.PointerCoords().apply { x = at[0] + 200f + 10 * s; y = at[1] + 300f + 10 * i; pressure = 0.5f }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                device.injectInputEvent(e, true)
            }
            device.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            eventually("home") {
                var gone = false
                scenario.onActivity { a -> gone = find(a.window.decorView) == null }
                gone.takeIf { it }
            }
            if (i % 10 == 0) Log.i("NotesProbe", "left $i, ${runBlocking { ink.open("b").strokes.size }} strokes")
        }
        scenario.close()
        scope.cancel()
        db.close()
    }

    @Test fun idle() = rounds(write = false)

    @Test fun written() = rounds(write = true)
}
