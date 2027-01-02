package io.github.pwpp08.notes.cards

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.words.tr
import kotlin.random.Random

/** One question that was answered, for undoing it and for the list at the end. */
data class Step(
    val question: Question,
    /** For each card of the question, whether it was known. */
    val known: Map<String, Boolean>,
    /** What was answered, or null when it was given up or known only to the person. */
    val said: String?,
    /** Right, but for the spelling. */
    val almost: Boolean = false,
    val reviews: List<Review> = emptyList(),
) {
    val right get() = known.values.all { it }
}

/**
 * Goes through a fixed list of cards, asking each in the chosen way. It sits on top of the
 * review and changes nothing about it: a card that is due today gets a grade as from a review,
 * any other is only practice.
 *
 * What is under way lives here and not on the screen, so it survives leaving the screen and
 * changing how cards are asked. A practice [test] tells nothing until its end.
 */
internal class Quiz(
    private val store: CardStore,
    private val settings: Settings,
    val deckId: String?,
    val test: Boolean,
    cards: List<Card>,
    private val seed: Long = Random.nextLong(),
    private val now: () -> Long = System::currentTimeMillis,
    /** Subdecks of [deckId] that were not picked. */
    val without: Set<String> = emptySet(),
) {
    var queue by mutableStateOf(cards.map { it.id })
        private set
    var steps by mutableStateOf<List<Step>>(emptyList())
        private set

    /** The question that is up, or null at the end. */
    var question by mutableStateOf<Question?>(null)
        private set

    /** Set between answering and going on. Until then nothing on the screen may give the answer away. */
    var outcome by mutableStateOf<Step?>(null)
        private set

    /** The answer being given. */
    val typed = TextFieldState()
    var order by mutableStateOf<List<Int>>(emptyList())
    var joined by mutableStateOf<Map<Int, Int>>(emptyMap())
    var held by mutableStateOf<Int?>(null)

    /** A flashcard that was turned over, or options that were asked for. */
    var opened by mutableStateOf(false)
    var scroll = ScrollState(0)
        private set

    /** The number of answers at which the last word on how it is going was closed. */
    var read by mutableIntStateOf(0)

    val total get() = queue.size
    val done get() = steps.sumOf { it.known.size }
    val known get() = steps.sumOf { step -> step.known.values.count { it } }
    val finished get() = question == null && outcome == null

    /** How it is going, every so many cards. A line that waits for nobody. */
    val pause: Int?
        get() {
            val every = settings.quizPause
            if (test || every == 0 || outcome != null || question == null || done == 0 || read == done) return null
            // A matching question can step over the round number.
            val before = done - steps.last().known.size
            return if (done / every > before / every) done else null
        }

    private fun cardsAhead(study: Study): List<Card> {
        val answered = steps.flatMapTo(HashSet()) { it.known.keys }
        return queue.filter { it !in answered }.mapNotNull(study::card)
    }

    /** Takes in what changed about the cards, the mode or the settings. Neither the place in the list nor an answer that is in changes. */
    fun follow(study: Study) {
        val answered = steps.flatMapTo(HashSet()) { it.known.keys }
        val left = queue.filter { it in answered || study.card(it)?.let { card -> !card.paused && study.covers(deckId, card.deckId, without) } == true }
        if (left != queue) queue = left
        if (outcome != null) return
        val ahead = cardsAhead(study)
        val next = ahead.firstOrNull()?.let { card ->
            store.maker.make(settings.quizMode, settings.quizTypes.all, card, ahead.drop(1), study.cardsIn(card.deckId), seed)
        }
        // A star is no reason to begin a question anew.
        if (next?.bare() == question?.bare()) question = next else show(next)
    }

    private fun Question.bare(): Question {
        fun List<Card>.bare() = map { it.copy(starredAt = null, changedAt = 0) }
        return when (this) {
            is Question.Recall -> copy(cards.bare())
            is Question.Typed -> copy(cards.bare())
            is Question.Choice -> copy(cards.bare())
            is Question.TrueFalse -> copy(cards.bare())
            is Question.Order -> copy(cards.bare())
            is Question.Match -> copy(cards.bare())
        }
    }

    private fun show(next: Question?) {
        question = next
        outcome = null
        typed.clearText()
        order = emptyList()
        joined = emptyMap()
        held = null
        opened = false
        scroll = ScrollState(0)
    }

    val hidesOptions get() = !test && settings.hideOptions && !opened && (question is Question.Choice)

    /** Whether an answer to [card] now is a review. */
    fun counts(card: Card) = !test && store.study.value?.waiting(deckId, now(), without)?.contains(card.id) == true

    fun recall(knew: Boolean): Unit = answer(mapOf((question ?: return).card.id to knew), null) { if (it) Grade.Good else Grade.Again }

    fun recall(grade: Grade): Unit = answer(mapOf((question ?: return).card.id to (grade != Grade.Again)), null) { grade }

    fun type() {
        val q = question as? Question.Typed ?: return
        val said = typed.text.toString().trim()
        val study = store.study.value ?: return
        val others = study.cardsIn(q.card.deckId).filter { it.id != q.card.id }.mapNotNull { store.maker.facts(it).target?.text }
        val judged = judge(said, q.answer, settings.spellingSlips.takeIf { settings.allowSpellingMistakes }, others)
        answer(mapOf(q.card.id to (judged != Judged.Wrong)), said, judged == Judged.Almost)
    }

    fun choose(option: Int) {
        val q = question as? Question.Choice ?: return
        answer(mapOf(q.card.id to (option == q.answer)), q.options[option], grade = ::recognised)
    }

    fun say(truth: Boolean) {
        val q = question as? Question.TrueFalse ?: return
        answer(mapOf(q.card.id to (truth == q.answer)), if (truth) tr("True") else tr("False"), grade = ::recognised)
    }

    fun sort() {
        val q = question as? Question.Order ?: return
        if (order.size < q.answer.size) return
        answer(mapOf(q.card.id to (order == q.answer.indices.toList())), order.joinToString("\n") { q.answer[it] })
    }

    fun match() {
        val q = question as? Question.Match ?: return
        if (joined.size < q.left.size) return
        val right = q.left.indices.map { joined[it] == q.answer[it] }
        val known = if (q.cards.size == 1) mapOf(q.card.id to right.all { it }) else q.cards.mapIndexed { i, card -> card.id to right[i] }.toMap()
        answer(known, q.left.indices.joinToString("\n") { "${q.left[it]} \u2192 ${q.right[joined.getValue(it)]}" })
    }

    fun giveUp(): Unit = answer((question ?: return).cards.associate { it.id to false }, null)

    /** Picking the right one out of a few is easier than knowing it, so the card comes back sooner. */
    private fun recognised(right: Boolean) = if (right) Grade.Hard else Grade.Again

    private fun answer(known: Map<String, Boolean>, said: String?, almost: Boolean = false, grade: (Boolean) -> Grade = { if (it) Grade.Good else Grade.Again }) {
        val q = question ?: return
        if (outcome != null) return
        val reviews = q.cards.filter(::counts).map { store.grade(it, grade(known.getValue(it.id))) }
        val step = Step(q, known, said, almost, reviews)
        steps = steps + step
        if (test || q is Question.Recall) next() else {
            outcome = step
            // The answer comes in below what was asked, at the size of the whole page again.
            held = null
        }
    }

    /** For an answer that means the same and was not recognised. */
    fun wasRight() {
        val step = outcome ?: return
        step.reviews.forEach(store::takeBack)
        val known = step.known.mapValues { true }
        val better = step.copy(known = known, reviews = step.reviews.mapNotNull { old -> store.study.value?.card(old.cardId)?.let { store.grade(it, Grade.Good) } })
        steps = steps.dropLast(1) + better
        outcome = better
    }

    fun next() {
        outcome = null
        show(null)
        store.study.value?.let(::follow)
    }

    /** Takes back the last answer, with its grades, and asks again. */
    fun undo() {
        val last = steps.lastOrNull() ?: return
        last.reviews.forEach(store::takeBack)
        steps = steps.dropLast(1)
        next()
    }
}
