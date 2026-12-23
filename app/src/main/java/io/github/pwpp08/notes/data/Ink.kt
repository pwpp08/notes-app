package io.github.pwpp08.notes.data

import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert

@Entity(tableName = "pages", indices = [Index("docId")])
data class Page(
    @PrimaryKey val id: String,
    val docId: String,
    val position: Int,
    val createdAt: Long,
    val changedAt: Long = createdAt,
    /** Null until chosen: squared for a notebook, dots for a canvas. */
    val paper: Paper? = null,
)

enum class Paper(val label: String) { Grid("Squared"), Lines("Lined"), Dots("Dotted"), Blank("Blank") }

enum class StrokeKind { Pen, Highlighter }

/** Moves a point: x' = a·x + b·y + c and y' = d·x + e·y + f. */
data class Affine(
    val a: Float = 1f, val b: Float = 0f, val c: Float = 0f,
    val d: Float = 0f, val e: Float = 1f, val f: Float = 0f,
) {
    fun x(x: Float, y: Float) = a * x + b * y + c
    fun y(x: Float, y: Float) = d * x + e * y + f

    /** This change first, then [next]. */
    fun then(next: Affine) = Affine(
        next.a * a + next.b * d, next.a * b + next.b * e, next.a * c + next.b * f + next.c,
        next.d * a + next.e * d, next.d * b + next.e * e, next.d * c + next.e * f + next.f,
    )

    companion object {
        fun move(dx: Float, dy: Float) = Affine(c = dx, f = dy)
        fun scale(by: Float, atX: Float, atY: Float) =
            Affine(a = by, c = atX - by * atX, e = by, f = atY - by * atY)
        fun rotate(radians: Float, atX: Float, atY: Float): Affine {
            val cos = kotlin.math.cos(radians)
            val sin = kotlin.math.sin(radians)
            return Affine(cos, -sin, atX - cos * atX + sin * atY, sin, cos, atY - sin * atX - cos * atY)
        }
    }
}

/**
 * One stroke as it is saved: what the pen did, not the shape that came out, so it can be
 * redrawn sharply at any zoom. Moving or turning it only changes [place].
 */
@Entity(tableName = "strokes", indices = [Index("pageId")])
class StrokeRow(
    @PrimaryKey val id: String,
    val pageId: String,
    /** Later strokes lie on top of earlier ones. */
    val z: Long,
    val kind: StrokeKind,
    /** ARGB, or [AUTO] for ink that is dark on light paper and light on dark paper. */
    val color: Int,
    val size: Float,
    @Embedded(prefix = "place_") val place: Affine,
    /** Position, pressure, tilt and time of every point, in Jetpack Ink's own compact format. */
    val inputs: ByteArray,
    val changedAt: Long,
) {
    fun copy(id: String = this.id, pageId: String = this.pageId, z: Long = this.z, color: Int = this.color, place: Affine = this.place, changedAt: Long) =
        StrokeRow(id, pageId, z, kind, color, size, place, inputs, changedAt)

    companion object {
        const val AUTO = 0
    }
}

/** One step that can be undone. A stroke or page that was altered is in both of its lists. */
class InkChange(
    val removed: List<StrokeRow> = emptyList(),
    val added: List<StrokeRow> = emptyList(),
    val pagesRemoved: List<Page> = emptyList(),
    val pagesAdded: List<Page> = emptyList(),
) {
    fun undone() = InkChange(added, removed, pagesAdded, pagesRemoved)
}

@Dao
interface InkDao {
    @Query("SELECT * FROM pages WHERE docId = :docId ORDER BY position")
    suspend fun pages(docId: String): List<Page>

    @Upsert suspend fun putPages(pages: List<Page>)

    @Query("DELETE FROM pages WHERE id IN (:ids)")
    suspend fun dropPages(ids: List<String>)

    @Query("SELECT * FROM strokes WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId) ORDER BY z")
    suspend fun strokes(docId: String): List<StrokeRow>

    @Upsert suspend fun putStrokes(rows: List<StrokeRow>)

    @Query("DELETE FROM strokes WHERE id IN (:ids)")
    suspend fun dropStrokes(ids: List<String>)

    @Query("UPDATE docs SET editedAt = :now, changedAt = :now WHERE id = :docId")
    suspend fun touchDoc(docId: String, now: Long)

    @Transaction
    suspend fun apply(change: InkChange) {
        val kept = change.added.map { it.id }.toSet()
        // SQLite takes a limited number of ids at a time.
        change.removed.map { it.id }.filter { it !in kept }.chunked(500).forEach { dropStrokes(it) }
        putStrokes(change.added)
        val pagesKept = change.pagesAdded.map { it.id }.toSet()
        change.pagesRemoved.map { it.id }.filter { it !in pagesKept }.chunked(500).forEach { dropPages(it) }
        putPages(change.pagesAdded)
    }
}
