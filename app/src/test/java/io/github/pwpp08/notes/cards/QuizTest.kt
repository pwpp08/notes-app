package io.github.pwpp08.notes.cards

import android.content.SharedPreferences
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import io.github.pwpp08.notes.settings.QuizTypes
import io.github.pwpp08.notes.settings.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/** Keeps the cards in memory. */
private class MemoryCards(decks: List<Deck>, cards: List<Card>) : CardDao {
    val decks = MutableStateFlow(decks)
    val cards = MutableStateFlow(cards)
    val reviews = MutableStateFlow(emptyList<Review>())

    /** What saving a grade and deleting it wait for. A grade of c002 is saved along, to tell when the cards were read again. */
    var slow: Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>>? = null
    override fun decks() = decks
    override fun cards() = cards
    override fun reviews() = reviews
    override suspend fun putDecks(rows: List<Deck>) = decks.update { all -> all.filter { old -> rows.none { it.id == old.id } } + rows }
    override suspend fun putCards(rows: List<Card>) = cards.update { all -> all.filter { old -> rows.none { it.id == old.id } } + rows }
    override suspend fun putReviews(rows: List<Review>) {
        slow?.let { it.first.await() }
        reviews.update { it + rows + listOfNotNull(slow?.let { Review("other", "c002", Grade.Good, 0) }) }
    }
    override suspend fun dropDeck(id: String) = decks.update { all -> all.filter { it.id != id } }
    override suspend fun dropCardsIn(deckId: String) = cards.update { all -> all.filter { it.deckId != deckId } }
    override suspend fun dropCard(id: String) = cards.update { all -> all.filter { it.id != id } }
    override suspend fun dropReview(id: String) {
        slow?.let { it.second.await() }
        reviews.update { all -> all.filter { it.id != id } }
    }
    override suspend fun cardsShowing(picture: String) = 0
}

