package io.github.pwpp08.notes

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.cards.Deck
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.cards.Question
import io.github.pwpp08.notes.cards.QuizMode
import io.github.pwpp08.notes.cards.Scope
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.settings.QuizTypes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Cards that can be asked in every way. */
internal val brain = listOf(
    NewCard("Which lobe handles vision?", "The occipital lobe"), NewCard("Which lobe handles hearing?", "The temporal lobe"),
    NewCard("Which lobe plans movement?", "The frontal lobe"), NewCard("Which lobe handles touch?", "The parietal lobe"),
    NewCard("How does a signal cross a synapse?", "1. Calcium flows in\n2. Vesicles open\n3. The transmitter crosses the gap\n4. Receptors answer"),
    NewCard("What do these nerves do?", "Olfactory - smell\nOptic - sight\nVestibulocochlear - hearing"),
)

@RunWith(AndroidJUnit4::class)
class QuizTabletTest : TabletTest() {
    private fun begin(theme: ThemeChoice = ThemeChoice.Light, mode: QuizMode = QuizMode.Mixed, new: List<NewCard> = brain): Deck {
        tools.choices.quizMode = mode
        show(sample(), theme)
        val deck = runBlocking { cards.addDeck("Brain Anatomy").also { cards.addCards(it.id, new) } }
        tap("Flashcards")
        await("Daily review")
        return deck
    }

    private fun openHub(count: Int = brain.size) {
        compose.onNodeWithText("Quiz all decks").performScrollTo()
        tap("Quiz all decks")
        await("Which cards")
        await("All \u2022 $count")
    }

    private fun quiz() = cards.quizzes.values.last()
    private fun gone(text: String) = compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()

    @Test fun everyWayOfAskingKeepsTheAnswerUntilItIsGiven() {
        begin(mode = QuizMode.Choice)
        openHub()
        await("4 of 6, the rest as flashcards")
        shot("quiz-hub")
        tap("Start quiz with 6 cards")
        await("Which lobe handles vision?")
        assertTrue(gone("occipital"))
        shot("quiz-options-hidden")
        tap("Show options")
        await("The temporal lobe")
        shot("quiz-choice")
        tap("The temporal lobe")
        await("Not right")
        shot("quiz-choice-wrong")
        tap("Continue")
        await("2 of 6")

        // Another way of asking, at the same card.
        press("Quiz settings")
        shot("quiz-settings")
        tap("Typing")
        press("Close")
        await("Which lobe handles hearing?")
        await("2 of 6")
        assertTrue(gone("temporal"))
        compose.onNode(hasSetTextAction() and hasContentDescription("Your answer")).performTextInput("temporl lobe")
        shot("quiz-typing")
        tap("Check")
        await("Right, but look at the spelling")
        shot("quiz-typing-right")

        // Leaving loses nothing.
        press("Close quiz")
        await("Continue at 3 of 6")
        tap("Continue at 3 of 6")
        await("Right, but look at the spelling")
        tap("Continue")
        await("3 of 6")

        compose.runOnIdle { tools.choices.quizMode = QuizMode.Flashcards }
        await("Show answer")
        assertTrue(gone("frontal"))
        assertTrue(gone("Easy"))
        tap("Show answer")
        await("The frontal lobe")
        tap("Good")
        await("4 of 6")
        compose.runOnIdle { tools.choices.quizMode = QuizMode.TrueFalse }
        await("True or false?")
        shot("quiz-true-false")
        tap("Don't know")
        await("Not right")
        tap("Continue")

        compose.runOnIdle { tools.choices.quizMode = QuizMode.Ordering }
        await("Tap them in the right order")
        for (step in listOf("Calcium flows in", "Vesicles open", "The transmitter crosses the gap", "Receptors answer")) tap(step)
        shot("quiz-ordering")
        tap("Check")
        await("Right")
        tap("Continue")
        await("5 done, 3 right")
        compose.runOnIdle { tools.choices.quizMode = QuizMode.Matching }
        await("Tap two that belong together")
        for ((a, b) in listOf("Olfactory" to "smell", "Optic" to "sight", "Vestibulocochlear" to "hearing")) {
            tap(a)
            tap(b)
        }
        shot("quiz-matching")
        tap("Check")
        await("Right")
        tap("Continue")
        await("4 of 6 right")
        shot("quiz-results")
        val study = runBlocking { cards.study.first { it != null }!! }
        assertEquals(6, study.reviewsOn(study.today(System.currentTimeMillis())))
    }

