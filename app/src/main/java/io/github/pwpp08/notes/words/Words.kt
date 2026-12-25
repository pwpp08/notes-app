package io.github.pwpp08.notes.words

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** The languages the app speaks, by the names they have for themselves. */
enum class Speech(val tag: String, val itself: String) {
    English("en", "English"), Hungarian("hu", "Magyar"), German("de", "Deutsch"), Spanish("es", "Español"), French("fr", "Français");

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        fun of(tag: String?) = entries.find { it.tag == tag }

        /** What the device speaks, or English. */
        fun ofDevice() = of(Locale.getDefault().language) ?: English
    }
}

/**
 * What the app says in the language that was chosen. The English is written where it is used and
 * is the key to the others, which are in words.tsv. Reading a text while drawing the screen draws
 * it again when the language changes.
 */
object Words {
    var speech by mutableStateOf(Speech.English)

    private val read = HashMap<Speech, Map<String, String>>()

    private fun of(speech: Speech) = synchronized(read) { read.getOrPut(speech) { rows().associate { it[0] to it[speech.ordinal] } } }

    /** Each text in the order of [Speech]. */
    internal fun rows(): List<List<String>> = Words::class.java.getResourceAsStream("/words.tsv")!!.bufferedReader().useLines { lines ->
        lines.filter { it.isNotEmpty() }.map { line -> line.split('\t').map { it.replace("\\n", "\n") } }.toList()
    }

    /** The text in the chosen language, or as it is when it has none. */
    fun find(text: String): String = (if (speech == Speech.English) null else of(speech)[text]) ?: text.substringBefore('#')
}

/**
 * Says [text] in the language of the app. [with] goes where the text has {0}, {1} and so on. Every
 * text needs a line in words.tsv, which WordsTest checks. Where one English word is two in other
 * languages, "Back#card" tells them apart; what follows the # is never shown.
 */
fun tr(text: String, vararg with: Any?): String {
    val said = Words.find(text)
    if (with.isEmpty()) return said
    return HOLE.replace(said) { with.getOrNull(it.groupValues[1].toInt())?.toString().orEmpty() }
}

/** Marks a text that is said with [tr] later, such as the name of a constant, for WordsTest to find. */
fun english(text: String) = text

/** As inside a sentence. German writes its nouns with a capital there too. */
fun String.inSentence() = if (Words.speech == Speech.German) this else lowercase(Words.speech.locale)

private val HOLE = Regex("\\{(\\d)\\}")
