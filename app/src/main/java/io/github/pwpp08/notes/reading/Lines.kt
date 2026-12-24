package io.github.pwpp08.notes.reading

import io.github.pwpp08.notes.pdf.searchable
import io.github.pwpp08.notes.ui.page.Bounds
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One pen stroke, as far as reading it is concerned. [points] has x and y in turn, in the measure of its page. */
class Scrap(val id: String, val z: Long, val points: FloatArray) {
    val box: Bounds = run {
        var (l, t) = points
        var r = l
        var b = t
        for (i in points.indices step 2) {
            l = min(l, points[i])
            r = max(r, points[i])
            t = min(t, points[i + 1])
            b = max(b, points[i + 1])
        }
        Bounds(l, t, r, b)
    }
}

internal val Bounds.wide get() = right - left
internal val Bounds.tall get() = bottom - top

/** Ink that touches when looked at from above: a letter, part of a word or a whole one. */
data class Clump(val box: Bounds, val strokes: List<String>)

/** A line of handwriting. [scraps] are in the order they were written, [clumps] from left to right. */
class InkLine(scraps: List<Scrap>) {
    val scraps = scraps.sortedBy { it.z }
    val box = scraps.map { it.box }.reduce(Bounds::plus)
    val clumps: List<Clump> = buildList {
        for (s in scraps.sortedBy { it.box.left }) {
            val last = lastOrNull()
            if (last != null && s.box.left <= last.box.right) this[lastIndex] = Clump(last.box + s.box, last.strokes + s.id)
            else add(Clump(s.box, listOf(s.id)))
        }
    }
}

/** A stroke among its neighbors: [scale] is how tall the letters written around the same time are. */
private class Placed(val scrap: Scrap, val scale: Float) {
    val box get() = scrap.box

    /** The dot of an i, an accent, a comma or a dash: too small to say which line it is on by itself. */
    val small = max(box.wide, box.tall) < 0.5f * scale || box.tall < 0.3f * scale && box.wide < 1.5f * scale

    /** Part of a drawing, a frame or a rule under a heading. */
    val drawn = box.tall > 4 * scale || box.tall < 0.35f * scale && box.wide > 4 * scale || box.wide > 8 * scale && box.tall > 2.5f * scale
}

private class Row(first: Placed) {
    val strokes = mutableListOf(first)
    private var top = first.box.top
    private var bottom = first.box.bottom
    var right = first.box.right
    var scale = first.scale

    /** How much of its height [s] shares with the end of this line, from 0 to 1. Null when it cannot go on here. */
    fun fits(s: Placed): Float? {
        val tall = max(scale, s.scale)
        if (tall > 2.5f * min(scale, s.scale)) return null
        if (s.box.left - right > 2.5f * tall) return null
        val shared = min(bottom, s.box.bottom) - max(top, s.box.top)
        return (shared / max(min(bottom - top, s.box.tall), 0.3f * tall)).takeIf { it >= 0.35f }
    }

    fun add(s: Placed) {
        strokes += s
        right = max(right, s.box.right)
        // Follows a line that climbs or falls, without a single tall letter taking it along.
        val lately = strokes.takeLast(5)
        top = lately.map { it.box.top }.average().toFloat()
        bottom = lately.map { it.box.bottom }.average().toFloat()
        scale = strokes.map { it.scale }.average().toFloat()
    }
}

/**
 * Sorts handwriting into lines, by place rather than by when it was written, so that a word added
 * later ends up in its sentence. Drawings are left out as far as their size gives them away.
 */
fun linesOf(scraps: List<Scrap>): List<InkLine> {
    if (scraps.isEmpty()) return emptyList()
    val inTime = scraps.sortedBy { it.z }
    val placed = inTime.mapIndexed { i, s ->
        // Letters of about the same time tell the size of the writing, which differs across a canvas.
        val near = inTime.subList(max(0, i - 8), min(inTime.size, i + 9)).map { it.box.tall }.sorted()
        val tallish = near.filter { it >= 0.3f * near[(near.size * 3) / 4] }
        Placed(s, max(tallish[tallish.size / 2], 1f))
    }
    val rows = mutableListOf<Row>()
    val (small, letters) = placed.filter { !it.drawn }.partition { it.small }
    for (s in letters.sortedBy { it.box.left }) {
        val best = rows.mapNotNull { row -> row.fits(s)?.let { row to it } }.maxByOrNull { it.second }?.first
        if (best != null) best.add(s) else rows += Row(s)
    }
    val whole = rows.map { it.strokes.toMutableList() }
    // An accent or a comma belongs to the nearest letter.
    for (s in small) {
        val near = whole.minByOrNull { row -> row.minOf { if (it.small) Float.MAX_VALUE else it.box.away(s.box) } } ?: break
        if (near.minOf { if (it.small) Float.MAX_VALUE else it.box.away(s.box) } < 1.5f * s.scale) near += s
    }
    return inOrder(whole.map { row -> InkLine(row.map { it.scrap }) })
}

private fun Bounds.away(from: Bounds) =
    hypot(max(0f, max(left - from.right, from.left - right)), max(0f, max(top - from.bottom, from.top - bottom)))

/** Lines in the order they are read: paragraph by paragraph, so that two columns do not run together. */
private fun inOrder(lines: List<InkLine>): List<InkLine> {
    val blocks = mutableListOf<MutableList<InkLine>>()
    for (line in lines.sortedBy { it.box.top }) {
        val under = blocks.filter { block ->
            val above = block.last().box
            line.box.top - above.bottom < 1.5f * max(above.tall, line.box.tall) &&
                min(above.right, line.box.right) > max(above.left, line.box.left)
        }.minByOrNull { abs(it.last().box.left - line.box.left) }
        if (under != null) under += line else blocks += mutableListOf(line)
    }
    return blocks.sortedWith(compareBy({ it[0].box.top }, { it[0].box.left })).flatten()
}

