package io.github.pwpp08.notes.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.sync.FakeServer
import io.github.pwpp08.notes.sync.Sync
import io.github.pwpp08.notes.sync.TestSession
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.sin

/** The whole app on a pretend server, with a second one of it standing in for the tablet. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class NotesTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val session = TestSession("me")
    private val server = FakeServer(session)
    private lateinit var here: Notes
    private lateinit var tablet: Notes
    private val keys = Keys()
    private lateinit var scene: ImageComposeScene
    private var time = 0L

    private suspend fun notes(name: String) = Notes(Database.open(null), File(folder.root, name), null, session, server, scope)

    private val wave = List(120) { Offset(120f + it * 4, 300f + 40 * sin(it * 0.15f)) }
    private val times = List(120) { it * 0.008f }

    @Before fun fill() = runBlocking {
        ImageComposeScene(1, 1) {}.close()
        here = notes("here")
        tablet = notes("tablet")
        File(tablet.files, "pdfs").mkdirs()
        PDDocument().use { pdf ->
            repeat(2) { n ->
                val page = PDPage(PDRectangle.A4).also(pdf::addPage)
                PDPageContentStream(pdf, page).use {
                    it.beginText()
                    it.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 28f)
                    it.newLineAtOffset(60f, 740f)
                    it.showText("Lecture 4, page ${n + 1}")
                    it.endText()
                }
            }
            pdf.save(File(tablet.files, "pdfs/lecture"))
        }
        tablet.database.write { db ->
            db.put("spaces", "space", "name" to "University", "createdAt" to 1, "changedAt" to 1)
            db.put("folders", "folder", "spaceId" to "space", "name" to "Electronics 1", "color" to "Orange", "pinned" to 0, "createdAt" to 1, "changedAt" to 1)
            for ((id, name, type) in listOf(Triple("book", "Power series", "Notebook"), Triple("map", "Mind map", "Canvas"), Triple("pdf", "Lecture 4", "Pdf"))) {
                db.put("docs", id, "spaceId" to "space", "name" to name, "type" to type, "createdAt" to 1, "editedAt" to 1, "changedAt" to 1, "pdf" to if (type == "Pdf") "lecture" else null)
            }
            for ((id, doc, n) in listOf(Triple("p1", "book", 0), Triple("p2", "book", 1), Triple("m", "map", 0), Triple("l1", "pdf", 0), Triple("l2", "pdf", 1))) {
                db.put("pages", id, "docId" to doc, "position" to n, "createdAt" to 1, "changedAt" to 1, "pdfPage" to if (doc == "pdf") n else null)
            }
            db.put("items", "link", "pageId" to "m", "z" to 1, "kind" to "Doc", "x" to 300f, "y" to 420f, "width" to 220f, "height" to 120f, "turn" to 0f, "shownDoc" to "book", "createdAt" to 1, "changedAt" to 1)
            db.put("decks", "deck", "name" to "Circuits", "newPerDay" to 20, "createdAt" to 1, "changedAt" to 1)
            db.put("cards", "c1", "deckId" to "deck", "front" to "What does **Ohm's law** say?", "back" to "\$\$U = R \\cdot I\$\$", "paused" to 0, "createdAt" to 1, "changedAt" to 1)
            db.put("cards", "c2", "deckId" to "deck", "front" to "Unit of capacitance", "back" to "Farad", "paused" to 0, "createdAt" to 2, "changedAt" to 2)
        }
        for ((doc, page) in listOf("book" to "p1", "map" to "m", "pdf" to "l1")) OpenDoc(tablet.database, doc, scope).run {
            draw(page, wave, times, StrokeKind.Pen, StrokeRow.AUTO, 2.5f)
            draw(page, wave.map { it + Offset(0f, 90f) }, times, StrokeKind.Highlighter, 0x66FFD60A, 18f)
            finishWriting()
        }
        tablet.sync.run()
        here.sync.run()
        assertTrue(here.sync.state.value is Sync.State.Done)
    }

    @After fun end() {
        if (::scene.isInitialized) scene.close()
        scope.cancel()
    }

    private suspend fun strokes(notes: Notes, page: String) = notes.database.read { db -> db.rows("SELECT * FROM strokes WHERE pageId = ? ORDER BY z", page, make = ::stroke) }

    @Test fun drawnHereArrivesOnTheTablet() = runBlocking {
        val open = OpenDoc(here.database, "book", scope)
        open.draw("p2", wave, times, StrokeKind.Pen, 0xFF0088FF.toInt(), 2.5f)
        open.erase(listOf(Mark.of(strokes(here, "p1").first())))
        open.finishWriting()
        here.sync.run()
        tablet.sync.run()
        val there = strokes(tablet, "p2").single()
        val pen = Pen.read(there.inputs)
        assertEquals(wave.size, pen.size)
        assertEquals(wave[50].y, there.place.f + pen.ys[50], 0.05f)
        assertEquals(listOf(StrokeKind.Highlighter), strokes(tablet, "p1").map { it.kind })
    }

    @Test fun undoneStrokesComeBackAsTheyWere() = runBlocking {
        val before = strokes(here, "p1")
        val open = OpenDoc(here.database, "book", scope)
        open.erase(before.map { Mark.of(it) })
        open.finishWriting()
        assertEquals(0, strokes(here, "p1").size)
        open.undo()
        open.finishWriting()
        val after = strokes(here, "p1")
        assertEquals(before.map { it.id }, after.map { it.id })
        assertTrue(before.zip(after).all { (a, b) -> a.inputs.contentEquals(b.inputs) && a.place == b.place && a.color == b.color })
        open.redo()
        open.finishWriting()
        assertEquals(0, strokes(here, "p1").size)
        // And closing right after a stroke still saves it.
        open.draw("p1", wave, times, StrokeKind.Pen, StrokeRow.AUTO, 2.5f)
        open.close()
        open.finishWriting()
        assertEquals(1, strokes(here, "p1").size)
    }

    @Test fun aNewNotebookHasItsFirstPage() = runBlocking {
        val doc = here.addDoc("Homework", DocType.Notebook, "space", null)
        here.sync.run()
        tablet.sync.run()
        assertEquals("Homework", tablet.database.read { db -> db.rows("SELECT * FROM docs WHERE id = ?", doc.id, make = ::doc) }.single().name)
        assertEquals(1, tablet.database.read { db -> db.rows("SELECT * FROM pages WHERE docId = ?", doc.id, make = ::page) }.size)
    }

    @Test fun aGradeCountsOnTheTablet() = runBlocking {
        show()
        click("Flashcards")
        shot("decks")
        click("Circuits")
        until("the first card") { node("Show answer") != null }
        press(Key.Spacebar)
        until("the answer") { node("3  Good") != null }
        shot("review")
        press(Key.Three)
        until("the next card") { node("Show answer") != null }
        here.sync.run()
        tablet.sync.run()
        assertEquals("c1", tablet.database.read { db -> db.rows("SELECT * FROM reviews", make = ::review) }.single()?.cardId)
    }

    @Test fun theMouseWritesUndoesAndRubsOut() = runBlocking {
        show()
        shot("home")
        click("Power series")
        until("the page") { node("Pen") != null }
        shot("notebook")
        click("Pen")
        drag(List(40) { Offset(420f + it * 8, 520f + 30 * sin(it * 0.3f)) })
        until("the stroke") { strokes(here, "p1").size == 3 }
        shot("drawn")
        press(Key.Z, ctrl = true)
        until("undo") { strokes(here, "p1").size == 2 }
        press(Key.Y, ctrl = true)
        until("redo") { strokes(here, "p1").size == 3 }
        click("Eraser")
        // Down across all three.
        drag(List(30) { Offset(500f, 380f + it * 12) })
        until("rubbing out") { strokes(here, "p1").isEmpty() }
        press(Key.Equals, ctrl = true)
        click("Back")
        until("home") { node("Recents") != null }
    }

    @Test fun canvasAndPdfShow() = runBlocking {
        show()
        click("Mind map")
        until("the canvas") { node("100%") != null }
        shot("canvas")
        click("Back")
        click("Lecture 4")
        until("the PDF") { node("100%") != null }
        repeat(40) { frame() }
        shot("pdf")
    }

    @Test fun whatTheTabletPutsOnAPageShowsAndWorks() = runBlocking {
        tablet.database.write { db ->
            suspend fun item(id: String, x: Float, y: Float, w: Float, h: Float, extra: String, vararg more: Pair<String, Any?>) = db.put(
                "items", id, "pageId" to "p1", "z" to 5, "kind" to "Image", "x" to x, "y" to y, "width" to w, "height" to h, "turn" to 0f, "createdAt" to 1, "changedAt" to 1, "data" to extra, *more,
            )
            item("note", 60f, 60f, 200f, 200f, Sticky(NoteColor.Yellow).json())
            item("small", 700f, 60f, 32f, 32f, Sticky(NoteColor.Pink, folded = true).json())
            item("tape", 300f, 60f, 200f, 40f, Tape(NoteColor.Blue).json())
            item("words", 300f, 130f, 260f, 60f, Words("Typed on the page, long enough for two lines").json())
            item("leads", 300f, 210f, 80f, 20f, Link().json(), "sourceDoc" to "map")
            item("table", 80f, 480f, 352f, 132f, Digital.blank(3, 3).copy(columns = listOf("n", "a", "b")).json())
        }
        val times = List(120) { it * 0.008f }
        for ((i, look) in Look.entries.withIndex()) {
            val inputs = Pen.write(FloatArray(120) { it * 2f }, FloatArray(120) { 20 * sin(it * 0.15f) }, times.toFloatArray())
            tablet.database.write { it.putStroke(StrokeRow(look.key, "p1", 10L + i, StrokeKind.Pen, StrokeRow.AUTO, 5f, Affine.move(500f, 300f + 60 * i), inputs, 1, look = look.key)) }
        }
        tablet.sync.run()
        here.sync.run()
        show()
        click("Power series")
        until("the page") { node("Pen") != null }
        shot("extras")
        click("Pen")
        // The page starts at 136, 77 and is drawn at 1.2 times its size.
        drag(List(20) { Offset(240f + it * 5, 250f + it) })
        until("ink on the note") { strokes(here, "p1").any { it.onItem == "note" } }
        click("Hand")
        drag(listOf(Offset(136 + 400 * 1.2f, 77 + 80 * 1.2f)))
        drag(listOf(Offset(136 + 715 * 1.2f, 77 + 75 * 1.2f)))
        repeat(30) { frame() }
        shot("opened")
        assertEquals("only looked at", 1L, here.database.read { db -> db.rows("SELECT COUNT(*) AS n FROM items WHERE data LIKE '%\"folded\":true%'") { it.long("n") } }.single())
        drag(listOf(Offset(136 + 340 * 1.2f, 77 + 220 * 1.2f)))
        until("the linked canvas") { node("Mind map") != null }
    }

    private fun show() {
        scene = ImageComposeScene(1280, 860, Density(1f)) { NotesTheme(false) { Box(Modifier.fillMaxSize().background(colors.page)) { App(here, scope, keys) } } }
        runBlocking { until("home") { node("Recents") != null } }
    }

    private suspend fun frame() {
        time += 16_000_000
        scene.render(time).close()
        delay(16)
    }

    private suspend fun until(what: String, seen: suspend () -> Boolean) {
        try {
            withTimeout(10_000) { while (!seen()) frame() }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            shot("failed")
            throw AssertionError("Waited too long for $what", e)
        }
    }

    private fun node(name: String): SemanticsNode? {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
        return scene.semanticsOwners.flatMap { all(it.unmergedRootSemanticsNode) }.find { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true
        }
    }

    private suspend fun click(name: String) {
        until(name) { node(name) != null }
        repeat(3) { frame() }
        val at = node(name)!!.boundsInRoot.center
        drag(listOf(at))
        repeat(3) { frame() }
    }

    private suspend fun drag(points: List<Offset>) {
        scene.sendPointerEvent(PointerEventType.Move, points[0], timeMillis = time / 1_000_000)
        scene.sendPointerEvent(PointerEventType.Press, points[0], timeMillis = time / 1_000_000, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        for (p in points.drop(1)) {
            frame()
            scene.sendPointerEvent(PointerEventType.Move, p, timeMillis = time / 1_000_000, buttons = PointerButtons(isPrimaryPressed = true))
        }
        frame()
        scene.sendPointerEvent(PointerEventType.Release, points.last(), timeMillis = time / 1_000_000, buttons = PointerButtons(), button = PointerButton.Primary)
    }

    private fun press(key: Key, ctrl: Boolean = false) {
        assertTrue(keys.page!!(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = ctrl)))
    }

    /** Pictures to look at, in build/shots. */
    private suspend fun shot(name: String) {
        repeat(5) { frame() }
        val file = File("build/shots/$name.png").also { it.parentFile.mkdirs() }
        scene.render(time).use { file.writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    }
}
