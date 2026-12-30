package io.github.pwpp08.notes

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.cards.QuizMode
import io.github.pwpp08.notes.data.Attachment
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.WidgetColor
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.Format
import io.github.pwpp08.notes.pdf.PictureExport
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Preset
import io.github.pwpp08.notes.ui.page.brush
import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The app on a phone without a pen. Skipped on a tablet. */
@RunWith(AndroidJUnit4::class)
class PhoneTest : TabletTest() {
    @Before fun onlyOnAPhone() {
        assumeTrue(tools.phone)
        edgeToEdge()
    }

    /** As the app itself does it. */
    private fun edgeToEdge() = compose.runOnUiThread { compose.activity.enableEdgeToEdge() }

    private fun find(view: View): PageView? = when (view) {
        is PageView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun page(): PageView = find(compose.activity.window.decorView)!!

    /** Writes [text] in a script font, line by line from ([x], [y]), as if by pen. */
    private suspend fun write(doc: String, text: String, x: Float, y: Float, size: Float = 44f, preset: Preset = Preset(StrokeRow.AUTO, 2.5f)) {
        val open = ink.open(doc)
        val editor = PageEditor(open.pages, open.strokes, open.items, Color.BLACK) { ink.save(doc, it) }
        val font = Paint().apply {
            typeface = Typeface.create("cursive", Typeface.NORMAL)
            textSize = size
        }
        for ((i, line) in text.lines().withIndex()) {
            val outline = Path().also { font.getTextPath(line, 0, line.length, x, y + i * size * 1.4f, it) }
            val measure = PathMeasure(outline, false)
            do {
                val points = MutableStrokeInputBatch()
                val at = FloatArray(2)
                val steps = (measure.length / 3).toInt()
                if (steps < 2) continue
                for (step in 0..steps) if (measure.getPosTan(measure.length * step / steps, at, null)) {
                    points.add(InputToolType.STYLUS, at[0], at[1], step * 4L, pressure = .5f)
                }
                editor.add(Stroke(brush(StrokeKind.Pen, preset.color, preset.size, Color.BLACK), points), StrokeKind.Pen, preset, open.pages[0].id)
            } while (measure.nextContour())
        }
        ink.finishWriting()
    }

    /** Something to look at in the pictures. */
    private fun fill() = runBlocking {
        write("a", "Power series", 90f, 120f, 72f, Preset(0xFF6D5BFF.toInt(), 3f))
        write("a", "f(x) = a0 + a1 x + a2 x2 + ...\nconverges when |x| < R\nratio test gives the radius\n\nsin x = x - x3/3! + x5/5!\ncos x = 1 - x2/2! + x4/4!", 90f, 240f)
        write("b", "Diseases", 420f, 420f, 60f, Preset(0xFFFF2D55.toInt(), 3f))
        write("b", "Heart\nangiography", 40f, 160f)
        write("b", "Lungs\npneumonia", 760f, 200f)
        write("b", "Brain\nstroke, epilepsy", 90f, 700f)
        write("b", "Liver\njaundice", 700f, 760f)
    }

    private fun openDoc(name: String, theme: ThemeChoice = ThemeChoice.Light, before: suspend () -> Unit = {}) {
        show(sample(), theme)
        runBlocking { before() }
        fill()
        // Out of sight on a phone's one column.
        compose.onNodeWithText(name).performScrollTo()
        tap(name)
        compose.waitUntil("the page to open", 60_000) { count(hasContentDescription("Side panel")) > 0 && find(compose.activity.window.decorView)?.let { it.width > 0 } == true }
        assertEquals("no tools", 0, count(hasContentDescription("Eraser")))
        compose.waitForIdle()
    }

    private fun strokes(doc: String) = runBlocking { ink.open(doc).strokes.size }

    private fun send(action: Int, at: List<Spot>, down: Long) {
        val event = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, at.size,
            Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } },
            Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].first; y = at[i].second; pressure = 1f; size = 1f } },
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        assertTrue(device.injectInputEvent(event, true))
        event.recycle()
    }

    /** Points in parts of the page's width, from its middle, to pixels of the screen. */
    private fun Spot.onScreen(): Spot {
        val at = IntArray(2)
        val v = page().also { it.getLocationOnScreen(at) }
        return at[0] + v.width * first to at[1] + v.height * .3f + v.width * second
    }

    /** Draws with one finger. */
    private fun finger(path: List<Spot>) {
        val down = SystemClock.uptimeMillis()
        fun at(p: Spot) = listOf(p.onScreen())
        send(MotionEvent.ACTION_DOWN, at(path[0]), down)
        for (p in path.drop(1)) {
            SystemClock.sleep(8)
            send(MotionEvent.ACTION_MOVE, at(p), down)
        }
        send(MotionEvent.ACTION_UP, at(path.last()), down)
        compose.waitForIdle()
    }

    @Test fun findingTheWay() {
        show(sample())
        fill()
        SystemClock.sleep(2_000)
        shot("phone-home")
        press("Open sidebar")
        await("Pinned")
        for (name in listOf("AI Tutors", "New Document")) assertEquals(name, 0, count(hasText(name)))
        shot("phone-sidebar")
        tap("University")
        compose.waitUntil("the sidebar to close", 30_000) { count(hasText("Pinned")) == 0 }
        tap("Year 1")
        await("Mind map")
        SystemClock.sleep(2_000)
        shot("phone-folder")
        compose.onNodeWithText("Mind map").performScrollTo()
        shot("phone-folder-below")
        compose.onNodeWithText("New").performScrollTo()
        tap("New")
        shot("phone-menu")
        await("Import file")
        assertEquals("nothing is written on a phone", 0, count(hasText("Notebook")))
        tap("Folder")
        await("Create Folder")
        shot("phone-create")
        press("Close")
        compose.onNodeWithText("Mind map").performScrollTo()
        tap("Mind map")
        press("Side panel")
        press("Home")
        await("Recents")
    }

    @Test fun studying() {
        show(sample(), ThemeChoice.Dark)
        runBlocking {
            val deck = cards.addDeck("Brain Anatomy")
            cards.addCards(
                deck.id, listOf(
                    NewCard("Which lobe processes visual information?", "The occipital lobe"), NewCard("What do glial cells do?", "They support neurons"),
                    NewCard("What covers an axon?", "Myelin"), NewCard("Where is language made?", "Broca's area"),
                ),
            )
        }
        press("Open sidebar")
        tap("Flashcards")
        await("Daily review")
        await("4 to study \u2022 4 new")
        shot("phone-cards")
        compose.onNodeWithText("Retention").performScrollTo()
        shot("phone-cards-below")
        compose.onNodeWithText("Start").performScrollTo()
        tap("Start")
        await("1 of 4")
        shot("phone-review")
        press("Card after")
        await("2 of 4")
        await("What do glial cells do?")
        press("Card before")
        tap("Which lobe processes visual information?")
        await("The occipital lobe")
        shot("phone-review-answer")
        tap("Easy")
        await("2 of 4")
        press("Undo last grade")
        await("1 of 4")
        press("Close review")
        await("Streak")
    }

    @Test fun quizzes() {
        tools.choices.quizMode = QuizMode.Choice
        show(sample())
        runBlocking { cards.addDeck("Brain Anatomy").also { cards.addCards(it.id, brain) } }
        press("Open sidebar")
        tap("Flashcards")
        await("Daily review")
        compose.onNodeWithText("Quiz all decks").performScrollTo()
        tap("Quiz all decks")
        await("4 of 6, the rest as flashcards")
        shot("phone-quiz-hub")
        compose.onNodeWithText("Start quiz with 6 cards").performScrollTo()
        tap("Start quiz with 6 cards")
        tap("Show options")
        await("The temporal lobe")
        shot("phone-quiz-choice")
        compose.runOnIdle { tools.choices.quizMode = QuizMode.Matching }
        await("Tap two that belong together")
        shot("phone-quiz-matching")
        compose.runOnIdle { tools.choices.quizMode = QuizMode.Typing }
        await("Type the answer")
        shot("phone-quiz-typing")
        press("Close quiz")
        await("Which cards")
    }

    @Test fun otherScreens() {
        show(sample())
        press("Open sidebar")
        compose.onNodeWithText("Jo Smith").performClick()
        await("How dark the dark theme is")
        assertEquals(0, count(hasText("Pen and gestures")))
        shot("phone-settings")
    }

    @Test fun inOtherLanguages() {
        show(sample())
        runBlocking { cards.addDeck("Brain Anatomy").also { cards.addCards(it.id, brain) } }
        for (speech in Speech.entries - Speech.English) {
            compose.runOnUiThread { tools.choices.language = speech.tag }
            compose.waitUntil("the app to speak ${speech.itself}", 30_000) { Words.speech == speech }
            compose.waitForIdle()
            shot("phone-home-${speech.tag}")
            press(tr("Open sidebar"))
            shot("phone-sidebar-${speech.tag}")
            tap(tr("Flashcards"))
            await(tr("Daily review"))
            shot("phone-cards-${speech.tag}")
            press(tr("Open sidebar"))
            compose.onNodeWithText("Jo Smith").performClick()
            await(tr("How dark the dark theme is"))
            shot("phone-settings-${speech.tag}")
            press(tr("Open sidebar"))
            tap(tr("Home"))
            await(tr("Recents"))
        }
        compose.runOnUiThread { Words.speech = Speech.English }
    }

    @Test fun readingAndItsSidePanel() {
        openDoc("Power series")
        shot("phone-page")
        val before = strokes("a")
        compose.runOnUiThread { page().run { lookAt(viewport.moved(0f, 0f, 2f, width / 2f, 0f, 0f..100f)) } }
        val there = page().viewport
        finger(List(20) { .4f to .3f - it * .01f })
        assertTrue("one finger moves the page", page().viewport.y < there.y)
        assertEquals("and leaves no ink", before, strokes("a"))

        press("Side panel")
        await("Search documents")
        await("Rename")
        SystemClock.sleep(2_000)
        shot("phone-panel")
        tap("Export")
        await("JPEG")
        shot("phone-export")
        press("Close")
        for (name in listOf("Tutor", "Recordings", "Write", "Record")) assertEquals(name, 0, count(hasContentDescription(name)))
        press("Pages")
        await("Page 1")
        assertEquals(0, count(hasText("Add page")))
        shot("phone-pages")
        press("Documents")
        press("More about Power series")
        tap("Search in Notebook")
        shot("phone-search")
    }

    @Test fun picturesOfADocument() = runBlocking {
        val store = show(sample())
        fill()
        val library = store.ready()
        val export = PictureExport(context, library, ink, tools, store.pdfs, voice)
        for (format in listOf(Format.PDF, Format.PNG, Format.JPEG)) for (id in listOf("a", "b")) {
            val file = File(files.root, "$id.${format.ending}")
            export.one(library.doc(id)!!, null, format, true, Uri.fromFile(file))
            if (format == Format.PDF) {
                PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { assertEquals(1, it.pageCount) }
                continue
            }
            val picture = BitmapFactory.decodeFile(file.path)
            assertTrue("sharp enough", maxOf(picture.width, picture.height) > 2000)
            val dark = (0 until picture.width step 3).sumOf { x -> (0 until picture.height step 3).count { y -> Color.luminance(picture.getPixel(x, y)) < .2f } }
            assertTrue("$format of $id has ink on it", dark > 100)
        }
    }

    @Test fun widgetsOverACanvas() {
        openDoc("Mind map")
        shot("phone-canvas")
        press("Add widget")
        shot("phone-widgets")
        await("Calculator")
        assertEquals("the large ones stay on the tablet", 0, count(hasText("YouTube")))
        tap("Timer")
        compose.waitUntil("the timer", 30_000) { count(hasContentDescription("Timer widget")) > 0 }
        shot("phone-timer")
        press("Add widget")
        tap("Hide Timer")
        assertEquals(0, count(hasContentDescription("Timer widget")))
    }

    @Test fun theTimerWithAllItsNumbers() {
        openDoc("Mind map") {
            widgets.open("b").add(WidgetKind.Timer, WidgetColor.Green, 12f, 200f, 310f, 440f)
            SystemClock.sleep(1_000)
        }
        await("focus")
        shot("phone-timer-large")
        tap("Start")
        await("Pause")
    }

    @Test fun onItsSide() {
        // Before anything is shown, since turning starts the test's activity anew.
        compose.runOnUiThread { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil("the screen to turn", 30_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        edgeToEdge()
        openDoc("Power series")
        shot("phone-landscape")
        press("Side panel")
        shot("phone-landscape-panel")
    }

    /** The PDFs of a notebook can be opened here, and are put there on a tablet. */
    @Test fun showsAttachedPdfs() {
        openDoc("Power series") {
            val file = File(files.root, "Linear algebra.pdf")
            InstrumentationRegistry.getInstrumentation().context.assets.open("linear-algebra.pdf").use { from -> file.outputStream().use { from.copyTo(it) } }
            // The store that is on the screen notices by itself.
            val pages = List(2) { Page(newId(), "book", it, 1, pdfPage = it) }
            File(files.root, "pdfs").mkdirs()
            file.copyTo(File(files.root, "pdfs/book.pdf"))
            database.library().save(Doc("book", "uni", "ma", "Linear algebra", DocType.Pdf, 1, pdf = "book.pdf"), pages)
            database.library().putAttachments(listOf(Attachment("at", "a", "book", 1)))
        }
        await("Notes")
        compose.waitForIdle()
        shot("phone-attached-notes")
        tap("Linear algebra")
        compose.waitUntil("the PDF", 30_000) { compose.runOnUiThread { find(compose.activity.window.decorView)?.pdf != null } }
        SystemClock.sleep(2500)
        shot("phone-attached-pdf")
        assertEquals("nothing to manage", 0, count(hasContentDescription("Attached PDFs")))
        press("Side panel")
        await("Rename")
        assertEquals("the panel lies over the tabs", 0, count(hasText("Notes")))
    }
}
