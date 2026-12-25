package io.github.pwpp08.notes

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.voice.ContextCorrector
import io.github.pwpp08.notes.voice.Mic
import io.github.pwpp08.notes.voice.Recording
import io.github.pwpp08.notes.voice.Sound
import io.github.pwpp08.notes.voice.Voice
import io.github.pwpp08.notes.voice.VoiceService
import io.github.pwpp08.notes.voice.Word
import io.github.pwpp08.notes.voice.cut
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A steady tone that comes as fast as a microphone's sound would. */
private class Tone : Sound {
    override val rate = 44_100
    private var given = 0L
    private var from = 0L
    private var since = 0L

    override fun start() {
        since = SystemClock.elapsedRealtime()
        from = given
    }

    override fun read(into: ShortArray): Int {
        for (i in into.indices) into[i] = (9_000 * sin(2 * PI * 440 * (given + i) / rate)).toInt().toShort()
        given += into.size
        val due = since + (given - from) * 1000 / rate
        SystemClock.sleep(maxOf(0, due - SystemClock.elapsedRealtime()))
        return into.size
    }

    override fun stop() = Unit
    override fun close() = Unit
}

/** Records a made-up sound while a pretend pen writes, then listens to it. */
@RunWith(AndroidJUnit4::class)
class VoiceTabletTest : TabletTest() {
    private var heard = 0

    override fun voice(db: NotesDatabase, scope: CoroutineScope) = Voice(
        db.voice(), File(files.root, "recordings"), File(files.root, "recording"), scope,
        { piece ->
            heard++
            assertTrue(piece.length() > 1_000)
            listOf(Word(0, 400, "Today"), Word(500, 900, "we"), Word(1_000, 1_500, "look"), Word(1_600, 1_800, "at"), Word(2_000, 2_600, "waves."))
        },
        corrector = { recording, words, before -> ContextCorrector(tutor, db.voice(), readings, library.library, library.pdfs).correct(recording, words, before) },
        sound = { if (realMicrophone) Mic() else Tone() },
        stayAwake = { if (realMicrophone) VoiceService.run(context, it) },
    )

    private var realMicrophone = false
    private lateinit var library: LibraryStore

    @Before fun allow() = device.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page() = find(compose.activity.window.decorView)!!

