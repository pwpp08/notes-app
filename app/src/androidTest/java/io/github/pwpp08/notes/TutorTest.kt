package io.github.pwpp08.notes

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.os.SystemClock
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.ai.AndroidSafe
import io.github.pwpp08.notes.ai.OwnKey
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.ai.Verdict
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.PageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** x² + 5x + 6 = 0, by hand, [down] from its usual place. Fourteen strokes. */
    private fun writeEquation(down: Float = 0f) {
        fun pen(points: List<Pair<Float, Float>>) = this.pen(points.map { (x, y) -> x to y + down })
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
        compose.onNodeWithContentDescription("Try again").performScrollTo().performClick()
        compose.waitUntil("the second answer", 30_000) { tutorServer.asked.size == 2 && count(hasContentDescription("Try again")) > 0 }
        val (first, again) = tutorServer.asked
        assertEquals("explain", first.getString("action"))
        assertTrue(first.getJSONObject("image").getString("data").length > 1000)
        assertEquals("the whole page goes along", 1, first.getJSONArray("pages").length())
        assertEquals("University / Year 1 / Engineering Mathematics / Power series", first.getString("where"))
        assertEquals("asking again is the same question", first.toString(), again.toString())

        compose.onNode(hasSetTextAction() and hasContentDescription("Ask anything")).performTextInput("Is -2 right?")
        shot("tutor-typing")
        press("Send")
        awaitPart("Yes. With")
        shot("tutor-chat")
        val typed = tutorServer.asked.last()
        assertEquals("Is -2 right?", typed.getString("text"))
        assertEquals("the question and its answer", 2, typed.getJSONArray("history").length())
        assertTrue("sees the open page", typed.getJSONObject("image").getString("data").length > 1000)

        assertEquals("the ring goes once it is sent", null, find(compose.activity.window.decorView)!!.circled)
    }

    @Test fun onlyTheCircleGoesWhenAskedFor() {
        signIn()
        openPage()
        writeEquation()
        press("Ask the tutor")
        circle()
        tap("Send whole page")
        shot("tutor-only-circle")
        tap("Send Next")
        compose.waitUntil("the question to arrive", 30_000) { tutorServer.asked.isNotEmpty() }
        val asked = tutorServer.asked.single()
        assertTrue(asked.has("image"))
        assertFalse(asked.has("pages") || asked.has("where") || asked.has("context"))
    }

    /** The darkest there is at a place of the page, in the picture of what [circle] held. */
    private fun darkest(asked: JSONObject, x: Float, y: Float): Int {
        val bytes = Base64.decode(asked.getJSONObject("image").getString("data"), Base64.DEFAULT)
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        // The ring is 352 wide, with 24 and 8 percent of that around it.
        val scale = picture.width / (352f + 2 * (24f + 0.08f * 352f))
        val px = ((x - (296f - 176f - 24f - 0.08f * 352f)) * scale).toInt()
        val py = ((y - (208f - 48f - 24f - 0.08f * 352f)) * scale).toInt()
        return (-6..6).flatMap { dx -> (-6..6).map { dy -> Color.green(picture.getPixel(px + dx, py + dy)) } }.min()
    }

    @Test fun whatIsNotCircledStaysOut() {
        signIn()
        openPage()
        writeEquation()
        // In the corner of the box around the ring, but not in the ring.
        pen(line(126f to 160f, 146f to 160f))
        fun ask(send: () -> Unit): JSONObject {
            val before = tutorServer.asked.size
            press("Ask the tutor")
            circle()
            send()
            compose.waitUntil("the answer", 30_000) { tutorServer.asked.size > before && count(hasContentDescription("Try again")) > 0 }
            return tutorServer.asked.last()
        }
        val whole = ask { tap("Send Next") }
        assertTrue("the line beside the ring goes with the page", darkest(whole, 136f, 160f) < 100)
        val alone = ask {
            tap("Send whole page")
            tap("Send Next")
        }
        shot("tutor-ring-alone")
        assertTrue("nothing beside the ring", darkest(alone, 136f, 160f) > 150)
        assertTrue("what is inside is there", darkest(alone, 403f, 208f) < 100)
        assertEquals("nothing from before", 0, alone.getJSONArray("history").length())
        val again = ask {
            tap("Send whole page")
            tap("Send Next")
        }
        assertEquals("the conversation goes with the page", 4, again.getJSONArray("history").length())
    }

    @Test fun notesBecomeFlashcardsByThemselves() {
        signIn()
        openPage()
        for (i in 0 until 5) writeEquation(i * 80f)
        press("Paper")
        shot("notebook-flashcards")
        tap("Automatic flashcards")
        assertTrue("nothing is sent before it is switched on", tutorServer.asked.isEmpty())
        tap("Make flashcards automatically")
        await("Keep 2 cards")
        shot("tutor-suggested")
        val asked = tutorServer.asked.single()
        assertEquals("cards", asked.getString("action"))
        assertEquals(1, asked.getJSONArray("pages").length())

        compose.onAllNodes(hasContentDescription("Drop this card")).onFirst().performScrollTo().performClick()
        await("Keep 1 card")
        compose.onNodeWithContentDescription("Keep this card").performScrollTo().performClick()
        await("Make some now")
        compose.waitUntil("the card to be saved", 30_000) { cards.study.value?.run { decks.singleOrNull { it.name == "Power series" }?.let { cardsIn(it.id).size } } == 1 }
        val (dropped, kept) = autoCards.learning.suggestions.value
        assertEquals(Verdict.Dropped, dropped.verdict)
        assertEquals(Verdict.Kept, kept.verdict)

        // By itself only once a day, but always when asked, and then without what there was.
        tap("Make some now")
        await("Keep 2 cards")
        assertEquals(2, tutorServer.asked.size)
        assertEquals(2, tutorServer.asked.last().getJSONArray("avoid").length())
        press("Close")
        press("Paper")
        await("2 new flashcards")
    }

    @Test fun whatWasLearnedCanBeReadAndSwitchedOff() {
        signIn()
        show(sample())
        tap("AI Tutors")
        tap("What it learned")
        compose.onNode(hasSetTextAction() and hasContentDescription("Tell your tutor something")).performTextInput("I study in the evening")
        Thread.sleep(1_500) // The keyboard comes up and pushes everything on, or the tap would miss.
        tap("Save")
        // The words show in the field already before they are saved.
        compose.waitUntil("it to be saved", 30_000) { autoCards.learning.learned.value.habits.isNotEmpty() }
        await("I study in the evening")
        shot("tutor-learned")
        val chat = tutor.chat("a")
        fun ask(): JSONObject {
            val before = tutorServer.asked.size
            compose.runOnUiThread { chat.ask("What is a limit?") }
            compose.waitUntil("the question to arrive", 30_000) { tutorServer.asked.size > before }
            return tutorServer.asked.last()
        }
        assertEquals("- I study in the evening", ask().getString("learner"))
        tap("Use this in answers and flashcards")
        compose.waitUntil("it to be off", 30_000) { !autoCards.learning.learned.value.on }
        assertFalse(ask().has("learner"))
        compose.onNodeWithText("Erase everything").performScrollTo().performClick()
        tap("Erase")
        awaitGone("I study in the evening")
    }

    @Test fun anAnswerBecomesFlashcards() {
        signIn()
        openPage()
        writeEquation()
        askAbout("Explain")
        // Below the answer, which is longer than the panel.
        compose.waitUntil("the answer to end", 30_000) { count(hasContentDescription("Make flashcards")) > 0 }
        compose.onNodeWithContentDescription("Make flashcards").performScrollTo().performClick()
        await("Make cards")
        shot("tutor-card-kinds")
        tap("Mixed")
        tap("Make cards")
        await("Add 2 cards")
        shot("tutor-cards")
        tap("Add 2 cards")
        compose.waitUntil("the cards to be saved", 30_000) { cards.study.value?.decks?.any { it.name == "Power series" } == true }
        val asked = tutorServer.asked.last()
        assertEquals("cards", asked.getString("action"))
        assertTrue("reads what was circled", asked.has("image"))
        assertTrue("reads the answer", asked.getString("context").startsWith("**What it says**"))
        assertEquals("asks for every quiz mode", 6, asked.getJSONArray("modes").length())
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
        tap("Create account")
        await("I am 18 or older")
        shot("tutor-join")
    }

    @Test fun theAccountShowsWhatIsLeft() {
        signIn()
        show(sample())
        tap("Settings")
        tap("Account")
        await("12 of 1000 questions used this month")
        shot("tutor-account")
        tap("Sign out")
        await("Password")
    }

    @Test fun anOwnKeyIsTriedKeptSafeAndGoesWithThePerson() {
        signIn()
        show(sample())
        tap("Settings")
        fun open(button: String) = compose.onNodeWithText(button).performScrollTo().performClick()
        fun type(key: String) = compose.onNode(hasSetTextAction() and hasContentDescription("Your key")).performTextReplacement(key)
        open("Use your own Gemini key")
        await("Get a key from Google")
        type("AQ.not-the-right-key_000000000000")
        tap("Save")
        await("Google does not accept this key. Copy it again, all of it.")
        shot("own-key")
        type(" ${FakeTutorServer.GOOD_KEY}\n")
        tap("Save")
        await("They use your own Gemini key, and with it your own limit at Google.")
        shot("own-key-settings")

        // Android's real key store has it now, and nobody can read it from the file.
        val file = File(files.root, "session.json.key")
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains(FakeTutorServer.GOOD_KEY))
        val again = OwnKey(file, tutor.account.userId, CoroutineScope(Dispatchers.Default), AndroidSafe())
        assertEquals(FakeTutorServer.GOOD_KEY, runBlocking { again.get()?.value })

        open("Your Gemini key")
        await("Remove my key")
        shot("own-key-set")
        press("Close")
        open("Account")
        tap("Sign out")
        compose.waitUntil("the key to go", 30_000) { !file.exists() }
    }

    @Test fun aUsedUpQuotaShowsHowToMakeAKey() {
        signIn()
        show(sample())
        tutor.account.wantsKey.value = true
        await("2. Tap Create API key, then copy the key.")
        shot("own-key-quota")
        press("Close")
        compose.waitUntil("the popup to stay closed", 30_000) { !tutor.account.wantsKey.value }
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
