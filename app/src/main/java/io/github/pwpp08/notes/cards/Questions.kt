package io.github.pwpp08.notes.cards

import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** How a card can be asked. [Mixed] takes turns between the others. */
enum class QuizMode(private val said: String) {
    Flashcards(english("Flashcards")), Choice(english("Multiple choice")), TrueFalse(english("True or false")), Typing(english("Typing")),
    Ordering(english("Ordering")), Matching(english("Matching pairs")), Mixed(english("Mixed"));
    val label get() = tr(said)

    /** Only cards that fit are asked in these. In the others, a card that does not fit is an ordinary flashcard. */
    val picky get() = this == Ordering || this == Matching

    companion object {
        val types = entries - Mixed
    }
}

/** One question. What gives the answer away is only in the fields named for it, and nothing shows those before an answer is in. */
sealed interface Question {
    /** More than one when cards are matched with each other. */
    val cards: List<Card>
    val card get() = cards.first()

    data class Recall(override val cards: List<Card>) : Question
    data class Typed(override val cards: List<Card>, val answer: String) : Question
    data class Choice(override val cards: List<Card>, val options: List<String>, val answer: Int) : Question
    data class TrueFalse(override val cards: List<Card>, val claim: String, val answer: Boolean, val right: String) : Question

    /** [shown] is the order to begin with, as places in [answer]. */
    data class Order(override val cards: List<Card>, val answer: List<String>, val shown: List<Int>) : Question

    /** The partner of `left[i]` is `right[answer[i]]`. Pairs are the lines of one card, or one card each. */
    data class Match(override val cards: List<Card>, val left: List<String>, val right: List<String>, val answer: List<Int>) : Question
}

private enum class Shape { Number, Year, Date, Formula, List, Words, Sentence }

private enum class Asks { Who, When, Where, HowMany, Why, How, What }

private val asking = mapOf(
    Asks.Who to "who whom whose ki kik kit kiket kinek kié",
    Asks.When to "when mikor meddig mióta",
    Asks.Where to "where hol hova hová honnan merre",
    Asks.Why to "why miért",
    Asks.HowMany to "hány hányan mennyi mekkora hányszor",
    Asks.How to "how hogyan hogy miként",
    Asks.What to "what which mi mik mit miket milyen melyik melyek melyiket mely minek",
).flatMap { (asks, words) -> words.split(' ').map { plain(it) to asks } }.toMap()

private val months = ("january february march april may june july august september october november december " +
    "januar februar marcius aprilis majus junius julius augusztus szeptember oktober november december").split(' ').toSet()

/** Answers that would stand out among real ones, or be right for anything. */
private val hollow = ("yes|no|true|false|both|neither|none|all|other|unknown|maybe|it depends|many|few|none of the above|all of the above|" +
    "igen|nem|igaz|hamis|mindketto|egyik sem|mindegyik|egyeb|talan|sok|keves").split('|').toSet()

/** What has to be known of a card to ask it in other ways, worked out once. */
class Facts internal constructor(val card: Card) {
    internal val target = targetOf(card)
    private val text = target?.text.orEmpty()
    internal val answer = plain(text)
    internal val question = plain(card.front)
    private val words = answer.split(' ').filter { it.isNotEmpty() }
    internal val wordSet = words.toSet()
    private val asked = question.split(' ')

    /** The front already says it, so there would be nothing to find out. */
    internal val given = holds(question, answer)
    internal val oneLine = target != null && '\n' !in text
    internal val formula = '$' in card.front || '$' in text

