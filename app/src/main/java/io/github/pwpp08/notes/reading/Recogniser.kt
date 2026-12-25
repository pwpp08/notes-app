package io.github.pwpp08.notes.reading

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The languages handwriting can be read in. The recogniser knows one at a time and cannot tell which it is looking at. */
enum class Language(val tag: String, private val said: String) {
    English("en", english("English")), Hungarian("hu", english("Hungarian"));
    val label get() = tr(said)

    companion object {
        /** The tablet's own language when it is one of these, for documents where none was chosen. */
        val default get() = of(Locale.getDefault().language) ?: English
        fun of(tag: String?) = entries.find { it.tag == tag }
    }
}

/** Turns a line of ink into text. */
interface Recogniser {
    /** Whether it can read this language now. */
    suspend fun ready(language: Language): Boolean

    /** Gets what it needs for that, once and over the internet. Throws when that fails. */
    suspend fun prepare(language: Language)

    /** What the line may say, the likeliest first. [before] is the text that leads up to it. */
    suspend fun read(line: InkLine, language: Language, before: String): List<String>
}

/** Google's ML Kit. It reads on the tablet itself; handwriting never leaves it. */
class MlKitRecogniser : Recogniser {
    private val models = Language.entries.associateWith { language ->
        DigitalInkRecognitionModel.builder(checkNotNull(DigitalInkRecognitionModelIdentifier.fromLanguageTag(language.tag))).build()
    }
    private val readers = HashMap<Language, DigitalInkRecognizer>()

    override suspend fun ready(language: Language): Boolean =
        RemoteModelManager.getInstance().isModelDownloaded(models.getValue(language)).result()

    override suspend fun prepare(language: Language) {
        RemoteModelManager.getInstance().download(models.getValue(language), DownloadConditions.Builder().build()).result()
    }

    override suspend fun read(line: InkLine, language: Language, before: String): List<String> {
        val reader = synchronized(readers) {
            readers.getOrPut(language) {
                DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(models.getValue(language)).setMaxResultCount(GUESSES).build())
            }
        }
        val ink = Ink.builder()
        for (s in line.scraps) {
            val stroke = Ink.Stroke.builder()
            for (i in s.points.indices step 2) stroke.addPoint(Ink.Point.create(s.points[i] - line.box.left, s.points[i + 1] - line.box.top))
            ink.addStroke(stroke.build())
        }
        val around = RecognitionContext.builder().setPreContext(before.takeLast(20))
            .setWritingArea(WritingArea(line.box.wide.coerceAtLeast(1f), line.box.tall.coerceAtLeast(1f))).build()
        return reader.recognize(ink.build(), around).result().candidates.map { it.text.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private companion object {
        const val GUESSES = 5
    }
}

private suspend fun <T> Task<T>.result(): T = suspendCancellableCoroutine { waiting ->
    addOnSuccessListener { waiting.resume(it) }
    addOnFailureListener { waiting.resumeWithException(it) }
    addOnCanceledListener { waiting.cancel() }
}
