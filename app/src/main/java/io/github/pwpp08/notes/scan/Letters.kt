package io.github.pwpp08.notes.scan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One movement of the pen. [points] has x and y in turn; [pressure] one value for each point, or null. */
class Track(val points: FloatArray, val pressure: FloatArray? = null) {
    val size get() = points.size / 2
    fun x(i: Int) = points[2 * i]
    fun y(i: Int) = points[2 * i + 1]
    val left by lazy { (0 until size).minOf(::x) }
    val right by lazy { (0 until size).maxOf(::x) }
    val top by lazy { (0 until size).minOf(::y) }
    val bottom by lazy { (0 until size).maxOf(::y) }

    fun part(from: Int, to: Int) = Track(points.copyOfRange(2 * from, 2 * to), pressure?.copyOfRange(from, to))
    fun moved(change: (Float, Float) -> Pair<Float, Float>) = Track(
        FloatArray(points.size).also { out -> for (i in 0 until size) change(x(i), y(i)).let { (a, b) -> out[2 * i] = a; out[2 * i + 1] = b } }, pressure,
    )
}

/** A word, what it says and the strokes it is made of, in the order they were written. */
class InkedWord(val text: String, val tracks: List<Track>) {
    val left = tracks.minOf { it.left }
    val right = tracks.maxOf { it.right }
    val top = tracks.minOf { it.top }
    val bottom = tracks.maxOf { it.bottom }
}

/** How far letters reach, in heights of a small x: up from the line they stand on, and down below it. */
internal object Shapes {
    private const val TALL = "bdfhkl"
    private const val DEEP = "gjpqy"

    fun plain(c: Char) = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD)[0]
    fun accented(c: Char) = plain(c) != c

    fun up(c: Char): Float = when {
        c.isUpperCase() -> if (accented(c)) 2.4f else 1.85f
        accented(c) -> 1.75f
        c in TALL -> 1.95f
        c == 't' -> 1.65f
        c == 'i' || c == 'j' -> 1.6f
        c.isDigit() || c in "?!/()[]{}%&\"'*" -> 1.8f
        c in ".,_" -> 0.15f
        c in "-=~+" -> 0.8f
        c == ':' || c == ';' -> 1f
        else -> 1f
    }

    fun down(c: Char): Float = when {
        plain(c) in DEEP -> 0.8f
        c in ",;" -> 0.35f
        c in "()[]{}/" -> 0.3f
        c in "\"'*" -> -1.2f
        c in "-=~+" -> -0.4f
        else -> 0f
    }

    fun wide(c: Char): Float = when (plain(c).let { if (c.isUpperCase()) it.lowercaseChar() else it }) {
        'i', 'l', 'j' -> 0.35f
        'f', 't', 'r' -> 0.65f
        'm', 'w' -> 1.5f
        '.', ',', ':', ';', '\'', '!' -> 0.15f
        '(', ')', '1' -> 0.4f
        else -> 0.95f
    } * if (c.isUpperCase()) 1.35f else 1f

    /** Written as an addition: a dot, an accent or a bar, often once the word is finished. */
    fun marked(c: Char) = c in "ijtfTFAEH" || accented(c)
}

/**
 * The line that words stand on, and how tall a small letter is on it. Worked out from how far each
 * word reaches up and down, given which letters it has.
 */
class Rule(private val at: Float, private val slope: Float, val height: Float) {
    fun base(x: Float) = at + slope * x

