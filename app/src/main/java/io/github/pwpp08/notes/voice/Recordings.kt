package io.github.pwpp08.notes.voice

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONException

/** Something recorded while writing in a document. */
@Entity(tableName = "recordings", indices = [Index("docId")])
data class Recording(
    @PrimaryKey val id: String,
    val docId: String,
    /** Null until it is given one; then the time it was made says which it is. */
    val name: String? = null,
    /** The file's name in filesDir/recordings. Null while it is still being recorded. */
    val file: String? = null,
    /** In milliseconds, together with [file]. */
    val length: Long? = null,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/**
 * What was said in one stretch of a recording. Long recordings are written out in several, so
 * that each is kept as soon as it is done. The id is the recording's with the stretch's number,
 * so two tablets that write out the same one end up with one row.
 */
@Entity(tableName = "transcripts", indices = [Index("recordingId")])
data class Transcript(
    @PrimaryKey val id: String,
    val recordingId: String,
    val start: Long,
    /** A JSON list of [start, end, "word"], with times in the whole recording. A corrected word has what was heard as a fourth. */
    val words: String,
    val createdAt: Long,
)

/** A point in a recording, in milliseconds from its start without the pauses. */
data class Moment(val recording: String, val at: Long)

/** A spoken word, or a few that were corrected together. [heard] is what stood there before that, if it was corrected. */
data class Word(val start: Long, val end: Long, val text: String, val heard: String? = null)

/** Older versions of the app read the first three of each and pass over the fourth. */
fun List<Word>.toJson(): String = JSONArray(map { JSONArray(listOfNotNull(it.start, it.end, it.text, it.heard)) }).toString()

/** These words as they were heard, before anything was corrected. */
fun List<Word>.asHeard(): List<Word> = map { if (it.heard == null) it else Word(it.start, it.end, it.heard) }

fun wordsOf(json: String): List<Word> = try {
    JSONArray(json).let { all -> List(all.length()) { i -> all.getJSONArray(i).run { Word(getLong(0), getLong(1), getString(2), if (length() > 3) getString(3) else null) } } }
} catch (_: JSONException) {
    emptyList()
}

/** Words that belong together on the screen. */
class Passage(val words: List<Word>) {
    val start = words.first().start

    /** Where each word begins in [text]. */
    val offsets: IntArray
    val text = buildString {
        offsets = IntArray(words.size) { i ->
            if (i > 0) append(' ')
            length.also { append(words[i].text) }
        }
    }

    /** The word at a place in [text]. */
    fun wordAt(offset: Int): Word = words[offsets.indexOfLast { it <= offset }.coerceAtLeast(0)]

    /** The index of the word being said at this time, or -1 before the first. */
    fun saidAt(at: Long) = words.indexOfLast { it.start <= at }

    companion object {
        /** Starts a new passage after a long pause, or at the end of a sentence once there is enough. */
        fun of(words: List<Word>): List<Passage> {
            val all = mutableListOf<Passage>()
            var now = mutableListOf<Word>()
            for (word in words.sortedBy { it.start }) {
                val last = now.lastOrNull()
                val ended = last != null && last.text.trimEnd('"', '\u201D', ')').lastOrNull() in listOf('.', '?', '!', '\u2026')
                if (last != null && (word.start - last.end > 2_500 || ended && now.size >= 40 || now.size >= 120)) {
                    all += Passage(now)
                    now = mutableListOf()
                }
                now += word
            }
            if (now.isNotEmpty()) all += Passage(now)
            return all
        }
    }
}

/** A page that was written on during a recording. [pdf] and [pdfPage] say what is printed on it, if anything. */
data class WrittenOn(val pageId: String, val docId: String, val pdf: String?, val pdfPage: Int?)

@Dao
interface VoiceDao {
    @Query("SELECT * FROM recordings WHERE docId IN (:docIds) ORDER BY createdAt, id")
    fun recordings(docIds: Collection<String>): Flow<List<Recording>>

    @Query("SELECT * FROM recordings WHERE id IN (:ids)")
    fun some(ids: Collection<String>): Flow<List<Recording>>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun recording(id: String): Recording?

    @Query("SELECT * FROM transcripts WHERE recordingId = :recordingId ORDER BY start")
    fun transcripts(recordingId: String): Flow<List<Transcript>>

    @Query(
        "SELECT p.id AS pageId, p.docId AS docId, d.pdf AS pdf, p.pdfPage AS pdfPage FROM pages p JOIN docs d ON d.id = p.docId " +
            "WHERE p.id IN (SELECT pageId FROM strokes WHERE recording = :recordingId) ORDER BY p.docId, p.position, p.id",
    )
    suspend fun writtenOn(recordingId: String): List<WrittenOn>

    @Query("SELECT id FROM transcripts WHERE recordingId = :recordingId")
    suspend fun written(recordingId: String): List<String>

    @Query("SELECT file FROM recordings WHERE file IS NOT NULL")
    suspend fun files(): List<String>

    @Upsert suspend fun put(row: Recording)
    @Upsert suspend fun put(row: Transcript)

    @Query("UPDATE recordings SET file = :file, length = :length, changedAt = :now WHERE id = :id")
    suspend fun finish(id: String, file: String, length: Long, now: Long)

    @Query("UPDATE recordings SET name = :name, changedAt = :now WHERE id = :id")
    suspend fun rename(id: String, name: String?, now: Long)

    @Query("DELETE FROM transcripts WHERE recordingId = :id") suspend fun dropTranscripts(id: String)
    @Query("DELETE FROM recordings WHERE id = :id") suspend fun dropRecording(id: String)

    @Transaction
    suspend fun drop(id: String) {
        dropTranscripts(id)
        dropRecording(id)
    }
}
