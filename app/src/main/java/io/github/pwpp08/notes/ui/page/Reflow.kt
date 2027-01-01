package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.data.Affine
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One stroke to reflow, with its upright box in document coordinates. */
data class ReflowStroke(val id: String, val bounds: Bounds)

/**
 * Strokes that belong to one handwritten word and move together.
 * [baselineOffset] is `bounds.top - lineBaseline` on the word's original line, so ascenders
 * and descenders keep their place when words from different lines share a new line.
 * [line] counts the lines it was written on, from the top.
 */
data class ReflowWord(
    val ids: List<String>,
    val bounds: Bounds,
    val baselineOffset: Float,
    val line: Int = 0,
)

/**
 * Result of laying out handwritten words for a target width.
 * [moves] maps every input stroke id to the translation that puts it in its new place.
 * [bounds] is the upright box around all moved strokes, or null when there are no strokes.
 * [lines] holds the wrapped words in their new positions, top to bottom.
 */
data class ReflowResult(
    val moves: Map<String, Affine>,
    val bounds: Bounds?,
    val lines: List<List<ReflowWord>>,
)

/** Horizontal alignment applied when laying out reflowed handwritten lines. */
enum class InkAlign { Left, Center, Right }

/** Vertical line spacing multiplier for reflowed handwritten lines. */
enum class InkSpacing(val factor: Float) { Compact(0.82f), Normal(1f), Wide(1.35f) }

/**
 * Clustered words and spacing metrics for a set of handwritten strokes.
 * Build once with [ReflowPlan.of] at the start of a handle drag, then call [layout]
 * on each move without re-clustering.
 */