    companion object {
        /** Null when the words do not tell. */
        fun of(words: List<InkedWord>): Rule? {
            val told = words.filter { w -> w.text.any { it.isLetterOrDigit() } }.ifEmpty { return null }
            val middle = told.map { (it.left + it.right) / 2 }.average().toFloat()
            // Each word gives two equations: its top and its bottom, in base, slope and height.
            class Row(val x: Float, val k: Float, val y: Float, var weight: Float)
            val rows = told.flatMap { w ->
                val x = (w.left + w.right) / 2 - middle
                val much = min(4, w.text.length).toFloat()
                listOf(Row(x, -w.text.maxOf(Shapes::up), w.top, much), Row(x, w.text.maxOf(Shapes::down), w.bottom, much))
            }
            val sloped = told.size >= 3
            var found = FloatArray(3)
            repeat(4) {
                val m = Array(3) { DoubleArray(4) }
                for (r in rows) {
                    val v = doubleArrayOf(1.0, if (sloped) r.x.toDouble() else 0.0, r.k.toDouble())
                    for (i in 0..2) {
                        for (j in 0..2) m[i][j] += r.weight * v[i] * v[j]
                        m[i][3] += r.weight * v[i] * r.y
                    }
                }
                if (!sloped) m[1][1] += 1.0
                found = solve(m) ?: return null
                val off = rows.map { abs(it.y - found[0] - found[1] * it.x - found[2] * it.k) }
                val usual = max(off.sorted()[off.size / 2], 0.01f)
                for ((r, o) in rows.zip(off)) r.weight = r.weight.coerceAtLeast(0.2f) / (1 + (o / (2 * usual)).let { it * it })
            }
            if (found[2] <= 0) return null
            return Rule(found[0] - found[1] * middle, found[1], found[2])
        }

        private fun solve(m: Array<DoubleArray>): FloatArray? {
            for (i in 0..2) {
                val best = (i..2).maxBy { abs(m[it][i]) }
                if (abs(m[best][i]) < 1e-9) return null
                m[i] = m[best].also { m[best] = m[i] }
                for (j in 0..2) if (j != i) {
                    val by = m[j][i] / m[i][i]
                    for (k in i..3) m[j][k] -= by * m[i][k]
                }
            }
            return FloatArray(3) { (m[it][3] / m[it][it]).toFloat() }
        }
    }
}

/**
 * One letter out of a word. The tracks are measured in heights of a small x, from the line the
 * word stands on and from the left edge of the word. [before] and [after] say whether the pen
 * stayed down between it and its neighbors.
 */
class Letter(val char: Char, internal val body: List<Track>, internal val marks: List<Track>, val before: Boolean, val after: Boolean) {
    val tracks = body + marks
    val left = tracks.minOf { it.left }
    val right = tracks.maxOf { it.right }

    /** How unlike the same letter elsewhere it is. Lower is better. */
    var oddity = 0f

    internal val sketch: FloatArray by lazy { sketchOf(body) }
}

private const val SPOTS = 24

/** The path of the pen as a fixed number of places, evenly apart, so that two letters can be compared. */
internal fun sketchOf(tracks: List<Track>): FloatArray {
    var all = 0f
    for (t in tracks) for (i in 1 until t.size) all += kotlin.math.hypot(t.x(i) - t.x(i - 1), t.y(i) - t.y(i - 1))
    val left = tracks.minOf { it.left }
    val out = FloatArray(2 * SPOTS)
    var n = 0
    var gone = 0f
    fun put(x: Float, y: Float) { out[2 * n] = x - left; out[2 * n + 1] = y; n++ }
    for (t in tracks) {
        if (n < SPOTS && n * all / (SPOTS - 1) <= gone) put(t.x(0), t.y(0))
        for (i in 1 until t.size) {
            val step = kotlin.math.hypot(t.x(i) - t.x(i - 1), t.y(i) - t.y(i - 1))
            while (n < SPOTS && step > 0 && n * all / (SPOTS - 1) <= gone + step) {
                val a = (n * all / (SPOTS - 1) - gone) / step
                put(t.x(i - 1) + a * (t.x(i) - t.x(i - 1)), t.y(i - 1) + a * (t.y(i) - t.y(i - 1)))
            }
            gone += step
        }
    }
    val end = tracks.last().let { it.x(it.size - 1) to it.y(it.size - 1) }
    while (n < SPOTS) put(end.first, end.second)
    return out
}

internal fun apart(a: FloatArray, b: FloatArray): Float {
    // The left edge depends on a stroke that starts early, so the middle is compared.
    var dx = 0f
    for (i in a.indices step 2) dx += a[i] - b[i]
    dx /= SPOTS
    var sum = 0f
    for (i in a.indices step 2) sum += kotlin.math.hypot(a[i] - b[i] - dx, a[i + 1] - b[i + 1])
    return sum / SPOTS
}

/** A word cut into its letters. */
class LearnedWord(val text: String, val letters: List<Letter>)

/**
 * Finds which part of a word is which letter, for a whole collection of words by one person. At
 * first it only knows how wide and tall each letter should be. Then it compares: whatever keeps
 * turning up under the same letter is how this person writes it.
 */
internal fun cut(words: List<Pair<InkedWord, Rule>>): List<LearnedWord> {
    val ready = words.mapNotNull { (w, r) -> Cutter.of(w, r) }
    var known = emptyMap<Char, List<Letter>>()
    var best = emptyList<LearnedWord>()
    repeat(4) {
        best = ready.mapNotNull { it.cut(known) }
        known = best.flatMap { it.letters }.groupBy { it.char }.mapValues { (_, all) -> models(all) }
    }
    return best
}

