package io.github.pwpp08.notes

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.MlKitRecogniser
import io.github.pwpp08.notes.reading.Recogniser
import io.github.pwpp08.notes.reading.score
import io.github.pwpp08.notes.ui.page.PageView
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Writes real letters with a pretend S Pen: plain ones, each made of one or two strokes. */
abstract class PenTest : TabletTest() {
    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    protected fun page(): PageView = find(compose.activity.window.decorView)!!

    protected fun awaitPage() {
        compose.waitUntil("a page", 30_000) { find(compose.activity.window.decorView)?.let { it.width > 0 } == true }
        compose.waitForIdle()
    }

    protected fun openDoc(name: String, theme: ThemeChoice = ThemeChoice.Light) {
        show(sample(), theme)
        tap(name)
        awaitPage()
    }

    protected fun strokes(doc: String): List<StrokeRow> = runBlocking { ink.open(doc).strokes }

    protected fun awaitStrokes(doc: String, count: Int) =
        compose.waitUntil("$count strokes to be saved", 30_000) { strokes(doc).size == count }

    protected fun pen(points: List<Spot>) {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        val path = points.map { (x, y) -> x * v.scale + v.x + at[0] to y * v.scale + v.y + at[1] }
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, p: Spot) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
                arrayOf(MotionEvent.PointerCoords().apply { x = p.first; y = p.second; pressure = 0.5f; size = 1f }),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, path[0])
        for (p in path.drop(1)) {
            SystemClock.sleep(4)
            send(MotionEvent.ACTION_MOVE, p)
        }
        send(MotionEvent.ACTION_UP, path.last())
        compose.waitForIdle()
    }

    /** Each letter as strokes of corner points in a box 4 wide and 8 high, whose line lies at 6. */
    private val letters = mapOf(
        'á' to "4,2 1,2 0,4 1,6 3,6 4,4 4,2 4,6|2,1 3,0",
        'a' to "4,2 1,2 0,4 1,6 3,6 4,4 4,2 4,6", 'c' to "4,3 3,2 1,2 0,4 1,6 3,6 4,5", 'd' to "4,3 3,2 1,2 0,4 1,6 3,6 4,4 4,0 4,6",
        'e' to "0,4 4,4 4,3 3,2 1,2 0,4 1,6 3,6 4,5", 'h' to "0,0 0,6 0,4 1,2 3,2 4,3 4,6", 'i' to "2,2 2,6|2,0.4 2,0.6", 'l' to "2,0 2,6",
        'm' to "0,2 0,6 0,3 1,2 2,3 2,6 2,3 3,2 4,3 4,6", 'n' to "0,2 0,6 0,3 1,2 3,2 4,3 4,6", 'o' to "2,2 0,3 0,5 2,6 4,5 4,3 2,2",
        'r' to "0,2 0,6 0,3 1,2 3,2", 's' to "4,2 1,2 0,3 1,4 3,4 4,5 3,6 0,6", 't' to "2,0 2,5 3,6 4,6|0,2 4,2", 'u' to "0,2 0,5 1,6 3,6 4,5 4,2 4,6",
        'w' to "0,2 1,6 2,3 3,6 4,2",
    )

    private fun strokesOf(text: String, x: Float, y: Float, size: Float): List<List<Spot>> = text.flatMapIndexed { i, c ->
        letters[c].orEmpty().split('|').filter { it.isNotEmpty() }.map { stroke ->
            val corners = stroke.split(' ').map { p -> p.split(',').let { (a, b) -> x + (i * 5.4f + a.toFloat()) * size to y + b.toFloat() * size } }
            corners.take(1) + corners.zipWithNext().flatMap { (a, b) -> List(4) { k -> val n = (k + 1) / 4f; a.first + (b.first - a.first) * n to a.second + (b.second - a.second) * n } }
        }
    }

    /** How many strokes this text takes. */
    protected fun count(text: String) = strokesOf(text, 0f, 0f, 1f).size

    /** The pad of the handwriting test saves nothing, so its strokes are counted where they arrive. */
    protected fun awaitMarks(count: Int) =
        compose.waitUntil("$count strokes on the page", 30_000) { page().editor.marks.size == count }

    /** Returns how many strokes that took. */
    protected fun write(text: String, x: Float, y: Float, size: Float = 4f): Int = strokesOf(text, x, y, size).onEach { pen(it) }.size

    /** To and fro from side to side, or up and down when it goes [across] a line that lies flat. */
    protected fun scribble(left: Float, top: Float, right: Float, bottom: Float, across: Boolean = false) = pen(
        List(8) { i ->
            if (across) left + (right - left) * i / 7 to (if (i % 2 == 0) top else bottom)
            else (if (i % 2 == 0) left else right) to top + (bottom - top) * i / 7
        }.zipWithNext()
            .flatMap { (a, b) -> List(8) { k -> a.first + (b.first - a.first) * k / 8 to a.second + (b.second - a.second) * k / 8 } },
    )
}