class ReflowPlan internal constructor(
    val words: List<ReflowWord>,
    val originLeft: Float,
    val originTop: Float,
    val originalBounds: Bounds?,
    val scale: Float,
    val wordGap: Float,
    val lineStep: Float,
) {
    val isEmpty: Boolean get() = words.isEmpty()

    /** Minimum width needed for the widest single word. */
    val minWidth: Float = words.maxOfOrNull { it.bounds.wide } ?: 0f

    private val strokeCount: Int = words.sumOf { it.ids.size }

    /** How many lines it was written on. */
    val lineCount: Int = words.map { it.line }.distinct().size

    /**
     * Opens or closes the gaps between the written lines, all by the same amount, so that the last
     * line moves down by [by]. No word moves sideways and the first line stays. Lines close no
     * further than a letter height from baseline to baseline.
     */
    fun spread(by: Float): ReflowResult {
        val lines = words.groupBy { it.line }.toSortedMap().values.toList()
        // A word's top lies [ReflowWord.baselineOffset] from the baseline of its line.
        val baselines = lines.map { line -> line.first().let { it.bounds.top - it.baselineOffset } }
        val closest = baselines.zipWithNext { above, below -> below - above }.minOrNull()
        val extra = if (closest == null || !by.isFinite()) 0f else max(by / (lines.size - 1), min(0f, scale - closest))
        val moves = LinkedHashMap<String, Affine>(strokeCount)
        val placed = lines.mapIndexed { i, line ->
            val dy = i * extra
            val move = Affine.move(0f, dy)
            line.map { word ->
                for (id in word.ids) moves[id] = move
                word.copy(bounds = word.bounds.run { Bounds(left, top + dy, right, bottom + dy) })
            }
        }
        val all = placed.flatten().map { it.bounds }
        return ReflowResult(moves, if (all.isEmpty()) null else all.reduce(Bounds::plus), placed)
    }

    /**
     * Greedily wraps [words] into lines fitting within [targetWidth], anchored at
     * ([originLeft], [originTop]). A single word wider than [targetWidth] stays whole on its own line.
     */
    fun layout(
        targetWidth: Float,
        originLeft: Float = this.originLeft,
        originTop: Float = this.originTop,
        align: InkAlign = InkAlign.Left,
        spacing: InkSpacing = InkSpacing.Normal,
    ): ReflowResult {
        if (words.isEmpty()) return ReflowResult(emptyMap(), null, emptyList())

        val maxWidth = if (targetWidth.isFinite()) max(0f, targetWidth) else 0f
        val left = if (originLeft.isFinite()) originLeft else this.originLeft
        val top = if (originTop.isFinite()) originTop else this.originTop

        val wrapped = mutableListOf<MutableList<ReflowWord>>()
        var current = mutableListOf<ReflowWord>()
        var lineWidth = 0f
        for (word in words) {
            val w = word.bounds.wide
            if (current.isEmpty()) {
                current += word
                lineWidth = w
            } else if (lineWidth + wordGap + w <= maxWidth + WIDTH_EPSILON) {
                current += word
                lineWidth += wordGap + w
            } else {
                wrapped += current
                current = mutableListOf(word)
                lineWidth = w
            }
        }
        if (current.isNotEmpty()) wrapped += current

        val lineWidths = wrapped.map { line ->
            line.sumOf { it.bounds.wide.toDouble() }.toFloat() + wordGap * (line.size - 1).coerceAtLeast(0)
        }
        val containerWidth = max(maxWidth, lineWidths.maxOrNull() ?: 0f)
        val effectiveStep = lineStep * spacing.factor
        val minLineGap = max(2f, 0.15f * scale * spacing.factor)
        val moves = LinkedHashMap<String, Affine>(strokeCount)
        var overallBounds: Bounds? = null
        var prevBaseline = 0f
        var prevBottom = 0f
        val placedLines = ArrayList<List<ReflowWord>>(wrapped.size)

        for ((lineIdx, line) in wrapped.withIndex()) {
            val maxAscent = line.maxOf { -it.baselineOffset }
            val baseline = if (lineIdx == 0) {
                top + maxAscent
            } else {
                max(prevBaseline + effectiveStep, prevBottom + minLineGap + maxAscent)
            }

            val lineW = lineWidths[lineIdx]
            var cursorX = when (align) {
                InkAlign.Left -> left
                InkAlign.Center -> left + (containerWidth - lineW) / 2f
                InkAlign.Right -> left + (containerWidth - lineW)
            }
            var lineBottom = Float.NEGATIVE_INFINITY
            val placedWords = ArrayList<ReflowWord>(line.size)

            for (word in line) {
                val dx = cursorX - word.bounds.left
                val dy = (baseline + word.baselineOffset) - word.bounds.top
                val move = Affine.move(dx, dy)
                for (id in word.ids) moves[id] = move

                val movedBox = Bounds(
                    word.bounds.left + dx,
                    word.bounds.top + dy,
                    word.bounds.right + dx,
                    word.bounds.bottom + dy,
                )
                overallBounds = if (overallBounds == null) movedBox else overallBounds + movedBox
                lineBottom = max(lineBottom, movedBox.bottom)
                placedWords += word.copy(bounds = movedBox)
                cursorX = movedBox.right + wordGap
            }

            placedLines += placedWords
            prevBaseline = baseline
            prevBottom = lineBottom
        }

        return ReflowResult(moves, overallBounds, placedLines)
    }

    companion object {
        private const val WIDTH_EPSILON = 0.01f

        /** Clusters [strokes] into lines and words and estimates spacing metrics. */
        fun of(strokes: List<ReflowStroke>): ReflowPlan {
            if (strokes.isEmpty()) {
                return ReflowPlan(
                    words = emptyList(),
                    originLeft = 0f,
                    originTop = 0f,
                    originalBounds = null,
                    scale = 1f,
                    wordGap = 0f,
                    lineStep = 0f,
                )
            }

            val overall = strokes.map { it.bounds }.reduce(Bounds::plus)
            val scale = estimateScale(strokes)
            val rows = clusterLines(strokes, scale)
            val clumpsByRow = rows.map { clumpsOf(it.allStrokes, scale) }
            val wordGapThreshold = estimateWordThreshold(clumpsByRow, scale)

            val allWords = mutableListOf<ReflowWord>()
            val observedWordGaps = mutableListOf<Float>()
            val lineHeights = mutableListOf<Float>()
            val baselines = mutableListOf<Float>()

            for ((line, pair) in rows.zip(clumpsByRow).withIndex()) {
                val (row, clumps) = pair
                val baseline = row.baseline
                baselines += baseline
                lineHeights += row.allStrokes.map { it.bounds }.reduce(Bounds::plus).tall

                val rowWords = mutableListOf<ReflowWord>()
                var currentIds = mutableListOf<String>()
                var currentBox: Bounds? = null

                for (clump in clumps) {
                    val prevBox = currentBox
                    if (prevBox != null && clump.box.left - prevBox.right >= wordGapThreshold) {
                        rowWords += ReflowWord(currentIds, prevBox, prevBox.top - baseline, line)
                        observedWordGaps += clump.box.left - prevBox.right
                        currentIds = clump.ids.toMutableList()
                        currentBox = clump.box
                    } else {
                        currentIds.addAll(clump.ids)
                        currentBox = if (prevBox == null) clump.box else prevBox + clump.box
                    }
                }
                if (currentBox != null) {
                    rowWords += ReflowWord(currentIds, currentBox, currentBox.top - baseline, line)
                }
                allWords += rowWords
            }

            val wordGap = if (observedWordGaps.isNotEmpty()) {
                median(observedWordGaps).coerceIn(0.35f * scale, 2.0f * scale)
            } else {
                0.7f * scale
            }

            val medianLineHeight = max(median(lineHeights), scale)
            val observedSteps = (1 until baselines.size)
                .map { baselines[it] - baselines[it - 1] }
                .filter { it > 0f }
            val lineStep = if (observedSteps.isNotEmpty()) {
                median(observedSteps).coerceIn(1.1f * scale, 4.0f * scale)
            } else {
                max(medianLineHeight * 1.35f, scale * 1.6f)
            }

            return ReflowPlan(
                words = allWords,
                originLeft = overall.left,
                originTop = overall.top,
                originalBounds = overall,
                scale = scale,
                wordGap = wordGap,
                lineStep = lineStep,
            )
        }
    }
}

