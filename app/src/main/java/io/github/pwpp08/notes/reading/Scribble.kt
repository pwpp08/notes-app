package io.github.pwpp08.notes.reading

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

/**
 * Which of [others] are scribbled out by the stroke [drawn]: those that lie mostly under it, when
 * it goes to and fro over them. Empty for anything else, so that writing over ink never deletes it.
 */
fun scribbledOut(drawn: FloatArray, others: List<Scrap>): List<Scrap> {
    if (drawn.size < 12 || others.isEmpty() || passes(drawn) < PASSES) return emptyList()
    val hull = Loop(hull(drawn))
    val area = hull.bounds ?: return emptyList()
    fun under(s: Scrap) = (s.points.indices step 2).count { hull.contains(s.points[it], s.points[it + 1]) } * 2f / s.points.size
    val hit = others.filter { it.box.touches(area) && under(it) >= 0.6f }
    if (hit.isEmpty() || traced(drawn, hit, 0.05f * min(area.wide, area.tall))) return emptyList()
    // The dot of an i, or an accent, sticks out above a word that is gone.
    val tall = hit.maxOf { it.box.tall }
    val dots = others.filter { s ->
        s !in hit && max(s.box.wide, s.box.tall) < 0.4f * tall && s.box.centerX in area.left..area.right &&
            hit.any { it.box.left - 0.2f * tall <= s.box.centerX && s.box.centerX <= it.box.right + 0.2f * tall && s.box.bottom <= it.box.centerY && it.box.top - s.box.bottom < 0.6f * tall }
    }
    return hit + dots
}

/** How many times the pen crosses the stroke from side to side, seen from the direction where that is most. */
internal fun passes(points: FloatArray): Int = (0 until 12).maxOf { step ->
    val x = cos(step * PI / 12).toFloat()
    val y = sin(step * PI / 12).toFloat()
    val along = FloatArray(points.size / 2) { points[2 * it] * x + points[2 * it + 1] * y }
    // A pass counts once it has gone nearly half way across, so a shaky hand adds none.
    val least = 0.45f * (along.max() - along.min())
    var count = 0
    var way = 0
    var far = along[0]
    for (at in along) {
        val ahead = at - far
        if (way != 0 && ahead * way >= 0) far = at
        else if (abs(ahead) > least) {
            way = if (ahead > 0) 1 else -1
            far = at
            count++
        }
    }
    count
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