/** The letters that are most like the others of their kind. Sets how odd each one is. */
private fun models(all: List<Letter>): List<Letter> {
    val some = if (all.size > 60) List(60) { all[it * all.size / 60] } else all
    for (a in all) {
        val near = some.filter { it !== a }.map { apart(a.sketch, it.sketch) }.sorted().take(max(1, some.size / 4))
        a.oddity = if (near.isEmpty()) UNSURE else near.average().toFloat()
    }
    return all.sortedBy { it.oddity }.take(max(2, min(8, all.size / 3)))
}

/** Tracks one after the other, as one that never leaves the paper. */
internal fun merge(parts: List<Track>) = Track(
    parts.map { it.points }.reduce { x, y -> x + y },
    if (parts.any { it.pressure == null }) null else parts.map { it.pressure!! }.reduce { x, y -> x + y },
)

/** How odd a letter is that was seen only once. */
internal const val UNSURE = 0.3f

private class Cutter(private val text: String, private val pieces: List<Piece>, private val marks: List<Track>) {
    /** Ink that is not cut any further. [joined] when the pen stayed down since the one before. */
    class Piece(val track: Track, val joined: Boolean)

    fun cut(known: Map<Char, List<Letter>>): LearnedWord? {
        val n = text.length
        val k = pieces.size
        if (k < n) return null
        val cost = Array(n + 1) { FloatArray(k + 1) { Float.MAX_VALUE } }
        val from = Array(n + 1) { IntArray(k + 1) }
        cost[0][0] = 0f
        for (i in 0 until n) for (a in i..k - (n - i)) if (cost[i][a] < Float.MAX_VALUE) for (b in a + 1..min(k - (n - i - 1), a + MOST)) {
            if (i == n - 1 && b != k && k - a <= MOST) continue
            val c = cost[i][a] + price(text[i], a, b, known[text[i]])
            if (c < cost[i + 1][b]) {
                cost[i + 1][b] = c
                from[i + 1][b] = a
            }
        }
        if (cost[n][k] == Float.MAX_VALUE) return null
        val ends = IntArray(n + 1)
        ends[n] = k
        for (i in n downTo 1) ends[i - 1] = from[i][ends[i]]
        val tracks = List(n) { i -> join(ends[i], ends[i + 1]) }
        val own = List(n) { ArrayList<Track>() }
        for (m in marks) {
            val x = (m.left + m.right) / 2
            fun off(i: Int) = tracks[i].let { t -> abs((t.minOf { it.left } + t.maxOf { it.right }) / 2 - x) }
            val i = text.indices.minBy { off(it) + if (Shapes.marked(text[it])) 0f else 0.8f }
            own[i] += m
        }
        return LearnedWord(text, List(n) { i -> Letter(text[i], tracks[i], own[i], pieces[ends[i]].joined, ends[i + 1] < k && pieces[ends[i + 1]].joined) })
    }

    private fun price(c: Char, a: Int, b: Int, models: List<Letter>?): Float {
        val tracks = join(a, b)
        val left = tracks.minOf { it.left }
        val right = tracks.maxOf { it.right }
        val top = tracks.minOf { it.top }
        val bottom = tracks.maxOf { it.bottom }
        // A dot or an accent is not among the pieces, and a bar may not be either.
        val body = if (Shapes.accented(c) || c in "ij") (if (c.isUpperCase()) 1.85f else 1f) else Shapes.up(c)
        val guess = 0.5f * abs(right - left - Shapes.wide(c)) / (0.4f + Shapes.wide(c)) + 0.35f * abs(-top - body) + 0.35f * abs(bottom - Shapes.down(c))
        if (models == null) return guess
        val sketch = sketchOf(tracks)
        return 0.25f * guess + 1.6f * models.minOf { apart(sketch, it.sketch) }
    }

    /** The pieces from [a] up to [b], put together again where the pen stayed down. */
    private fun join(a: Int, b: Int): List<Track> = buildList {
        var i = a
        while (i < b) {
            var j = i + 1
            while (j < b && pieces[j].joined) j++
            add(if (j == i + 1) pieces[i].track else merge(pieces.subList(i, j).map { it.track }))
            i = j
        }
    }

