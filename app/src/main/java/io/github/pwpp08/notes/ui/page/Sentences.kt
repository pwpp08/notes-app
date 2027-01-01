package io.github.pwpp08.notes.ui.page

import kotlin.math.hypot
import kotlin.math.max

/** How far around a tap on a canvas writing is looked through, in page units. */
internal const val NEAR = 1500f

/**
 * The strokes of the handwritten word at ([x], [y]), or of the whole [sentence] it is in. Null when
 * no word is within [slop] of the point. Words are those that reflow finds.
 */
fun writtenAt(strokes: List<ReflowStroke>, x: Float, y: Float, sentence: Boolean, slop: Float): Set<String>? {
    val writing = withoutRules(strokes)
    val plan = ReflowPlan.of(writing)
    fun away(b: Bounds) = hypot(max(0f, max(b.left - x, x - b.right)), max(0f, max(b.top - y, y - b.bottom)))
    // Where boxes overlap, the word whose middle is nearest was meant.
    val at = plan.words.indices.filter { away(plan.words[it].bounds) <= slop }
        .minWithOrNull(compareBy({ away(plan.words[it].bounds) }, { hypot(x - plan.words[it].bounds.centerX, y - plan.words[it].bounds.centerY) }))
        ?: return null
    if (!sentence) return plan.words[at].ids.toSet()

    val boxes = writing.associate { it.id to it.bounds }
    fun endsAfter(i: Int): Boolean {
        val word = plan.words[i]
        val next = plan.words[i + 1]
        if (endsWithStop(word, boxes, plan.scale)) return true
        // A blank line, or writing far off to the side, is something else.
        return if (next.line == word.line) next.bounds.left - word.bounds.right > FAR * plan.scale
        else lineBox(plan, next.line).top - lineBox(plan, word.line).bottom > BLANK * plan.scale
    }
    var from = at
    while (from > 0 && !endsAfter(from - 1)) from--
    var to = at
    while (to < plan.words.lastIndex && !endsAfter(to)) to++
    return plan.words.subList(from, to + 1).flatMapTo(HashSet()) { it.ids }
}

/** Gaps, in letter heights, that end a sentence without a full stop. */
private const val FAR = 5f
private const val BLANK = 2f

private fun lineBox(plan: ReflowPlan, line: Int) = plan.words.filter { it.line == line }.map { it.bounds }.reduce(Bounds::plus)

/** Underlines and ruled lines drawn by hand would tie words together. */
private fun withoutRules(strokes: List<ReflowStroke>): List<ReflowStroke> {
    if (strokes.isEmpty()) return strokes
    val heights = strokes.map { it.bounds.bottom - it.bounds.top }.sorted()
    val usual = max(heights[heights.size / 2], 1f)
    return strokes.filterNot {
        val tall = it.bounds.bottom - it.bounds.top
        it.bounds.right - it.bounds.left > 5 * usual && tall < 0.5f * usual
    }
}

/**
 * Whether a word ends in a full stop, a question mark or an exclamation mark: its last stroke is a
 * dot on the line. A comma reaches below it, and a colon has a second dot above.
 */
private fun endsWithStop(word: ReflowWord, boxes: Map<String, Bounds>, scale: Float): Boolean {
    val strokes = word.ids.mapNotNull(boxes::get)
    fun Bounds.isDot() = max(right - left, bottom - top) <= 0.3f * scale
    val dot = strokes.maxByOrNull { it.centerX } ?: return false
    if (!dot.isDot()) return false
    // The line as it runs under this word, since a long line may climb or fall.
    val letters = strokes.filter { it.bottom - it.top >= 0.5f * scale && it != dot }.map { it.bottom }.sorted()
    val baseline = if (letters.isEmpty()) word.bounds.top - word.baselineOffset else letters[letters.size / 2]
    if (dot.centerY !in baseline - 0.35f * scale..baseline + 0.25f * scale) return false
    return strokes.none { it != dot && it.isDot() && it.bottom < dot.top && it.right >= dot.left && it.left <= dot.right }
}
