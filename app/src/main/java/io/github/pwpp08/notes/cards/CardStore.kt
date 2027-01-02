package io.github.pwpp08.notes.cards

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.pwpp08.notes.data.newId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId

/** A card still to be saved. Both sides are Markdown with LaTeX between dollar signs. */
data class NewCard(
    val front: String,
    val back: String,
    /** Files already in the card pictures folder, from [CardStore.addPicture]. */
    val frontPicture: String? = null,
    val backPicture: String? = null,
    /** See [Card.wrong]. */
    val wrong: String? = null,
)

/** The one way in and out of the flashcards. Every function returns once its change is on disk. */
class CardStore(
    private val dao: CardDao,
    val pictures: File,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val state = MutableStateFlow<Study?>(null)

    /** Null for the moment it takes to read them. */
    val study: StateFlow<Study?> = state

    /** The card being made from circled ink, if any, and the deck the last one went to. */
    var lassoCard by mutableStateOf<LassoCard?>(null)
    var lastDeck: String? = null
    /** The side of a card being written with the pen, shown over the whole app. */
    var writing by mutableStateOf<Writing?>(null)
    /** The kind of card the tutor was last asked for. */
    var lastKind = QuizMode.Flashcards

    /** Quizzes under way by their place, and where lists were scrolled to. Kept while the app is alive, so that leaving a screen loses nothing. */
    internal val quizzes = mutableStateMapOf<String, Quiz>()
    internal val maker = QuestionMaker()
    internal val sittings = HashMap<String, Sitting>()
    /** Decks whose subdecks are folded away, and by their place the decks left out of a quiz. */
    internal val folded = mutableStateMapOf<String, Boolean>()
    internal val leftOut = mutableStateMapOf<String, Set<String>>()
    internal val lists = HashMap<String, LazyListState>()
    internal val scrolls = HashMap<String, ScrollState>()

    /** For work that must go on when the screen that began it is gone. */
    internal fun work(block: suspend CardStore.() -> Unit) {
        scope.launch { block() }
    }

    /** Grades given that the database has not shown us yet, and all that were taken back. Changes together with [state], or a grade given just then would vanish for a moment. */
    private val ahead = MutableStateFlow<Map<Review, Boolean>>(emptyMap())

    /** Grades are written one after another, so taking one back always comes after giving it. */
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch { for (write in queue) write() }
        scope.launch {
            combine(dao.decks(), dao.cards(), dao.reviews()) { decks, cards, reviews ->
                Study.of(decks, cards, reviews, StudyDays(ZoneId.systemDefault())) to reviews.toHashSet()
            }.flowOn(Dispatchers.Default).collect { (read, reviews) ->
                synchronized(ahead) {
                    // Those taken back stay: a reading without one may be from before it was even saved, and the next would show it.
                    ahead.update { all -> all.filter { (review, given) -> !given || review !in reviews } }
                    state.value = ahead.value.entries.fold(read) { s, (review, given) -> if (given) s.plus(review) else s.minus(review) }
                }
                val nested = nested(read.decks, now())
                if (nested.isNotEmpty()) dao.putDecks(nested)
            }
        }
    }

    private suspend fun current() = state.filterNotNull().first()

    suspend fun addDeck(name: String, parentId: String? = null): Deck {
        val deck = Deck(newId(), name, createdAt = now(), parentId = parentId)
        dao.putDecks(listOf(deck))
        state.first { it?.deck(deck.id) != null }
        return deck
    }

    suspend fun changeDeck(deck: Deck) = dao.putDecks(listOf(deck.copy(changedAt = now())))

    /** Puts [deck] inside another one, or on its own when [parentId] is null. A deck cannot go inside itself. */
    suspend fun moveDeck(deck: Deck, parentId: String?) {
        if (parentId != null && parentId in current().subtree(deck.id)) return
        changeDeck(deck.copy(parentId = parentId))
    }

    /** With its subdecks and all their cards. */
    suspend fun deleteDeck(deck: Deck) {
        val study = current()
        val files = study.cardsUnder(deck.id).flatMap { listOfNotNull(it.frontPicture, it.backPicture) }
        // From the inside out, so that stopping half way leaves no subdeck without its deck.
        for (id in study.subtree(deck.id).asReversed()) dao.deleteDeck(id)
        deleteUnused(files)
    }

    suspend fun moveCard(card: Card, deckId: String) {
        val newest = current().card(card.id) ?: return
        dao.putCards(listOf(newest.copy(deckId = deckId, changedAt = now())))
    }

    /** Adds [cards] to the end of the deck, in this order. */
    suspend fun addCards(deckId: String, cards: List<NewCard>): List<Card> {
        val start = maxOf(now(), (current().cardsIn(deckId).lastOrNull()?.createdAt ?: 0) + 1)
        val rows = cards.mapIndexed { i, c ->
            Card(newId(), deckId, c.front, c.back, c.frontPicture, c.backPicture, createdAt = start + i, wrong = c.wrong)
        }
        dao.putCards(rows)
        return rows
    }

    suspend fun changeCard(card: Card) {
        val old = current().card(card.id)
        dao.putCards(listOf(card.copy(changedAt = now())))
        if (old != null) deleteUnused(listOfNotNull(old.frontPicture, old.backPicture))
    }

    suspend fun star(card: Card, on: Boolean) {
        // From the newest state, since a quiz may show the card as it was a while ago.
        val newest = current().card(card.id) ?: return
        dao.putCards(listOf(newest.copy(starredAt = if (on) now() else null, changedAt = now())))
    }

    suspend fun deleteCard(card: Card) {
        dao.dropCard(card.id)
        deleteUnused(listOfNotNull(card.frontPicture, card.backPicture))
    }

    /** Shows in [study] at once and is saved right after, even when the screen is left. */
    fun grade(card: Card, grade: Grade): Review {
        val review = Review(newId(), card.id, grade, now())
        synchronized(ahead) {
            ahead.update { it + (review to true) }
            state.update { it?.plus(review) }
        }
        queue.trySend { dao.putReviews(listOf(review)) }
        return review
    }

    fun takeBack(review: Review) {
        synchronized(ahead) {
            ahead.update { it - review + (review to false) }
            state.update { it?.minus(review) }
        }
        queue.trySend { dao.dropReview(review.id) }
    }

    suspend fun addPicture(bytes: ByteArray, name: String): String = withContext(Dispatchers.IO) {
        pictures.mkdirs()
        File(pictures, name).writeBytes(bytes)
        name
    }

    internal suspend fun dropPicture(name: String) = deleteUnused(listOf(name))

    /** Imported cards can share a picture, so it goes only with the last card that shows it. */
    private suspend fun deleteUnused(names: List<String>) {
        for (name in names.distinct()) {
            if (dao.cardsShowing(name) == 0) withContext(Dispatchers.IO) { File(pictures, name).delete() }
        }
    }

    internal suspend fun put(decks: List<Deck>, cards: List<Card>, reviews: List<Review>) = dao.put(decks, cards, reviews)
    internal suspend fun read() = current()
    internal fun time() = now()
}