    companion object {
        private const val MOST = 9

        /** A dot, an accent or a bar that lies above or across what else is there. */
        fun isMark(t: Track, all: List<Track>): Boolean {
            val others = all.filter { it !== t }.ifEmpty { return false }
            val wide = t.right - t.left
            val tall = t.bottom - t.top
            if (t.bottom < -1.02f && max(wide, tall) < 0.85f && others.any { it.bottom > -0.9f && it.left < t.right + 0.5f && it.right > t.left - 0.5f }) return true
            // The bar of a t.
            return tall < 0.35f && wide > 0.25f && t.bottom < -0.6f && others.any { it.top < t.top - 0.1f && it.bottom > t.bottom + 0.4f && it.left < t.right && it.right > t.left }
        }

        fun of(word: InkedWord, rule: Rule): Cutter? {
            val h = rule.height
            val tracks = word.tracks.filter { it.size > 0 }.map { t -> even(t.moved { x, y -> (x - word.left) / h to (y - rule.base(x)) / h }) }
            val text = word.text
            if (text.isEmpty() || tracks.isEmpty()) return null
            val wide = tracks.maxOf { it.right }
            val due = text.sumOf { Shapes.wide(it).toDouble() } + 0.2 * (text.length - 1)
            // Not what it says it is, or not one word.
            if (wide > 2.6 * due + 0.5 || wide < 0.3 * due) return null
            val marks = if (text.any(Shapes::marked)) tracks.filter { isMark(it, tracks) } else emptyList()
            val main = tracks.filter { it !in marks }.sortedBy { it.left + it.right }
            if (main.isEmpty()) return null
            val pieces = main.flatMap { t ->
                val cuts = cuts(t)
                (listOf(0) + cuts).zip(cuts + (t.size - 1)).mapIndexed { i, (a, b) -> Piece(t.part(a, b + 1), joined = i > 0) }
            }
            return Cutter(text, pieces, marks)
        }

        /** Points close and evenly apart, however fast the pen was. */
        private fun even(t: Track): Track {
            val step = 0.06f
            val points = ArrayList<Float>()
            val pressure = t.pressure?.let { ArrayList<Float>() }
            points += t.x(0)
            points += t.y(0)
            pressure?.add(t.pressure[0])
            for (i in 1 until t.size) {
                val (x0, y0) = t.x(i - 1) to t.y(i - 1)
                val n = max(1, (kotlin.math.hypot(t.x(i) - x0, t.y(i) - y0) / step).toInt())
                for (k in 1..n) {
                    val x = x0 + (t.x(i) - x0) * k / n
                    val y = y0 + (t.y(i) - y0) * k / n
                    if (n == 1 && i < t.size - 1 && kotlin.math.hypot(x - points[points.size - 2], y - points[points.size - 1]) < step / 2) continue
                    points += x
                    points += y
                    pressure?.add(t.pressure[i - 1] + (t.pressure[i] - t.pressure[i - 1]) * k / n)
                }
            }
            return Track(points.toFloatArray(), pressure?.toFloatArray())
        }

        /** Where one letter may go over into the next: all of the line so far lies to the left, and all that follows to the right. */
        private fun cuts(t: Track): List<Int> {
            val n = t.size
            if (n < 6) return emptyList()
            val before = FloatArray(n)
            val after = FloatArray(n)
            for (i in 0 until n) before[i] = max(t.x(i), if (i > 0) before[i - 1] else -Float.MAX_VALUE)
            for (i in n - 1 downTo 0) after[i] = min(t.x(i), if (i < n - 1) after[i + 1] else Float.MAX_VALUE)
            val slack = 0.12f
            fun free(i: Int) = i in 2 until n - 2 && before[i] - t.x(i) <= slack && t.x(i) - after[i] <= slack
            val out = ArrayList<Int>()
            var i = 0
            while (i < n) {
                if (!free(i)) { i++; continue }
                var end = i
                while (end + 1 < n && free(end + 1)) end++
                // Long stretches get several, at places where the line is low or flat.
                val length = t.x(end) - t.x(i)
                val count = max(1, min(4, (length / 0.3f).toInt()))
                for (c in 0 until count) {
                    val a = i + (end - i) * c / count
                    val b = i + (end - i) * (c + 1) / count
                    out += (a..b).maxBy { t.y(it) - 0.4f * abs(it - (a + b) / 2f) / (b - a + 1) }
                }
                i = end + 1
            }
            return out.distinct().sorted().filter { it > 0 && it < n - 1 }
        }
    }
}
