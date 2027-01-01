package io.github.pwpp08.notes.data

import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

@Entity(tableName = "pages", indices = [Index("docId")])
data class Page(
    @PrimaryKey val id: String,
    val docId: String,
    val position: Int,
    val createdAt: Long,
    val changedAt: Long = createdAt,
    /** Null until chosen: squared for a notebook, dots for a canvas. */
    val paper: Paper? = null,
    /** Size in page units. Null means an ordinary sheet, SHEET_WIDTH by SHEET_HEIGHT. */
    val width: Float? = null,
    val height: Float? = null,
    /** Extra paper on the left and right. Ink is measured from inside it, so it can change freely. */
    val margin: Float? = null,
    /** Which page of the document's PDF this is, from 0. Null for a page of plain paper. */
    val pdfPage: Int? = null,
    /** The color of its bookmark, ARGB, or null for none. */
    val bookmark: Int? = null,
    /** What the bookmark is called. Null for the page's number, which changes when pages move. */
    val bookmarkName: String? = null,
    /** Paper tint key ("white", "cream", "dark"), or null for the theme's default paper. */
    val paperTint: String? = null,
    /** The key of a Template printed on it, or null for plain [paper]. */
    val template: String? = null,
)

enum class Paper(private val said: String) { Grid(english("Squared")), Lines(english("Lined")), Dots(english("Dotted")), Blank(english("Blank")); val label get() = tr(said) }

/** Which way round an ordinary sheet lies. */
enum class Orientation(private val said: String) { Portrait(english("Portrait")), Landscape(english("Landscape")); val label get() = tr(said) }

enum class StrokeKind { Pen, Highlighter }

/**
 * What a pen's line looks like when it is not the ordinary one. Saved by [key] and not by name, and
 * a key from a newer version is read as the ordinary pen, which is also what older versions draw.
 */
enum class Look(val key: String, private val said: String) {
    Fountain("fountain", english("Fountain")), Brush("brush", english("Brush")), Pencil("pencil", english("Pencil")),
    Dashed("dashed", english("Dashed")), Dotted("dotted", english("Dotted"));
    val label get() = tr(said)

    /** An ordinary pen whose line has gaps. */
    val broken get() = this == Dashed || this == Dotted

    companion object {
        fun of(key: String?) = entries.find { it.key == key }
    }
}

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

    /** What takes it back, or null when it squeezes everything flat. */
    fun inverse(): Affine? {
        val det = a * e - b * d
        if (det == 0f || !det.isFinite()) return null
        return Affine(e / det, -b / det, (b * f - c * e) / det, -d / det, a / det, (c * d - a * f) / det)
    }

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
    /** What was being recorded when the pen went down, and how far into it, in milliseconds. Copies keep both. */
    val recording: String? = null,
    val recordedAt: Long? = null,
    /** The key of a [Look], or null for the ordinary pen. */
    val look: String? = null,
    /**
     * The sticky note this was written on, by its id. The place is measured from the page all the
     * same. When there is no such note, this is ink of the page: no stroke may ever be out of sight.
     */
    val onItem: String? = null,
) {
    /** Every column has to be passed on here, or a stroke forgets it when it is moved. */
    fun copy(
        id: String = this.id, pageId: String = this.pageId, z: Long = this.z, color: Int = this.color, place: Affine = this.place,
        inputs: ByteArray = this.inputs, changedAt: Long, recordedAt: Long? = this.recordedAt, onItem: String? = this.onItem,
    ) = StrokeRow(id, pageId, z, kind, color, size, place, inputs, changedAt, recording, recordedAt, look, onItem)

    /** Whether nothing about it differs from [o], as when it comes back from another tablet unchanged. */
    fun same(o: StrokeRow) = changedAt == o.changedAt && pageId == o.pageId && z == o.z && color == o.color && size == o.size &&
        kind == o.kind && look == o.look && onItem == o.onItem && recording == o.recording && recordedAt == o.recordedAt &&
        place == o.place && inputs.contentEquals(o.inputs)

    companion object {
        const val AUTO = 0
    }
}

enum class ItemKind { Image, Document }

/**
 * Something placed on a page, under the ink: a picture or another document. Its place is
 * measured like ink, from the top left corner of its page. Widgets are not here: they float
 * over the screen and have a table of their own.
 */
