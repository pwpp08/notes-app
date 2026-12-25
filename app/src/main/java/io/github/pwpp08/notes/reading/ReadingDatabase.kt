package io.github.pwpp08.notes.reading

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Upsert
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.pwpp08.notes.ui.page.Bounds
import org.json.JSONArray
import org.json.JSONObject

/** The handwriting on one page, as text. */
@Entity(tableName = "read_pages", indices = [Index("docId")])
class PageRow(
    @PrimaryKey val pageId: String,
    val docId: String,
    /** Which ink this was read from, see [Stamp]. */
    val stamp: String,
    val language: String,
    /** Goes up when the text changes, not with every stroke. */
    val revision: Long,
    /** What a search may find, to pass over most pages quickly. */
    val haystack: String,
    /** The lines, as JSON. */
    val lines: String,
)

/** A sentence copied by hand in the handwriting test, with its ink, so another recogniser can be tried on it. */
@Entity(tableName = "samples")
class Sample(@PrimaryKey val id: String, val language: String, val meant: String, val read: String, val ink: String, val createdAt: Long)

/**
 * What was read is kept apart from the notes: it can be made again from the ink, belongs to this
 * tablet alone and is neither synced nor backed up.
 */
@Database(entities = [PageRow::class, Sample::class], version = 1)
abstract class ReadingDatabase : RoomDatabase() {
    abstract fun reading(): ReadingDao

    companion object {
        fun open(context: Context, name: String = "reading.db"): ReadingDatabase =
            Room.databaseBuilder<ReadingDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
    }
}

@Dao
interface ReadingDao {
    @Query("SELECT * FROM read_pages WHERE docId = :docId") suspend fun pages(docId: String): List<PageRow>
    @Query("SELECT * FROM read_pages WHERE instr(haystack, :words) > 0") suspend fun with(words: String): List<PageRow>
    @Query("SELECT * FROM read_pages ORDER BY revision DESC LIMIT :most") suspend fun latest(most: Int): List<PageRow>
    @Query("SELECT DISTINCT docId FROM read_pages") suspend fun docs(): List<String>
    @Upsert suspend fun put(page: PageRow)
    @Query("DELETE FROM read_pages WHERE pageId = :pageId") suspend fun drop(pageId: String)

    @Upsert suspend fun put(sample: Sample)
    @Query("SELECT * FROM samples ORDER BY createdAt") suspend fun samples(): List<Sample>
}

internal fun List<ReadLine>.toJson(): String = JSONArray(
    map { line ->
        JSONObject().put("t", JSONArray(line.guesses)).put(
            "c",
            JSONArray(
                line.clumps.map { c ->
                    JSONObject().put("b", JSONArray(c.box.run { listOf(left, top, right, bottom) }.map { it.toDouble() })).put("s", JSONArray(c.strokes))
                },
            ),
        )
    },
).toString()

internal fun readLines(json: String): List<ReadLine> = JSONArray(json).objects().map { line ->
    ReadLine(
        line.getJSONArray("t").let { t -> List(t.length()) { t.getString(it) } },
        line.getJSONArray("c").objects().map { c ->
            val (l, t, r, b) = c.getJSONArray("b").let { box -> List(4) { box.getDouble(it).toFloat() } }
            Clump(Bounds(l, t, r, b), c.getJSONArray("s").let { s -> List(s.length()) { s.getString(it) } })
        },
    )
}

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

internal fun List<Scrap>.inkJson(): String = JSONArray(map { s -> JSONArray(s.points.map { it.toDouble() }) }).toString()

/** The other way round. The strokes are in the order they were written. */
internal fun inkFrom(json: String): List<Scrap> = JSONArray(json).let { all ->
    List(all.length()) { i -> all.getJSONArray(i).let { p -> Scrap("$i", i.toLong(), FloatArray(p.length()) { p.getDouble(it).toFloat() }) } }
}
