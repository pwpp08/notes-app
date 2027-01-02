package io.github.pwpp08.notes.cards

import io.github.pwpp08.notes.words.byName
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

/** What is left to do today. */
data class Todo(val due: Int, val new: Int) {
    val total get() = due + new
    operator fun plus(other: Todo) = Todo(due + other.due, new + other.new)
}

/** How many cards were never seen, are being learned, and are known. */
data class Progress(val new: Int, val learning: Int, val known: Int) {
    val total get() = new + learning + known
}

/** Which cards of a deck to go through. */
enum class Scope(private val said: String) {
    Due(english("Due")), All(english("All")), Starred(english("Starred"));
    val label get() = tr(said)
}

/** All decks at one moment, and the rules for what comes next. */
class Study private constructor(
    val decks: List<Deck>,
    private val cards: Map<String, Card>,
    private val reviews: Map<String, List<Review>>,
    private val schedules: Map<String, Schedule>,
    /** Reviews on each day that had any. */
    private val perDay: Map<Long, Int>,
    private val days: StudyDays,
) {
    private val fsrs = Fsrs(days)
    private val byDeck = cards.values.groupBy { it.deckId }.mapValues { (_, all) -> all.sortedWith(compareBy({ it.createdAt }, { it.id })) }
    private val byId = decks.associateBy { it.id }
    private val children = decks.filter { it.parentId != null && it.parentId in byId }.groupBy { it.parentId!! }

    /** Decks that are inside no other one. */
    val roots get() = decks.filter { parent(it.id) == null }

    fun deck(id: String) = byId[id]
    fun childrenOf(deckId: String): List<Deck> = children[deckId].orEmpty()

    /** The deck around this one, or null. */
    fun parent(deckId: String): Deck? = byId[deckId]?.parentId?.let(byId::get)

    /** The deck and those around it, from the outermost in. */
    fun chain(deckId: String): List<Deck> = generateSequence(deck(deckId)) { parent(it.id) }.toList().asReversed()

    /** The names of [chain], as "Biology / Cells". */
    fun path(deckId: String) = chain(deckId).joinToString(" / ") { it.name }

    /** The deck and every deck inside it, outer ones first. */
    fun subtree(deckId: String): List<String> = listOf(deckId) + childrenOf(deckId).flatMap { subtree(it.id) }

    /** The cards of the deck and of its subdecks. */
    fun cardsUnder(deckId: String): List<Card> = subtree(deckId).flatMap(::cardsIn)
    fun card(id: String) = cards[id]
    fun cardsIn(deckId: String): List<Card> = byDeck[deckId].orEmpty()
    fun schedule(cardId: String) = schedules[cardId]
    fun reviewsOf(cardId: String) = reviews[cardId].orEmpty()

    /** When the card would be back after each grade. */
    fun preview(cardId: String, now: Long): Map<Grade, Schedule> =
        Grade.entries.associateWith { fsrs.after(cardId, schedules[cardId], it, now) }

    /**
     * Cards for today in the order to show them, before minute-long waits are looked at. Of one
     * deck with its subdecks, or of all, leaving out the decks in [without].
     */
    private inner class Queue(deckId: String?, without: Set<String>, now: Long) {
        val learning: List<Card>
        val due: List<Card>
        val new: List<Card>

        init {
            val today = days.of(now)
            val top = if (deckId == null) roots.map { it.id } else listOf(deckId)
            val active = top.flatMap(::subtree).filter { it !in without }.flatMap(::cardsIn).filter { !it.paused }
            val (learning, later) = active.filter { it.id in schedules }.partition { schedules.getValue(it.id).stage != Stage.Review }
            this.learning = learning.sortedBy { schedules.getValue(it.id).due }
            due = later.filter { schedules.getValue(it.id).due <= now }.sortedBy { schedules.getValue(it.id).due }

            fun met(id: String) = cardsIn(id).count { c -> reviews[c.id]?.firstOrNull()?.let { days.of(it.reviewedAt) == today } == true }
            // Each deck has its own number of new cards a day, and one with subdecks holds them all to its own.
            fun fresh(id: String): List<Card> {
                val limit = deck(id)?.newPerDay ?: 0
                val own = if (id in without) emptyList() else cardsIn(id).filter { !it.paused && it.id !in schedules }.take((limit - met(id)).coerceAtLeast(0))
                if (childrenOf(id).isEmpty()) return own
                val all = own + childrenOf(id).flatMap { fresh(it.id) }
                return all.take((limit - subtree(id).sumOf(::met)).coerceAtLeast(0))
            }
            new = top.flatMap(::fresh)
        }

        val ids get() = (learning + due + new).map { it.id }
    }

    private fun queue(deckId: String?, now: Long, without: Set<String> = emptySet()) = Queue(deckId, without, now)

    /** For one deck with its subdecks, or for all of them. */
    fun todo(deckId: String?, now: Long) = queue(deckId, now).let { Todo(it.learning.size + it.due.size, it.new.size) }

    fun waiting(deckId: String?, now: Long, without: Set<String> = emptySet()): Set<String> = queue(deckId, now, without).ids.toSet()

    /** Whether a card of [cardDeck] belongs to a look at [deckId] (null for all) that leaves out [without]. */
    fun covers(deckId: String?, cardDeck: String, without: Set<String> = emptySet()) =
        cardDeck !in without && (deckId == null || chain(cardDeck).any { it.id == deckId })

    /**
     * The cards that [scope] covers, without paused ones: what is due in the order of a review, the
     * rest in the order they were made. [without] are decks that were left out.
     */
    fun inScope(deckId: String?, scope: Scope, now: Long, without: Set<String> = emptySet()): List<Card> {
        if (scope == Scope.Due) return waiting(deckId, now, without).mapNotNull(::card)
        val all = if (deckId == null) decks.flatMap { cardsIn(it.id) } else cardsUnder(deckId)
        return all.filter { it.deckId !in without && !it.paused && (scope == Scope.All || it.starredAt != null) }
    }

    /** How far the cards of a deck and its subdecks (null for all) are: never seen, being learned, and known. */
    fun progress(deckId: String?): Progress {
        val stages = (if (deckId == null) decks.flatMap { cardsIn(it.id) } else cardsUnder(deckId)).map { schedules[it.id]?.stage }
        val known = stages.count { it == Stage.Review }
        val new = stages.count { it == null }
        return Progress(new, stages.size - new - known, known)
    }

    /** The card to show now, or null when today's work is done. */
    fun next(deckId: String?, now: Long): Card? {
        val q = queue(deckId, now)
        fun ready(ahead: Long) = q.learning.firstOrNull { schedules.getValue(it.id).due <= now + ahead }
        ready(0)?.let { return it }
        if (q.due.isNotEmpty() && q.new.isNotEmpty()) {
            // New cards are spread evenly between the ones that are due.
            val every = (q.due.size + q.new.size) / q.new.size
            return if ((perDay[days.of(now)] ?: 0) % maxOf(every, 2) == 1) q.new.first() else q.due.first()
        }
        // With nothing else left, there is no point in waiting out the last minutes.
        return q.due.firstOrNull() ?: q.new.firstOrNull() ?: ready(20 * 60_000)
    }

    /** Days in a row with a review. Today still counts as open, so it can only add. */
    fun streak(now: Long): Int {
        val today = days.of(now)
        val last = if (today in perDay) today else today - 1
        return generateSequence(last) { it - 1 }.takeWhile { it in perDay }.count()
    }

    /** Of the cards that came back on a later day in the last 30, how many in a hundred were still known. Null when none did. */
    fun retention(now: Long): Int? {
        val from = days.of(now) - 30
        val back = reviews.values.flatMap { all ->
            // Only the first time on a day says whether it was remembered since the last one.
            all.distinctBy { days.of(it.reviewedAt) }.drop(1).filter { days.of(it.reviewedAt) > from }
        }
        return if (back.isEmpty()) null else back.count { it.grade != Grade.Again } * 100 / back.size
    }

    fun reviewsOn(day: Long) = perDay[day] ?: 0
    fun today(now: Long) = days.of(now)

    fun plus(review: Review): Study {
        val all = (reviewsOf(review.cardId).filter { it.id != review.id } + review).sortedWith(order)
        return changed(review.cardId, all, days.of(review.reviewedAt), if (reviewsOf(review.cardId).any { it.id == review.id }) 0 else 1)
    }

    fun minus(review: Review): Study {
        if (reviewsOf(review.cardId).none { it.id == review.id }) return this
        return changed(review.cardId, reviewsOf(review.cardId).filter { it.id != review.id }, days.of(review.reviewedAt), -1)
    }

    private fun changed(cardId: String, all: List<Review>, day: Long, by: Int): Study {
        val schedule = if (cardId in cards) fsrs.replay(cardId, all) else null
        val count = (perDay[day] ?: 0) + by
        return Study(
            decks, cards,
            if (all.isEmpty()) reviews - cardId else reviews + (cardId to all),
            if (schedule == null) schedules - cardId else schedules + (cardId to schedule),
            if (count == 0) perDay - day else perDay + (day to count),
            days,
        )
    }

    companion object {
        private val order = compareBy<Review>({ it.reviewedAt }, { it.id })

        /**
         * Every deck after the one it is in, neighbours by name. Two tablets can each put one deck
         * into the other; decks that go round in a circle like that are shown as decks of their own.
         */
        private fun inOrder(all: List<Deck>): List<Deck> {
            val byId = all.associateBy { it.id }
            fun circles(deck: Deck): Boolean {
                val seen = HashSet<String>()
                var at: Deck? = deck
                while (at != null) {
                    if (!seen.add(at.id)) return at.id == deck.id
                    at = at.parentId?.let(byId::get)
                }
                return false
            }
            val sound = all.map { if (circles(it)) it.copy(parentId = null) else it }
            val named = compareBy<Deck, String>(byName()) { it.name }.thenBy { it.id }
            val inside = sound.groupBy { it.parentId?.takeIf(byId::containsKey) }
            fun under(parent: String?): List<Deck> = inside[parent].orEmpty().sortedWith(named).flatMap { listOf(it) + under(it.id) }
            return under(null)
        }

        fun of(decks: List<Deck>, cards: List<Card>, reviews: List<Review>, days: StudyDays): Study {
            val fsrs = Fsrs(days)
            val byId = cards.associateBy { it.id }
            val byCard = reviews.sortedWith(order).groupBy { it.cardId }
            return Study(
                inOrder(decks),
                byId, byCard,
                buildMap { for ((id, all) in byCard) if (id in byId) put(id, fsrs.replay(id, all)!!) },
                reviews.groupingBy { days.of(it.reviewedAt) }.eachCount(),
                days,
            )
        }
    }
}