/** A word that was read, where it stands and the strokes it is made of. */
data class ReadWord(val text: String, val box: Bounds, val strokes: List<String>)

/**
 * Finds the place of each word of [text] in a line. The recogniser gives only text, but it does
 * say how many words there are, and so the widest gaps are where one ends and the next begins.
 */
fun placeWords(text: String, clumps: List<Clump>): List<ReadWord> {
    val words = text.split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty() || clumps.isEmpty()) return emptyList()
    if (clumps.size >= words.size) {
        val breaks = (1 until clumps.size).sortedByDescending { clumps[it].box.left - clumps[it - 1].box.right }
            .take(words.size - 1).sorted()
        val edges = listOf(0) + breaks + clumps.size
        return words.mapIndexed { i, word ->
            val own = clumps.subList(edges[i], edges[i + 1])
            ReadWord(word, own.map { it.box }.reduce(Bounds::plus), own.flatMap { it.strokes })
        }
    }
    // Words that hang together. Letters are about equally wide, which is close enough to point at.
    val box = clumps.map { it.box }.reduce(Bounds::plus)
    val letters = words.sumOf { it.length } + words.size - 1
    var at = 0
    return words.map { word ->
        val left = box.left + box.wide * at / letters
        at += word.length
        val right = box.left + box.wide * at / letters
        at++
        ReadWord(word, Bounds(left, box.top, right, box.bottom), clumps.filter { it.box.left < right && it.box.right > left }.flatMap { it.strokes })
    }
}

/** A line as it was read. [guesses] has the best reading first; [clumps] is where its ink is. */
class ReadLine(val guesses: List<String>, val clumps: List<Clump>) {
    val text get() = guesses.firstOrNull().orEmpty()
    val box by lazy { clumps.map { it.box }.reduce(Bounds::plus) }
    val words by lazy { placeWords(text, clumps) }
}

/** Letters that this person's writing makes the recogniser mix up: [read] where [meant] was written. */
data class Mixup(val meant: String, val read: String)

/** What is typed, and the ways it may have been misread. Short words have too many lookalikes for that. */
fun spellings(typed: String, mixups: List<Mixup> = emptyList()): List<String> {
    val plain = plain(typed)
    if (plain.isEmpty()) return emptyList()
    if (plain.length < 4) return listOf(plain)
    return (listOf(plain) + mixups.filter { it.meant in plain }.map { plain.replace(it.meant, it.read) }).distinct()
}

private fun plain(text: String) = searchable(text).split(' ', '\n', '\t').filter { it.isNotEmpty() }.joinToString(" ")

/** Everything a search may find in these lines, to rule pages out quickly. */
fun haystack(lines: List<ReadLine>): String =
    (listOf(lines.joinToString(" ") { plain(it.text) }) + lines.flatMap { l -> l.guesses.drop(1).map(::plain) }).joinToString("\n")

/** Words with the place of each letter among them. */
private class Strip(val words: List<ReadWord>) {
    private val starts = IntArray(words.size)
    val text = buildString {
        for ((i, w) in words.withIndex()) {
            if (i > 0) append(' ')
            starts[i] = length
            append(searchable(w.text))
        }
    }

    fun find(wanted: String): List<List<ReadWord>> = buildList {
        var at = text.indexOf(wanted)
        while (at >= 0) {
            val end = at + wanted.length
            add(words.filterIndexed { i, _ -> starts[i] < end && at < if (i == words.lastIndex) text.length else starts[i + 1] - 1 })
            at = text.indexOf(wanted, end)
        }
    }
}

/** A place where the words stand: one box for each line it runs over, and the text of the first of those lines. */
class InkFind(val boxes: List<Bounds>, val line: String)

/**
 * Finds [spellings] in the lines of one page, from top to bottom. The best reading may run on from
 * one line to the next; the other guesses count when the best one does not have it there.
 */
fun find(lines: List<ReadLine>, spellings: List<String>): List<InkFind> {
    if (spellings.isEmpty()) return emptyList()
    val lineOf = HashMap<ReadWord, Int>()
    // Two equal words at the same place are the same word.
    for ((i, line) in lines.withIndex()) for (word in line.words) lineOf[word] = i
    val found = mutableListOf<Pair<Int, InkFind>>()
    fun add(at: Int, boxes: List<Bounds>) {
        val taken = found.any { (_, f) -> f.boxes.any { a -> boxes.any { b -> a.covers(b) } } }
        if (!taken) found += at to InkFind(boxes, lines[at].text)
    }
    val whole = Strip(lines.flatMap { it.words })
    for (wanted in spellings) for (words in whole.find(wanted)) {
        val byLine = words.groupBy { lineOf.getValue(it) }
        add(byLine.keys.first(), byLine.values.map { part -> part.map { it.box }.reduce(Bounds::plus) })
    }
    for ((i, line) in lines.withIndex()) for (guess in line.guesses.drop(1)) {
        val strip = Strip(placeWords(guess, line.clumps))
        // A wrong guess can hold nearly any short word.
        for (wanted in spellings) if (wanted.length >= 4) for (words in strip.find(wanted)) add(i, listOf(words.map { it.box }.reduce(Bounds::plus)))
    }
    return found.sortedWith(compareBy({ it.first }, { it.second.boxes[0].left })).map { it.second }
}

private fun Bounds.covers(other: Bounds): Boolean {
    val shared = min(right, other.right) - max(left, other.left)
    return shared > 0.5f * min(wide, other.wide) && min(bottom, other.bottom) > max(top, other.top)
}