    private fun touch(points: List<Spot>, tool: Int) {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }.viewport
        val down = SystemClock.uptimeMillis()
        points.forEachIndexed { i, (x, y) ->
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                points.lastIndex -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1,
                arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool }),
                arrayOf(MotionEvent.PointerCoords().apply { this.x = x * v.scale + v.x + at[0]; this.y = y * v.scale + v.y + at[1]; pressure = 0.5f }),
                0, 0, 1f, 1f, 0, 0, if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            assertTrue(device.injectInputEvent(event, true))
            event.recycle()
            if (points.size > 2) SystemClock.sleep(6)
        }
        compose.waitForIdle()
    }

    /** Something like handwriting: a few loops, each a stroke of its own. */
    private fun write(letters: Int, x: Float, y: Float) = repeat(letters) { n ->
        touch(List(16) { i -> x + 19 * n + 7 + 7 * sin(i * 0.42f + 1.6f) + i * 0.3f to y + 12 * sin(i * 0.42f) }, MotionEvent.TOOL_TYPE_STYLUS)
    }

    private fun fingerTap(x: Float, y: Float) {
        SystemClock.sleep(700) // The pen has to be away first, or this would be a resting hand.
        touch(listOf(x to y, x to y), MotionEvent.TOOL_TYPE_FINGER)
    }

    private fun strokes(): List<StrokeRow> = runBlocking { ink.open("a").strokes }
    private fun recordings(): List<Recording> = runBlocking { voice.recordingsIn(listOf("a")).first() }
    private fun there(button: String) = count(hasContentDescription(button)) > 0
    private fun awaitButton(button: String) = compose.waitUntil("the button \"$button\"", 30_000) { there(button) }

    private fun openNotebook(theme: ThemeChoice = ThemeChoice.Light) {
        library = show(sample(), theme)
        tap("Power series")
        awaitButton("Eraser")
        compose.waitUntil("the page to be laid out", 30_000) { page().width > 0 }
    }

    /** The place that is shown in the player, in seconds. */
    private fun shows(clock: String) = count(hasText(clock)) > 0

    @Test fun aTapOnAWordGoesToWhenItWasWritten() {
        openNotebook()
        write(3, 120f, 100f)
        press("Record")
        awaitButton("Stop recording")
        SystemClock.sleep(1_500)
        write(4, 120f, 200f)
        // The test's own clock stands still between steps.
        compose.mainClock.advanceTimeBy(500)
        assertTrue("the time should go on", !shows("00:00"))
        shot("voice-recording")
        SystemClock.sleep(3_500)
        write(4, 320f, 200f)
        press("Pause recording")
        val paused = voice.live!!.position
        SystemClock.sleep(1_000)
        assertTrue("it went on while paused", voice.live!!.position - paused < 200)
        write(1, 120f, 300f)
        press("Go on recording")
        SystemClock.sleep(1_000)
        press("Stop recording")
        compose.waitUntil("the recording to be saved", 30_000) { voice.live == null }

        val recording = recordings().single()
        assertTrue("${recording.length}", recording.length!! > 6_000)
        assertTrue(File(voice.files, recording.file!!).length() > 10_000)
        compose.waitUntil("the ink to be saved", 30_000) { strokes().size == 12 }
        val linked = strokes().filter { it.recording != null }
        assertEquals("only what was written while it recorded", 8, linked.size)
        val (first, second) = linked.map { it.recordedAt!! }.sorted().chunked(4)
        assertTrue("$first $second", second.first() - first.last() > 3_000)

        // Ink from before the recording leads nowhere.
        fingerTap(127f, 100f)
        SystemClock.sleep(500)
        assertTrue(!there("Close player"))

        // The last letter of the second word goes to the word's beginning, and waits there.
        fingerTap(384f, 200f)
        awaitButton("Close player")
        assertTrue(there("Play"))
        val clock = "%02d:%02d".format(second.first() / 60_000, second.first() / 1000 % 60)
        assertTrue("the player should show $clock", shows(clock))
        compose.waitUntil("the word to be marked", 10_000) { page().heard != null }
        val box = page().heard!!
        assertTrue("$box", box.left > 300 && box.right > 380)
        shot("voice-jumped")

        // With the player open, a tap plays on from there.
        fingerTap(127f, 200f)
        awaitButton("Pause")
        compose.waitUntil("the first word to be marked", 10_000) { page().heard?.let { it.right < 300 } == true }
        val before = page().heard
        val end = SystemClock.uptimeMillis() + 30_000
        while (page().heard == before && SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(300)
            compose.mainClock.advanceTimeBy(200)
            compose.waitForIdle()
        }
        assertTrue("the mark should move on with the sound", page().heard != before)
        shot("voice-playing")
        press("Close player")
        assertNull(page().heard)
        assertEquals("a tap leaves no ink", 12, strokes().size)
    }

    @Test fun aRecordingIsWrittenOutAndAWordInItPlays() {
        openNotebook(ThemeChoice.Dark)
        press("Record")
        awaitButton("Stop recording")
        SystemClock.sleep(3_500)
        press("Stop recording")
        compose.waitUntil("the recording to be saved", 30_000) { voice.live == null }
        press("Side panel")
        press("Recordings")
        compose.waitUntil("the recording to be listed", 30_000) { there("More for ${label()}") }
        shot("voice-list")
        tap(label())
        tap("Transcribe")
        await("Today we look at waves.")
        assertEquals(1, heard)
        awaitGone("Transcribe")
        compose.onNodeWithText("Today we look at waves.").performTouchInput { click(Offset(12f, 12f)) }
        awaitButton("Close player")
        shot("voice-transcript")
        press("More for ${label()}")
        tap("Delete")
        await("Delete recording?")
        tap("Delete")
        await("No recordings yet")
        compose.waitUntil("the file to go", 30_000) { voice.files.list().isNullOrEmpty() }
        assertTrue(!there("Close player"))
    }

    @Test fun misheardWordsAreCorrectedAndWhatWasHeardIsKept() {
        recogniser.says = mapOf(4 to listOf("Fourier"))
        openNotebook()
        press("Record")
        awaitButton("Stop recording")
        SystemClock.sleep(1_000)
        write(4, 120f, 260f)
        SystemClock.sleep(2_500)
        press("Stop recording")
        await("Put on page")
        press("Close")
        val id = recordings().single().id
        compose.waitUntil("the ink to be saved", 30_000) { strokes().count { it.recording == id } == 4 }
        compose.waitUntil("the handwriting to be read", 30_000) { runBlocking { readings.textOf("a") }.isNotEmpty() }
        press("Side panel")
        press("Recordings")
        compose.waitUntil("the recording to be listed", 30_000) { there("More for ${label()}") }
        tap(label())

        // The text is there even when it can't be checked.
        tutorServer.problem = TutorProblem("The tutor is busy. Try again in a minute.")
        tap("Transcribe")
        await("The text was not checked for misheard words. The tutor is busy. Try again in a minute.")
        await("Today we look at waves.")
        shot("voice-unchecked")

        tutorServer.problem = null
        tutorServer.misheard = """[{"line":1,"heard":"look at waves","text":"look at wavelets"},{"line":1,"heard":"never said","text":"nonsense"}]"""
        tap("Correct text")
        await("Today we look at wavelets.")
        awaitGone("Correct text")
        val asked = tutorServer.asked.last { it.getString("action") == "transcript" }
        assertEquals("Today we look at waves.", asked.getJSONArray("lines").getString(0))
        assertEquals("University / Year 1 / Engineering Mathematics / Power series", asked.getString("where"))
        assertTrue(asked.getString("context"), "Fourier" in asked.getString("context"))
        shot("voice-corrected")

        press("More for ${label()}")
        shot("voice-corrected-menu")
        tap("Show as heard")
        await("Today we look at waves.")
        press("More for ${label()}")
        tap("Show corrected")
        await("Today we look at wavelets.")
    }

    @Test fun aRecordingStaysOnThePageAsASmallPlayer() {
        openNotebook()
        press("Record")
        awaitButton("Stop recording")
        SystemClock.sleep(1_000)
        write(4, 120f, 260f)
        SystemClock.sleep(3_000)
        press("Stop recording")
        await("Put on page")
        shot("player-offer")
        tap("Put on page")
        awaitButton("Play ${label()}")
        awaitGone("Recording saved")
        fun placed() = page().editor.items.single()
        val id = recordings().single().id
        assertEquals(id, placed().recording)
        val box = page().editor.boundsOf(placed())
        assertTrue("above the word written first, not on it: $box", box.bottom < 250 && box.bottom > 200 && box.left in 100f..140f)
        shot("player-on-page")

        press("Play ${label()}")
        awaitButton("Pause ${label()}")
        assertTrue(there("Close player"))
        SystemClock.sleep(1_500)
        compose.mainClock.advanceTimeBy(500)
        shot("player-playing")
        press("Pause ${label()}")
        awaitButton("Play ${label()}")
        press("Close player")

        // The pen writes over it, and a finger beside its button opens what was said.
        val before = strokes().size
        write(1, box.left + 150, box.centerY)
        compose.waitUntil("ink on the player", 30_000) { strokes().size == before + 1 }
        fingerTap(box.right - 20, box.top + 8)
        awaitButton("All recordings")
        press("More for ${label()}")
        await("Show on page")
        tap("Rename")
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Lecture 4")
        tap("Save")
        awaitButton("Play Lecture 4")
        shot("player-with-panel")
        press("Side panel")

        // Turned, its button is where it is seen.
        compose.runOnUiThread { page().editor.changeItem(placed().copy(turn = 0.5f)) }
        press("Play Lecture 4")
        awaitButton("Pause Lecture 4")
        SystemClock.sleep(1_000)
        compose.mainClock.advanceTimeBy(500)
        shot("player-turned")
        press("Close player")
        press("Undo")
        assertEquals(0f, placed().turn)

        voice.delete(recordings().single())
        compose.waitUntil("the button to go with the recording", 30_000) { !there("Play Lecture 4") }
        assertEquals("the place is kept", 1, page().editor.items.size)
        shot("player-deleted")
    }

    @Test fun aPlayerInTheDarkCanBeTakenAwayAndPutBack() {
        openNotebook(ThemeChoice.Dark)
        press("Record")
        awaitButton("Stop recording")
        SystemClock.sleep(2_000)
        press("Stop recording")
        await("Put on page")
        press("Close")
        press("Side panel")
        press("Recordings")
        press("More for ${label()}")
        // Nothing was written, so it goes to the middle of the screen.
        tap("Put on page")
        awaitButton("Play ${label()}")
        shot("player-dark")
        press("Undo")
        compose.waitUntil("the player to go", 30_000) { page().editor.items.isEmpty() && !there("Play ${label()}") }
        assertEquals("the recording stays", 1, recordings().size)
        press("More for ${label()}")
        await("Put on page")
    }

    private fun label() = android.text.format.DateUtils.formatDateTime(
        compose.activity, recordings().single().createdAt,
        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_MONTH,
    )

    @Test fun theMicrophoneGoesOnBehindAnotherApp() {
        realMicrophone = true
        openNotebook()
        press("Record")
        awaitButton("Stop recording")
        compose.waitUntil("sound or a problem", 20_000) { voice.live.let { it == null || it.position > 1_000 } }
        // The virtual tablet's microphone does not always work. A recording that never starts must then at least end by itself.
        assumeTrue("the microphone works", voice.live != null)
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        SystemClock.sleep(1_000)
        val left = voice.live!!.position
        SystemClock.sleep(4_000)
        assertTrue("$left ${voice.live?.position}", voice.live!!.position - left > 3_000)
        voice.stop()
        val end = SystemClock.uptimeMillis() + 20_000
        while (voice.live != null && SystemClock.uptimeMillis() < end) SystemClock.sleep(100)
        assertNull(voice.problem)
        assertTrue(recordings().single().length!! > 5_000)
    }

    @Test fun whatWasRecordedBeforeACrashIsKept() {
        openNotebook()
        press("Record")
        awaitButton("Stop recording")
        SystemClock.sleep(2_500)
        val id = voice.live!!.recording.id
        val frames = File(files.root, "recording/$id.aac")
        compose.waitUntil("sound on disk", 10_000) { frames.length() > 5_000 }
        val copy = frames.readBytes()
        press("Stop recording")
        compose.waitUntil("the recording to be saved", 30_000) { voice.live == null }
        val row = recordings().single()
        closeAll()

        // As a crash halfway through the last frame would have left it.
        frames.writeBytes(copy.copyOf(copy.size - 20))
        File(files.root, "recordings").deleteRecursively()
        val db = NotesDatabase.open(context, databaseFile.path)
        runBlocking { db.voice().put(row.copy(file = null, length = null)) }
        db.close()
        store()
        runBlocking {
            val saved = withTimeoutOrNull(20_000) {
                while (voice.recording(id)?.file == null) delay(100)
                voice.recording(id)
            }!!
            assertTrue("${saved.length}", saved.length!! > 1_000)
            assertTrue(!frames.exists())
            val piece = File(files.root, "piece.m4a")
            val from = cut(File(voice.files, saved.file!!), 500, 1_000, piece)
            assertTrue("$from", abs(from - 500) < 60)
            val length = MediaMetadataRetriever().run { setDataSource(piece.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong().also { release() } }
            assertTrue("$length", abs(length - 500) < 80)
        }
    }
}
