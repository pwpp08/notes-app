package io.github.pwpp08.notes.voice

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

val LocalVoice = staticCompositionLocalOf<Voice> { error("No recorder") }

/** Records, and keeps what was recorded. Lives as long as the app, so leaving a page or turning the tablet changes nothing. */
class Voice(
    private val dao: VoiceDao,
    /** Finished recordings, by the name in their row. */
    val files: File,
    /** The recording under way, and stretches on their way to be written out. Not backed up. */
    private val scratch: File,
    private val scope: CoroutineScope,
    private val transcriber: Transcriber,
    /** Goes over what was written out. Without one it stays as it was heard. */
    private val corrector: Corrector? = null,
    private val sound: () -> Sound = ::Mic,
    /** Keeps the app going while it records, even with the screen off. */
    private val stayAwake: (Boolean) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What is being recorded now. */
    inner class Live(val recording: Recording, private val take: Take) {
        var paused by mutableStateOf(false)
            private set
        val position get() = take.position
        val level get() = take.level

        fun pause(on: Boolean) {
            paused = on
            take.paused = on
        }

        /** Set once it has been stopped and only has to be saved. */
        var ending by mutableStateOf(false)
            private set

        internal fun end() {
            ending = true
            take.end()
        }
    }

    /** How writing out a recording is going. */
    sealed interface Writing {
        data class Busy(val part: Int, val parts: Int, val correcting: Boolean = false) : Writing
        /** The text is there, but these stretches of it could not be checked for misheard words. */
        data class Unchecked(val problem: String, val signIn: Boolean, val stretches: Set<String>) : Writing
        data class Failed(val problem: String, val signIn: Boolean) : Writing
    }

    var live by mutableStateOf<Live?>(null)
        private set

    /** Why a recording did not start or ended by itself, until it is taken note of. */
    var problem by mutableStateOf<String?>(null)

    val writing = mutableStateMapOf<String, Writing>()

    init {
        scope.launch { tidy() }
    }

    /** The point in the recording that something written now belongs to. */
    fun moment(): Moment? = live?.takeIf { !it.paused && !it.ending }?.let { Moment(it.recording.id, it.position) }

    /** Those made in any of these documents, the oldest first. */
    fun recordingsIn(docIds: Collection<String>): Flow<List<Recording>> = dao.recordings(docIds)

    /** These, as long as they exist. */
    fun recordings(ids: Collection<String>): Flow<List<Recording>> = dao.some(ids).distinctUntilChanged()
    suspend fun recording(id: String) = dao.recording(id)
    fun words(recordingId: String): Flow<List<Word>?> = dao.transcripts(recordingId).map { rows -> if (rows.isEmpty()) null else rows.flatMap { wordsOf(it.words) } }

    /** Whether all of a recording has been written out. */
    fun isWritten(recording: Recording): Flow<Boolean> {
        val all = stretches(recording.length ?: 0).size
        return dao.transcripts(recording.id).map { it.size >= all }
    }

    fun start(docId: String) {
        if (live != null) return
        val recording = Recording(newId(), docId, createdAt = now())
        scratch.mkdirs()
        val file = File(scratch, "${recording.id}.aac")
        val take = Take(sound(), file)
        problem = null
        live = Live(recording, take)
        try {
            stayAwake(true)
        } catch (e: IllegalStateException) {
            // Then it records for as long as the app is on screen.
            Log.w("Voice", "Android did not allow recording in the background", e)
        }
        scope.launch {
            // The row comes first: ink that is linked to it may be synced any moment.
            dao.put(recording)
            var failed = false
            try {
                runInterruptible(Dispatchers.IO) { take.run() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Voice", "Recording ended by itself", e)
                failed = true
            }
            val length = finish(recording.id, file)
            if (failed) problem = if (length > 0) tr("The recording stopped by itself. What came before is saved.") else tr("The microphone could not be used. Is another app recording?")
            live = null
            stayAwake(false)
        }
    }

    fun stop() {
        live?.end()
    }

    /** Turns the frames into a file that can be played, or drops the recording when there are none. */
    private suspend fun finish(id: String, frames: File): Long {
        val length = withContext(Dispatchers.IO) {
            files.mkdirs()
            val half = File(files, "$id.part")
            try {
                pack(frames, half).also { if (it > 0 && !half.renameTo(File(files, "$id.m4a"))) throw IOException("Could not save the recording") }
            } catch (e: Exception) {
                Log.e("Voice", "Recording could not be read", e)
                if (e is CancellationException) throw e
                // A full disk, for one, may be better next time, so what was recorded stays where it is.
                if (frames.length() > 0) return@withContext -1L
                0L
            } finally {
                half.delete()
            }
        }
        when {
            length > 0 -> dao.finish(id, "$id.m4a", length, now())
            length == 0L -> dao.drop(id)
        }
        if (length >= 0) withContext(Dispatchers.IO) { frames.delete() }
        return length
    }

    /** Saves what was being recorded when the app last ended, and removes files whose recording is gone. */
    private suspend fun tidy() {
        val left = withContext(Dispatchers.IO) { scratch.listFiles().orEmpty().toList() }
        for (file in left) {
            val id = file.nameWithoutExtension
            if (id == live?.recording?.id) continue
            if (file.extension == "aac" && dao.recording(id)?.file == null && dao.recording(id) != null) finish(id, file)
            else withContext(Dispatchers.IO) { file.delete() }
        }
        val used = dao.files().toSet()
        // New ones are left alone for a day, since a file can be here before its row is.
        withContext(Dispatchers.IO) { files.listFiles()?.filter { it.name !in used && now() - it.lastModified() > 86_400_000 }?.forEach { it.delete() } }
    }

    /**
     * Keeps a copy of an audio file from elsewhere as a recording of [docId]. [length] says how long
     * the copy is, in milliseconds, or null when it is no sound. Null when nothing was kept. Throws
     * [TooLarge] for a file that the server would not take.
     */
    suspend fun bring(docId: String, name: String?, extension: String, from: InputStream, length: (File) -> Long?): Recording? {
        val id = newId()
        val kept = withContext(Dispatchers.IO) {
            files.mkdirs()
            val half = File(files, "$id.part")
            try {
                var size = 0L
                half.outputStream().use { to ->
                    val some = ByteArray(1 shl 16)
                    while (true) {
                        val count = from.read(some)
                        if (count < 0) break
                        size += count
                        if (size > MOST_BYTES) throw TooLarge()
                        to.write(some, 0, count)
                    }
                }
                val long = length(half)?.takeIf { it > 0 }
                val file = File(files, "$id.$extension")
                if (long == null || !half.renameTo(file)) null else file.name to long
            } finally {
                half.delete()
            }
        } ?: return null
        val made = now()
        return Recording(id, docId, name?.trim()?.ifEmpty { null }, kept.first, kept.second, made).also { dao.put(it) }
    }

    class TooLarge : IOException("Too large to keep")

    fun rename(recording: Recording, name: String) {
        scope.launch { dao.rename(recording.id, name.trim().ifEmpty { null }, now()) }
    }

    fun delete(recording: Recording) {
        if (live?.recording?.id == recording.id) return
        scope.launch {
            dao.drop(recording.id)
            withContext(Dispatchers.IO) { recording.file?.let { File(files, it).delete() } }
        }
    }

    /** Has a recording written out and corrected, in stretches that are kept one by one. Going on after a problem starts where it stopped. */
    fun transcribe(recording: Recording) {
        if (writing[recording.id] is Writing.Busy) return
        val file = File(files, recording.file ?: return)
        val stretches = stretches(recording.length ?: return)
        writing[recording.id] = Writing.Busy(1, stretches.size)
        scope.launch {
            val piece = File(scratch, "${recording.id}.piece")
            try {
                val done = dao.written(recording.id)
                val unchecked = Unchecked()
                for ((i, stretch) in stretches.withIndex()) {
                    val id = "${recording.id}-$i"
                    if (id in done) continue
                    writing[recording.id] = Writing.Busy(i + 1, stretches.size)
                    val from = withContext(Dispatchers.IO) {
                        scratch.mkdirs()
                        cut(file, stretch.first, minOf(stretch.last + OVERLAP, recording.length), piece)
                    }
                    val words = if (from < 0) emptyList()
                    else transcriber.words(piece).map { Word(it.start + from, it.end + from, it.text) }.filter { it.start in stretch }
                    // It may have been deleted meanwhile.
                    if (dao.recording(recording.id) == null) break
                    val row = Transcript(id, recording.id, stretch.first, words.toJson(), now())
                    // Saved as it was heard first, so that nothing is lost when correcting it does not work.
                    dao.put(row)
                    if (corrector != null) writing[recording.id] = Writing.Busy(i + 1, stretches.size, correcting = true)
                    unchecked.note(row, mend(recording, row))
                }
                unchecked.tell(recording)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TutorProblem) {
                writing[recording.id] = Writing.Failed(e.message, e.signIn)
            } catch (e: Exception) {
                Log.e("Voice", "Could not write out a recording", e)
                writing[recording.id] = Writing.Failed(tr("This recording could not be turned into text. Try again."), signIn = false)
            } finally {
                piece.delete()
            }
        }
    }

    /** Goes over the text once more, or over those [stretches] of it. What it was first heard as is kept. */
    fun correct(recording: Recording, stretches: Set<String>? = null) {
        if (corrector == null || writing[recording.id] is Writing.Busy) return
        writing[recording.id] = Writing.Busy(1, 1, correcting = true)
        scope.launch {
            val unchecked = Unchecked()
            val rows = dao.transcripts(recording.id).first().filter { stretches == null || it.id in stretches }
            for ((i, row) in rows.withIndex()) {
                writing[recording.id] = Writing.Busy(i + 1, rows.size, correcting = true)
                unchecked.note(row, mend(recording, row))
            }
            unchecked.tell(recording)
        }
    }

    /** Gathers what could not be corrected, to say it once at the end. */
    private inner class Unchecked {
        private var problem: TutorProblem? = null
        private val stretches = mutableSetOf<String>()

        fun note(row: Transcript, went: TutorProblem?) {
            if (went == null) return
            problem = went
            stretches += row.id
        }

        fun tell(recording: Recording) {
            val problem = problem
            if (problem == null) writing.remove(recording.id)
            else writing[recording.id] = Writing.Unchecked(problem.message, problem.signIn, stretches)
        }
    }

    /** Corrects one stretch and saves it. Gives back why that did not work, or null. */
    private suspend fun mend(recording: Recording, row: Transcript): TutorProblem? {
        val words = wordsOf(row.words)
        if (corrector == null || words.isEmpty()) return null
        return try {
            val before = dao.transcripts(recording.id).first().lastOrNull { it.start < row.start }?.let { wordsOf(it.words) }.orEmpty()
            val better = corrector.correct(recording, words, before)
            // It may have been deleted meanwhile.
            if (better != words && dao.recording(recording.id) != null) dao.put(row.copy(words = better.toJson()))
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: TutorProblem) {
            e
        } catch (e: Exception) {
            Log.e("Voice", "Could not correct a transcript", e)
            TutorProblem(tr("Something went wrong. Try again."), cause = e)
        }
    }

    companion object {
        /** The largest file the sync server takes. */
        const val MOST_BYTES = 50L shl 20

        /** Whether a recording is of a kind that can be cut into stretches and written out. */
        fun canBeWritten(file: String) = file.substringAfterLast('.').lowercase() in setOf("m4a", "mp4", "aac")

        /** Short enough that little has to be sent again when the connection breaks or Google is busy. */
        const val STRETCH = 10 * 60_000L

        /** Each stretch is heard a little further than it goes, so that no word is lost at a cut. */
        private const val OVERLAP = 5_000L

        /** Ten minutes at a time. The last one is up to a third longer, rather than leaving a crumb. */
        fun stretches(length: Long): List<LongRange> {
            val count = maxOf(1, ((length + STRETCH * 2 / 3 - 1) / STRETCH).toInt())
            return List(count) { i -> i * STRETCH until if (i == count - 1) maxOf(length, 1) else (i + 1) * STRETCH }
        }
    }
}