    private val asks: Asks? = asked.firstNotNullOfOrNull { asking[it] }?.let {
        if (it == Asks.How && asked.zipWithNext().any { (a, b) -> a == "how" && (b == "many" || b == "much") }) Asks.HowMany else it
    }
    private val topics = asked.filter { it.length >= 4 && it !in asking }.map { it.take(5) }.toSet()
    private val number = Regex("^[<>=]*(-?\\d+(?:\\.\\d+)?)").find(answer)?.groupValues?.get(1)?.toDoubleOrNull()
    private val unit = words.map { it.replace(Regex("[\\d.<>=/-]+"), "") }.filter { it.isNotEmpty() }
    private val shape = when {
        '$' in text -> Shape.Formula
        '\n' in text || Regex(";|,(?!\\d)").containsMatchIn(text) -> Shape.List
        answer.any { it.isDigit() } && words.any { it in months } -> Shape.Date
        Regex("1\\d{3}|20\\d{2}").matches(answer) -> Shape.Year
        number != null && words.size <= 4 -> Shape.Number
        words.size > 8 -> Shape.Sentence
        else -> Shape.Words
    }

    /** The wrong options written for this card, without any that is right after all. */
    internal val written: List<String> = card.wrong.orEmpty().lines().map { unmarked(it) }
        .filter { it.isNotEmpty() && plain(it) != answer }.distinctBy { plain(it) }

    internal val canType = oneLine && !formula && !given && text.length <= 60 && words.size in 1..8
    internal val canChoose = target != null && !given && answer.isNotEmpty() && answer !in hollow && text.length <= 200 && text.lines().size <= 4
    internal val canPair = oneLine && !formula && !given && card.frontPicture == null && target!!.whole && answer !in hollow && text.length <= 60 &&
        card.front.isNotBlank() && card.front.length <= 90
    internal val steps: List<String>? = stepsOf(card)
    internal val pairs: List<Pair<String, String>>? = pairsOf(card)

    /**
     * Whether the answer of [other] could be taken for this one's: the same kind of thing, about as long,
     * asked for in the same way, wrong for certain and not giving itself away.
     */
    internal fun couldBe(other: Facts): Boolean {
        if (other.card.id == card.id || !other.canChoose || other.shape != shape || other.question == question) return false
        if ((asks ?: Asks.What) != (other.asks ?: Asks.What)) return false
        // A list of plain words has no question to compare, so there the whole deck is one subject.
        if (asks != other.asks && !related(other)) return false
        if (shape == Shape.Number) {
            if (unit != other.unit) return false
            val (a, b) = Math.abs(number!!) to Math.abs(other.number!!)
            if (minOf(a, b) > 0 && maxOf(a, b) / minOf(a, b) > 100) return false
        }
        val (short, long) = listOf(text.length, other.text.length).sorted()
        if (shape != Shape.Number && long > short * 2 + 6) return false
        // It would stand out as the only one, or the only one not, that the question mentions.
        if (holds(question, other.answer)) return false
        return !same(other)
    }

    /** Whether both say about the same, so that either could be right. */
    internal fun same(other: Facts): Boolean {
        if (holds(answer, other.answer) || holds(other.answer, answer)) return true
        val shared = wordSet.intersect(other.wordSet).size
        return shape != Shape.Number && shared * 5 >= wordSet.union(other.wordSet).size * 3
    }

    internal fun related(other: Facts) = topics.any { it in other.topics }
    internal fun closeness(other: Facts) = topics.count { it in other.topics } * 2 + if (asks == other.asks) 1 else 0
    internal fun sameShape(other: Facts) = shape == other.shape
}

private val numbered = Regex("""^(\d{1,2})[.)]\s+(.+)$""")

/** The lines of a numbered list, or the links of a chain with arrows, exactly as written. Null for anything else on the back. */
internal fun stepsOf(card: Card): List<String>? {
    if (card.backPicture != null) return null
    val lines = unmarked(card.back).lines().map { it.trim() }.filter { it.isNotEmpty() }
    val steps = if (lines.size == 1) lines[0].split(Regex("\\s*(?:→|⇒|->)\\s*")) else {
        val read = lines.map { numbered.matchEntire(it) ?: return null }
        if (read.map { it.groupValues[1].toInt() } != (1..read.size).toList()) return null
        read.map { it.groupValues[2].trim() }
    }
    return steps.takeIf { it.size in 3..8 && it.all { step -> step.isNotBlank() && step.length <= 160 } && it.map { step -> plain(step) }.toSet().size == it.size }
}

