package io.github.pwpp08.notes

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.cards.CheckCardsDialog
import io.github.pwpp08.notes.cards.findCards
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.imports.Box
import io.github.pwpp08.notes.imports.MadeUpGoodnotes
import io.github.pwpp08.notes.imports.MadeUpNotability
import io.github.pwpp08.notes.imports.MadeUpNote
import io.github.pwpp08.notes.imports.MadeUpOneNote
import io.github.pwpp08.notes.imports.Proto
import io.github.pwpp08.notes.imports.importFiles
import io.github.pwpp08.notes.imports.zipOf
import io.github.pwpp08.notes.style.CoverDesign
import io.github.pwpp08.notes.style.CoverLayout
import io.github.pwpp08.notes.ui.theme.NotesTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class ImportTest : TabletTest() {
    private fun asset(name: String) = File(files.root, name).also { to ->
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { from -> to.outputStream().use { from.copyTo(it) } }
    }

    private fun wave(y: Double) = List(120) { 150.0 + 6 * it to y + 25 * sin(it / 6.0) }

    private fun awaitPage() = compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }.also { Thread.sleep(2500) }

    @Test fun aRealSamsungNoteComesInAsInk() {
        val store = show(sample())
        await("Import file")
        Thread.sleep(1500)
        shot("import-home")
        val done = runBlocking { store.importFiles(context, listOf(Uri.fromFile(asset("ThisIsTheTitle_251009_042302.sdocx"))), "uni", "ma") }
        assertNull(done.summary())
        val doc = done.docs.single()
        assertEquals("ThisIsTheTitle" to DocType.Notebook, doc.name to doc.type)
        // The file holds no cover, so the note is given one with its name on it.
        val cover = CoverDesign.of(doc.cover!!)
        assertEquals(CoverLayout.Band to null, cover.layout to cover.title)
        val saved = runBlocking { ink.read(doc.id) }
        assertEquals(1 to 3, saved.pages.size to saved.strokes.size)
        tap("ThisIsTheTitle")
        awaitPage()
        shot("import-samsung-real")
    }

    @Test fun aSamsungNoteKeepsItsPdfPicturesAndText() {
        val picture = ByteArrayOutputStream().also { to ->
            createBitmap(300, 200).apply { eraseColor(Color.rgb(240, 120, 40)) }.compress(Bitmap.CompressFormat.PNG, 100, to)
        }.toByteArray()
        val media = mapOf("slides.pdf" to asset("linear-algebra.pdf").readBytes(), "photo.png" to picture)
        val file = MadeUpNote("Lecture 4", "Typed below the slides", media)
            .page(1000, 1414, pdf = "slides.pdf", prints = listOf(Box(0.0, 0.0, 1000.0, 1414.0))) {
                ink(wave(300.0), 0xFFE03030.toInt(), 10f)
                ink(wave(500.0), 0x80FFE000.toInt(), 40f, marker = true)
            }
            .page(1000, 1414, paper = 2) {
                ink(wave(900.0), 0xFF000000.toInt(), 10f)
                picture("photo.png", Box(200.0, 300.0, 500.0, 500.0))
                text("A text box", Box(550.0, 300.0, 900.0, 400.0))
                unknown()
            }
            .page(1000, 1414)
            .writeTo(File(files.root, "Lecture.sdocx"))
        val store = show(sample())
        val bad = File(files.root, "bad.txt").apply { writeText("no note") }
        val done = runBlocking { store.importFiles(context, listOf(Uri.fromFile(file), Uri.fromFile(bad)), "uni", "ma") }
        val doc = done.docs.single()
        assertEquals(true, done.summary()!!.startsWith("1 of 2 files imported."))
        assertEquals(DocType.Pdf, doc.type)
        val saved = runBlocking { ink.read(doc.id) }
        // The empty page at the end stays behind.
        assertEquals(2, saved.pages.size)
        val (first, second) = saved.pages
        assertEquals(listOf(0, null), listOf(first.pdfPage, second.pdfPage))
        assertEquals(listOf(StrokeKind.Pen, StrokeKind.Highlighter), saved.strokes.filter { it.pageId == first.id }.map { it.kind })
        assertEquals(StrokeRow.AUTO, saved.strokes.single { it.pageId == second.id }.color)
        // The typed text leaves the page of the PDF alone.
        assertEquals(List(3) { second.id }, saved.items.map { it.pageId })
        tap("Lecture 4")
        awaitPage()
        shot("import-samsung-pdf")
        repeat(3) {
            compose.onRoot().performTouchInput { swipe(Offset(centerX, height * 0.85f), Offset(centerX, height * 0.2f), 600) }
            compose.waitForIdle()
        }
        Thread.sleep(2500)
        shot("import-samsung-things")
    }

    /** The way a folder of notes is exported: all of them in one zip. */
    @Test fun notesOfOtherAppsComeInTogether() {
        val picture = ByteArrayOutputStream().also { to ->
            createBitmap(300, 150).apply { eraseColor(Color.rgb(40, 140, 240)) }.compress(Bitmap.CompressFormat.PNG, 100, to)
        }.toByteArray()
        val pdf = asset("linear-algebra.pdf").readBytes()
        val good = File(files.root, "a.goodnotes").zipOf(
            mapOf(
                "index.events.pb" to Proto.list(Proto(1 to "D", 30 to Proto(2 to Proto(1 to "Goodnotes page"))), *MadeUpGoodnotes.paper(1, "a", "AA", null)),
                MadeUpGoodnotes.ink(1) to Proto.list(
                    *MadeUpGoodnotes.stroke("S", MadeUpGoodnotes.fountain(wave(300.0).mapIndexed { i, (x, y) -> Triple(x, y, 4 + 3 * sin(i / 9.0)) }), red = 0.9f),
                    *MadeUpGoodnotes.stroke("M", MadeUpGoodnotes.ball(wave(500.0), 40f), red = 1f, marker = true), *MadeUpGoodnotes.picture("P", "BB", 500f, 900f, 400f, 200f),
                ),
                "attachments/AA" to pdf, "attachments/BB" to picture,
            ),
        )
        val session = MadeUpNotability.session(listOf(MadeUpNotability.Ink(wave(200.0).map { (x, y) -> x / 2 to y }, 3f, 0xFF000000.toInt())), emptyList(), emptyList(), "Typed in Notability")
        val note = File(files.root, "b.note").zipOf(mapOf("Notability page/Session.plist" to session))
        val section = MadeUpOneNote().write(mapOf(2 to MadeUpOneNote.page("Typed in OneNote", wave(1000.0).map { (x, y) -> (8 * x).toInt() to (2 * y).toInt() }, picture)))
        val all = File(files.root, "Backup.zip").zipOf(
            mapOf("Backup/One.goodnotes" to good.readBytes(), "Backup/Two.note" to note.readBytes(), "Backup/OneNote page.one" to section, "Backup/list.txt" to ByteArray(3)),
        )
        val store = show(sample())
        val done = runBlocking { store.importFiles(context, listOf(Uri.fromFile(all)), "uni", "ma") }
        assertEquals("3 files imported.", done.summary())
        assertEquals(mapOf("Goodnotes page" to DocType.Pdf, "OneNote page" to DocType.Notebook, "Notability page" to DocType.Notebook), done.docs.associate { it.name to it.type })
        val saved = done.docs.associate { it.name to runBlocking { ink.read(it.id) } }
        assertEquals(listOf(StrokeKind.Pen, StrokeKind.Highlighter), saved.getValue("Goodnotes page").strokes.map { it.kind })
        // Black ink follows the theme, whoever drew it.
        assertEquals(StrokeRow.AUTO, saved.getValue("Notability page").strokes.single().color)
        for (name in done.docs.map { it.name }) {
            tap(name)
            awaitPage()
            shot("import-" + name.substringBefore(' ').lowercase())
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            Thread.sleep(1500)
        }
    }

    @Test fun printedDecksBecomeCards() = runBlocking {
        for (name in listOf("deck-columns.pdf", "deck-below.pdf")) {
            val found = findCards(context, Uri.fromFile(asset(name)))
            assertEquals(
                name,
                listOf(
                    "What does the heart do?" to "It pumps blood through the body, to the lungs and back again.",
                    "Which organ takes in air?" to "The lungs", "What cleans the blood?" to "The kidneys and the liver",
                ),
                found.cards.map { it.front to it.back.replace('\n', ' ') },
            )
        }
    }

    @Test fun aGizmoDeckIsReadAndShown() {
        val found = runBlocking { findCards(context, Uri.fromFile(asset("deck-gizmo.pdf"))) }
        assertEquals("Organs", found.name)
        assertEquals(
            listOf(
                "What does the heart do?" to "- pumps blood through the body\n- beats", "hollow muscle" to "heart",
                "Which organ takes in air, and which other organ, just below it, helps it to do so whenever somebody breathes?" to "lungs and diaphragm",
                "The liver is a bone" to "False",
            ),
            found.cards.map { it.front to it.back },
        )
        assertEquals(listOf("Which organ cleans the blood?"), found.unanswered)
        store()
        compose.setContent { NotesTheme(dark = false) { CheckCardsDialog(cards, found, {}, {}) } }
        await("New deck: Organs")
        shot("import-gizmo-print")
        tap("Add 4 cards")
        // The deck is saved a moment before its cards.
        val study = runBlocking { withTimeout(30_000) { cards.study.first { s -> s?.decks?.any { s.cardsIn(it.id).isNotEmpty() } == true }!! } }
        assertEquals("Organs" to 4, study.decks.single().run { name to study.cardsIn(id).size })
    }

    @Test fun pastedCardsAreCheckedAndAdded() {
        show(sample())
        tap("Flashcards")
        tap("Import")
        shot("import-cards-menu")
        tap("From Gizmo")
        await("Import from Gizmo")
        shot("import-gizmo")
        compose.onNode(hasSetTextAction() and hasContentDescription("Cards"))
            .performTextInput("What does the heart do?,Pumps blood\nWhich organ takes in air?,The lungs\nnot this one,really")
        tap("Look at the cards")
        await("Check the cards")
        shot("import-gizmo-check")
        compose.onAllNodes(hasContentDescription("Leave this card out"))[2].performClick()
        tap("Add 2 cards")
        await("OK")
        shot("import-gizmo-done")
        tap("OK")
        val study = runBlocking { cards.study.first { it?.decks?.size == 1 }!! }
        assertEquals(listOf("Pumps blood", "The lungs"), study.cardsIn(study.decks.single().id).map { it.back })
    }
}
