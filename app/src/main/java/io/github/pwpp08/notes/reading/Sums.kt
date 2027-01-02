package io.github.pwpp08.notes.reading

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Leaf
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Preset
import io.github.pwpp08.notes.ui.widgets.Calculator
import io.github.pwpp08.notes.ui.widgets.Formula
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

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

/** How long the pen has to rest before a calculation is read, in milliseconds. */
private const val REST = 450L

/** An answer that is shown faintly where it would be written, until it is tapped. */
private class Offer(
    val said: String,
    val leaf: Leaf,
    /** The ink it answers. */
    val sources: Set<String>,
    val preset: Preset,
    val note: String?,
    /** In the measure of the document. */
    val strokes: List<List<Pair<Float, Float>>>,
    /** How hard the line it answers was pressed and how far the pen leaned, so that it is drawn as heavy. */
    val pressure: Float,
    val tilt: Float,
    /** The signs of the line it answers, to learn once it is kept. */
    val signs: Map<Char, Sign>,
    /** Strokes of an answer to the same line as it was before, which this one takes the place of. */
    val old: Set<String>,
    /** Whether an answer to this line was kept before it was changed, so that this one is written at once. */
    val again: Boolean,
) {
    val box = strokes.flatten().let { all -> Bounds(all.minOf { it.first }, all.minOf { it.second }, all.maxOf { it.first }, all.maxOf { it.second }) }.grown(preset.size + 6)
}

private fun keep(editor: PageEditor, offer: Offer, hand: MathHand) {
    hand.learn(offer.signs)
    val marks = offer.strokes.map { points ->
        val batch = MutableStrokeInputBatch()
        var t = 0L
        var last: Pair<Float, Float>? = null
        fun add(x: Float, y: Float) {
            if (last == x to y) return
            last = x to y
            // Not the pen's: the app must never learn a handwriting from its own copies.
            batch.add(InputToolType.UNKNOWN, x - offer.leaf.left, y - offer.leaf.top, t, StrokeInput.NO_STROKE_UNIT_LENGTH, offer.pressure, offer.tilt)
            t += 4
        }
        add(points[0].first, points[0].second)
        // Points close together, or Ink would round every corner off.
        for ((a, b) in points.zipWithNext()) for (k in 1..4) add(a.first + (b.first - a.first) * k / 4, a.second + (b.second - a.second) * k / 4)
        editor.markOf(batch.toImmutable(), StrokeKind.Pen, offer.preset, offer.leaf.page.id, 0f, 0f, null, note = offer.note, id = answerId(offer.sources, newId()))
    }
    editor.replaceStrokes(offer.old, marks)
}

/** A line of the pen's ink that may be a calculation. */
private class Written(val line: InkLine, val leaf: Leaf, val marks: List<Mark>, val before: Set<String>?) {
    val ids = marks.mapTo(HashSet()) { shortId(it.row.id) }
    val key = marks.joinToString("|") { "${it.row.id}:${it.row.place}:${it.left}:${it.top}" }
}

/** What a kept answer was worked out from, and on which page. */
private data class Kept(val sources: Set<String>, val pageId: String)

/**
 * The lines with ink that was written since [since] and that the app did not write itself, and those
 * that were changed after an answer to them was kept.
 */
private fun newLines(editor: PageEditor, since: Long, kept: Set<Kept>): List<Written> {
    val pen = editor.marks.filter { it.row.kind == StrokeKind.Pen }
    val pages = pen.filter { it.row.changedAt >= since && sourcesOf(it.row.id).isEmpty() }.map { it.row.pageId }.toSet() + kept.map { it.pageId }
    return pages.flatMap { pageId ->
        val leaf = editor.leaf(pageId) ?: return@flatMap emptyList()
        // What each answer on the page was worked out from.
        val answered = pen.filter { it.row.pageId == pageId }.map { sourcesOf(it.row.id).toSet() }.filter { it.isNotEmpty() }.toSet()
        pen.filter { it.row.pageId == pageId }.groupBy { it.row.onItem }.values.flatMap { on ->
            val byId = on.associateBy { it.row.id }
            val scraps = on.mapNotNull { m -> m.path.takeIf { it.isNotEmpty() }?.let { Scrap(m.row.id, m.row.z, it) } }
            linesOf(scraps).mapNotNull { line ->
                val own = line.scraps.mapNotNull { byId[it.id] }
                // Two signs at least before the equals sign, and an answer is not answered again.
                val done = answered.any { from -> own.all { shortId(it.row.id) in from } }
                val ids = own.map { shortId(it.row.id) }.toSet()
                // Most of what was answered is still in this line, and it is not as it was.
                val before = kept.firstOrNull { k -> k.pageId == pageId && k.sources != ids && 2 * k.sources.count(ids::contains) >= k.sources.size }?.sources
                if (done || own.size < 3 || own.any { sourcesOf(it.row.id).isNotEmpty() } || before == null && own.none { it.row.changedAt >= since }) null
                else Written(line, leaf, own, before)
            }
        }
    }.sortedByDescending { w -> w.marks.maxOf { it.row.changedAt } }.take(6)
}

