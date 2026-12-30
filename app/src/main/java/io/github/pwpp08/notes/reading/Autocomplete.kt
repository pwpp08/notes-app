package io.github.pwpp08.notes.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** Local, offline sentence/phrase predictor seeded from the user's own notes and common study phrases. */
object InkAutocomplete {
    private val phrases = listOf(
        "for example",
        "as a result",
        "in conclusion",
        "on the other hand",
        "in addition to",
        "because of this",
        "which means that",
        "therefore the",
        "releases electrons",
        "absorbs energy",
        "increases with",
        "decreases when",
        "is equal to",
        "is proportional to",
        "depends on the",
    )

    private fun tokenize(text: String): List<String> =
        text.lowercase().split(Regex("\\s+")).map { it.trim { c -> !c.isLetterOrDigit() } }.filter { it.isNotEmpty() }

    /**
     * Suggests a short 1–2 word continuation after [currentLine], using bigrams/prefix matches
     * learned from [documentLines] and built-in study phrases.
     */
    fun predict(currentLine: String, documentLines: List<String>): String? {
        val tokens = tokenize(currentLine)
        if (tokens.isEmpty()) return null
        val last = tokens.last()
        val prev = tokens.getOrNull(tokens.size - 2)
        val corpus = (phrases + documentLines).map(::tokenize)

        // 1. Trigram continuation (prev, last) -> next
        if (prev != null) {
            val counts = HashMap<String, Int>()
            for (line in corpus) {
                for (i in 0 until line.size - 2) {
                    if (line[i] == prev && line[i + 1] == last) {
                        val next = line[i + 2]
                        if (next.length >= 2) counts[next] = (counts[next] ?: 0) + 1
                    }
                }
            }
            counts.maxByOrNull { it.value }?.key?.let { return it }
        }

        // 2. Bigram continuation (last) -> next
        run {
            val counts = HashMap<String, Int>()
            for (line in corpus) {
                for (i in 0 until line.size - 1) {
                    if (line[i] == last) {
                        val next = line[i + 1]
                        if (next.length >= 2) counts[next] = (counts[next] ?: 0) + 1
                    }
                }
            }
            counts.maxByOrNull { it.value }?.key?.let { return it }
        }

        // 3. Partial word completion (last >= 3 chars)
        if (last.length >= 3) {
            val matches = corpus.flatten().distinct().filter { it.startsWith(last) && it.length > last.length }
            if (matches.size == 1) return matches.single().removePrefix(last)
        }
        return null
    }
}

private data class CompletionHint(val text: String, val line: Bounds, val pageId: String, val strokes: Set<String>)

/** Subtle completion chip shown after the newest handwritten line when [InkAutocomplete] has a suggestion. */
@Composable
fun AutocompleteLayer(doc: Doc, editor: PageEditor, view: PageView) {
    val readings = LocalReadings.current ?: return
    val opened = remember(editor) { System.currentTimeMillis() }
    val changes = readings.changes(doc.id)
    val hint by produceState<CompletionHint?>(null, changes, editor) {
        val pages = readings.textOf(doc.id)
        val allLines = pages.flatMap { p -> p.lines.map { it.text } }
        val ink = editor.marks.associateBy { it.row.id }
        var best: Pair<Long, CompletionHint>? = null
        for (page in pages) {
            val leaf = editor.leaf(page.pageId) ?: continue
            for (line in page.lines) {
                val ids = line.clumps.flatMap { it.strokes }.toSet()
                val newest = ids.mapNotNull { ink[it]?.row?.changedAt }.maxOrNull() ?: continue
                if (newest < opened) continue
                val suggestion = InkAutocomplete.predict(line.text, allLines.filter { it != line.text }) ?: continue
                val box = line.box.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) }
                if (best == null || newest > best.first) best = newest to CompletionHint(suggestion, box, page.pageId, ids)
            }
        }
        value = best?.second
    }
    val one = hint ?: return
    if (view.busy) return
    val room = Bounds(one.line.right + 12f, one.line.top, one.line.right + 160f, one.line.bottom)
    if (editor.marksIn(room).any { it.row.id !in one.strokes && it.bounds?.touches(room) == true }) return
    val s = view.viewport.toScreen(room)
    val leaf = editor.leaf(one.pageId) ?: return
    val color = editor.marks.firstOrNull { it.row.id in one.strokes }?.row?.color ?: android.graphics.Color.BLACK
    val size = (one.line.tall.coerceAtLeast(14f) * 0.9f).coerceIn(20f, 80f)

    Box(
        Modifier.layout { measurable, limits ->
            val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
            layout(0, 0) { placed.place(s.left.toInt(), (s.centerY - placed.height / 2).toInt()) }
        }.heightIn(min = 36.dp)
            .tray()
            .clip(NotesShapes.chip)
            .background(colors.surface)
            .border(1.dp, colors.line, NotesShapes.chip)
            .clickable(role = Role.Button) {
                writeInHandOrTyped(
                    view.context, editor, leaf, one.text,
                    one.line.right + one.line.tall * 0.35f,
                    one.line.bottom - one.line.tall * 0.1f,
                    size, color,
                )
            }
            .semantics { contentDescription = tr("Insert {0}", one.text) }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(one.text, style = NotesType.caption, color = colors.ink3)
    }
}
