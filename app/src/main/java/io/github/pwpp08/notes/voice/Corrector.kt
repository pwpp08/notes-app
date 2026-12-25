package io.github.pwpp08.notes.voice

import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.reading.Readings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** Mends what speech recognition misheard. Throws [TutorProblem] with something to tell the person. */
fun interface Corrector {
    /** The [words] of one stretch with the misheard ones corrected. [before] was said before them. */
    suspend fun correct(recording: Recording, words: List<Word>, before: List<Word>): List<Word>
}

/** Has Gemini find what makes no sense, knowing where the recording was made and what was written meanwhile. */
class ContextCorrector(
    private val tutor: Tutor,
    private val dao: VoiceDao,
    private val readings: Readings,
    private val library: Flow<Library?>,
    private val pdfs: Pdfs,
) : Corrector {
    override suspend fun correct(recording: Recording, words: List<Word>, before: List<Word>): List<Word> {
        val all = library.filterNotNull().first()
        val doc = all.doc(recording.docId)
        val where = listOfNotNull(doc?.let { all.where(it.spaceId, it.folderId) }, doc?.name, recording.name).joinToString(" / ")
        val said = before.takeLast(150).joinToString(" ") { it.text }
        return corrected(words, tutor.misheard(linesOf(words), said, where.ifEmpty { null }, context(recording)))
    }

    /** What is written and printed on the pages that were written on during the recording: the terms, spelled right. */
    private suspend fun context(recording: Recording): String? {
        val pages = dao.writtenOn(recording.id)
        val ids = pages.map { it.pageId }.toSet()
        val notes = pages.map { it.docId }.distinct().ifEmpty { listOf(recording.docId) }
            .flatMap { readings.textOf(it) }.filter { ids.isEmpty() || it.pageId in ids }
            .joinToString("\n") { page -> page.lines.joinToString("\n") { it.text } }
        val print = pages.filter { it.pdf != null && it.pdfPage != null }.groupBy { it.pdf!! }.mapNotNull { (pdf, on) ->
            // All in one go, since each call opens the file anew.
            val numbers = on.map { it.pdfPage!! }
            pdfs.print(pdf, numbers.min()..minOf(numbers.max(), numbers.min() + 30))
        }.joinToString("\n")
        return listOfNotNull(
            notes.takeLast(15_000).ifBlank { null }?.let { "Handwriting:\n$it" },
            print.take(40_000).ifBlank { null }?.let { "Printed on the pages:\n$it" },
        ).joinToString("\n\n").ifEmpty { null }
    }
}

/** Words that were misheard: they begin in [line], counted from 1, and [text] is what was said. */
data class Correction(val line: Int, val heard: String, val text: String)

/** Lines this short are easy to point at, and long enough that a mistake seldom stands in one twice. */
private const val LINE = 12

/** The words as they are sent, some to a line. */
fun linesOf(words: List<Word>): List<String> = words.chunked(LINE) { line -> line.joinToString(" ") { it.text } }

private val spaces = Regex("\\s+")
private const val MARKS = ".,;:?!\u2026"

private fun split(text: String) = text.trim().split(spaces).filter { it.isNotEmpty() }

/** A word without the punctuation around it, so that a quote matches that left it out. */
private fun bare(token: String) = token.lowercase().trim { !it.isLetterOrDigit() }.ifEmpty { token }

/**
 * Puts the corrections in. Times stay those of the sound: a word for a word keeps its own, and where
 * the number of words changes they become one entry that spans them all.
 *
 * A correction is only taken when what it says was heard stands at that place, and only once. An AI
 * can miscount or quote wrongly, and a mistake left in is better than a right word lost.
 */
fun corrected(words: List<Word>, corrections: List<Correction>): List<Word> {
    class Token(val text: String, val word: Int)
    class Edit(val words: IntRange, val text: List<String>)

    val tokens = words.flatMapIndexed { i, word -> split(word.text).map { Token(it, i) } }
    val plain = tokens.map { bare(it.text) }

    fun find(heard: List<String>, line: Int): Int? =
        tokens.indices.filter { at -> tokens[at].word / LINE == line && heard.indices.all { plain.getOrNull(at + it) == heard[it] } }.singleOrNull()

    fun edit(c: Correction): Edit? {
        val heard = split(c.heard)
        var text = split(c.text)
        // Whoever rewrites whole sentences is not correcting what was misheard.
        if (heard.isEmpty() || text.isEmpty() || heard.size > LINE || text.size > heard.size * 2 + 2) return null
        val sought = heard.map(::bare)
        var from = find(sought, c.line - 1) ?: listOfNotNull(find(sought, c.line - 2), find(sought, c.line)).singleOrNull() ?: return null
        var to = from + heard.size - 1
        // A full stop that was not quoted is not meant to go.
        val stop = tokens[to].text.takeLastWhile { it in MARKS }
        if (stop.isNotEmpty() && heard.last().last() !in MARKS && text.last().last() !in MARKS) text = text.dropLast(1) + (text.last() + stop)
        // Words that were only quoted to say where keep their own times.
        while (from < to && text.size > 1 && tokens[from].text == text.first()) { from++; text = text.drop(1) }
        while (from < to && text.size > 1 && tokens[to].text == text.last()) { to--; text = text.dropLast(1) }
        // An entry of several words is replaced as a whole.
        val range = tokens[from].word..tokens[to].word
        val left = tokens.subList(0, from).takeLastWhile { it.word == range.first }.map { it.text }
        val right = tokens.drop(to + 1).takeWhile { it.word == range.last }.map { it.text }
        return Edit(range, left + text + right)
    }

    val out = mutableListOf<Word>()
    var next = 0
    for (edit in corrections.mapNotNull(::edit).sortedBy { it.words.first }) {
        if (edit.words.first < next) continue
        out += words.subList(next, edit.words.first)
        val old = words.slice(edit.words)
        if (old.size == edit.text.size) old.zip(edit.text) { word, text -> out += listOf(word).instead(text) }
        else out += old.instead(edit.text.joinToString(" "))
        next = edit.words.last + 1
    }
    return out + words.drop(next)
}

/** One entry with [text] in place of these. What was heard first is kept, also when they are corrected again. */
private fun List<Word>.instead(text: String): Word {
    val heard = asHeard().joinToString(" ") { it.text }
    return Word(first().start, last().end, text, heard.takeIf { it != text })
}