/** What to show for a line that was read as [text], or null when it asks for nothing or there is no room for the answer. */
private fun offerFor(editor: PageEditor, written: Written, text: String, hand: MathHand, written2: Boolean): Offer? {
    val sum = sumOf(text)
    val solution = if (sum == null) solutionOf(text) ?: return null else null
    // The mark of a power is not in the ink.
    val said0 = text.replace("^", "")
    val (writing, signs) = learnFrom(said0, written.line.scraps)
    val old = written.before?.let { from -> editor.marks.filter { sourcesOf(it.row.id).toSet() == from }.map { it.row.id }.toSet() }.orEmpty()
    val high = writing.height
    val box = written.line.box
    val known = { c: Char -> signs[c] ?: hand.sign(c) }
    fun placed(line: String, x: Float, base: Float) = layOut(line, known)?.first?.map { s -> s.map { x + it.first * high to base + it.second * high } }

    val strokes = if (sum != null) {
        placed(sum.answer, box.right + 0.4f * high, writing.base)
    } else {
        // Step under step, with the equals signs in one column, as it is done by hand.
        val lines = solution!!.lines
        val groups = signBoxes(written.line.scraps)
        val chars = said0.filterNot(Char::isWhitespace)
        val equals = if (groups.size == chars.length) groups[chars.indexOf('=')].minOf { it.box.left } else null
        val widest = lines.maxOf { beforeEquals(it, known) }
        fun column(at: Float?, base: Float) = lines.mapIndexed { i, line ->
            val x = if (at == null) box.left else maxOf(at - beforeEquals(line, known) * high, box.left - high)
            placed(line, x, base + i * 1.8f * high)
        }.takeIf { all -> all.none { it == null } }?.flatMap { it!! }

        val below = column(equals, box.bottom + 1.7f * high)
        val beside = box.right + 2f * high + widest * high
        below?.takeIf { free(editor, written, it, old) } ?: column(beside, writing.base)
    } ?: return null
    if (!free(editor, written, strokes, old)) return null

    val mark = written.marks.first()
    val preset = Preset(mark.row.color, written.marks.map { it.width }.sorted()[written.marks.size / 2], mark.look)
    val note = mark.row.onItem?.takeIf { id -> editor.items.any { it.id == id } }
    val said = sum?.answer ?: solution!!.answer.joinToString(", ")
    val at = StrokeInput()
    val pressed = written.marks.flatMap { m -> m.trace.inputs.run { if (hasPressure()) List(size) { populate(it, at).pressure } else emptyList() } }
    val leant = written.marks.flatMap { m -> m.trace.inputs.run { if (hasTilt()) List(size) { populate(it, at).tiltRadians } else emptyList() } }
    return Offer(
        said, written.leaf, written.marks.map { it.row.id }.toSet(), preset, note, strokes,
        middle(pressed) ?: StrokeInput.NO_PRESSURE, middle(leant) ?: StrokeInput.NO_TILT, signs, old, written.before != null && !written2,
    )
}

private fun middle(of: List<Float>) = of.sorted().getOrNull(of.size / 2)

/** Whether nothing is where these strokes would go, and they stay on the paper. */
private fun free(editor: PageEditor, written: Written, strokes: List<List<Pair<Float, Float>>>, old: Set<String>): Boolean {
    val all = strokes.flatten()
    val room = Bounds(all.minOf { it.first }, all.minOf { it.second }, all.maxOf { it.first }, all.maxOf { it.second })
    val paper = written.leaf.bounds
    if (editor.leaves.size > 1 || written.leaf.page.pdfPage != null) if (room.right > paper.right || room.bottom > paper.bottom) return false
    val own = written.marks.map { it.row.id }.toSet() + old
    return editor.marksIn(room).none { it.row.id !in own && it.bounds?.touches(room) == true } && editor.itemsIn(room).none { it.data != null }
}

