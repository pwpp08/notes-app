package io.github.pwpp08.notes.scan

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Somebody's handwriting, learned from words they wrote. It writes by taking the longest pieces it
 * has: a whole word when it was written before, otherwise parts of words, down to single letters.
 */
class Hand private constructor(private val words: List<LearnedWord>) {
    private class Place(val word: LearnedWord, val at: Int)

    private val places = HashMap<Char, ArrayList<Place>>()

    /** How odd a letter may be: more than that, and it was probably cut or read wrongly. */
    private val limits: Map<Char, Float>

    /** The usual room between two letters that do not hang together. */
    private val gap: Float

    init {
        val gaps = ArrayList<Float>()
        for (w in words) for ((i, l) in w.letters.withIndex()) {
            places.getOrPut(l.char) { ArrayList() } += Place(w, i)
            if (l.after && i < w.letters.lastIndex || i == 0) continue
            gaps += l.left - w.letters[i - 1].right
        }
        limits = places.mapValues { (_, all) -> all.map { it.word.letters[it.at].oddity }.sorted().let { it[it.size / 2] * 1.35f + 0.02f } }
        gap = gaps.sorted().let { if (it.isEmpty()) 0.15f else it[it.size / 2] }.coerceIn(-0.05f, 0.5f)
    }

    /** The letters and digits it has seen often enough to know them. */
    val known: Set<Char> = places.filter { (c, all) -> c.isLetterOrDigit() && all.size >= if (c.isUpperCase()) 1 else SEEN }.keys

    val isEmpty get() = known.size < 12

    /** Whether every letter of [text] can be written. */
    fun knows(text: String) = text.all { it in known || substitute(it) != null }

    /**
     * [text], measured like a [Letter]. Null when a letter is missing. The same [seed] writes it the
     * same way again; no two words of a page should share one, since nobody writes twice alike.
     */
    fun write(text: String, seed: Int): List<Track>? {
        val dice = Random(seed)
        val out = ArrayList<Track>()
        var open: Int? = null
        var end = 0f
        var at = 0
        while (at < text.length) {
            val piece = longest(text, at, dice) ?: listOf(substitute(text[at], dice) ?: return null)
            val left = piece.minOf { it.left }
            val shift = (if (at == 0) 0f else end + gap) - left
            val laid = ArrayList<Track>()
            var last: Int? = null
            for (l in piece) {
                val body = l.body.map { t -> t.moved { x, y -> x + shift to y } }
                if (l.before && last != null && body.isNotEmpty()) {
                    laid[last] = merge(listOf(laid[last], body[0]))
                    if (body.size > 1) { laid += body.drop(1); last = laid.lastIndex }
                } else if (body.isNotEmpty()) {
                    laid += body
                    last = laid.lastIndex
                }
            }
            for (l in piece) laid += l.marks.map { t -> t.moved { x, y -> x + shift to y } }
            val before = open
            // Both halves were cut from joined writing, so they are joined again.
            if (before != null && piece[0].before && laid.isNotEmpty()) {
                val a = out[before]
                val dx = laid[0].x(0) - a.x(a.size - 1)
                val dy = laid[0].y(0) - a.y(a.size - 1)
                if (dx > -0.15f && dx < 0.6f && kotlin.math.abs(dy) < 0.6f) {
                    out[before] = merge(listOf(a, laid[0]))
                    val rest = laid.drop(1)
                    open = if (!piece.last().after) null else if (last == 0) before else out.size + (last ?: 1) - 1
                    out += rest
                } else {
                    open = last?.takeIf { piece.last().after }?.let { out.size + it }
                    out += laid
                }
            } else {
                open = last?.takeIf { piece.last().after }?.let { out.size + it }
                out += laid
            }
            end = piece.last().right + shift
            at += piece.size
        }
        return out.map(::soft)
    }

    /** Evens out the places where two pieces were joined. */
    private fun soft(t: Track): Track {
        val n = t.size
        if (n < 5) return t
        val points = FloatArray(t.points.size)
        for (i in 0 until n) for (c in 0..1) {
            val r = min(2, min(i, n - 1 - i))
            points[2 * i + c] = (-r..r).map { t.points[2 * (i + it) + c] }.average().toFloat()
        }
        return Track(points, t.pressure)
    }

    private fun longest(text: String, at: Int, dice: Random): List<Letter>? {
        val all = places[text[at]].orEmpty().filter { fine(it.word.letters[it.at]) }
        for (size in text.length - at downTo 1) {
            val fit = all.filter { p ->
                p.word.text.regionMatches(p.at, text, at, size) && (1 until size).all { fine(p.word.letters[p.at + it]) }
            }.ifEmpty { null } ?: continue
            // The start of a word looks like the start of one, and its end like an end.
            val ranked = fit.sortedBy { p ->
                val letters = p.word.letters.subList(p.at, p.at + size)
                letters.sumOf { it.oddity.toDouble() } / size + (if ((p.at == 0) != (at == 0)) 0.03 else 0.0) +
                    (if ((p.at + size == p.word.text.length) != (at + size == text.length)) 0.03 else 0.0) +
                    // Or half of what joined it to its neighbor would stick out.
                    (if (at == 0 && letters.first().before) 0.08 else 0.0) + if (at + size == text.length && letters.last().after) 0.08 else 0.0
            }
            val p = ranked[dice.nextInt(min(ranked.size, 4))]
            return p.word.letters.subList(p.at, p.at + size)
        }
        return null
    }

