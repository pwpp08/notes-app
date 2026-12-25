package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.reading.InkLine
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.Recogniser
import io.github.pwpp08.notes.scan.LocalPaperScanner
import io.github.pwpp08.notes.scan.MadeUpHand
import io.github.pwpp08.notes.scan.MadeUpSheet
import io.github.pwpp08.notes.scan.PaperScanner
import io.github.pwpp08.notes.ui.page.Trace
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class ScanTabletTest : TabletTest() {
    private var photos = emptyList<Uri>()
    private var real = false
    override val provided: List<ProvidedValue<*>> get() = if (real) emptyList() else listOf(LocalPaperScanner provides PaperScanner { onPhotos -> { onPhotos(photos) } })

    private val paper = MadeUpHand()
    private val wide = 1400
    private val high = 1900
    private val written = listOf(
        "Ohms law" to 0xC02020, "the current in a loop is" to 0x2040C0, "the same at every point" to 0x2040C0, "volts are shared by" to 0x202024, "all lamps in a row" to 0x202024,
    )
    private val lines = written.mapIndexed { i, (text, _) -> paper.words(text, 160f, 335f + 180 * i, if (i == 0) 48f else 38f) }

    /** Ruled paper with a heading, four lines in two colors, a circuit and something highlighted. */
    private fun sheet(name: String): Uri {
        val sheet = MadeUpSheet(wide, high).ruled(245, 90)
        sheet.line(floatArrayOf(150f, 684f, 420f, 686f), 40f, 0xFFEE50, marker = true)
        for ((i, words) in lines.withIndex()) sheet.write(words, 5f, written[i].second)
        sheet.line(FloatArray(60) { if (it % 2 == 0) 160f + it * 8f else 365f }, 5f, 0xC02020)
        sheet.line(floatArrayOf(420f, 1300f, 1000f, 1304f, 996f, 1600f, 760f, 1598f), 5f, 0x208040)
        sheet.line(floatArrayOf(640f, 1600f, 420f, 1596f, 420f, 1300f), 5f, 0x208040)
        sheet.line(floatArrayOf(640f, 1560f, 640f, 1640f), 5f, 0x208040)
        sheet.line(floatArrayOf(760f, 1530f, 760f, 1670f), 5f, 0x208040)
        val photo = sheet.photo()
        val bitmap = Bitmap.createBitmap(IntArray(wide * high) { photo.pixels[it] or 0xFF000000.toInt() }, wide, high, Bitmap.Config.ARGB_8888)
        return Uri.fromFile(File(files.root, name).also { to -> to.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) } })
    }

    /** What Gemini would answer. */
    private fun answer() = JSONArray(lines.mapIndexed { i, words ->
        val tracks = words.flatMap { it.tracks }
        val box = listOf(tracks.minOf { it.top } / high, tracks.minOf { it.left } / wide, tracks.maxOf { it.bottom } / high, tracks.maxOf { it.right } / wide)
        JSONObject().put("box", JSONArray(box.map { (it * 1000).roundToInt() })).put("text", written[i].first)
    }).toString()

    /** Notes in a leaning hand, in the notebook "Reading list", and what they say. */
    private val mine = MadeUpHand(lean = 0.35f, wide = 0.75f, seed = 3)
    private val notes = listOf(
        "The loop has a current", "every lamp shares volts", "read about Ohms law", "the same row again", "boil water in a pot", "power is what a lamp has", "points are very small", "sum up all by hand",
        "The point is", "Ohms", "in a row", "currents",
    )

    private fun writeNotes() = runBlocking {
        knowsNotes = true
        val page = Page(newId(), "d", 0, 1, width = 840f, height = 1188f)
        val rows = notes.mapIndexed { i, text -> mine.words(text, 80f, 100f + 80 * i, 16f) }.flatten().flatMap { it.tracks }.mapIndexed { i, track ->
            val batch = MutableStrokeInputBatch()
            for (k in 0 until track.size) batch.add(InputToolType.STYLUS, track.x(k), track.y(k), 8L * k, pressure = 0.5f)
            StrokeRow(newId(), page.id, i + 1L, StrokeKind.Pen, StrokeRow.AUTO, 2.5f, Affine(), ByteArrayOutputStream().also { batch.encode(it) }.toByteArray(), 1)
        }
        ink.save("d", InkChange(added = rows, pagesAdded = listOf(page)))
        ink.finishWriting()
        compose.waitUntil("the notes to be read", 60_000) { runBlocking { readings.written().sumOf { it.size } > 30 } }
    }

    /** The ordinary stand-in tells lines apart by their strokes, of which many of these have the same number. This one knows where they are. */
    private val reader = object : Recogniser by recogniser {
        override suspend fun read(line: InkLine, language: Language, before: String): List<String> {
            val i = ((line.box.top + line.box.bottom) / 2 - 90) / 80
            val said = notes.getOrNull(i.roundToInt())?.takeIf { knowsNotes && line.scraps.size == mine.words(it, 0f, 0f, 16f).sumOf { w -> w.tracks.size } }
            return if (said != null) listOf(said) else recogniser.read(line, language, before)
        }
    }
    override val testedRecogniser: Recogniser get() = reader
    private var knowsNotes = false

    private fun signIn() = File(files.root, "session.json").writeText(
        JSONObject().put("id", "1").put("name", "Jo").put("email", "jo@example.com").put("access", "a").put("refresh", "r").put("endsAt", Long.MAX_VALUE).toString(),
    )

    private fun awaitPage() = compose.waitUntil("the page to open", 30_000) { count(isDialog()) == 0 && count(hasContentDescription("Eraser")) > 0 }.also { Thread.sleep(2500) }

    private fun strokes(doc: String) = runBlocking { ink.read(doc) }

    @Test fun aSheetBecomesANotebookOfInk() {
        photos = listOf(sheet("one.jpg"))
        val store = show(sample())
        val before = store.ready().docs.map { it.id }.toSet()
        shot("scan-1-home")
        tap("Scan paper")
        await("The strokes and colors of the paper, as ink you can edit.")
        awaitGone("Drawing\u2026")
        shot("scan-2-paper")
        recogniser.says = (1..60).associateWith { listOf("some words here") }
        tap("Save")
        awaitPage()
        shot("scan-3-page")
        val doc = store.ready().docs.single { it.id !in before }
        assertEquals("Scanned notes", doc.name)
        val saved = strokes(doc.id)
        assertEquals(Paper.Lines, saved.pages.single().paper)
        assertEquals(1, saved.strokes.count { it.kind == StrokeKind.Highlighter })
        assertTrue("dark ink follows the theme", saved.strokes.any { it.color == StrokeRow.AUTO })
        assertTrue("and the others keep theirs", saved.strokes.map { it.color }.distinct().size >= 4)
        assertTrue(saved.strokes.all { Trace.of(it).inputs.getToolType() == InputToolType.UNKNOWN })

        // Whatever is read on it, it is nobody's handwriting to learn from.
        ink.save(doc.id, InkChange(removed = listOf(saved.strokes.last())))
        compose.waitUntil("the page to be read", 60_000) { runBlocking { readings.textOf(doc.id).isNotEmpty() } }
        assertEquals(0, runBlocking { readings.written() }.size)
    }

    @Test fun aSheetIsRewrittenInMyHandwritingAtTheEndOfAnOpenNotebook() {
        signIn()
        photos = listOf(sheet("one.jpg"), sheet("two.jpg"))
        tutorServer.paper = answer()
        show(sample())
        writeNotes()
        tap("Reading list")
        awaitPage()
        shot("scan-4-my-notes")
        val before = strokes("d")
        press("Scan paper")
        await("1 of 2")
        tap("My handwriting")
        compose.waitUntil("the words", 60_000) { count(hasText("in your handwriting", substring = true)) > 0 }
        assertEquals("all of them", 1, count(hasText("All 44 words are in your handwriting. Check them against the photo.")))
        awaitGone("Drawing\u2026")
        shot("scan-5-my-handwriting")
        assertEquals("one question for each sheet", listOf("scan", "scan"), tutorServer.asked.map { it.getString("action") })
        tap("Save")
        awaitPage()
        shot("scan-6-my-handwriting-page")
        val after = strokes("d")
        assertEquals(before.pages.size + 2, after.pages.size)
        assertEquals("the notes themselves stay", before.strokes.map { it.id }.toSet(), after.strokes.map { it.id }.toSet().intersect(before.strokes.map { it.id }.toSet()))
        val last = after.pages.maxBy { it.position }
        val new = after.strokes.filter { it.pageId == last.id }
        assertTrue("the drawing stays", new.any { it.color != StrokeRow.AUTO && (it.color shr 8 and 0xFF) > (it.color and 0xFF) + 20 && it.kind == StrokeKind.Pen })
        assertTrue("copied strokes have the pressure of my pen", new.any { Trace.of(it).inputs.hasPressure() })
    }

    @Test fun withoutEnoughNotesOrAnAnswerThePageStaysAsOnPaper() {
        signIn()
        photos = listOf(sheet("one.jpg"))
        show(sample())
        tap("Scan paper")
        tap("My handwriting")
        compose.waitUntil("the reason", 60_000) { count(hasText("There is too little of your handwriting", substring = true)) > 0 }
        shot("scan-7-too-little")
        assertEquals("nothing was sent", 0, tutorServer.asked.size)
        press("Close")
        awaitGone("As on paper")

        writeNotes()
        tutorServer.problem = TutorProblem("There is no connection to the internet.")
        tap("Scan paper")
        tap("My handwriting")
        await("There is no connection to the internet.")
        tutorServer.problem = null
        tutorServer.paper = answer()
        tap("Try again")
        compose.waitUntil("the words", 60_000) { count(hasText("in your handwriting", substring = true)) > 0 }
        press("Close")

        tutorServer.problem = TutorProblem("There is no connection to the internet.")
        tap("Scan paper")
        tap("My handwriting")
        tap("Read on this device")
        compose.waitUntil("the device's own reading", 60_000) { count(hasText("in your handwriting", substring = true)) > 0 || count(hasText("No writing was found", substring = true)) > 0 }
        tap("As on paper")
        await("The strokes and colors of the paper, as ink you can edit.")
    }

    @Test fun withoutAnAccountTheTabletReadsIt() {
        photos = listOf(sheet("one.jpg"))
        show(sample())
        writeNotes()
        recogniser.says = (1..60).associateWith { listOf("the current") }
        tap("Scan paper")
        tap("My handwriting")
        compose.waitUntil("the words", 60_000) { count(hasText("in your handwriting", substring = true)) > 0 }
        assertEquals("nothing was sent", 0, tutorServer.asked.size)
        assertNotEquals(0, recogniser.languages.size)
    }

    /** The virtual tablet may have no document scanner. Whatever opens then, the app has to live. */
    @Test fun theRealScannerOrThePhotoPickerOpens() {
        real = true
        show(sample())
        tap("Scan paper")
        Thread.sleep(8000)
        shot("scan-8-outside")
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        Thread.sleep(2000)
        await("Recents")
    }
}
