package io.github.pwpp08.notes.reading

import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Loop
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How often a scribble has to go to and fro. Fewer is what letters do too, such as an m. */
internal const val PASSES = 5

/** Enough for a quick scribble that goes straight back and forth, closer together than [QUICK_APART], which letters don't. */
private const val QUICK = 4
private const val QUICK_APART = 0.2f

/** A scribble that crosses lines out is no longer than this many times its passes. Joined letters run on much further. */
private const val LINE_LONG = 2.2f

/**
 * Which of [others] are scribbled out by the stroke [drawn], when it goes to and fro over them:
 * those that lie mostly under it, or else the lines and shapes that it crosses again and again.
 * Empty for anything else, so that writing over ink never deletes it.
 */
fun scribbledOut(stroke: FloatArray, others: List<Scrap>): List<Scrap> {
    if (stroke.size < 12 || others.isEmpty()) return emptyList()
    val drawn = withoutTails(stroke)
    val passes = runs(drawn, tails = true).map { Pass(drawn, it) }
    if (passes.size < QUICK) return emptyList()
    val hull = Loop(hull(drawn))
    val area = hull.bounds ?: return emptyList()
    // A wave or cursive letters have their passes further apart than a scribble.
    val apart = passes.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) / max(a.long, b.long) }.sorted()
    val spacing = apart[apart.size / 2]
    val dense = spacing <= 0.4f
    if (passes.size < PASSES && spacing > QUICK_APART) return emptyList()
    if (others.any { it.isAxisOf(drawn, passes, spacing, area) }) return emptyList()
    // The axis that a wave was drawn on lies under it as a scribbled word would.
    fun axis(b: Bounds) = max(b.wide, b.tall) > 0.6f * max(area.wide, area.tall) && min(b.wide, b.tall) < 0.2f * min(area.wide, area.tall)
    val hit = others.filter { it.box.touches(area) && (dense || !axis(it.box)) && it.points.under(hull, area) >= 0.6f }
    // A word fills the scribble. The line of a table or an axis that runs past it was not meant then.
    val word = hit.isNotEmpty() && hit.maxOf { it.box.right } - hit.minOf { it.box.left } >= 0.5f * area.wide &&
        hit.maxOf { it.box.bottom } - hit.minOf { it.box.top } >= 0.4f * area.tall
    if (dense && !word && passes.size >= PASSES && runsOn(passes) <= LINE_LONG) {
        val lines = crossedOut(drawn, passes, others - hit.toSet(), area)
        if (lines.isNotEmpty()) return hit + lines
    }
    // Writing that happens to enclose a comma or an accent does not go to and fro across it, as scribbling does.
    val crossing = passes.count { pass -> hit.any { pass.crosses(it.points, area) } }
    val meant = crossing >= 0.25f * passes.size || (word && hit.any { s -> passes.any { it.crosses(s.points, area) } })
    if (!meant || traced(drawn, hit, 0.05f * min(area.wide, area.tall))) return emptyList()
    // Dots and long accents stick out above a word that is gone, also where the scribble did not reach.
    val tall = hit.maxOf { it.box.tall }
    val dots = others.filter { s ->
        s !in hit && s.box.tall < 0.7f * tall && s.box.wide < 0.8f * tall &&
            hit.any { it.box.left - 0.2f * tall <= s.box.centerX && s.box.centerX <= it.box.right + 0.2f * tall && s.box.bottom <= it.box.centerY && it.box.top - s.box.bottom < 0.8f * tall }
    }
    return hit + dots
}

/** How far the scribble moves along while it goes to and fro, in lengths of a pass. */
private fun runsOn(passes: List<Pass>): Float {
    val long = passes.map { it.long }.sorted()[passes.size / 2]
    return hypot(passes.last().x - passes.first().x, passes.last().y - passes.first().y) / long
}

/**
 * [drawn] without a long way into the scribble or out of it, as when the pen comes flying in or
 * flicks away. Those would count as part of the area that is scribbled over.
 */
private fun withoutTails(drawn: FloatArray): FloatArray {
    val found = runs(drawn, tails = true)
    if (found.size < QUICK) return drawn
    fun long(from: Int, to: Int) = hypot(drawn[2 * to] - drawn[2 * from], drawn[2 * to + 1] - drawn[2 * from + 1])
    val usual = found.map { long(it.first, it.last) }.sorted()[found.size / 2]
    var first = found.first().first
    var last = found.last().last
    if (long(first, found.first().last) > 1.4f * usual) while (long(first, found.first().last) > 1.2f * usual) first++
    if (long(found.last().first, last) > 1.4f * usual) while (long(found.last().first, last) > 1.2f * usual) last--
    return drawn.copyOfRange(2 * first, 2 * last + 2)
}

