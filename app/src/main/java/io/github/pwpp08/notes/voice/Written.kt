package io.github.pwpp08.notes.voice

import io.github.pwpp08.notes.ui.page.Bounds
import kotlin.math.hypot

/** A stroke that was written during a recording: when the pen went down, and where it went. */
class Written(val id: String, val at: Long, val box: Bounds) {
    val height get() = box.bottom - box.top
}

/** Strokes of one word are written within this many milliseconds of each other. */
private const val TOGETHER = 6_000

/**
 * The strokes that make up the word [touched] belongs to: what was written soon before or after
 * it, on the same line and closer to it than words are apart.
 */
fun wordOf(touched: Written, around: List<Written>): List<Written> {
    val near = around.filter { it.id != touched.id }.toMutableList()
    val usual = (near.map { it.height } + touched.height).sorted().let { it[it.size / 2] }
    val word = mutableListOf(touched)
    while (true) {
        // By the tallest stroke and not by the whole word, or a word that took in a line would take in the next.
        val tall = maxOf(usual, word.maxOf { it.height })
        val box = word.map { it.box }.reduce(Bounds::plus)
        val more = near.filter { s ->
            val gap = maxOf(s.box.left - box.right, box.left - s.box.right)
            gap < 0.35f * tall && s.box.centerY in touched.box.centerY - 0.85f * tall..touched.box.centerY + 0.85f * tall &&
                word.any { kotlin.math.abs(it.at - s.at) <= TOGETHER }
        }
        if (more.isEmpty()) return word
        word += more
        near -= more.toSet()
    }
}

/** How far a point is from a path of x and y in turn. */
fun distance(x: Float, y: Float, path: FloatArray): Float {
    if (path.size < 2) return Float.MAX_VALUE
    var least = hypot(x - path[0], y - path[1])
    for (i in 2 until path.size step 2) {
        val dx = path[i] - path[i - 2]
        val dy = path[i + 1] - path[i - 1]
        val long = dx * dx + dy * dy
        val t = if (long == 0f) 0f else (((x - path[i - 2]) * dx + (y - path[i - 1]) * dy) / long).coerceIn(0f, 1f)
        least = minOf(least, hypot(x - path[i - 2] - t * dx, y - path[i - 1] - t * dy))
    }
    return least
}
