package io.github.pwpp08.notes.scan

import io.github.pwpp08.notes.reading.InkLine
import io.github.pwpp08.notes.reading.Scrap
import io.github.pwpp08.notes.reading.linesOf
import io.github.pwpp08.notes.reading.placeWords
import kotlin.math.max
import kotlin.math.min

/** A piece of text on a sheet. The box is in shares of the sheet's width and height. */
class PaperText(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** A line of writing on a traced sheet: what it says and its ink, whose ids are places in [TracedPage.lines]. */
class PaperLine(val text: String, val ink: InkLine)

private fun TracedPage.scraps() = lines.mapIndexedNotNull { i, l -> if (l.marker) null else Scrap("$i", i.toLong(), l.points) }

/** The same page with its lines in the order somebody would have written them, for whoever reads them later. */
fun TracedPage.inOrder(): TracedPage {
    val placed = linesOf(scraps()).flatMap { line -> line.scraps.sortedBy { it.box.left }.map { it.id.toInt() } }
    val rest = lines.indices - placed.toSet()
    return TracedPage(width, height, paper, (rest + placed).map { lines[it] })
}

/** What may be lines of writing, for a reader that wants ink and not a photo. */
fun TracedPage.writing(): List<InkLine> = linesOf(scraps()).map { line -> InkLine(line.scraps.sortedBy { it.box.left }.mapIndexed { i, s -> Scrap(s.id, i.toLong(), s.points) }) }

/** Finds the ink of each piece of text. Frames, arrows and underlines around it stay out. */
fun TracedPage.inkOf(texts: List<PaperText>): List<PaperLine> {
    val own = texts.map { ArrayList<Scrap>() }
    for (s in scraps()) {
        val b = s.box
        val size = max((b.right - b.left) * (b.bottom - b.top), 1f)
        val best = texts.indices.maxByOrNull { i -> shared(s, texts[i]) } ?: continue
        val t = texts[best]
        val tall = (t.bottom - t.top) * height
        val wide = (t.right - t.left) * width
        // Boxes are a little off now and then, so most of it is enough. A dot has hardly any size.
        if (shared(s, t) < 0.5f * size && !holds(t, (b.left + b.right) / 2, (b.top + b.bottom) / 2)) continue
        if (b.bottom - b.top > 1.5f * tall) continue
        val flat = b.bottom - b.top < 0.25f * tall
        if (flat && b.right - b.left > max(1.4f * tall, 0.35f * wide) && t.text.length > 2) continue
        own[best] += s
    }
    return texts.indices.filter { own[it].isNotEmpty() }.map { PaperLine(texts[it].text, InkLine(own[it])) }
}

private fun TracedPage.holds(t: PaperText, x: Float, y: Float) = x in t.left * width..t.right * width && y in t.top * height..t.bottom * height

private fun TracedPage.shared(s: Scrap, t: PaperText): Float {
    // One pixel more on each side, or a straight line would share nothing.
    val w = min(s.box.right + 0.5f, t.right * width) - max(s.box.left - 0.5f, t.left * width)
    val h = min(s.box.bottom + 0.5f, t.bottom * height) - max(s.box.top - 0.5f, t.top * height)
    return max(0f, w) * max(0f, h)
}

/** The sheet written anew by [hand]. [words] of its [all] words were; the others stay as they are on the paper. */
class Rewritten(val page: TracedPage, val words: Int, val all: Int)

/** Writes [texts] in another hand, in their own colors and places. All else stays. */
fun TracedPage.rewritten(texts: List<PaperLine>, hand: Hand): Rewritten {
    val gone = HashSet<Int>()
    val new = ArrayList<TracedLine>()
    var all = 0
    var done = 0
    for ((n, line) in texts.withIndex()) {
        val words = placeWords(line.text, line.ink.clumps)
        all += words.size
        val shared = words.flatMap { it.strokes }.groupingBy { it }.eachCount()
        val inked = words.filter { w -> w.strokes.isNotEmpty() && w.strokes.all { shared[it] == 1 } }
        if (inked.isEmpty()) continue
        val made = rewrite(inked.map { w -> InkedWord(w.text, w.strokes.map { Track(lines[it.toInt()].points) }) }, hand, n)
        for ((word, tracks) in inked zip made) {
            if (tracks == null) continue
            val old = word.strokes.map { lines[it.toInt()] }
            // A word has the color that most of it has.
            val main = old.groupBy { it.color }.maxBy { (_, some) -> some.sumOf { it.points.size } }.value
            val width = main.map { it.width }.sorted()[main.size / 2]
            for (t in tracks) new += TracedLine(t.points, width, main[0].color, pressure = t.pressure)
            gone += word.strokes.map { it.toInt() }
            done++
        }
    }
    return Rewritten(TracedPage(width, height, paper, lines.filterIndexed { i, _ -> i !in gone } + new), done, all)
}

/**
 * The words of a sentence that was copied by hand, with the ink of each. When it runs over several
 * lines, each gets as many of the letters as it has of the room.
 */
internal fun copied(meant: String, lines: List<InkLine>): List<List<InkedWord>> {
    val words = meant.split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty() || lines.isEmpty()) return emptyList()
    val sorted = lines.sortedBy { it.box.top }
    val wide = sorted.map { it.box.right - it.box.left }
    val letters = words.sumOf { it.length + 1 }
    var at = 0
    var room = 0f
    var used = 0
    return sorted.mapIndexed { i, line ->
        room += wide[i] / wide.sum() * letters
        val start = at
        while (at < words.size && (i == sorted.lastIndex || used + (words[at].length + 1) / 2f <= room)) used += words[at++].length + 1
        val byId = line.scraps.associateBy { it.id }
        val placed = placeWords(words.subList(start, at).joinToString(" "), line.clumps)
        val shared = placed.flatMap { it.strokes }.groupingBy { it }.eachCount()
        placed.filter { w -> w.strokes.isNotEmpty() && w.strokes.all { shared[it] == 1 } }
            .map { w -> InkedWord(w.text, w.strokes.map { byId.getValue(it) }.sortedBy { it.z }.map { Track(it.points) }) }
    }.filter { it.isNotEmpty() }
}