private val separators = listOf(" → ", " = ", " – ", " — ", " - ", ": ")

/** The lines of a back that is nothing but pairs, all with the same sign between them. */
internal fun pairsOf(card: Card): List<Pair<String, String>>? {
    if (card.backPicture != null) return null
    val lines = unmarked(card.back).lines().map { it.trim().removePrefix("- ").removePrefix("• ") }.filter { it.isNotEmpty() }
    if (lines.size !in 3..6 || lines.any { numbered.matches(it) }) return null
    val sign = separators.find { s -> lines.all { it.split(s).size == 2 } } ?: return null
    val pairs = lines.map { line -> line.split(sign).let { it[0].trim() to it[1].trim() } }
    val sound = pairs.all { (a, b) -> a.any { it.isLetterOrDigit() } && b.any { it.isLetterOrDigit() } && maxOf(a.length, b.length) <= 90 && '$' !in a + b }
    return pairs.takeIf { sound && it.map { p -> plain(p.first) }.toSet().size == it.size && it.map { p -> plain(p.second) }.toSet().size == it.size }
}

/**
 * Makes questions out of cards. A card is only asked in a way that it has everything for; with
 * anything missing it is an ordinary flashcard, never a question with holes.
 */
class QuestionMaker {
    private val facts = ConcurrentHashMap<String, Facts>()

    fun facts(card: Card): Facts = facts[card.id]?.takeIf { it.card == card } ?: Facts(card).also { facts[card.id] = it }

    /** The wrong options for a card, or fewer than [count] when no more are any good. Its own come first. */
    internal fun wrong(card: Card, siblings: List<Card>, count: Int, random: Random? = null): List<String> {
        val mine = facts(card)
        if (!mine.canChoose) return emptyList()
        val own = mine.written.filter { !holds(mine.question, plain(it)) }.let { if (random == null) it else it.shuffled(random) }.take(count)
        if (own.size == count) return own
        val chosen = own.mapTo(HashSet()) { plain(it) }
        val taken = mutableListOf<Facts>()
        val fits = siblings.asSequence().map(::facts).filter { mine.couldBe(it) }
        for (other in if (random == null) fits else fits.toList().shuffled(random).sortedByDescending { mine.closeness(it) }.asSequence()) {
            if (own.size + taken.size == count) break
            // Two that say the same would rule each other out.
            if (plain(other.target!!.text) in chosen || taken.any { it.same(other) }) continue
            taken += other
        }
        return own + taken.map { it.target!!.text }
    }

    /** Whether [card] can be asked as [type]. [siblings] are the cards of its deck. */
    fun fits(type: QuizMode, card: Card, siblings: List<Card>): Boolean {
        val mine = facts(card)
        return when (type) {
            QuizMode.Flashcards, QuizMode.Mixed -> true
            QuizMode.Typing -> mine.canType
            QuizMode.Choice -> wrong(card, siblings, OPTIONS - 1).size == OPTIONS - 1
            QuizMode.TrueFalse -> wrong(card, siblings, 1).isNotEmpty()
            QuizMode.Ordering -> mine.steps != null
            QuizMode.Matching -> mine.pairs != null || group(card, siblings) != null
        }
    }

    /** [card] with some of [others] that go into one matching question with it. */
    private fun group(card: Card, others: List<Card>): List<Card>? {
        val mine = facts(card)
        if (!mine.canPair) return null
        val chosen = mutableListOf(mine)
        val fit = others.asSequence().filter { it.id != card.id && it.deckId == card.deckId }.map(::facts).filter { it.canPair && it.pairs == null && it.steps == null }
        for (alike in listOf(true, false)) for (other in fit) {
            if (chosen.size == PAIRS) break
            if (mine.sameShape(other) != alike) continue
            // Each answer belongs to one question only, and no question names an answer.
            if (chosen.none { it.card.id == other.card.id || it.question == other.question || it.same(other) || holds(it.question, other.answer) || holds(other.question, it.answer) }) chosen += other
        }
        return if (chosen.size >= 3) chosen.map { it.card } else null
    }

