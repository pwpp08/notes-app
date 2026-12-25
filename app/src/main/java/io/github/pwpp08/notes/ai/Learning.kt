package io.github.pwpp08.notes.ai

import androidx.compose.runtime.snapshotFlow
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import io.github.pwpp08.notes.cards.CardStore
import io.github.pwpp08.notes.cards.Grade
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** What a flashcard asks for, by the names the server gives them. */
enum class CardKind(private val said: String) {
    Definition(english("definitions")), Formula(english("formulas")), Step(english("the steps of a method")), Example(english("worked examples")), Reason(english("reasons why something holds"));
    val many get() = tr(said)

    companion object {
        fun of(name: String?) = entries.find { it.name.equals(name, ignoreCase = true) }
    }
}

enum class Verdict { Waiting, Kept, Dropped }

/** A flashcard the tutor made. Once decided on it stays, as what somebody's taste is read from. */
@Entity(tableName = "suggestions", indices = [Index("docId")])
data class Suggestion(
    @PrimaryKey val id: String,
    val docId: String,
    val front: String,
    val back: String,
    val kind: CardKind?,
    val verdict: Verdict = Verdict.Waiting,
    /** The card it became. */
    val cardId: String? = null,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/**
 * A line about how somebody studies. Most are worked out anew each time and have no row. A row
 * holds what the person did about one: other words, or no more of it. Lines of their own have
 * only a row. The one called [Learning.ALL] switches everything off and says when it was last erased.
 */
@Entity(tableName = "habits")
data class HabitRow(
    @PrimaryKey val id: String,
    val text: String? = null,
    val hidden: Boolean = false,
    val erasedAt: Long = 0,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/** Something that was asked, without its words and picture. */
data class Asked(val chatId: String, val action: Action?, val createdAt: Long)

@Dao
interface LearningDao {
    @Query("SELECT chatId, `action`, createdAt FROM chat_messages WHERE mine = 1 ORDER BY createdAt, id") fun asked(): Flow<List<Asked>>
    @Query("SELECT * FROM suggestions ORDER BY createdAt, id") fun suggestions(): Flow<List<Suggestion>>
    @Upsert suspend fun putSuggestions(rows: List<Suggestion>)
    @Query("DELETE FROM suggestions WHERE docId = :docId") suspend fun dropSuggestionsOf(docId: String)
    @Query("DELETE FROM suggestions WHERE verdict != 'Waiting'") suspend fun dropDecided()

    @Query("SELECT * FROM habits ORDER BY createdAt, id") fun habits(): Flow<List<HabitRow>>
    @Upsert suspend fun putHabit(row: HabitRow)
    @Query("DELETE FROM habits WHERE id = :id") suspend fun dropHabit(id: String)
    @Query("DELETE FROM habits") suspend fun dropHabits()

    @Query("SELECT * FROM auto_cards") fun autoCards(): Flow<List<AutoCardsRow>>
    @Query("SELECT * FROM auto_cards WHERE id = :docId") suspend fun autoCardsOf(docId: String): AutoCardsRow?
    @Upsert suspend fun putAutoCards(row: AutoCardsRow)
    @Query("DELETE FROM auto_cards WHERE id = :docId") suspend fun dropAutoCards(docId: String)

    @Transaction
    suspend fun erase(all: HabitRow) {
        dropDecided()
        dropHabits()
        putHabit(all)
    }

    /** For a document that is deleted for good. */
    @Transaction
    suspend fun dropAllOf(docId: String) {
        dropSuggestionsOf(docId)
        dropAutoCards(docId)
    }
}

/** One line of what was learned. */
data class Habit(val id: String, val text: String, val own: Boolean = false)

/** What can be said about how somebody studies. Says nothing until there is enough to go by. */
fun habitsFrom(asked: List<Asked>, suggestions: List<Suggestion>, grades: Map<String, List<Grade>>): List<Habit> = buildList {
    val circled = asked.filter { it.action != null }
    val favourite = circled.groupingBy { it.action!! }.eachCount().maxByOrNull { it.value }
    if (favourite != null && circled.size >= 10 && favourite.value * 2 >= circled.size) {
        add(Habit("action", tr("You mostly ask for {0} when you circle something.", favourite.key.label)))
    }
    // A question typed right after an answer means the answer left something open.
    val after = asked.groupBy { it.chatId }.values.flatMap { chat -> chat.mapIndexedNotNull { i, a -> a.action?.let { it to (chat.getOrNull(i + 1)?.let { next -> next.action == null } ?: false) } } }
        .groupBy({ it.first }, { it.second })
    for (action in Action.entries) {
        val more = after[action].orEmpty()
        if (more.size >= 8 && more.count { it } * 2 >= more.size) {
            add(Habit("more:${action.name}", tr("You often have another question after {0}, so a bit more detail there helps.", action.label)))
        }
    }

    val decided = suggestions.filter { it.verdict != Verdict.Waiting }
    for (kind in CardKind.entries) {
        val of = decided.filter { it.kind == kind }
        if (of.size < 6) continue
        val kept = of.count { it.verdict == Verdict.Kept } / of.size.toFloat()
        if (kept >= .8f) add(Habit("kind:${kind.name}", tr("You like flashcards about {0}.", kind.many)))
        if (kept <= .3f) add(Habit("kind:${kind.name}", tr("You drop most flashcards about {0}.", kind.many)))
    }
    val (kept, dropped) = decided.partition { it.verdict == Verdict.Kept }
    if (kept.size >= 8 && dropped.size >= 5) {
        val liked = middle(kept.map { words(it.back) })
        val not = middle(dropped.map { words(it.back) })
        if (liked * 1.5f <= not) add(Habit("length", tr("You prefer flashcards with short answers, about {0}.", counted(liked))))
        if (liked >= not * 1.5f) add(Habit("length", tr("You prefer flashcards with fuller answers, about {0}.", counted(liked))))
    }
    for (kind in CardKind.entries) {
        val given = suggestions.filter { it.kind == kind }.flatMap { grades[it.cardId].orEmpty() }
        if (given.size >= 15 && given.count { it == Grade.Again } * 3 >= given.size) {
            add(Habit("hard:${kind.name}", tr("You often forget flashcards about {0}, so smaller steps help there.", kind.many)))
        }
    }
}

private fun words(text: String) = text.split(Regex("\\s+")).count { it.isNotEmpty() }
private fun middle(of: List<Int>) = of.sorted()[of.size / 2].coerceAtLeast(1)
private fun counted(n: Int) = if (n == 1) tr("1 word") else tr("{0} words", n)

/** Learns how somebody studies from what they did anyway, and lets them see, change and erase it. */
class Learning(
    private val dao: LearningDao,
    cards: CardStore,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Learned(val on: Boolean = true, val habits: List<Habit> = emptyList())

    val suggestions: StateFlow<List<Suggestion>> = dao.suggestions().stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val found: Flow<Learned> = combine(
        dao.habits(), dao.asked(), dao.suggestions(), cards.study,
        // What was found is said anew in another language.
        snapshotFlow { Words.speech },
    ) { rows, asked, suggestions, study, _ ->
        val all = rows.find { it.id == ALL }
        val since = all?.erasedAt ?: 0
        val changed = rows.associateBy { it.id }
        val grades = suggestions.mapNotNull { it.cardId }.associateWith { id ->
            study?.reviewsOf(id).orEmpty().filter { it.reviewedAt > since }.map { it.grade }
        }
        val seen = habitsFrom(asked.filter { it.createdAt > since }, suggestions, grades).map { it.id to (changed[it.id]?.text ?: it.text) }
        Learned(
            on = all?.hidden != true,
            habits = seen.filter { (id) -> changed[id]?.hidden != true }.map { (id, text) -> Habit(id, text) } +
                rows.filter { it.id.startsWith(OWN) }.map { Habit(it.id, it.text.orEmpty(), own = true) },
        )
    }.flowOn(Dispatchers.Default)

    val learned: StateFlow<Learned> = found.stateIn(scope, SharingStarted.Eagerly, Learned())

    /** What the tutor is told, or null for nothing. Read afresh, so that nothing switched off a moment ago goes along. */
    suspend fun forTutor(): String? = found.first().takeIf { it.on }?.habits?.joinToString("\n") { "- ${it.text}" }
        // What the server takes.
        ?.take(2000)?.ifEmpty { null }

    private suspend fun row(id: String) = dao.habits().first().find { it.id == id } ?: HabitRow(id, createdAt = now())

    suspend fun switch(on: Boolean) = dao.putHabit(row(ALL).copy(hidden = !on, changedAt = now()))
    suspend fun change(habit: Habit, text: String) = dao.putHabit(row(habit.id).copy(text = text, changedAt = now()))
    suspend fun add(text: String) = dao.putHabit(HabitRow(OWN + newId(), text, createdAt = now()))
    suspend fun drop(habit: Habit) =
        if (habit.own) dao.dropHabit(habit.id) else dao.putHabit(row(habit.id).copy(hidden = true, changedAt = now()))

    /** Forgets everything, the person's own lines too. Flashcards and conversations stay. */
    suspend fun erase() = dao.erase(row(ALL).copy(erasedAt = now(), changedAt = now()))

    // Flashcards the tutor made

    suspend fun keep(suggestion: Suggestion, cardId: String) =
        dao.putSuggestions(listOf(suggestion.copy(verdict = Verdict.Kept, cardId = cardId, changedAt = now())))

    suspend fun drop(suggestions: List<Suggestion>) =
        dao.putSuggestions(suggestions.map { it.copy(verdict = Verdict.Dropped, changedAt = now()) })

    /** For cards that were asked for and chosen on the spot. */
    suspend fun decided(docId: String, kept: List<Pair<MadeCard, String>>, dropped: List<MadeCard>) = dao.putSuggestions(
        kept.map { (card, id) -> card.suggestion(docId).copy(verdict = Verdict.Kept, cardId = id) } +
            dropped.map { it.suggestion(docId).copy(verdict = Verdict.Dropped) },
    )

    private fun MadeCard.suggestion(docId: String) = Suggestion(newId(), docId, front, back, kind, createdAt = now())

    companion object {
        const val ALL = "all"
        private const val OWN = "own:"
    }
}
