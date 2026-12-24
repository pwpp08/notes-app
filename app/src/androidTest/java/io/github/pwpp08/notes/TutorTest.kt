package io.github.pwpp08.notes

import android.net.Uri
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.os.SystemClock
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.PageView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** Circling, asking and building tutors, against a stand-in for the server. */
@RunWith(AndroidJUnit4::class)
class TutorTest : TabletTest() {
    private fun signIn() = File(files.root, "session.json").writeText(
        JSONObject().put("id", "u").put("email", "jo@example.org").put("name", "Jo Smith")
            .put("access", "a").put("refresh", "r").put("endsAt", System.currentTimeMillis() + 3_600_000).toString(),
    )

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun openPage(theme: ThemeChoice = ThemeChoice.Light) {
        show(sample(), theme)
        tap("Power series")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 && find(compose.activity.window.decorView)?.let { it.width > 0 } == true }
    }

    private fun press(button: String) {
        compose.waitUntil("\"$button\" to show", 30_000) { count(hasContentDescription(button)) > 0 }
        compose.onNodeWithContentDescription(button).performClick()
    }

    /** Draws with a pretend pen, straight on the page. */
    private fun pen(points: List<Pair<Float, Float>>) {
        compose.runOnUiThread {
            val page = find(compose.activity.window.decorView)!!
            val down = SystemClock.uptimeMillis()
            points.forEachIndexed { i, (x, y) ->
                val action = if (i == 0) MotionEvent.ACTION_DOWN else if (i == points.lastIndex) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                val at = MotionEvent.PointerCoords().apply {
                    this.x = page.viewport.run { x * scale + this.x }
                    this.y = page.viewport.run { y * scale + this.y }
                    pressure = 0.5f
                }
                val who = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
                val event = MotionEvent.obtain(down, down + 8 * i, action, 1, arrayOf(who), arrayOf(at), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                page.dispatchTouchEvent(event)
                event.recycle()
            }
        }
        compose.waitForIdle()
    }

    private fun arc(x: Float, y: Float, rx: Float, ry: Float, from: Float, to: Float, n: Int = 24) =
        List(n + 1) { (from + (to - from) * it / n).let { a -> x + rx * cos(a) to y + ry * sin(a) } }

    private fun line(vararg corners: Pair<Float, Float>) = corners.toList().zipWithNext().flatMap { (a, b) ->
        List(9) { a.first + (b.first - a.first) * it / 8 to a.second + (b.second - a.second) * it / 8 }
    }

    /** x² + 5x + 6 = 0, by hand. */
    private fun writeEquation() {
        fun x(l: Float) {
            pen(line(l to 200f, l + 22 to 230f))
            pen(line(l + 22 to 200f, l to 230f))
        }
        fun plus(l: Float) {
            pen(line(l to 214f, l + 22 to 214f))
            pen(line(l + 11 to 203f, l + 11 to 225f))
        }
        x(150f)
        pen(arc(182f, 186f, 6f, 6f, 3.4f, 6.9f) + line(187f to 190f, 176f to 202f, 190f to 202f))
        plus(204f)
        pen(line(262f to 190f, 246f to 190f, 244f to 207f) + arc(253f, 217f, 11f, 12f, -2.2f, 2.4f))
        x(276f)
        plus(312f)
        pen(line(368f to 188f, 356f to 208f) + arc(364f, 218f, 10f, 11f, 3.6f, 9.6f))
        pen(line(392f to 208f, 414f to 208f))
        pen(line(392f to 219f, 414f to 219f))
        pen(arc(440f, 210f, 12f, 20f, -1.6f, 4.7f))
    }

    private fun circle() = pen(arc(296f, 208f, 176f, 48f, 0.2f, 6.4f, 60))

    private fun askAbout(action: String) {
        press("Ask the tutor")
        circle()
        tap(action)
        tap("Send $action")
    }

    private fun reach(button: String) {
        for (i in 0..8) {
            val n = compose.onNodeWithContentDescription(button).fetchSemanticsNode()
            var p = n.parent!!
            while (androidx.compose.ui.semantics.SemanticsActions.ScrollBy !in p.config) p = p.parent!!
            val r = p.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
            val c = p.layoutInfo.coordinates
            val part = with(c) { parentLayoutCoordinates!!.localBoundingBoxOf(this, true) }
            android.util.Log.w("TestRunner", "STUCK in reach $i: node ${n.positionInRoot} ${n.size}, list $part in ${c.parentLayoutCoordinates!!.let { it.localToRoot(androidx.compose.ui.geometry.Offset.Zero) }} whole ${p.positionInRoot} ${p.size}, at ${r.value()} of ${r.maxValue()}")
            compose.runOnUiThread { p.config[androidx.compose.ui.semantics.SemanticsActions.ScrollBy].action!!(0f, n.positionInRoot.y + n.size.height - part.bottom - c.parentLayoutCoordinates!!.localToRoot(androidx.compose.ui.geometry.Offset.Zero).y) }
        }
        shot("tutor-reached")
    }

    private fun awaitPart(text: String) = compose.waitUntil("\"$text\" to show", 30_000) { count(hasText(text, substring = true)) > 0 }

    @Test fun circledNotesAreAnswered() {
        signIn()
        openPage()
        writeEquation()
        press("Ask the tutor")
        await("Circle first")
        circle()
        shot("tutor-circled")
        tutorServer.held.value = true
        tap("Explain")
        tap("Send Explain")
        awaitPart("What it says")
        shot("tutor-arriving")
        tutorServer.held.value = false
        compose.waitUntil("the first answer", 30_000) { count(hasContentDescription("Try again")) > 0 }
        shot("tutor-explain")
        reach("Try again")
        compose.onNodeWithContentDescription("Try again").performClick()
        compose.waitUntil("the second answer", 30_000) { tutorServer.asked.size == 2 && count(hasContentDescription("Try again")) > 0 }
        val (first, again) = tutorServer.asked
        assertEquals("explain", first.getString("action"))
        assertTrue(first.getJSONObject("image").getString("data").length > 1000)
        assertEquals("asking again is the same question", first.toString(), again.toString())

        compose.onNode(hasSetTextAction() and hasContentDescription("Ask anything")).performTextInput("Is -2 right?")
        press("Send")
        awaitPart("Yes. With")
        shot("tutor-chat")
        val typed = tutorServer.asked.last()
        assertEquals("Is -2 right?", typed.getString("text"))
        assertEquals("the question and its answer", 2, typed.getJSONArray("history").length())
        assertTrue("sees the open page", typed.getJSONObject("image").getString("data").length > 1000)

        assertEquals("the ring goes once it is sent", null, find(compose.activity.window.decorView)!!.circled)
    }

    @Test fun anAnswerBecomesFlashcards() {
        signIn()
        openPage()
        writeEquation()
        askAbout("Explain")
        // Below the answer, which is longer than the panel.
        compose.waitUntil("the answer to end", 30_000) { count(hasContentDescription("Make flashcards")) > 0 }
        compose.onNodeWithContentDescription("Make flashcards").performScrollTo().performClick()
        await("Add 2 cards")
        shot("tutor-cards")
        tap("Add 2 cards")
        compose.waitUntil("the cards to be saved", 30_000) { cards.study.value?.decks?.any { it.name == "Power series" } == true }
        val asked = tutorServer.asked.last()
        assertEquals("cards", asked.getString("action"))
        assertTrue("reads what was circled", asked.has("image"))
        assertTrue("reads the answer", asked.getString("context").startsWith("**What it says**"))
    }

    @Test fun theDarkChatFindsVideos() {
        signIn()
        openPage(ThemeChoice.Dark)
        writeEquation()
        askAbout("Find")
        awaitPart("Sources")
        shot("tutor-dark")
    }

    @Test fun withoutAnAccountTheChatOffersToSignIn() {
        openPage()
        tutorServer.problem = TutorProblem("Sign in to use the tutor.", signIn = true)
        writeEquation()
        askAbout("Next")
        await("Sign in to use the tutor.")
        tap("Sign in")
        tap("Join")
        await("I am 18 or older")
        shot("tutor-join")
    }

    @Test fun theAccountShowsWhatIsLeft() {
        signIn()
        show(sample())
        tap("Jo Smith")
        tap("Account")
        await("12 of 200 questions used this month")
        shot("tutor-account")
        tap("Sign out")
        await("Password")
    }

    @Test fun aBuiltTutorTeachesWithItsFiles() {
        signIn()
        openPage()
        press("Side panel")
        press("Tutor")
        tap("Tutor")
        tap("Build your own")
        shot("tutors")
        tap("New tutor")
        await("Course files")
        tap("New tutor")
        compose.onNode(hasSetTextAction() and hasContentDescription("Name")).performTextReplacement("Sheldon")
        tap("Save")
        await("Sheldon")
        tap("Add")
        tap("Custom")
        compose.onNode(hasSetTextAction() and hasContentDescription("Title")).performTextInput("Explain step by step")
        compose.onNode(hasSetTextAction() and hasContentDescription("What the tutor should do")).performTextInput("Build topics up step by step from first principles")
        tap("Save")
        await("Explain step by step")
        val made = tutor.teachers.value.last()
        val slides = files.newFile("Lecture 3.txt").apply { writeText("Quadratics") }
        runBlocking(Dispatchers.Default) {
            tutor.addFile(context, Uri.fromFile(slides), made.id!!)
            tutor.files.first { it.isNotEmpty() }
        }
        awaitPart("Lecture 3")
        shot("tutor-builder")

        val chat = tutor.chat("a")
        compose.runOnUiThread {
            chat.choose(made)
            chat.ask("What is a quadratic?")
        }
        compose.waitUntil("the question to arrive", 30_000) { tutorServer.asked.isNotEmpty() }
        val asked = tutorServer.asked.single()
        assertEquals("Sheldon", asked.getJSONObject("tutor").getString("name"))
        assertEquals(1, asked.getJSONArray("files").length())
        assertEquals(listOf("Quadratics"), tutorServer.uploaded)
    }
}