    @Test fun aPracticeTestInTheDarkWithStars() {
        begin(ThemeChoice.Dark)
        openHub()
        tap("Starred \u2022 0")
        await("No card has a star yet. Tap the star beside a card to collect it here.")
        runBlocking {
            for (card in cards.study.value!!.let { it.cardsIn(it.decks.single().id) }.take(4)) cards.star(card, true)
        }
        await("Starred \u2022 4")
        shot("quiz-hub-dark")
        tap("Practice test")
        tap("Start test")
        for (i in 0 until 4) {
            compose.waitForIdle()
            val quiz = quiz()
            if (quiz.finished) break
            if (i == 0) shot("quiz-test-dark")
            compose.runOnIdle { if (quiz.question is Question.Recall) quiz.recall(true) else quiz.giveUp() }
            assertTrue(gone("Not right"))
        }
        await("To look at again")
        shot("quiz-test-results-dark")
    }

    @Test fun aLargeMixedDeckShowsNoAnswerAhead() {
        val many = List(312) { i ->
            when (i % 6) {
                0 -> NewCard("Which vessel feeds region $i?", "Arteria ${'a' + i / 26}${'a' + i % 26}ria")
                1 -> NewCard("When was region $i first drawn?", "${1500 + i}")
                2 -> NewCard("Steps of test $i?", "1. Wait $i minutes\n2. Measure\n3. Write it down")
                3 -> NewCard("Explain region $i", "It begins slowly,\nthen speeds up,\nand ends at stage $i.")
                4 -> NewCard("The [...] of region $i is large.", "The **nucleus$i** of region $i is large.")
                else -> NewCard("Is region $i paired?", "Yes")
            }
        }
        tools.choices.quizScope = Scope.All
        tools.choices.quizTypes = QuizTypes(QuizMode.types.toSet() - QuizMode.TrueFalse)
        begin(new = many)
        openHub(312)
        tap("Start quiz with 312 cards")
        await("1 of 312")
        val quiz = quiz()
        val kinds = HashSet<String>()
        while (!quiz.finished) {
            val q = compose.runOnIdle { quiz.question!! }
            kinds += q::class.simpleName!!
            val answer = when (q) {
                is Question.Typed -> q.answer
                is Question.Choice -> q.options[q.answer]
                is Question.Recall -> q.card.back.lines().last()
                else -> null
            }
            // Every text on the screen, also what TalkBack would read.
            if (answer != null) assertTrue("${q.card.front} shows $answer", gone(answer))
            assertTrue(gone("Good"))
            compose.runOnIdle {
                quiz.giveUp()
                if (quiz.outcome != null) quiz.next()
            }
        }
        await("0 of 312 right")
        assertEquals(setOf("Recall", "Typed", "Choice", "Order", "Match"), kinds)
    }

    @Test fun aQuizAsksFromTheTickedSubdecks() {
        val biology = begin(new = brain.take(2))
        runBlocking {
            val cells = cards.addDeck("Cells", biology.id)
            cards.addCards(cells.id, brain.subList(2, 4))
            cards.addCards(cards.addDeck("Nucleus", cells.id).id, listOf(NewCard("What holds the DNA?", "The nucleus")))
            cards.addCards(cards.addDeck("History").id, listOf(NewCard("When did Rome fall?", "476")))
        }
        await("Nucleus")
        shot("decks-tree")
        tap("Brain Anatomy")
        await("Subdecks")
        await("5 not seen yet")
        shot("decks-deck")
        press("Flashcards")
        openHub(6)
        await("Decks to ask from")
        tap("History")
        await("All \u2022 5")
        tap("Nucleus")
        await("All \u2022 4")
        shot("decks-quiz-picker")
        tap("Start quiz with 4 cards")
        await("1 of 4")
    }
}
