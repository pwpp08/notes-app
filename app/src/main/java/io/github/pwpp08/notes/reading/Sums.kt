package io.github.pwpp08.notes.reading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.TEXT_EDGE
import io.github.pwpp08.notes.ui.page.drawForOlder
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.ui.widgets.Calculator
import io.github.pwpp08.notes.ui.widgets.Formula
import io.github.pwpp08.notes.words.tr

/** A sum that ends in an equals sign: what was [read], and what comes out. */
data class Sum(val read: String, val answer: String)

/**
 * Works out a written line such as "12 x 8 + 4 =". Null for everything that is not plainly a sum
 * of numbers: a wrong answer that looks right is worse than none.
 */
fun sumOf(line: String): Sum? {
    val text = line.trim()
    if (!text.endsWith('=')) return null
    val said = text.dropLast(1).trim()
    // Two numbers with nothing but a gap between them may be one number, or a sign that was missed.
    if (Regex("[\\d.,)]\\s+[\\d.,(]").containsMatchIn(said)) return null
    val plain = said.filterNot(Char::isWhitespace)
        .replace(Regex("[\u2212\u2013\u2014]"), "-").replace(Regex("(?<=[\\d)%])[xX\u00B7*\u2022\u00D7](?=[\\d(.,-])"), "\u00D7")
        .replace(Regex("(?<=[\\d)%])[:/\u00F7](?=[\\d(.,-])"), "\u00F7")
    if (!plain.all { it.isDigit() && it in '0'..'9' || it in ".,()+-\u00D7\u00F7^%" }) return null
    // A comma stands before decimals here, or parts thousands, which cannot be told apart in "1,000".
    if (Regex("\\d,\\d{3}(?!\\d)").containsMatchIn(plain) && !Regex("(?<!\\d)0,\\d{3}").containsMatchIn(plain) || '.' in plain && ',' in plain) return null
    val numbers = Regex("\\d+([.,]\\d+)?|[.,]\\d+")
    if (numbers.findAll(plain).count() < 2 || Regex("[.,]\\d*[.,]").containsMatchIn(plain)) return null
    if (!Regex("[\\d)%][+\\-\u00D7\u00F7^][\\d(.,-]").containsMatchIn(plain)) return null
    // A sign at the end or a bracket beside a number was probably misread. So was a power of a power.
    if (Regex("[\\d%]\\(|\\)[\\d(]|%[\\d(]|\\^[^+\\-\u00D7\u00F7]*\\^|\\(\\)").containsMatchIn(plain)) return null
    // People do not agree on what 200 + 10 % is.
    if (Regex("[+-][\\d.,]+%").containsMatchIn(plain)) return null
    val formula = Regex("([\\d.,]+)%").replace(plain.replace(',', '.'), "($1\u00F7100)").replace(',', '.')
    if ('%' in formula) return null
    val value = Formula.read(formula)?.invoke(0.0)?.takeIf { it.isFinite() && kotlin.math.abs(it) < 1e12 } ?: return null
    val answer = Calculator.write(value).replace('-', '\u2212').let { if (',' in plain) it.replace('.', ',') else it }
    val shown = plain.replace('-', '\u2212').replace(Regex("(?<=[\\d)%])([+\u2212\u00D7\u00F7])"), " $1 ")
    return Sum("$shown =", answer)
}

private class Solved(val sum: Sum, val line: Bounds, val strokes: Set<String>)

/**
 * The answers to sums that were written since the page was opened, behind their equals signs.
 * They are only shown. A tap keeps one as typed words, and writing there makes it go away.
 */
@Composable
fun SumLayer(doc: Doc, editor: PageEditor, view: PageView) {
    val readings = LocalReadings.current ?: return
    val opened = remember(editor) { System.currentTimeMillis() }
    val changes = readings.changes(doc.id)
    val solved by produceState(emptyList<Solved>(), changes, editor) {
        value = readings.textOf(doc.id).flatMap { page ->
            val leaf = editor.leaf(page.pageId) ?: return@flatMap emptyList()
            page.lines.mapNotNull { line ->
                val sum = sumOf(line.text) ?: return@mapNotNull null
                Solved(sum, line.box.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) }, line.clumps.flatMap { it.strokes }.toSet())
            }
        }
    }
    if (solved.isEmpty() || view.busy) return
    val ink = editor.marks.associateBy { it.row.id }
    val v = view.viewport
    val density = LocalDensity.current
    for (one in solved) {
        val own = one.strokes.mapNotNull(ink::get)
        // Old notes stay as they were, and a line that was changed is read again first.
        if (own.size != one.strokes.size || own.none { it.row.changedAt >= opened }) continue
        val tall = one.line.tall.coerceAtLeast(12f)
        val size = (0.8f * tall).coerceAtMost(120f)
        val room = Bounds(one.line.right + 0.25f * tall, one.line.top, one.line.right + 0.25f * tall + size * 0.65f * one.sum.answer.length + size, one.line.bottom)
        if (editor.marksIn(room).any { it.row.id !in one.strokes && it.bounds?.touches(room) == true }) continue
        if (editor.itemsIn(room).any { it.data != null }) continue
        val s = v.toScreen(room)
        Column(
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.centerY - placed.height / 2).toInt()) }
            }.clip(NotesShapes.button).clickable(role = Role.Button) {
                val words = Words(one.sum.answer, size, color = ORANGE, on = own.first().row.onItem?.takeIf { id -> editor.items.any { it.id == id } })
                val high = size * 1.3f + 2 * TEXT_EDGE
                val left = room.left - TEXT_EDGE
                val top = room.centerY - high / 2
                drawForOlder(view.context, editor, editor.put(words, Bounds(left, top, left + (room.right - room.left) + 2 * TEXT_EDGE, top + high)))
            }.defaultMinSize(48.dp, 48.dp).padding(horizontal = 6.dp).semantics(mergeDescendants = true) { contentDescription = tr("Keep the answer {0}", one.sum.answer) },
            horizontalAlignment = Alignment.Start,
        ) {
            Txt(one.sum.answer, style = NotesType.body.copy(fontSize = with(density) { (size * v.scale).toSp() }, lineHeight = with(density) { (size * 1.2f * v.scale).toSp() }), color = androidx.compose.ui.graphics.Color(ORANGE))
            Txt(one.sum.read, style = NotesType.caption, color = colors.ink3)
        }
    }
}

private const val ORANGE = 0xFFFF8D28.toInt()
