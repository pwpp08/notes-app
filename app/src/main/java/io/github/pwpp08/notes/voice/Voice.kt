package io.github.pwpp08.notes.voice

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.newId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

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
        data class Busy(val part: Int, val parts: Int) : Writing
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

    fun recordings(docId: String): Flow<List<Recording>> = dao.recordings(docId)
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
                withContext(Dispatchers.IO) { take.run() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Voice", "Recording ended by itself", e)
                failed = true
            }
            val length = finish(recording.id, file)
            if (failed) problem = if (length > 0) "The recording stopped by itself. What came before is saved." else "The microphone could not be used. Is another app recording?"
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

    /** Has a recording written out, in stretches that are kept one by one. Going on after a problem starts where it stopped. */
    fun transcribe(recording: Recording) {
        if (writing[recording.id] is Writing.Busy) return
        val file = File(files, recording.file ?: return)
        val stretches = stretches(recording.length ?: return)
        writing[recording.id] = Writing.Busy(1, stretches.size)
        scope.launch {
            val piece = File(scratch, "${recording.id}.piece")
            try {
                val done = dao.written(recording.id)
                for ((i, stretch) in stretches.withIndex()) {
                    val id = "${recording.id}-$i"
                    if (id in done) continue
                    writing[recording.id] = Writing.Busy(i + 1, stretches.size)
                    val words = mutableListOf<Word>()
                    var next = stretch.first
                    while (true) {
                        val from = withContext(Dispatchers.IO) {
                            scratch.mkdirs()
                            cut(file, next, minOf(stretch.last + OVERLAP, recording.length), piece)
                        }
                        val heard = transcriber.words(piece).map { Word(it.start + from, it.end + from, it.text) }
                        words += heard.filter { it.start in next..stretch.last }
                        // A very long answer may have been cut off without a word about it, so the rest is asked for again.
                        val last = heard.lastOrNull()?.start ?: break
                        if (heard.size < FULL || last > stretch.last - OVERLAP || last <= next) break
                        words.removeAll { it.start >= last }
                        next = last
                    }
                    // It may have been deleted meanwhile.
                    if (dao.recording(recording.id) == null) break
                    dao.put(Transcript(id, recording.id, stretch.first, words.toJson(), now()))
                }
                writing.remove(recording.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TutorProblem) {
                writing[recording.id] = Writing.Failed(e.message, e.signIn)
            } catch (e: Exception) {
                Log.e("Voice", "Could not write out a recording", e)
                writing[recording.id] = Writing.Failed("This recording could not be turned into text. Try again.", signIn = false)
            } finally {
                piece.delete()
            }
        }
    }

    companion object {
        /**
         * Google stops after some 3,300 words without saying so, which was 26 minutes of calm
         * speech. Ten minutes stay well below that, however fast someone talks.
         */
        const val STRETCH = 10 * 60_000L

        /** From this many words on, an answer may have been cut off. */
        private const val FULL = 3_000


        /** Each stretch is heard a little further than it goes, so that no word is lost at a cut. */
        private const val OVERLAP = 5_000L

        /** Ten minutes at a time. The last one is up to a third longer, rather than leaving a crumb. */
        fun stretches(length: Long): List<LongRange> {
            val count = maxOf(1, ((length + STRETCH * 2 / 3 - 1) / STRETCH).toInt())
            return List(count) { i -> i * STRETCH until if (i == count - 1) maxOf(length, 1) else (i + 1) * STRETCH }
        }
    }
}
