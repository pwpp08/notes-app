package io.github.pwpp08.notes.ai

import android.util.Log
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import io.github.pwpp08.notes.cards.CardStore
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Whether flashcards are made from a document by themselves. [id] is the document's. */
@Entity(tableName = "auto_cards")
data class AutoCardsRow(
    @PrimaryKey val id: String,
    val wanted: Boolean = false,
    /** Ink from before this has had its turn. */
    val askedAt: Long = 0,
    /** How often it was asked by itself in [month], such as "2026-12". */
    val month: String = "",
    val asked: Int = 0,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/** The pages with enough new writing to make cards from, the newest first, or none when it is too little. */
fun freshPages(strokes: List<StrokeRow>, since: Long, most: Int = AutoCards.PAGES): List<String> {
    val new = strokes.filter { it.changedAt > since }.groupBy { it.pageId }.filterValues { it.size >= AutoCards.ON_A_PAGE }
    if (new.values.sumOf { it.size } < AutoCards.IN_ALL) return emptyList()
    return new.entries.sortedByDescending { (_, on) -> on.maxOf { it.changedAt } }.take(most).map { it.key }
}

/**
 * Makes flashcards from notes once writing has rested, for documents where that is switched
 * on. They wait as suggestions; nothing goes into a deck by itself.
 */
class AutoCards(
    private val dao: LearningDao,
    private val tutor: Tutor,
    val learning: Learning,
    private val cards: CardStore,
    private val ink: InkStore,
    private val library: StateFlow<Library?>,
    private val scope: CoroutineScope,
    /** Pictures of these pages of a document. */
    private val picture: suspend (Doc, InkStore.Contents, List<String>) -> List<ByteArray>,
    private val rest: Long = REST,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val rows: StateFlow<List<AutoCardsRow>> = dao.autoCards().stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun doc(id: String): Doc? = library.value?.doc(id)

    private val waiting = mutableMapOf<String, Job>()
    private val one = Mutex()
    private val filing = Mutex()

    /** After a failure, such as no internet, everything waits a while. */
    private var pausedUntil = 0L

    /** Follows what is written from now on, and catches up on what the last visit left. */
    fun start() {
        scope.launch {
            ink.saved.collect { id -> if (rows.value.any { it.id == id && it.wanted }) later(id) }
        }
        scope.launch {
            val docs = library.filterNotNull().first().docs.associateBy { it.id }
            for (row in dao.autoCards().first()) if (row.wanted && (docs[row.id]?.editedAt ?: 0) > row.askedAt) later(row.id)
        }
    }

    private fun later(docId: String) = synchronized(waiting) {
        waiting[docId]?.cancel()
        waiting[docId] = scope.launch {
            delay(rest)
            // On its own from here, so that a new stroke does not cut off an answer that was paid for.
            scope.launch {
                try {
                    byItself(docId)
                } catch (e: TutorProblem) {
                    Log.i("AutoCards", "Not now", e)
                    pausedUntil = now() + PAUSE
                }
            }
        }
    }

    private fun month() = YearMonth.from(Instant.ofEpochMilli(now()).atZone(ZoneId.systemDefault())).toString()

    suspend fun switch(docId: String, on: Boolean) {
        val row = dao.autoCardsOf(docId) ?: AutoCardsRow(docId, createdAt = now())
        dao.putAutoCards(row.copy(wanted = on, changedAt = now()))
        if (on) later(docId)
    }

    private suspend fun byItself(docId: String) {
        val all = dao.autoCards().first()
        val row = all.find { it.id == docId } ?: return
        val month = month()
        if (!row.wanted || now() < pausedUntil || now() - row.askedAt < A_DAY || tutor.account.person.value == null) return
        if (all.sumOf { if (it.month == month) it.asked else 0 } >= A_MONTH) return
        // Whoever has not looked at the last ones needs no more.
        if (dao.suggestions().first().count { it.docId == docId && it.verdict == Verdict.Waiting } >= ENOUGH) return
        make(docId, byItself = true)
    }

    /**
     * Makes some now, whatever was asked before. Returns how many, which is 0 when the pages
     * hold nothing for a card.
     */
    suspend fun makeNow(docId: String): Int = make(docId, byItself = false)

    private suspend fun make(docId: String, byItself: Boolean): Int = one.withLock {
        val doc = library.value?.doc(docId) ?: return 0
        val row = dao.autoCardsOf(docId) ?: AutoCardsRow(docId, createdAt = now())
        if (byItself && now() - row.askedAt < A_DAY) return 0
        val began = now()
        val contents = ink.read(docId)
        val pages = freshPages(contents.strokes, row.askedAt).ifEmpty {
            if (byItself) return 0
            contents.strokes.groupBy { it.pageId }.entries.sortedByDescending { (_, on) -> on.maxOf { it.changedAt } }.take(PAGES).map { it.key }
        }
        if (pages.isEmpty()) throw TutorProblem(tr("There is no handwriting here yet."))
        val pictures = picture(doc, contents, pages)
        if (pictures.isEmpty()) return 0
        val made = tutor.makeCards(pages = pictures, avoid = known(doc))
        dao.putSuggestions(made.mapIndexed { i, it -> Suggestion(newId(), docId, it.front, it.back, it.kind, createdAt = now() + i) })
        // Read again: it may have been switched off meanwhile.
        val current = dao.autoCardsOf(docId) ?: row
        val month = month()
        val before = if (current.month == month) current.asked else 0
        dao.putAutoCards(current.copy(askedAt = began, month = month, asked = before + if (byItself) 1 else 0, changedAt = now()))
        made.size
    }

    /** What not to ask again: this document's suggestions, whatever became of them, and the cards in its deck. */
    private suspend fun known(doc: Doc): List<String> {
        val study = cards.study.filterNotNull().first()
        val suggested = dao.suggestions().first().filter { it.docId == doc.id }
        val decks = (suggested.mapNotNull { s -> s.cardId?.let { study.card(it) }?.deckId } + study.decks.filter { it.name == doc.name }.map { it.id }).distinct()
        return (suggested.takeLast(100).asReversed().map { it.front } + decks.flatMap { study.cardsIn(it).takeLast(50) }.map { it.front })
            .map { it.replace('\n', ' ').trim().take(200) }.filter { it.isNotEmpty() }.distinct().take(100)
    }

    /**
     * Puts suggestions into a deck and returns its id. [deckId] is null for a new one called
     * [title]. Finishes even when the screen that began it is gone.
     */
    suspend fun keep(suggestions: List<Suggestion>, deckId: String?, title: String): String = scope.async {
        // One after another, so that two quick taps do not make two decks.
        val deck = filing.withLock { deckId ?: cards.study.filterNotNull().first().decks.find { it.name == title }?.id ?: cards.addDeck(title).id }
        cards.lastDeck = deck
        val added = cards.addCards(deck, suggestions.map { NewCard(it.front, it.back) })
        for ((suggestion, card) in suggestions zip added) learning.keep(suggestion, card.id)
        deck
    }.await()

    /** For documents that were deleted for good. */
    suspend fun forget(docIds: List<String>) = docIds.forEach { id ->
        synchronized(waiting) { waiting.remove(id) }?.cancel()
        dao.dropAllOf(id)
    }

    companion object {
        /** Strokes, not words: a handwritten line is about twenty to forty. */
        const val ON_A_PAGE = 20
        const val IN_ALL = 60
        const val PAGES = 4
        private const val ENOUGH = 12
        const val A_MONTH = 30
        private const val REST = 2 * 60_000L
        private const val PAUSE = 60 * 60_000L
        // A little less, so that a lecture at the same hour every day counts as a new day.
        private const val A_DAY = 20 * 60 * 60_000L
    }
}
