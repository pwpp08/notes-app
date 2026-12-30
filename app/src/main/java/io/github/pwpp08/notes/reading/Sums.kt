package io.github.pwpp08.notes.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

private class Solved(val expr: MathExpr, val line: Bounds, val pageId: String, val strokes: Set<String>)

/**
 * Shows inline answers behind written sums and a compact Math Assist menu for equations and
 * graphable functions (Solve in handwriting, Insert graph, Copy LaTeX, Convert, Ask AI).
 */
@Composable
fun SumLayer(
    doc: Doc,
    editor: PageEditor,
    view: PageView,
    onGraph: ((String) -> Unit)? = null,
    onAskAi: ((String) -> Unit)? = null,
    onNotice: ((String) -> Unit)? = null,
) {
    val readings = LocalReadings.current ?: return
    val opened = remember(editor) { System.currentTimeMillis() }
    val changes = readings.changes(doc.id)
    val solved by produceState(emptyList<Solved>(), changes, editor) {
        value = readings.textOf(doc.id).flatMap { page ->
            val leaf = editor.leaf(page.pageId) ?: return@flatMap emptyList()
            page.lines.mapNotNull { line ->
                val expr = parseMathLine(line.text) ?: return@mapNotNull null
                Solved(
                    expr,
                    line.box.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) },
                    page.pageId,
                    line.clumps.flatMap { it.strokes }.toSet(),
                )
            }
        }
    }
    if (solved.isEmpty() || view.busy) return
    val ink = editor.marks.associateBy { it.row.id }
    val v = view.viewport
    val density = LocalDensity.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var menuFor by remember(doc.id) { androidx.compose.runtime.mutableStateOf<String?>(null) }

    for (one in solved) {
        val own = one.strokes.mapNotNull(ink::get)
        if (own.size != one.strokes.size || own.none { it.row.changedAt >= opened }) continue
        val leaf = editor.leaf(one.pageId) ?: continue
        val tall = one.line.tall.coerceAtLeast(12f)
        val size = (0.8f * tall).coerceAtMost(120f)
        val answer = one.expr.answer
        val onItemId = own.first().row.onItem?.takeIf { id -> editor.items.any { it.id == id } }
        val key = "${one.pageId}:${one.expr.raw}:${one.line.left.toInt()}:${one.line.top.toInt()}"

        fun solveInHand() {
            if (answer == null) return
            val x = one.line.right + 0.25f * tall
            writeInHandOrTyped(
                view.context, editor, leaf, answer, x,
                one.line.bottom - tall * 0.12f, size, ORANGE, onItem = onItemId,
            )
            menuFor = null
        }

        if (answer != null) {
            val room = Bounds(one.line.right + 0.25f * tall, one.line.top, one.line.right + 0.25f * tall + size * 0.65f * answer.length + size, one.line.bottom)
            if (editor.marksIn(room).none { it.row.id !in one.strokes && it.bounds?.touches(room) == true } &&
                editor.itemsIn(room).none { it.data != null }
            ) {
                val s = v.toScreen(room)
                Column(
                    Modifier.layout { measurable, limits ->
                        val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                        layout(0, 0) { placed.place(s.left.toInt(), (s.centerY - placed.height / 2).toInt()) }
                    }.clip(NotesShapes.button).clickable(role = Role.Button, onClick = ::solveInHand)
                        .defaultMinSize(48.dp, 48.dp).padding(horizontal = 6.dp)
                        .semantics(mergeDescendants = true) { contentDescription = tr("Keep the answer {0}", answer) },
                    horizontalAlignment = Alignment.Start,
                ) {
                    Txt(answer, style = NotesType.body.copy(fontSize = with(density) { (size * v.scale).toSp() }, lineHeight = with(density) { (size * 1.2f * v.scale).toSp() }), color = androidx.compose.ui.graphics.Color(ORANGE))
                    Txt(one.expr.raw, style = NotesType.caption, color = colors.ink3)
                }
            }
        }

        // Compact floating chip above the equation that opens the Math Assist menu.
        val lineScreen = v.toScreen(one.line)
        val open = menuFor == key
        Column(
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(lineScreen.left.toInt(), (lineScreen.top - placed.height - 8f).coerceAtLeast(8f).toInt()) }
            },
        ) {
            androidx.compose.animation.AnimatedVisibility(open) {
                Column(
                    Modifier.padding(bottom = 4.dp)
                        .clip(NotesShapes.control)
                        .background(colors.surface)
                        .border(1.dp, colors.line, NotesShapes.control)
                        .padding(4.dp),
                ) {
                    if (answer != null) {
                        MathMenuRow(tr("Solve")) { solveInHand() }
                    }
                    if (one.expr.graphableFormula != null && onGraph != null) {
                        MathMenuRow(tr("Insert graph")) {
                            onGraph(one.expr.graphableFormula)
                            menuFor = null
                        }
                    }
                    if (onAskAi != null) {
                        MathMenuRow(tr("Ask AI")) {
                            onAskAi(one.expr.raw)
                            menuFor = null
                        }
                    }
                    MathMenuRow(tr("Copy LaTeX")) {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(one.expr.latex))
                        onNotice?.invoke(tr("Copied LaTeX."))
                        menuFor = null
                    }
                    MathMenuRow(tr("Convert")) {
                        val words = Words(one.expr.raw, size, color = own.first().row.color, on = onItemId)
                        val high = size * 1.3f + 2 * TEXT_EDGE
                        val w = size * 0.65f * one.expr.raw.length + size
                        val left = one.line.left - TEXT_EDGE
                        val top = one.line.centerY - high / 2
                        editor.replaceStrokes(one.strokes, emptyList())
                        drawForOlder(view.context, editor, editor.put(words, Bounds(left, top, left + w + 2 * TEXT_EDGE, top + high)))
                        menuFor = null
                    }
                }
            }
            androidx.compose.foundation.layout.Box(
                Modifier.clip(NotesShapes.chip)
                    .background(if (open) colors.panel else colors.surface)
                    .border(if (open) 1.5.dp else 1.dp, if (open) colors.ink2 else colors.line, NotesShapes.chip)
                    .clickable(role = Role.Button) { menuFor = if (open) null else key }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Txt(one.expr.raw, style = NotesType.caption, color = colors.ink)
            }
        }
    }
}

@Composable
private fun MathMenuRow(label: String, onClick: () -> Unit) = androidx.compose.foundation.layout.Box(
    Modifier.defaultMinSize(minWidth = 148.dp, minHeight = 40.dp)
        .clip(NotesShapes.button)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp),
    contentAlignment = Alignment.CenterStart,
) {
    Txt(label, style = NotesType.body, color = colors.ink)
}

private const val ORANGE = 0xFFFF8D28.toInt()
