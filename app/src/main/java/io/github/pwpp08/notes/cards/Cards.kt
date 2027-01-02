package io.github.pwpp08.notes.cards

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Entity(tableName = "decks")
data class Deck(
    @PrimaryKey val id: String,
    val name: String,
    val newPerDay: Int = 20,
    val createdAt: Long,
    val changedAt: Long = createdAt,
    /** The deck this one is a subdeck of, or null. [Study] takes one whose parent is gone for a deck of its own. */
    val parentId: String? = null,
)

/** Both sides are Markdown with LaTeX between dollar signs, and can have a picture under the text. */
@Entity(tableName = "cards", indices = [Index("deckId")])
data class Card(
    @PrimaryKey val id: String,
    val deckId: String,
    val front: String,
    val back: String,
    /** A file in the card pictures folder. Two cards can share one. */
    val frontPicture: String? = null,
    val backPicture: String? = null,
    /** Left out of reviews until it is resumed. */
    val paused: Boolean = false,
    /** New cards are shown in this order. */
    val createdAt: Long,
    val changedAt: Long = createdAt,
    /** When it was starred, or null. */
    val starredAt: Long? = null,
    /** Wrong options for multiple choice that somebody wrote, one on each line. Without them the quiz takes answers of other cards. */
    val wrong: String? = null,
)

/**
 * One grade given to one card. Everything else, from due dates to the streak, is worked out
 * from these rows, so reviews made on two tablets simply add up. They stay when their card
 * is deleted, because the work was done all the same.
 */
@Entity(tableName = "reviews", indices = [Index("cardId")])
data class Review(@PrimaryKey val id: String, val cardId: String, val grade: Grade, val reviewedAt: Long)

@Dao
interface CardDao {
    @Query("SELECT * FROM decks") fun decks(): Flow<List<Deck>>
    @Query("SELECT * FROM cards") fun cards(): Flow<List<Card>>
    @Query("SELECT * FROM reviews ORDER BY reviewedAt, id") fun reviews(): Flow<List<Review>>

    @Upsert suspend fun putDecks(rows: List<Deck>)
    @Upsert suspend fun putCards(rows: List<Card>)
    @Upsert suspend fun putReviews(rows: List<Review>)

    @Query("DELETE FROM decks WHERE id = :id") suspend fun dropDeck(id: String)
    @Query("DELETE FROM cards WHERE deckId = :deckId") suspend fun dropCardsIn(deckId: String)
    @Query("DELETE FROM cards WHERE id = :id") suspend fun dropCard(id: String)
    @Query("DELETE FROM reviews WHERE id = :id") suspend fun dropReview(id: String)

    @Query("SELECT COUNT(*) FROM cards WHERE frontPicture = :picture OR backPicture = :picture")
    suspend fun cardsShowing(picture: String): Int

    @Transaction
    suspend fun put(decks: List<Deck>, cards: List<Card>, reviews: List<Review>) {
        putDecks(decks)
        putCards(cards)
        putReviews(reviews)
    }

    @Transaction
    suspend fun deleteDeck(id: String) {
        dropCardsIn(id)
        dropDeck(id)
    }
}

/** A day of study ends at 4 in the morning, so a late evening still counts as the same day. */
class StudyDays(private val zone: ZoneId) {
    fun of(time: Long): Long =
        Instant.ofEpochMilli(time).atZone(zone).toLocalDateTime().minusHours(4).toLocalDate().toEpochDay()

    fun start(day: Long): Long = LocalDate.ofEpochDay(day).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()
}