/**
 * Rewraps handwritten strokes into lines fitting within [targetWidth], keeping each word's
 * strokes together. For interactive dragging, build a [ReflowPlan] once with [ReflowPlan.of]
 * and call [ReflowPlan.layout] on each frame.
 */
fun reflow(
    strokes: List<ReflowStroke>,
    targetWidth: Float,
    originLeft: Float? = null,
    originTop: Float? = null,
): ReflowResult {
    val plan = ReflowPlan.of(strokes)
    return plan.layout(
        targetWidth = targetWidth,
        originLeft = originLeft ?: plan.originLeft,
        originTop = originTop ?: plan.originTop,
    )
}

private val Bounds.wide get() = max(0f, right - left)
private val Bounds.tall get() = max(0f, bottom - top)

private fun Bounds.away(other: Bounds): Float =
    hypot(max(0f, max(left - other.right, other.left - right)), max(0f, max(top - other.bottom, other.top - bottom)))

private fun median(values: List<Float>): Float {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
}

/** Typical letter height across the selection, ignoring dots and crossbars. */
private fun estimateScale(strokes: List<ReflowStroke>): Float {
    val heights = strokes.map { it.bounds.tall }.sorted()
    val p75 = heights[(heights.size * 3) / 4]
    val tallish = heights.filter { it >= 0.3f * p75 && it > 0f }
    return if (tallish.isEmpty()) max(p75, 1f) else max(median(tallish), 1f)
}

/** Dot of an i, accent, apostrophe, comma or short crossbar: too small to place on a line by itself. */
private fun ReflowStroke.isSmall(scale: Float): Boolean =
    max(bounds.wide, bounds.tall) <= 0.55f * scale || (bounds.tall < 0.3f * scale && bounds.wide < 1.5f * scale)

/**
 * Splits [strokes] into letter bodies and marks, which join a line or a word but never start one.
 * Small strokes are marks. So is a narrow one hanging just over another stroke: a long Hungarian
 * accent is taller than a dot, and left as a letter it starts a line of its own above the writing,
 * which then takes the t's and k's with it.
 */
private fun marksApart(strokes: List<ReflowStroke>, scale: Float): Pair<List<ReflowStroke>, List<ReflowStroke>> {
    val (marks, bodies) = strokes.partition { s -> s.isSmall(scale) || strokes.any { s.hangsOver(it, scale) } }
    return if (bodies.isEmpty()) strokes to emptyList() else bodies to marks
}

private fun ReflowStroke.hangsOver(other: ReflowStroke, scale: Float): Boolean =
    bounds.wide <= 0.7f * scale && bounds.tall <= scale &&
        bounds.left <= other.bounds.right + 0.25f * scale && bounds.right >= other.bounds.left - 0.25f * scale &&
        bounds.bottom <= other.bounds.centerY && other.bounds.top - bounds.bottom <= 0.8f * scale

private class LineRow(first: ReflowStroke) {
    val main = mutableListOf(first)
    val small = mutableListOf<ReflowStroke>()
    private var top = first.bounds.top
    private var bottom = first.bounds.bottom