/** A scribble across a line is lower than this, about 15 mm on a sheet, or closer together than [CURVE_APART]. */
private const val CURVE_TALL = 60f
private const val CURVE_APART = 0.15f

/**
 * Whether [drawn] is a curve in a graph and this the straight line it swings around. A steep sine is
 * as close together as a loose scribble, so what tells them apart is its size and that it never goes back.
 */
private fun Scrap.isAxisOf(drawn: FloatArray, passes: List<Pass>, spacing: Float, area: Bounds): Boolean {
    val tall = passes.map { it.long }.sorted()[passes.size / 2]
    if (spacing <= 0.4f && (tall < CURVE_TALL || spacing < CURVE_APART)) return false
    // The first and the last pass may be cut short, which would tilt the way it goes.
    val (from, to) = passes[1] to passes[passes.lastIndex - 1]
    val wayX = to.x - from.x
    val wayY = to.y - from.y
    val way = hypot(wayX, wayY)
    if (way == 0f) return false
    fun along(of: FloatArray) = FloatArray(of.size / 2) { (of[2 * it] * wayX + of[2 * it + 1] * wayY) / way }
    val curve = along(drawn)
    val far = curve.max() - curve.min()
    if ((1 until curve.size).sumOf { max(0f, curve[it - 1] - curve[it]).toDouble() } > 0.1f * far) return false
    val line = along(points)
    if (min(line.max(), curve.max()) - max(line.min(), curve.min()) < 0.5f * far) return false
    val length = (0 until points.size - 2 step 2).sumOf { hypot(points[it + 2] - points[it], points[it + 3] - points[it + 1]).toDouble() }
    if (length > 1.3f * hypot(points[points.size - 2] - points[0], points.last() - points[1])) return false
    return passes.count { it.crosses(points, area) } >= min(4f, 0.5f * passes.size)
}

/**
 * The strokes that the pen went to and fro across, however far they run on past the scribble.
 * Shading goes to and fro too, so strokes met only where the pen turns are left alone, and so is
 * what lies inside a space that is being filled up to its edges.
 */
private fun crossedOut(drawn: FloatArray, passes: List<Pass>, others: List<Scrap>, area: Bounds): List<Scrap> {
    val crossed = others.filter { s -> s.box.touches(area) && passes.count { it.crosses(s.points, area) } >= max(4f, 0.5f * passes.size) }
    if (crossed.isEmpty() || traced(drawn, crossed, max(1.5f, 0.05f * min(area.wide, area.tall)))) return emptyList()

    val edges = others - crossed.toSet()
    val ends = passes.flatMap { p -> listOf(p.x0 to p.y0, p.x1 to p.y1).map { (x, y) -> Triple(x, y, 0.12f * p.long) } }
    if (ends.count { (x, y, within) -> edges.any { it.points.near(x, y, within) } } > 0.6f * ends.size) return emptyList()
    return crossed
}

/** One way across a scribble, from where the pen turned to where it turned again. */
private class Pass(private val drawn: FloatArray, private val run: IntRange) {
    val x0 = drawn[2 * run.first]
    val y0 = drawn[2 * run.first + 1]
    val x1 = drawn[2 * run.last]
    val y1 = drawn[2 * run.last + 1]
    val x = (x0 + x1) / 2
    val y = (y0 + y1) / 2
    val long = hypot(x1 - x0, y1 - y0)

    /** Whether this pass goes across the stroke, and not just where the pen turns. */
    fun crosses(line: FloatArray, area: Bounds): Boolean {
        for (i in 0 until line.size - 2 step 2) {
            val ax = line[i]
            val ay = line[i + 1]
            val bx = line[i + 2]
            val by = line[i + 3]
            if (max(ax, bx) < area.left || min(ax, bx) > area.right || max(ay, by) < area.top || min(ay, by) > area.bottom) continue
            for (k in run.first until run.last) {
                val px = drawn[2 * k]
                val py = drawn[2 * k + 1]
                val dx = drawn[2 * k + 2] - px
                val dy = drawn[2 * k + 3] - py
                val turn = dx * (by - ay) - dy * (bx - ax)
                if (turn == 0f) continue
                val t = ((ax - px) * (by - ay) - (ay - py) * (bx - ax)) / turn
                val u = ((ax - px) * dy - (ay - py) * dx) / turn
                if (t !in 0f..1f || u !in 0f..1f) continue
                val along = ((px + t * dx - x0) * (x1 - x0) + (py + t * dy - y0) * (y1 - y0)) / (long * long)
                if (along in 0.15f..0.85f) return true
            }
        }
        return false
    }
}