@Entity(tableName = "items", indices = [Index("pageId")])
data class PlacedItem(
    @PrimaryKey val id: String,
    val pageId: String,
    /** Later items lie on top of earlier ones. */
    val z: Long,
    val kind: ItemKind,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    /** Radians, around its middle. */
    val turn: Float = 0f,
    /** A picture's file name in filesDir/images. Files are never rewritten. */
    val image: String? = null,
    /** The part of the picture that shows, "left,top,right,bottom" as shares of it. Null for all of it. */
    val crop: String? = null,
    /** The document shown here, whatever its type. It lives on elsewhere when this is deleted. */
    val shownDoc: String? = null,
    /**
     * The recording this is a small player for. Its kind is Document, with no document: earlier
     * versions of the app cannot read a row of a kind they don't know, and draw nothing for this.
     */
    val recording: String? = null,
    /** Where a snapshot came from, to go back to: a document, a page of it, and "left,top,right,bottom" there. */
    val sourceDoc: String? = null,
    val sourcePage: String? = null,
    val sourceArea: String? = null,
    /** The same for a snapshot of a web page. */
    val sourceUrl: String? = null,
    val createdAt: Long,
    val changedAt: Long = createdAt,
    /**
     * A picture that was turned into a table or chart: its values, see Digital. The picture stays,
     * to compare with and for versions of the app that do not know this.
     */
    val data: String? = null,
) {
    /** The id of whatever shows here that can change by itself: a document or a recording. */
    val shown get() = shownDoc ?: recording
}

/** One step that can be undone. Whatever was altered is in both of its lists, before and after. */
class InkChange(
    val removed: List<StrokeRow> = emptyList(),
    val added: List<StrokeRow> = emptyList(),
    val pagesRemoved: List<Page> = emptyList(),
    val pagesAdded: List<Page> = emptyList(),
    val itemsRemoved: List<PlacedItem> = emptyList(),
    val itemsAdded: List<PlacedItem> = emptyList(),
) {
    fun undone() = InkChange(added, removed, pagesAdded, pagesRemoved, itemsAdded, itemsRemoved)
}

@Dao
interface InkDao {
    @Query("SELECT * FROM pages WHERE docId = :docId ORDER BY position, id")
    suspend fun pages(docId: String): List<Page>

    @Upsert suspend fun putPages(pages: List<Page>)

    @Query("DELETE FROM pages WHERE id IN (:ids)")
    suspend fun dropPages(ids: List<String>)

    @Query("SELECT * FROM strokes WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId) ORDER BY z, id")
    suspend fun strokes(docId: String): List<StrokeRow>

    @Query("SELECT * FROM items WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId) ORDER BY z, id")
    suspend fun items(docId: String): List<PlacedItem>

    @Query("SELECT * FROM strokes WHERE pageId = :pageId ORDER BY z, id")
    suspend fun strokesOn(pageId: String): List<StrokeRow>

    @Query("SELECT * FROM items WHERE pageId = :pageId ORDER BY z, id")
    suspend fun itemsOn(pageId: String): List<PlacedItem>

    @Upsert suspend fun putItems(items: List<PlacedItem>)

    @Query("DELETE FROM items WHERE id IN (:ids)")
    suspend fun dropItems(ids: List<String>)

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
        val itemsKept = change.itemsAdded.map { it.id }.toSet()
        change.itemsRemoved.map { it.id }.filter { it !in itemsKept }.chunked(500).forEach { dropItems(it) }
        putItems(change.itemsAdded)
        val pagesKept = change.pagesAdded.map { it.id }.toSet()
        change.pagesRemoved.map { it.id }.filter { it !in pagesKept }.chunked(500).forEach { dropPages(it) }
        putPages(change.pagesAdded)
    }
}

/** Which ink is on a page, in a few digits: it changes whenever a stroke comes, goes or is altered. */
class Stamp(val pageId: String, val strokes: Int, val times: Long, val latest: Long) {
    val stamp get() = "$strokes/$times/$latest"
}

/** Typed words or a table on a page, for finding what is in them. */
class TypedRow(val docId: String, val pageId: String, val x: Float, val y: Float, val width: Float, val height: Float, val turn: Float, val data: String)

/** What reading handwriting needs to know. It changes nothing. */
@Dao
interface InkSource {
    @Query("SELECT id FROM docs ORDER BY editedAt DESC") suspend fun docs(): List<String>
    @Query("SELECT language FROM docs WHERE id = :docId") suspend fun language(docId: String): String?

    @Query(
        "SELECT p.id AS pageId, COUNT(s.id) AS strokes, COALESCE(SUM(s.changedAt), 0) AS times, COALESCE(MAX(s.changedAt), 0) AS latest " +
            "FROM pages p LEFT JOIN strokes s ON s.pageId = p.id AND s.kind = 'Pen' WHERE p.docId = :docId GROUP BY p.id ORDER BY p.position, p.id",
    )
    suspend fun stamps(docId: String): List<Stamp>

    @Query("SELECT * FROM strokes WHERE pageId = :pageId AND kind = :kind ORDER BY z, id")
    suspend fun pen(pageId: String, kind: StrokeKind): List<StrokeRow>

    /** Everything with typed words in it. The words are in JSON, which SQLite cannot look into without minding capitals and accents. */
    @Query(
        "SELECT p.docId, i.pageId, i.x, i.y, i.width, i.height, i.turn, i.data FROM items i JOIN pages p ON p.id = i.pageId " +
            "WHERE i.data LIKE '%\"text\"%' OR i.data LIKE '%\"columns\"%'",
    )
    suspend fun typed(): List<TypedRow>
}
