package io.github.pwpp08.notes

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.data.DocWidgets
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.WidgetColor
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Widgets beside a page. "b" is the canvas called Mind map. */
@RunWith(AndroidJUnit4::class)
class WidgetsTest : TabletTest() {
    private fun openDoc(theme: ThemeChoice = ThemeChoice.Light, before: suspend DocWidgets.() -> Unit = {}) {
        show(sample(), theme)
        runBlocking {
            val seeded = widgets.open("b")
            seeded.before()
            widgets.open("b") // Waits until it is all written.
        }
        tap("Mind map")
        awaitNode("All widgets")
    }

    private fun awaitNode(label: String) =
        compose.waitUntil("\"$label\" to show", 30_000) { count(hasContentDescription(label)) > 0 }

    private fun add(name: String) {
        press("All widgets")
        tap(name)
        awaitNode("$name widget")
    }

    private fun saved(): List<WidgetRow> = runBlocking { widgets.open("b").rows }
    private fun strokes() = runBlocking { ink.open("b").strokes.size }

    /** A line with a pretend S Pen, in pixels of the screen. */
    private fun pen(from: Offset, to: Offset) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Offset) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(MotionEvent.PointerCoords().apply { x = at.x; y = at.y; pressure = .5f; size = 1f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, from)
        for (i in 1..20) {
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, from + (to - from) * (i / 20f))
        }
        send(MotionEvent.ACTION_UP, to)
        compose.waitForIdle()
    }

    private fun middle(label: String) =
        compose.onNodeWithContentDescription(label).fetchSemanticsNode().let { it.positionOnScreen + Offset(it.size.width / 2f, it.size.height / 2f) }

    @Test fun thePenWritesBesideWidgetsAndWorksThem() {
        openDoc()
        add("Timer")
        add("To-do")
        press("Add to-do")
        val line = compose.onNode(hasSetTextAction() and hasContentDescription("To-do"))
        line.performTextInput("2023 Past Paper 1")
        line.performImeAction()
        compose.waitUntil("a second line", 30_000) { count(hasSetTextAction() and hasContentDescription("To-do")) == 2 }
        press("Start timer")
        shot("widgets-typing")
        add("Calculator")
        compose.waitUntil("the keyboard to go", 30_000) {
            compose.runOnUiThread { !compose.activity.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime()) }
        }
        SystemClock.sleep(2000)

        val screen = compose.activity.window.decorView
        val free = Offset(screen.width * .2f, screen.height * .75f)
        pen(free, free + Offset(180f, 60f))
        compose.waitUntil("the stroke to be saved", 30_000) { strokes() == 1 }

        shot("widgets-light")
        val seven = middle("7")
        pen(seven, seven + Offset(2f, 2f))
        awaitNode("Result 7")
        assertEquals("a tap on a widget leaves no ink", 1, strokes())

        assertEquals("the empty line is not kept", listOf("2023 Past Paper 1"), runBlocking { widgets.open("b") }.todos.map { it.text }.filter { it.isNotEmpty() })
        assertTrue(saved().single { it.kind == WidgetKind.Timer }.startedAt != null)
    }

    @Test fun flashcardsAreReviewedBesideThePage() {
        openDoc {
            val deck = cards.addDeck("Calculus").id
            cards.addCards(deck, listOf(NewCard("What is the integral of \$x^2\$?", "\$\$\\frac{x^3}{3} + C\$\$"), NewCard("What is a derivative?", "The slope at a point.")))
        }
        add("Flashcards")
        press("Choose a deck")
        tap("Calculus")
        compose.waitUntil("the deck to be remembered", 30_000) { saved().single().deckId != null }
        shot("widget-flashcards-question")
        tap("Show answer")
        shot("widget-flashcards")
        tap("Easy")
        compose.waitUntil("the next card", 30_000) { count(hasText("2 of 2")) > 0 }
        compose.onNodeWithText("Show answer").assertExists()
    }

    @Test fun aWidgetMovesGrowsDocksAndHides() {
        openDoc()
        add("To-do")
        val before = saved().single()
        compose.onNodeWithContentDescription("To-do options").performTouchInput { swipe(center, center + Offset(-500f, 400f), 300) }
        compose.waitUntil("the move to be saved", 30_000) { saved().single().let { it.x < before.x && it.y > before.y } }
        compose.onNodeWithContentDescription("Resize To-do").performTouchInput { swipe(center, center + Offset(160f, 100f), 300) }
        compose.waitUntil("the size to be saved", 30_000) { saved().single().let { it.width > before.width && it.height > before.height } }

        press("Expand To-do")
        awaitNode("Shrink To-do")
        shot("widget-expanded")
        press("Shrink To-do")

        press("Dock To-do")
        awaitNode("Undock To-do")
        assertTrue(saved().single().docked)
        shot("widget-docked")
        press("Undock To-do")
        awaitNode("Expand To-do")

        press("All widgets")
        tap("Hide To-do")
        compose.waitUntil("it to be away", 30_000) { count(hasContentDescription("To-do widget")) == 0 }
        assertFalse(saved().single().shown)
        press("All widgets")
        tap("Show To-do")
        press("To-do options")
        shot("widget-menu")
        tap("Remove")
        compose.waitUntil("it to be gone", 30_000) { saved().isEmpty() }
    }

    @Test fun aWidgetIsPutAwayAtTheSideAndComesBack() {
        openDoc {
            add(WidgetKind.Todo, WidgetColor.Orange, 60f, 40f, 300f, 260f)
            add(WidgetKind.Calculator, WidgetColor.Orange, 500f, 20f, 300f, 520f)
        }
        awaitNode("To-do options")
        val density = compose.activity.resources.displayMetrics.density
        val header = compose.onNodeWithContentDescription("To-do options")
        header.performTouchInput { down(center); repeat(20) { moveBy(Offset(-11 * density, 2 * density), 16) } }
        shot("widget-going-away")
        header.performTouchInput { up() }
        compose.waitUntil("it to be put away", 30_000) { saved().none { it.kind == WidgetKind.Todo && it.shown } }
        awaitNode("Bring back To-do")
        shot("widget-tab")
        compose.waitUntil("the tab to slide away", 30_000) { count(hasContentDescription("Widgets put away")) > 0 }
        shot("widget-tab-resting")
        press("Widgets put away")
        press("Bring back To-do")
        awaitNode("To-do widget")
        assertTrue(saved().single { it.kind == WidgetKind.Todo }.let { it.shown && it.x < 60f })
    }

    @Test fun aWidgetShrinksToAMiniAndGrowsAgain() {
        openDoc { add(WidgetKind.Calculator, WidgetColor.Orange, 300f, 20f, 300f, 520f) }
        awaitNode("Calculator widget")
        press("7")
        val before = saved().single()
        val density = compose.activity.resources.displayMetrics.density
        compose.onNodeWithContentDescription("Resize Calculator").performTouchInput { swipe(center, center + Offset(-200 * density, -330 * density), 400) }
        awaitNode("Enlarge Calculator")
        shot("widget-mini")
        assertEquals("its own size is kept", before.width to before.height, saved().single().let { it.width to it.height })
        val seen = compose.onNodeWithContentDescription("Calculator widget").fetchSemanticsNode().size
        assertTrue("small", seen.height <= 170 * density && seen.width < seen.height)
        press("Enlarge Calculator")
        awaitNode("Resize Calculator")
        awaitNode("Result 7")
    }

    @Test fun aSnapshotOfAWidgetGoesOnThePage() {
        openDoc {
            val graph = add(WidgetKind.Graph, WidgetColor.Green, 60f, 40f, 460f, 420f)
            change(graph.id) { it.copy(formulas = "y = sin(x)") }
        }
        awaitNode("Graph options")
        press("Graph options")
        tap("Snapshot")
        awaitNode("Frame for the snapshot")
        shot("widget-snapshot-frame")
        tap("Cancel")
        compose.waitUntil("the frame to go", 30_000) { count(hasContentDescription("Frame for the snapshot")) == 0 }
        assertTrue(runBlocking { ink.open("b") }.items.isEmpty())

        press("Graph options")
        tap("Snapshot")
        tap("Put on page")
        compose.waitUntil("the picture to be saved", 30_000) { runBlocking { ink.open("b") }.items.size == 1 }
        val item = runBlocking { ink.open("b") }.items.single()
        val picture = BitmapFactory.decodeFile(File(ImageFiles.folder(context), item.image!!).path)
        val colors = HashSet<Int>()
        for (x in 0 until picture.width step 3) for (y in 0 until picture.height step 3) colors += picture.getPixel(x, y)
        assertTrue("it shows the graph and not an empty surface", colors.size > 5)
        assertTrue("no shade of the frame", colors.any { Color.red(it) > 240 && Color.green(it) > 240 && Color.blue(it) > 240 })
        press("All widgets")
        tap("Hide Graph")
        shot("widget-snapshot-placed")
    }

    @Test fun theStripAtTheSideOpensWidgets() {
        openDoc()
        press("All widgets")
        awaitNode("Open Timer")
        shot("widget-strip")
        press("Open Timer")
        awaitNode("Timer widget")
        press("All widgets")
        tap("Hide Timer")
        press("All widgets")
        press("Open Timer")
        awaitNode("Timer widget")
        assertEquals("the one that was there", 1, saved().size)
    }

    private fun threePages() = ByteArrayOutputStream().also { out ->
        PdfDocument().apply {
            for (n in 1..3) startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()).let { page ->
                page.canvas.drawText("Physical examination, page $n", 60f, 90f, Paint().apply { color = Color.BLACK; textSize = 24f })
                finishPage(page)
            }
            writeTo(out)
            close()
        }
    }.toByteArray()

    private fun documentAndGraph(theme: ThemeChoice, name: String) {
        openDoc(theme) {
            val document = add(WidgetKind.Document, WidgetColor.Orange, 12f, 12f, 400f, 500f)
            open(document.id, "Medicine.pdf", ByteArrayInputStream(threePages()))
            val graph = add(WidgetKind.Graph, WidgetColor.Green, 440f, 12f, 460f, 380f)
            change(graph.id) { it.copy(formulas = "y = sin(x)\n2cos(x)\ntan(x)") }
        }
        awaitNode("Medicine.pdf widget")
        await("1 / 3")
        awaitNode("Page 1")
        shot(name)
    }

    @Test fun documentAndGraphLight() = documentAndGraph(ThemeChoice.Light, "widgets-reading-light")

    @Test fun documentAndGraphDark() = documentAndGraph(ThemeChoice.Dark, "widgets-reading-dark")

    /** Sites need a connection, so this only checks that nothing breaks, and takes a picture. */
    @Test fun writingBesideAVideoSite() {
        openDoc {
            add(WidgetKind.YouTube, WidgetColor.Red, 12f, 12f, 440f, 460f)
            add(WidgetKind.Browser, WidgetColor.Blue, 470f, 12f, 420f, 460f).let { row ->
                change(row.id) { it.copy(url = "https://en.wikipedia.org/wiki/Fourier_transform") }
            }
        }
        awaitNode("YouTube widget")
        SystemClock.sleep(15_000)
        press("All widgets")
        tap("Hide YouTube")
        press("All widgets")
        tap("Show YouTube")
        awaitNode("YouTube widget")
        val screen = compose.activity.window.decorView
        val free = Offset(screen.width * .3f, screen.height * .85f)
        pen(free, free + Offset(300f, -30f))
        compose.waitUntil("the stroke to be saved", 30_000) { strokes() == 1 }
        shot("widgets-web")
    }

    @Test fun deletingADocumentTakesItsWidgetsAlong() {
        val store = show(sample())
        runBlocking {
            widgets.open("b").run { addTodo(add(WidgetKind.Todo, WidgetColor.Orange, 0f, 0f, 200f, 200f).id) }
            assertEquals(1, widgets.open("b").todos.size)
            store.deleteForever(listOf(store.ready().doc("b")!!))
        }
        compose.waitUntil("the widgets to go", 30_000) { runBlocking { widgets.open("b") }.let { it.rows.isEmpty() && it.todos.isEmpty() } }
        assertTrue(File(files.root, "widgets").listFiles().isNullOrEmpty())
    }
}
