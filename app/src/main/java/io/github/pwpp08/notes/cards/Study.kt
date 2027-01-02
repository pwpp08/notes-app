package io.github.pwpp08.notes.cards

import io.github.pwpp08.notes.words.byName
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

/** What is left to do today. */
data class Todo(val due: Int, val new: Int) {
    val total get() = due + new
    operator fun plus(other: Todo) = Todo(due + other.due, new + other.new)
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

    fun deck(id: String) = decks.find { it.id == id }
    fun card(id: String) = cards[id]
    fun cardsIn(deckId: String): List<Card> = byDeck[deckId].orEmpty()
    fun schedule(cardId: String) = schedules[cardId]
    fun reviewsOf(cardId: String) = reviews[cardId].orEmpty()

    /** When the card would be back after each grade. */
    fun preview(cardId: String, now: Long): Map<Grade, Schedule> =
        Grade.entries.associateWith { fsrs.after(cardId, schedules[cardId], it, now) }

    /** Cards for today in the order to show them, before minute-long waits are looked at. */
    private inner class Queue(deckIds: List<String>, now: Long) {
        val learning: List<Card>
        val due: List<Card>
        val new: List<Card>

        init {
            val today = days.of(now)
            val active = deckIds.flatMap(::cardsIn).filter { !it.paused }
            val (learning, later) = active.filter { it.id in schedules }.partition { schedules.getValue(it.id).stage != Stage.Review }
            this.learning = learning.sortedBy { schedules.getValue(it.id).due }
            due = later.filter { schedules.getValue(it.id).due <= now }.sortedBy { schedules.getValue(it.id).due }
            new = deckIds.flatMap { id ->
                val inDeck = cardsIn(id)
                val met = inDeck.count { c -> reviews[c.id]?.firstOrNull()?.let { days.of(it.reviewedAt) == today } == true }
                inDeck.filter { !it.paused && it.id !in schedules }.take(((deck(id)?.newPerDay ?: 0) - met).coerceAtLeast(0))
            }
        }

        val ids get() = (learning + due + new).map { it.id }
    }

    private fun queue(deckId: String?, now: Long) = Queue(if (deckId == null) decks.map { it.id } else listOf(deckId), now)

    /** For one deck, or for all of them. */
    fun todo(deckId: String?, now: Long) = queue(deckId, now).let { Todo(it.learning.size + it.due.size, it.new.size) }

    fun waiting(deckId: String?, now: Long): Set<String> = queue(deckId, now).ids.toSet()

    /** The cards that [scope] covers, without paused ones: what is due in the order of a review, the rest in the order they were made. */
    fun inScope(deckId: String?, scope: Scope, now: Long): List<Card> {
        if (scope == Scope.Due) return waiting(deckId, now).mapNotNull(::card)
        return (if (deckId == null) decks.flatMap { cardsIn(it.id) } else cardsIn(deckId)).filter { !it.paused && (scope == Scope.All || it.starredAt != null) }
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

        fun of(decks: List<Deck>, cards: List<Card>, reviews: List<Review>, days: StudyDays): Study {
            val fsrs = Fsrs(days)
            val byId = cards.associateBy { it.id }
            val byCard = reviews.sortedWith(order).groupBy { it.cardId }
            return Study(
                decks.sortedWith(compareBy(byName()) { it.name }),
                byId, byCard,
                buildMap { for ((id, all) in byCard) if (id in byId) put(id, fsrs.replay(id, all)!!) },
                reviews.groupingBy { days.of(it.reviewedAt) }.eachCount(),
                days,
            )
        }
    }
}
