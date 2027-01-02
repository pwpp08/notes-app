package io.github.pwpp08.notes

import android.net.Uri
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.cards.AnkiProblem
import io.github.pwpp08.notes.cards.Grade
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.cards.exportAnki
import io.github.pwpp08.notes.cards.importAnki
import io.github.pwpp08.notes.data.ThemeChoice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.test.performSemanticsAction
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CardTest : TabletTest() {
    private fun study() = runBlocking { cards.study.first { it != null }!! }

    @Test fun aCardIsWrittenForAQuizMode() {
        show(sample())
        tap("Flashcards")
        tap("New deck")
        compose.onNode(hasSetTextAction() and hasContentDescription("Name")).performTextInput("Biology")
        tap("Create")
        tap("Add card")
        fun type(field: String, text: String) = compose.onNode(hasSetTextAction() and hasContentDescription(field)).performTextInput(text)
        fun add() = compose.onAllNodes(androidx.compose.ui.test.hasText("Add card")).let { it[it.fetchSemanticsNodes().lastIndex] }.performScrollTo().performClick()
        // The keyboard leaves little room, and scrolling to a chip moves only its own row.
        fun pick(kind: String) = compose.onNode(androidx.compose.ui.test.hasText(kind) and androidx.compose.ui.test.hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        pick("Multiple choice")
        type("Front", "Which organ pumps blood?")
        type("Back", "Heart")
        type("Wrong options", "Liver\nLung")
        await("Needs a short answer and 3 wrong options that differ from it.")
        shot("cards-kind-choice")
        type("Wrong options", "\nKidney")
        add()
        await("1 card added")
        pick("Ordering")
        type("Front", "Put a heartbeat in order")
        type("Back", "Atria fill\nAtria contract\nVentricles contract")
        shot("cards-kind-ordering")
        add()
        await("2 cards added")
        val made = study().run { cardsIn(decks.single().id) }
        assertEquals("Liver\nLung\nKidney", made[0].wrong)
        assertEquals("1. Atria fill\n2. Atria contract\n3. Ventricles contract", made[1].back)
    }

    @Test fun aDeckIsMadeReviewedAndRemembered() {
        show(sample())
        tap("Flashcards")
        await("Make a deck or import one to begin")
        shot("cards-empty")
        tap("New deck")
        compose.onNode(hasSetTextAction() and hasContentDescription("Name")).performTextInput("Neuroanatomy")
        tap("Create")
        await("0 cards \u2022 0 due \u2022 0 new today")
        tap("Add card")
        for ((front, back) in listOf("What is the main role of glial cells?" to "They support neurons", "Which lobe handles vision?" to "The occipital lobe")) {
            compose.onNode(hasSetTextAction() and hasContentDescription("Front")).performTextInput(front)
            compose.onNode(hasSetTextAction() and hasContentDescription("Back")).performTextInput(back)
            compose.onNode(hasSetTextAction() and hasContentDescription("Back")).assertExists()
            compose.onAllNodes(androidx.compose.ui.test.hasText("Add card")).let { it[it.fetchSemanticsNodes().lastIndex] }.performScrollTo().performClick()
        }
        await("2 cards added")
        shot("cards-add")
        press("Close")
        await("Which lobe handles vision?")
        shot("cards-deck")

        tap("Review")
        await("Show answer")
        shot("cards-question")
        tap("Show answer")
        await("They support neurons")
        tap("Easy")
        await("Which lobe handles vision?")
        await("2 of 2")

        // A slip of the finger can be taken back.
        press("Undo last grade")
        await("1 of 2")
        repeat(2) {
            tap("Show answer")
            await("Easy")
            if (it == 0) shot("cards-answer")
            tap("Easy")
        }
        await("Done for today")
        shot("cards-done")

        store()
        val deck = study().decks.single()
        val all = study().cardsIn(deck.id).flatMap { study().reviewsOf(it.id) }
        assertEquals(listOf(Grade.Easy, Grade.Easy), all.map { it.grade })
        assertEquals(1, study().streak(System.currentTimeMillis()))
        assertEquals(0, study().todo(null, System.currentTimeMillis()).total)
    }

    private fun fixture() = File(files.root, "deck.apkg").also { to ->
        InstrumentationRegistry.getInstrumentation().context.assets.open("modern.apkg").use { from -> to.outputStream().use { from.copyTo(it) } }
    }

    @Test fun anAnkiDeckComesInOnceAndGoesOutAgain() = runBlocking {
        show(sample(), ThemeChoice.Dark)
        val file = Uri.fromFile(fixture())
        val first = cards.importAnki(context, file)
        assertEquals(7, first.new)
        assertEquals(4, first.reviews)
        cards.study.first { s -> s?.decks?.any { s.path(it.id) == "Medicine / Anatomy" } == true }
        val again = cards.importAnki(context, file)
        assertEquals("There was nothing new in this file.", again.summary())

        val anatomy = study().run { decks.single { path(it.id) == "Medicine / Anatomy" } }
        val heart = study().cardsIn(anatomy.id).single { it.front == "heart" }
        assertTrue(File(cards.pictures, heart.frontPicture!!).exists())

        val out = File(files.root, "out.apkg")
        cards.exportAnki(context, anatomy, Uri.fromFile(out))
        assertEquals("There was nothing new in this file.", cards.importAnki(context, Uri.fromFile(out)).summary())

        out.writeText("not a deck")
        assertThrows(AnkiProblem::class.java) { runBlocking { cards.importAnki(context, Uri.fromFile(out)) } }
        tap("Flashcards")
        await("Daily review")
        shot("cards-home-dark")
        compose.onNode(hasText("Medicine") and hasClickAction()).performScrollTo().performClick() // Below the edge of the screen.
        await("Paused")
        shot("cards-anki-deck-dark")
    }

    @Test fun deletingTheLastCardWithAPictureDeletesThePicture() = runBlocking {
        store()
        val deck = cards.addDeck("Deck")
        val name = cards.addPicture(byteArrayOf(1), "p.png")
        val (a, b) = cards.addCards(deck.id, listOf(NewCard("a", "a", name), NewCard("b", "b", name)))
        cards.deleteCard(a)
        assertTrue(File(cards.pictures, name).exists())
        cards.deleteCard(b)
        assertTrue(!File(cards.pictures, name).exists())
    }

    @Test fun portrait() {
        turnUpright()
        show(sample())
        press("Flashcards")
        await("Daily review")
        shot("cards-portrait")
    }
}
