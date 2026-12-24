package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.ai.Account
import io.github.pwpp08.notes.ai.AutoCards
import io.github.pwpp08.notes.ai.Backend
import io.github.pwpp08.notes.ai.Learning
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.cards.CardStore
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.OldLibraryFile
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.ui.NotesApp
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.voice.Voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/**
 * Writes a line and leaves the page at once, while the ink is still on its way to the screen.
 * Runs on the real clock: Compose's test rule waits for things to settle, which hides the race.
 */
@RunWith(AndroidJUnit4::class)
class LeavingTest {
    @get:Rule val files = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val device = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> =
        if (node == null) emptyList() else listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }

    private fun <T : Any> await(what: String, get: () -> T?): T {
        val end = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < end) {
            get()?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("waited too long for $what")
    }

    private fun tap(text: String) = await(text) {
        var node = nodes(device.rootInActiveWindow).lastOrNull { it.text?.toString() == text }
        while (node != null && !node.isClickable) node = node.parent
        node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)?.takeIf { it }
    }

    private fun line(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        val pen = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        for (i in 0..20) {
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                20 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val at = arrayOf(MotionEvent.PointerCoords().apply { this.x = x + 10 * i; this.y = y; pressure = 0.5f })
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1, pen, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            device.injectInputEvent(event, true)
            event.recycle()
        }
    }

    @Test fun theLastLineIsKept() {
        val db = NotesDatabase.open(context, File(files.root, "notes.db").path)
        val doc = Doc("a", "s", null, "Mind map", DocType.Canvas, 1)
        runBlocking { db.library().save(Rows(listOf(Space("s", "My Space", createdAt = 1)), emptyList(), listOf(doc))) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val ink = InkStore(db.ink(), scope)
        val widgets = WidgetStore(db.widgets(), File(files.root, "widgets"), scope)
        val cards = CardStore(db.cards(), File(files.root, "card-pictures"), scope)
        val store = LibraryStore(
            context, db.library(), context.getSharedPreferences("test", Context.MODE_PRIVATE),
            OldLibraryFile(File(files.root, "library.json")), File(files.root, "pictures"), scope,
        )
        store.setYou("Jo Smith", ThemeChoice.Light)
        val tools = Tools(context.getSharedPreferences("test-tools", Context.MODE_PRIVATE).apply { edit().clear().commit() })

        val voice = Voice(db.voice(), File(files.root, "recordings"), File(files.root, "recording"), scope, { error("Nothing to write it out") })
        val screen = ActivityScenario.launch(ComponentActivity::class.java)
        val account = Account(Backend("https://nowhere.invalid", "key"), File(files.root, "session.json"), scope)
        val tutor = Tutor(db.tutors(), FakeTutorServer(), account, File(files.root, "context"), scope)
        val autoCards = AutoCards(db.learning(), tutor, Learning(db.learning(), cards, scope), cards, ink, store.library, scope, { _, _, _ -> emptyList() })
        screen.onActivity { it.setContent { NotesApp(store, ink, widgets, cards, tools, tutor, autoCards, voice) } }
        fun page(): Pair<Int, Int>? {
            var at: Pair<Int, Int>? = null
            screen.onActivity { activity ->
                val page = find(activity.window.decorView)?.takeIf { it.width > 0 } ?: return@onActivity
                at = IntArray(2).also(page::getLocationOnScreen).let { it[0] to it[1] }
            }
            return at
        }
        for (i in 1..20) {
            tap("Mind map")
            val (x, y) = await("the page to open", ::page)
            SystemClock.sleep(150)
            line(x + 200f, y + 100f + 20 * i)
            device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            await("the page to close") { if (page() == null) true else null }
            assertEquals("lines kept", i, runBlocking { ink.open("a").strokes.size })
        }
        screen.close()
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        db.close()
    }
}