@RunWith(AndroidJUnit4::class)
class HandwritingTest : PenTest() {
    @Test fun aScribbleDeletesTheWordAndOneUndoBringsItBack() {
        openDoc("Mind map")
        val first = write("hello", 100f, 200f)
        val all = first + write("note", 260f, 200f)
        awaitStrokes("b", all)
        shot("scribble-1-before")
        scribble(94f, 198f, 212f, 228f)
        awaitStrokes("b", all - first)
        shot("scribble-2-gone")
        press("Undo")
        awaitStrokes("b", all + 1)
        press("Undo")
        awaitStrokes("b", all)

        compose.runOnUiThread { tools.choices.scribbleDeletes = false }
        scribble(94f, 198f, 212f, 228f)
        awaitStrokes("b", all + 1)
    }

    @Test fun aScribbleAcrossALineDeletesAllOfItButShadingStays() {
        openDoc("Mind map")
        fun line(vararg corners: Spot) = pen(
            corners.toList().zipWithNext().flatMap { (a, b) -> List(20) { a.first + (b.first - a.first) * it / 20 to a.second + (b.second - a.second) * it / 20 } } + corners.last(),
        )
        line(100f to 300f, 500f to 300f)
        line(100f to 140f, 220f to 140f, 220f to 220f, 100f to 220f, 100f to 140f)
        awaitStrokes("b", 2)
        scribble(104f, 146f, 216f, 214f)
        awaitStrokes("b", 3)
        shot("scribble-line-1-before")
        scribble(270f, 280f, 300f, 320f, across = true)
        awaitStrokes("b", 2)
        shot("scribble-line-2-gone")
        press("Undo")
        awaitStrokes("b", 4)
        press("Undo")
        awaitStrokes("b", 3)
    }

    @Test fun searchFindsHandwritingAndOpensThePage() {
        openDoc("Power series")
        // Said beforehand, because a page is read soon after the pen rests, and lines are not read twice.
        recogniser.says = mapOf(count("matrix") to listOf("matlab", "matrix"), count("the third note") to listOf("the third note"))
        val one = write("matrix", 100f, 200f)
        val two = write("the third note", 100f, 320f)
        awaitStrokes("a", one + two)

        press("Search in Notebook")
        compose.onNodeWithContentDescription("Search in this notebook").performTextInput("third")
        await("1 of 1")
        shot("handwriting-search-page")
        compose.onNodeWithContentDescription("Search in this notebook").performTextReplacement("matrix")
        await("1 of 1")
        press("Close search")

        press("Home")
        tap("University")
        press("Search")
        compose.onNodeWithContentDescription("Search for").performTextInput("THIRD n")
        await("the third note")
        shot("handwriting-search-all")
        tap("the third note")
        awaitPage()
    }