/**
 * Shows the answer of a written sum, or the steps to x of an equation, faintly and in the person's
 * own handwriting. A tap writes it, as ink that the eraser takes away like any other and that goes
 * when what it answers is rubbed out.
 */
@Composable
fun SumLayer(editor: PageEditor, view: PageView) {
    val readings = LocalReadings.current ?: return
    val opened = remember(editor) { System.currentTimeMillis() }
    val context = view.context
    val hand = remember(context) {
        MathHand(TypefaceStore(File(context.filesDir, "math_hand.json"))) { TypefaceStore(File(context.filesDir, "personal_typeface.json")).typeface.value }
    }
    val read = remember(editor) { HashMap<String, String>() }
    var offers by remember(editor) { mutableStateOf(emptyList<Offer>()) }
    // The answers seen on the pages, also those that went when their line was changed.
    val kept = remember(editor) { HashSet<Kept>() }
    // Lines that were answered anew by themselves: once, or undoing it would only write it again.
    val rewritten = remember(editor) { HashSet<Set<String>>() }
    LaunchedEffect(hand) {
        // Beside the reading, so that the first answer does not wait for all the notes.
        withContext(Dispatchers.Default) {
            hand.study(
                readings.written().flatten().mapIndexed { i, word ->
                    word.text to word.tracks.mapIndexed { j, t -> Scrap("$i.$j", j.toLong(), t.points) }
                },
            )
        }
    }
    val version = editor.version
    LaunchedEffect(editor, version) {
        for (mark in editor.marks) sourcesOf(mark.row.id).let { if (it.isNotEmpty()) kept += Kept(it.toSet(), mark.row.pageId) }
        // What no longer stands goes at once; what is new waits for the pen to rest.
        offers = offers.filter { o -> o.sources.all { id -> editor.marks.any { it.row.id == id } } && o.strokes.flatten().none { (x, y) -> editor.marksIn(Bounds(x, y, x, y)).any { it.row.id !in o.sources && it.bounds?.contains(x, y) == true } } }
        delay(REST)
        val found = newLines(editor, opened, kept).mapNotNull { written ->
            val text = read[written.key] ?: readings.readMath(written.line)?.also { read[written.key] = it } ?: return@mapNotNull null
            offerFor(editor, written, text, hand, written.ids in rewritten)?.also { offer ->
                if (offer.again) {
                    rewritten += written.ids
                    kept.removeAll { it.sources == written.before }
                }
            }
        }
        offers = found.filterNot { it.again }
        // The pen may have gone on while the line was read.
        found.firstOrNull { it.again }?.takeIf { editor.version == version }?.let { keep(editor, it, hand) }
    }
    DisposableEffect(view, editor, offers) {
        view.onOffer = { x, y ->
            val hit = offers.firstOrNull { it.box.contains(x, y) }
            if (hit != null) {
                offers = offers - hit
                keep(editor, hit, hand)
            }
            hit != null
        }
        onDispose { view.onOffer = { _, _ -> false } }
    }
    if (offers.isEmpty() || view.busy) return
    val v = view.viewport
    Canvas(Modifier.fillMaxSize()) {
        for (offer in offers) {
            val mark = editor.marks.firstOrNull { it.row.id in offer.sources } ?: continue
            for (points in offer.strokes) {
                val path = Path()
                points.forEachIndexed { i, (x, y) ->
                    val at = Offset(x * v.scale + v.x, y * v.scale + v.y)
                    if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
                }
                drawPath(path, Color(mark.color).copy(alpha = 0.35f), style = Stroke(offer.preset.size * v.scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
    // Takes no touches, so the pen writes straight over an offer. This is for screen readers.
    for (offer in offers) {
        val s = v.toScreen(offer.box)
        Box(
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place((s.centerX - placed.width / 2).toInt(), (s.centerY - placed.height / 2).toInt()) }
            }.size(48.dp).semantics {
                contentDescription = tr("Keep the answer {0}", offer.said)
                onClick {
                    offers = offers - offer
                    keep(editor, offer, hand)
                    true
                }
            },
        )
    }
}