    /**
     * The question for [card]. The same [seed] gives the same question again.
     * [ahead] are the cards still to come, which one matching question can take along.
     */
    fun make(mode: QuizMode, types: Set<QuizMode>, card: Card, ahead: List<Card>, siblings: List<Card>, seed: Long): Question {
        val random = Random(seed * 31 + card.id.hashCode())
        val type = if (mode != QuizMode.Mixed) mode else {
            val fit = QuizMode.types.filter { it in types && if (it == QuizMode.Matching) facts(card).pairs != null || group(card, ahead) != null else fits(it, card, siblings) }
            // Few cards are lists or pairs, so those that are get asked as such.
            fit.find { it == QuizMode.Ordering || it == QuizMode.Matching && facts(card).pairs != null } ?: fit.randomOrNull(random)
        }
        return when (type) {
            QuizMode.Typing -> typed(card)
            QuizMode.Choice -> choice(card, siblings, random)
            QuizMode.TrueFalse -> trueFalse(card, siblings, random)
            QuizMode.Ordering -> order(card, random)
            QuizMode.Matching -> match(card, ahead, random)
            else -> null
        } ?: Question.Recall(listOf(card))
    }

    private fun typed(card: Card) = facts(card).takeIf { it.canType }?.let { Question.Typed(listOf(card), it.target!!.text) }

    private fun choice(card: Card, siblings: List<Card>, random: Random): Question? {
        val wrong = wrong(card, siblings, OPTIONS - 1, random)
        if (wrong.size < OPTIONS - 1) return null
        val right = facts(card).target!!.text
        val options = (wrong + right).shuffled(random)
        return Question.Choice(listOf(card), alike(options), options.indexOf(right))
    }

    private fun trueFalse(card: Card, siblings: List<Card>, random: Random): Question? {
        // Without a wrong answer to show, every statement would be true.
        val wrong = wrong(card, siblings, 1, random).firstOrNull() ?: return null
        val truth = random.nextBoolean()
        val (claim, right) = alike(listOf(if (truth) facts(card).target!!.text else wrong, facts(card).target!!.text))
        return Question.TrueFalse(listOf(card), claim, truth, right)
    }

    private fun order(card: Card, random: Random): Question? {
        val steps = facts(card).steps ?: return null
        val right = steps.indices.toList()
        val shown = generateSequence { right.shuffled(random) }.first { it != right }
        return Question.Order(listOf(card), steps, shown)
    }

    private fun match(card: Card, ahead: List<Card>, random: Random): Question? {
        val own = facts(card).pairs
        val cards = if (own != null) listOf(card) else group(card, ahead) ?: return null
        val pairs = own ?: alike(cards.map { facts(it).target!!.text }).let { right -> cards.mapIndexed { i, c -> unmarked(c.front) to right[i] } }
        val places = generateSequence { pairs.indices.shuffled(random) }.first { it != pairs.indices.toList() }
        return Question.Match(cards, pairs.map { it.first }, places.map { pairs[it].second }, pairs.indices.map { places.indexOf(it) })
    }

    companion object {
        const val OPTIONS = 4
        private const val PAIRS = 4

        /** A capital or a full stop that only one of them has would tell it apart. */
        internal fun alike(options: List<String>) = options.map { option ->
            val text = if ('\n' in option) option else option.trimEnd('.', ' ')
            val word = text.takeWhile { !it.isWhitespace() }
            if (word.length > 1 && word.all { it.isLetter() && it.isLowerCase() || it == '-' }) text.replaceFirstChar { it.uppercaseChar() } else text
        }
    }
}