/** How much of the stroke's length is inside [hull]. A clean line has points at its ends only, so points don't tell. */
private fun FloatArray.under(hull: Loop, area: Bounds): Float {
    val step = max(area.wide, area.tall) / 20
    var all = 0f
    var inside = 0f
    for (i in 0 until size - 2 step 2) {
        val dx = this[i + 2] - this[i]
        val dy = this[i + 3] - this[i + 1]
        val long = hypot(dx, dy)
        val parts = (long / step).toInt().coerceIn(0, 200) + 1
        all += long
        inside += long * (0 until parts).count { hull.contains(this[i] + dx * (it + 0.5f) / parts, this[i + 1] + dy * (it + 0.5f) / parts) } / parts
    }
    return if (all > 0f) inside / all else if (hull.contains(this[0], this[1])) 1f else 0f
}

/** How many times the pen crosses the stroke from side to side, seen from the direction where that is most. */
internal fun passes(points: FloatArray): Int = runs(points).size

/**
 * The points of each time the pen crosses the stroke from side to side, seen from the direction
 * where that is most often. With [tails], one long way into or out of it does not set the measure.
 */
private fun runs(points: FloatArray, tails: Boolean = false): List<IntRange> = (0 until 12).map { step ->
    val x = cos(step * PI / 12).toFloat()
    val y = sin(step * PI / 12).toFloat()
    val along = FloatArray(points.size / 2) { points[2 * it] * x + points[2 * it + 1] * y }
    var wide = along.max() - along.min()
    if (tails) {
        // Most of the ways across are about as long as this one.
        val ways = turns(along, 0.12f * wide).map { abs(along[it.last] - along[it.first]) }.sorted()
        if (ways.isNotEmpty()) wide = min(wide, 1.3f * ways[3 * ways.size / 4])
    }
    // A pass counts once it has gone nearly half way across, so a shaky hand adds none.
    turns(along, 0.45f * wide)
}.maxBy { it.size }

/** The stretches between the places where [along] turns back by more than [least]. */
private fun turns(along: FloatArray, least: Float): List<IntRange> {
    val turns = ArrayList<Int>()
    var way = 0
    var far = 0
    for (i in along.indices) {
        val ahead = along[i] - along[far]
        if (way != 0 && ahead * way >= 0) far = i
        else if (abs(ahead) > least) {
            way = if (ahead > 0) 1 else -1
            turns += far
            far = i
        }
    }
    if (way != 0) turns += far
    return turns.zipWithNext { a, b -> a..b }
}

/** Whether [drawn] goes over the ink once more, as when a word is made bolder. */
private fun traced(drawn: FloatArray, ink: List<Scrap>, near: Float): Boolean {
    val samples = 60
    val on = (0 until samples).count { k ->
        val i = (drawn.size / 2 - 1) * k / (samples - 1) * 2
        ink.any { s -> s.points.near(drawn[i], drawn[i + 1], near) }
    }
    return on > 0.75f * samples
}

private fun FloatArray.near(x: Float, y: Float, within: Float): Boolean {
    for (i in 0 until size - 2 step 2) {
        val dx = this[i + 2] - this[i]
        val dy = this[i + 3] - this[i + 1]
        val long = dx * dx + dy * dy
        val t = if (long == 0f) 0f else (((x - this[i]) * dx + (y - this[i + 1]) * dy) / long).coerceIn(0f, 1f)
        if (hypot(this[i] + t * dx - x, this[i + 1] + t * dy - y) <= within) return true
    }
    return false
}

/** The outline of a rubber band around the points, x and y in turn. */
internal fun hull(points: FloatArray): FloatArray {
    val sorted = (points.indices step 2).map { points[it] to points[it + 1] }.distinct().sortedWith(compareBy({ it.first }, { it.second }))
    if (sorted.size < 3) return points
    fun half(from: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        for (p in from) {
            while (out.size >= 2) {
                val (ax, ay) = out[out.size - 2]
                val (bx, by) = out.last()
                if ((bx - ax) * (p.second - ay) - (by - ay) * (p.first - ax) > 0) break
                out.removeAt(out.lastIndex)
            }
            out += p
        }
        return out.dropLast(1)
    }
    return (half(sorted) + half(sorted.reversed())).flatMap { listOf(it.first, it.second) }.toFloatArray()
}