    private fun fine(l: Letter) = l.char.let { c -> !c.isLetterOrDigit() || c in known } && l.oddity <= limits.getValue(l.char)

    /** Another way to a letter that was never seen: from its small form, without its accent, or drawn plainly. */
    private fun substitute(c: Char, dice: Random = Random(1)): Letter? {
        val plain = Shapes.plain(c)
        if (plain != c) {
            val base = longest(plain.toString(), 0, dice)?.get(0) ?: substitute(plain, dice) ?: return null
            val top = if (c.isUpperCase()) -2f else -1.25f
            val middle = (base.body.minOf { it.left } + base.body.maxOf { it.right }) / 2 + 0.05f
            val accents = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD).drop(1).map { sign ->
                fun slanted(x: Float) = line(x - 0.04f, top + 0.05f, x + 0.12f, top - 0.32f)
                when (sign) {
                    '\u0301' -> listOf(slanted(middle))
                    '\u0308' -> listOf(line(middle - 0.2f, top - 0.05f, middle - 0.18f, top), line(middle + 0.2f, top - 0.05f, middle + 0.22f, top))
                    '\u030B' -> listOf(slanted(middle - 0.17f), slanted(middle + 0.17f))
                    else -> return null
                }
            }
            return Letter(c, base.body, accents.flatten(), base.before, base.after)
        }
        if (c.isUpperCase() && c in "COSUVWXZ") {
            val small = longest(c.lowercase(), 0, dice)?.get(0) ?: return null
            return Letter(c, small.body.map { t -> t.moved { x, y -> x * 1.6f to y * 1.8f } }, emptyList(), before = false, after = false)
        }
        val drawn = when (c) {
            '.' -> listOf(line(0f, -0.08f, 0.04f, -0.05f))
            ',' -> listOf(line(0.08f, -0.08f, 0f, 0.28f))
            ':' -> listOf(line(0f, -0.75f, 0.04f, -0.72f), line(0f, -0.12f, 0.04f, -0.09f))
            ';' -> listOf(line(0.08f, -0.75f, 0.12f, -0.72f), line(0.08f, -0.1f, 0f, 0.28f))
            '-', '\u2013' -> listOf(line(0f, -0.52f, 0.6f, -0.55f))
            '=' -> listOf(line(0f, -0.7f, 0.75f, -0.72f), line(0f, -0.35f, 0.75f, -0.37f))
            '+' -> listOf(line(0f, -0.55f, 0.75f, -0.57f), line(0.37f, -0.92f, 0.36f, -0.18f))
            '\'', '\u2019' -> listOf(line(0.05f, -1.85f, 0f, -1.5f))
            '"', '\u201D' -> listOf(line(0.05f, -1.85f, 0f, -1.5f), line(0.27f, -1.85f, 0.22f, -1.5f))
            '\u201E' -> listOf(line(0.05f, -0.1f, 0f, 0.25f), line(0.27f, -0.1f, 0.22f, 0.25f))
            '/' -> listOf(line(0.7f, -1.85f, 0f, 0.2f))
            '!' -> listOf(line(0.08f, -1.85f, 0.03f, -0.5f), line(0f, -0.08f, 0.04f, -0.05f))
            '(' -> listOf(bow(0.35f, 0f))
            ')' -> listOf(bow(0f, 0.35f))
            else -> return null
        }
        return Letter(c, drawn, emptyList(), before = false, after = false)
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float) =
        Track(FloatArray(12) { val a = (it / 2) / 5f; if (it % 2 == 0) x0 + (x1 - x0) * a else y0 + (y1 - y0) * a })

    private fun bow(ends: Float, middle: Float) = Track(
        FloatArray(34) { i ->
            val a = (i / 2) / 16f
            if (i % 2 == 0) middle + (ends - middle) * (2 * a - 1).let { it * it } else -1.8f + 2.1f * a
        },
    )

    companion object {
        /** How often a letter has to turn up before it is trusted: once may be a word that was read wrongly. Capitals are rare, so they need not. */
        private const val SEEN = 2

        /** Learns from [lines] of words. */
        fun learn(lines: List<List<InkedWord>>): Hand = Hand(
            cut(lines.flatMap { line -> Rule.of(line)?.let { rule -> line.map { it to rule } }.orEmpty() }),
        )
    }
}

/**
 * Writes a line from paper anew. Every word starts where it did, on the same line and as tall as
 * before. Null for a word that has to stay as it is, because [hand] lacks one of its letters.
 */
fun rewrite(line: List<InkedWord>, hand: Hand, seed: Int): List<List<Track>?> {
    val rule = Rule.of(line) ?: return line.map { null }
    val height = rule.height
    return line.mapIndexed { i, word ->
        val made = hand.write(word.text, seed * 31 + i) ?: return@mapIndexed null
        val wide = made.maxOf { it.right } * height
        // The ink is not this word, or not all of it. What is on the paper is right in any case.
        if (word.text.length > 1 && (word.right - word.left) / wide !in 0.45f..2.2f) return@mapIndexed null
        val next = line.filter { it.left > word.left && it !== word }.minOfOrNull { it.left }
        val room = if (next == null) Float.MAX_VALUE else max(next - word.left - 0.45f * height, 0.5f * (next - word.left))
        // About as wide as before, but nobody writes twice as narrow.
        val by = if (word.text.length < 2) 1f else min(((word.right - word.left) / wide).coerceIn(0.8f, 1.25f), max(0.55f, room / wide))
        made.map { t -> t.moved { x, y -> (word.left + x * height * by).let { it to rule.base(it) + y * height } } }
    }
}