    val allStrokes: List<ReflowStroke> get() = main + small

    /** Estimated baseline of this line from the bottom edges of its main strokes. */
    val baseline: Float get() = median(main.map { it.bounds.bottom })

    /** Vertical overlap ratio with the recent end of this line, or null if it belongs elsewhere. */
    fun overlapWith(stroke: ReflowStroke, scale: Float): Float? {
        val shared = min(bottom, stroke.bounds.bottom) - max(top, stroke.bounds.top)
        val denom = max(min(bottom - top, stroke.bounds.tall), 0.3f * scale)
        return (shared / denom).takeIf { it >= 0.35f }
    }

    fun addMain(stroke: ReflowStroke) {
        main += stroke
        // Follow a gently climbing or falling line without letting one tall letter pull it off.
        val lately = main.takeLast(5)
        top = lately.map { it.bounds.top }.average().toFloat()
        bottom = lately.map { it.bounds.bottom }.average().toFloat()
    }
}

private fun clusterLines(strokes: List<ReflowStroke>, scale: Float): List<LineRow> {
    val (main, small) = marksApart(strokes, scale)

    val rows = mutableListOf<LineRow>()
    for (stroke in main.sortedBy { it.bounds.left }) {
        val best = rows.mapNotNull { row -> row.overlapWith(stroke, scale)?.let { row to it } }
            .maxByOrNull { it.second }?.first
        if (best != null) best.addMain(stroke) else rows += LineRow(stroke)
    }

    // Attach dots, accents, crossbars and punctuation to the line of their nearest letter.
    for (s in small) {
        val nearest = rows.minByOrNull { row -> row.main.minOf { it.bounds.away(s.bounds) } }
        val dist = nearest?.main?.minOf { it.bounds.away(s.bounds) } ?: Float.MAX_VALUE
        if (nearest != null && dist <= 2.0f * scale) {
            nearest.small += s
        } else {
            rows += LineRow(s)
        }
    }

    return rows.sortedBy { it.baseline }
}

private class StrokeClump(val box: Bounds, val ids: List<String>)

/** Merges horizontally overlapping strokes on a line into clumps, keeping dots and accents with their letter. */
private fun clumpsOf(strokes: List<ReflowStroke>, scale: Float): List<StrokeClump> {
    val (main, small) = marksApart(strokes, scale)
    val clumps = mutableListOf<StrokeClump>()
    for (s in main.sortedBy { it.bounds.left }) {
        val last = clumps.lastOrNull()
        if (last != null && s.bounds.left <= last.box.right) {
            clumps[clumps.lastIndex] = StrokeClump(last.box + s.bounds, last.ids + s.id)
        } else {
            clumps += StrokeClump(s.bounds, listOf(s.id))
        }
    }
    for (s in small) {
        val idx = clumps.indices.minByOrNull { i -> clumps[i].box.away(s.bounds) } ?: break
        val target = clumps[idx]
        clumps[idx] = StrokeClump(target.box + s.bounds, target.ids + s.id)
    }
    return clumps.sortedBy { it.box.left }
}

/**
 * Horizontal gap threshold separating letters from words.
 * Finds the widest jump between intra-word gaps and inter-word gaps when both are present,
 * falling back to 0.55x letter height for cursive or single-word selections.
 */
private fun estimateWordThreshold(clumpsByRow: List<List<StrokeClump>>, scale: Float): Float {
    val gaps = buildList {
        for (clumps in clumpsByRow) {
            for (i in 1 until clumps.size) {
                val gap = clumps[i].box.left - clumps[i - 1].box.right
                if (gap > 0f && gap <= 3.0f * scale) add(gap)
            }
        }
    }.sorted()

    var bestScore = 0f
    var bestThreshold: Float? = null
    for (i in 1 until gaps.size) {
        val a = gaps[i - 1]
        val b = gaps[i]
        val jump = b - a
        val isWordSplit = a < 0.75f * scale && (
            b >= 0.55f * scale || (b >= 0.40f * scale && b >= 3f * a && jump >= 0.30f * scale)
        )
        val score = jump / max(a, 1f)
        if (isWordSplit && jump >= 0.15f * scale && score > bestScore) {
            bestScore = score
            bestThreshold = (a + b) / 2f
        }
    }
    return bestThreshold ?: (0.55f * scale)
}