/** Settings that forget: only reading and writing one by one is needed. */
private fun settings(): Settings {
    lateinit var editor: SharedPreferences.Editor
    editor = Proxy.newProxyInstance(Settings::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { _, m, _ -> if (m.name.startsWith("put")) editor else null } as SharedPreferences.Editor
    return Settings(
        Proxy.newProxyInstance(Settings::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, _ ->
            when (m.name) {
                "getAll" -> emptyMap<String, Any>()
                "edit" -> editor
                else -> error(m.name)
            }
        } as SharedPreferences,
    )
}

class QuizTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val settings = settings()
    private lateinit var dao: MemoryCards
    private lateinit var store: CardStore

    @After fun stop() = scope.cancel()

    private fun open(cards: List<Card>, newPerDay: Int = 500) = runBlocking {
        dao = MemoryCards(listOf(Deck("d", "Deck", newPerDay, 0)), cards)
        store = CardStore(dao, File("none"), scope)
        store.study.first { it != null }!!
    }

    private fun lobes(count: Int) = List(count) { i ->
        val name = "${'A' + i % 26}${'a' + i / 26}rum"
        Card("c${i.toString().padStart(3, '0')}", "d", "Which lobe has number $i?", "The $name lobe", createdAt = i.toLong())
    }

    private val study get() = store.study.value!!

    @Test fun changingTheModeKeepsThePlaceAndTheCards() {
        settings.quizMode = QuizMode.Flashcards
        val quiz = store(20)
        repeat(7) { quiz.recall(Grade.Good) }
        val (card, queue) = quiz.question!!.card to quiz.queue
        for (mode in listOf(QuizMode.Choice, QuizMode.Typing, QuizMode.Flashcards, QuizMode.Choice, QuizMode.Mixed, QuizMode.Ordering)) {
            settings.quizMode = mode
            quiz.follow(study)
            assertEquals(mode.name, card.id, quiz.question!!.card.id)
            assertEquals(queue, quiz.queue)
            assertEquals(7, quiz.done)
            if (mode == QuizMode.Choice) assertTrue(quiz.question is Question.Choice)
            if (mode == QuizMode.Typing) assertTrue(quiz.question is Question.Typed)
            if (mode == QuizMode.Flashcards) assertTrue(quiz.question is Question.Recall)
        }
    }

    private fun store(cards: Int, scope: Scope = Scope.Due, test: Boolean = false): Quiz {
        open(lobes(cards))
        settings.quizScope = scope
        return store.quiz(study, settings, "d", test)!!
    }

    @Test fun whatWasTypedStaysWhenACardGetsAStar() = runBlocking {
        settings.quizMode = QuizMode.Typing
        val quiz = store(5)
        quiz.typed.setTextAndPlaceCursorAtEnd("half an ans")
        store.star(quiz.question!!.card, true)
        store.study.first { it!!.inScope("d", Scope.Starred, 0).size == 1 }
        quiz.follow(study)
        assertEquals("half an ans", quiz.typed.text.toString())
        assertNotNull(quiz.question!!.card.starredAt)
    }

    @Test fun dueCardsAreGradedAndOthersOnlyPractised() {
        settings.quizMode = QuizMode.Typing
        val quiz = store(4)
        quiz.typed.setTextAndPlaceCursorAtEnd("the aarum lobe")
        assertNull("nothing is told before", quiz.outcome)
        quiz.type()
        assertTrue(quiz.outcome!!.right)
        assertEquals(listOf(Grade.Good), study.reviewsOf("c000").map { it.grade })
        quiz.next()
        quiz.typed.setTextAndPlaceCursorAtEnd("something else")
        quiz.type()
        assertEquals(listOf(Grade.Again), study.reviewsOf("c001").map { it.grade })
        quiz.wasRight()
        assertEquals(listOf(Grade.Good), study.reviewsOf("c001").map { it.grade })
        quiz.undo()
        assertEquals(emptyList<Review>(), study.reviewsOf("c001"))
        assertEquals("c001", quiz.question!!.card.id)
        assertEquals(1, quiz.done)

        // Three weeks of knowing it, and it is no longer due.
        repeat(3) { store.grade(study.card("c003")!!, Grade.Easy) }
        assertFalse("c003" in study.waiting(null, System.currentTimeMillis()))
        settings.quizScope = Scope.All
        val all = store.quiz(study, settings, "d", false)!!
        while (!all.finished) {
            all.giveUp()
            all.next()
        }
        assertEquals(3, study.reviewsOf("c003").size)
    }

    @Test fun aGradeTakenBackAtOnceNeverComesBack() = runBlocking {
        open(lobes(3))
        val (saved, deleted) = CompletableDeferred<Unit>() to CompletableDeferred<Unit>()
        dao.slow = saved to deleted
        val card = study.card("c000")!!
        store.takeBack(store.grade(card, Grade.Good))
        // The cards are read before the grade is saved, and again before it is deleted.
        dao.putCards(listOf(study.card("c001")!!.copy(front = "Changed")))
        store.study.first { it!!.card("c001")!!.front == "Changed" }
        saved.complete(Unit)
        store.study.first { it!!.reviewsOf("c002").isNotEmpty() }
        assertEquals(emptyList<Review>(), study.reviewsOf("c000"))
        deleted.complete(Unit)
        dao.reviews.first { all -> all.none { it.cardId == "c000" } }
        assertEquals(emptyList<Review>(), study.reviewsOf("c000"))
    }

    @Test fun recognisingIsWorthLessThanKnowing() {
        settings.quizMode = QuizMode.Choice
        val quiz = store(6)
        assertTrue(quiz.hidesOptions)
        quiz.opened = true
        assertFalse(quiz.hidesOptions)
        val q = quiz.question as Question.Choice
        quiz.choose(q.answer)
        assertEquals(listOf(Grade.Hard), study.reviewsOf(q.card.id).map { it.grade })
    }

    @Test fun aTestTellsNothingAndGradesNothing() {
        settings.quizMode = QuizMode.Mixed
        settings.testLength = 10
        val quiz = store(40, Scope.All, test = true)
        assertEquals(10, quiz.total)
        while (!quiz.finished) {
            when (val q = quiz.question!!) {
                is Question.Choice -> quiz.choose(q.answer)
                is Question.Recall -> quiz.recall(true)
                else -> quiz.giveUp()
            }
            assertNull(quiz.outcome)
            assertNull(quiz.pause)
        }
        assertEquals(10, quiz.done)
        assertEquals(0, study.streak(System.currentTimeMillis()))
    }

    @Test fun theLineAboutHowItGoesWaitsForNobody() {
        settings.quizMode = QuizMode.Flashcards
        val quiz = store(30)
        val said = (1..12).filter {
            quiz.recall(Grade.Good)
            quiz.pause != null
        }
        assertEquals(listOf(5, 10), said)
        settings.quizPause = 0
        repeat(10) {
            quiz.recall(Grade.Good)
            assertNull(quiz.pause)
        }
        settings.quizPause = 1
        assertEquals(22, quiz.pause)
        quiz.read = 22
        assertNull(quiz.pause)
        assertNotNull(quiz.question)
    }

    @Test fun aDeletedCardLeavesTheQuizAndAGroupIsAskedOnce() = runBlocking {
        settings.quizMode = QuizMode.Matching
        val quiz = store(10)
        store.deleteCard(study.card("c009")!!)
        store.study.first { it!!.card("c009") == null }
        quiz.follow(study)
        assertEquals(9, quiz.total)
        val q = quiz.question as Question.Match
        q.left.indices.forEach { quiz.joined += it to q.answer[it] }
        quiz.match()
        assertEquals(4, quiz.known)
        while (!quiz.finished) {
            quiz.next()
            if (!quiz.finished) quiz.giveUp()
        }
        assertEquals(9, quiz.done)
        assertEquals(9, quiz.steps.flatMap { it.known.keys }.toSet().size)
    }

    @Test fun aLargeMixedQuizComesToItsEndWithoutGivingAnythingAway() {
        settings.quizMode = QuizMode.Mixed
        settings.quizTypes = QuizTypes(QuizMode.types.toSet())
        val quiz = store(320, Scope.All)
        assertEquals(320, quiz.total)
        val seen = HashSet<String>()
        while (!quiz.finished) {
            val q = quiz.question!!
            assertNull(quiz.outcome)
            assertFalse(quiz.opened)
            assertTrue(quiz.typed.text.isEmpty() && quiz.order.isEmpty() && quiz.joined.isEmpty())
            if (q is Question.Choice) assertTrue(quiz.hidesOptions)
            for (card in q.cards) assertTrue("asked twice", seen.add(card.id))
            quiz.giveUp()
            if (!quiz.finished) quiz.next()
        }
        assertEquals(320, seen.size)
        assertEquals(0, quiz.known)
    }
}