    @Test fun aNotebookIsReadInTheLanguageItIsWrittenIn() {
        openDoc("Power series")
        runBlocking {
            recogniser.prepare(Language.English)
            recogniser.prepare(Language.Hungarian)
        }
        val strokes = count("három alma")
        recogniser.saysIn = mapOf(
            Language.English to mapOf(strokes to listOf("hrom alma nem narans")),
            Language.Hungarian to mapOf(strokes to listOf("három alma nem narancs")),
        )
        write("három alma", 100f, 200f)
        compose.waitUntil("the text", 30_000) { runBlocking { readings.textOf("a") }.sumOf { it.lines.size } > 0 }
        assertEquals("három alma nem narancs", runBlocking { readings.textOf("a") }.single().lines.single().text)
        // Nothing asks for a language: not in the paper menu, not anywhere else.
        press("Paper")
        awaitGone("Hungarian")
    }

    @Test fun withoutInternetItSaysWhatIsMissing() {
        recogniser.online = false
        openDoc("Power series")
        write("note", 100f, 200f)
        press("Search in Notebook")
        await("${Language.default.label} needs internet once")
        recogniser.online = true
        press("Close search")
        press("Search in Notebook")
        awaitGone("${Language.default.label} needs internet once")
    }

    @Test fun theHandwritingTestCountsWords() {
        show(sample())
        
        tap("Settings")
        compose.waitUntil("the settings", 30_000) { count(hasText("Handwriting test")) > 0 }
        compose.onNodeWithText("Handwriting test").performScrollTo().performClick()
        await("1 of 5")
        awaitPage()
        val strokes = count("the current")
        recogniser.says = mapOf(strokes to listOf("The current in a closed loop is hero"))
        write("the current", 40f, 90f)
        shot("handwriting-test")
        // Also those that start downwards, which the screen could take for scrolling.
        awaitMarks(strokes)
        repeat(4) {
            tap("Next sentence")
            await("${it + 2} of 5")
            awaitPage()
            write("the current", 40f, 90f)
            awaitMarks(strokes)
        }
        tap("Finish")
        compose.waitUntil("the result", 30_000) { count(hasText("Search finds", substring = true)) > 0 }
        assertTrue("what was read instead of zero", count(hasText("hero")) > 0)
        shot("handwriting-test-result")
    }
}

/** Reads with Google's recogniser itself, which has to be downloaded first. */
@RunWith(AndroidJUnit4::class)
class RealReadingTest : PenTest() {
    override val testedRecogniser: Recogniser by lazy { MlKitRecogniser() }

    /** Handwriting is never read without a mistake, so most of the words are enough. */
    private fun check(meant: List<String>) {
        compose.waitUntil("the text", 150_000) { runBlocking { readings.textOf("a") }.sumOf { it.lines.size } >= meant.size }
        val lines = runBlocking { readings.textOf("a") }.single().lines
        for (line in lines) Log.w("NotesTiming", "READ ${line.guesses}")
        assertEquals("one line of text for each line of ink", meant.size, lines.size)
        val score = score(meant.joinToString(" "), listOf(lines.joinToString(" ") { it.text }))
        assertTrue("${score.exact} of ${score.words.size} words in ${lines.map { it.text }}", score.exact >= 0.75f * score.words.size)
    }

    @Test fun googleReadsHungarian() {
        openDoc("Power series")
        write("három alma nem narancs", 80f, 200f)
        check(listOf("három alma nem narancs"))
        shot("handwriting-real-hungarian")
    }

    @Test fun googleReadsPlainLetters() {
        openDoc("Power series")
        write("the student is late", 80f, 200f)
        write("that sun is so hot", 80f, 300f)
        shot("handwriting-real")
        check(listOf("the student is late", "that sun is so hot"))
        press("Search in Notebook")
        compose.onNodeWithContentDescription("Search in this notebook").performTextInput("student")
        await("1 of 1")
        shot("handwriting-real-search")
    }
}
