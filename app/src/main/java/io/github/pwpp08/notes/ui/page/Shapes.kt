package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.reading.PASSES
import io.github.pwpp08.notes.reading.passes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** A point, or the way from one to another. */
data class Spot(val x: Float, val y: Float) {
    operator fun plus(o: Spot) = Spot(x + o.x, y + o.y)
    operator fun minus(o: Spot) = Spot(x - o.x, y - o.y)
    operator fun times(by: Float) = Spot(x * by, y * by)
    val length get() = hypot(x, y)
    val angle get() = atan2(y, x)

    companion object {
        fun towards(angle: Float, far: Float) = Spot(far * cos(angle), far * sin(angle))
    }
}

/** A clean shape, made of a drawn one by [shapeOf]. */
sealed interface Shape {
    val middle: Spot

    /** The way a pen would draw it, one stretch after the other. The pen turns sharply between two stretches, never within one. */
    fun stretches(): List<List<Spot>>

    fun after(change: Affine): Shape

    /** Follows the pen, which was at [from] when the shape came out and is at [to] now. */
    fun pulled(from: Spot, to: Spot): Shape {
        val by = ((to - middle).length / (from - middle).length.coerceAtLeast(1f)).coerceIn(0.1f, 10f)
        return after(Affine.scale(by, middle.x, middle.y))
    }

    /** A circle is an oval whose two radii, [across] and [down], are equally long. They meet at a right angle. */
    data class Oval(override val middle: Spot, val across: Spot, val down: Spot, val start: Float = 0f) : Shape {
        val round get() = abs(across.length - down.length) < 0.01f * across.length

        override fun stretches(): List<List<Spot>> {
            val steps = (2 * PI * max(across.length, down.length) / STEP).toInt().coerceIn(48, 240)
            return listOf(List(steps + 1) { i -> (start + 2 * PI.toFloat() * i / steps).let { middle + across * cos(it) + down * sin(it) } })
        }

        override fun after(change: Affine) = copy(middle = middle.after(change), across = across.turnedBy(change), down = down.turnedBy(change))
    }

    /** Straight lines from corner to corner, and back to the first one when [closed]. */
    data class Corners(val at: List<Spot>, val closed: Boolean) : Shape {
        override val middle get() = at.reduce(Spot::plus) * (1f / at.size)

        override fun stretches() = (if (closed) at + at.first() else at).zipWithNext { a, b ->
            val steps = ceil((b - a).length / STEP).toInt().coerceIn(1, 200)
            List(steps + 1) { if (it == steps) b else a + (b - a) * (it / steps.toFloat()) }
        }

        override fun after(change: Affine) = copy(at = at.map { it.after(change) })

        /** The end of a line stays at the pen, so its length and direction can still be chosen. */
        override fun pulled(from: Spot, to: Spot) =
            if (at.size == 2) Corners(listOf(at[0], at[0] + (at[1] + to - from - at[0]).level(3f)), false) else super.pulled(from, to)
    }
}

/** How far apart the points of a clean shape are. As close as those of a pen, for whoever looks at them later. */
private const val STEP = 4f

private const val TURN = 2 * PI.toFloat()

private fun Spot.after(change: Affine) = Spot(change.x(x, y), change.y(x, y))
private fun Spot.turnedBy(change: Affine) = after(change) - Spot(change.c, change.f)

private fun degrees(of: Float) = of * PI.toFloat() / 180

/** What is missing from [angle] to the nearest multiple of [step], in radians. */
private fun toNearest(angle: Float, step: Float) = round(angle / step) * step - angle

/** Level or upright when it is so within a few degrees, and as long as before. */
private fun Spot.level(within: Float): Spot {
    val off = toNearest(angle, TURN / 4)
    return if (abs(off) < degrees(within)) Spot.towards(angle + off, length) else this
}

/** The angle between two directions, from 0 to half a turn. */
private fun between(a: Spot, b: Spot) = acos(((a.x * b.x + a.y * b.y) / (a.length * b.length).coerceAtLeast(1e-6f)).coerceIn(-1f, 1f))

private const val SAMPLES = 96

/**
 * The shape that [drawn] was meant to be, x and y in turn, or null when it looks like none.
 * Knows lines, arrows, angles, circles, ovals, stars and anything with three to six corners.
 * [least] is the size below which a drawing is taken for writing.
 */
fun shapeOf(drawn: FloatArray, least: Float): Shape? {
    val all = (0 until drawn.size / 2).map { Spot(drawn[2 * it], drawn[2 * it + 1]) }
    if (all.size < 2) return null
    val size = hypot(all.maxOf { it.x } - all.minOf { it.x }, all.maxOf { it.y } - all.minOf { it.y })
    // Going to and fro that often is scribbling, which deletes.
    if (size < least || passes(drawn) >= PASSES) return null
    val path = all.calmed(0.01f * size).spread(SAMPLES) ?: return null
    line(path)?.let { return it }
    arrow(path, size)?.let { return it }
    val ring = path.closed()
    if (ring != null) return ring.spread(SAMPLES)?.let { closedShape(it) }
    // An L or a V may be a letter, so these have to be larger.
    return if (size < 1.5f * least) null else openShape(path, size)
}

/** Without points closer together than [apart]. A resting pen trembles, which would count as a long way. */
private fun List<Spot>.calmed(apart: Float): List<Spot> {
    val out = arrayListOf(first())
    for (p in this) if ((p - out.last()).length >= apart) out += p
    return out
}

private fun List<Spot>.long() = zipWithNext { a, b -> (b - a).length }.sum()

/** The same path as [count] points at equal distances. */
private fun List<Spot>.spread(count: Int): List<Spot>? {
    val step = long() / (count - 1)
    if (step <= 0f) return null
    val out = ArrayList<Spot>(count)
    out += first()
    var gone = 0f
    for ((a, b) in zipWithNext()) {
        val long = (b - a).length
        while (out.size < count - 1 && out.size * step <= gone + long) out += a + (b - a) * ((out.size * step - gone) / long)
        gone += long
    }
    while (out.size < count) out += last()
    return out
}

private fun line(path: List<Spot>): Shape? {
    val way = path.last() - path.first()
    val long = path.long()
    if (way.length < 0.85f * long) return null
    val off = path.maxOf { p -> (p - path.first()).let { abs(it.x * way.y - it.y * way.x) } / way.length }
    if (off > 0.07f * way.length) return null
    return Shape.Corners(listOf(path.first(), path.first() + way.level(4f)), false)
}

/**
 * The part of the path that goes round once, or null when its ends do not meet. A hand often draws
 * past the start, or begins with a small hook, so a little may be left out at both ends.
 */
private fun List<Spot>.closed(): List<Spot>? {
    val long = long()
    val some = size / 8
    var best = Float.MAX_VALUE
    var cut = 0 to lastIndex
    for (i in 0..some) for (j in lastIndex - some..lastIndex) {
        val gap = (this[j] - this[i]).length + 0.15f * long * (i + lastIndex - j) / size
        if (gap < best) {
            best = gap
            cut = i to j
        }
    }
    val (from, to) = cut
    // Whoever drew on for long has to have met the start, or it was a loop of a letter.
    if ((this[to] - this[from]).length > (if (from + lastIndex - to > size / 10) 0.05f else 0.16f) * long) return null
    return subList(from, to + 1) + this[from]
}

// Closed shapes

private fun closedShape(ring: List<Spot>): Shape? {
    val points = ring.dropLast(1)
    val size = sqrt(points.map { (it - points.middle()).let { d -> d.x * d.x + d.y * d.y } }.average().toFloat())
    // A star that is drawn without lifting the pen goes round twice.
    val turns = abs(points.turning())
    if (turns > 1.5f) return if (turns < 2.5f) fiveLines(points) else null
    val (oval, ovalOff) = oval(points)
    val fits = (3..6).mapNotNull { polygon(points, it, size) }
    val best = fits.filter { it.clear() }.let { clear -> clear.firstOrNull { it.off < 0.055f && it.off < 1.6f * clear.minOf { f -> f.off } + 0.008f } }
    val star = if (best == null || best.off > 0.03f) polygon(points, 10, size)?.takeIf { it.off < 0.06f }?.let { outlinedStar(it.at) } else null
    if (star != null) return star
    if (ovalOff < 0.1f && (best == null || ovalOff < best.off * (if (best.at.size > 4) 2.2f else 1.1f))) return oval
    return best?.let { neat(it.at) }
}

private fun List<Spot>.middle() = reduce(Spot::plus) * (1f / size)

/** How many times the direction goes round. */
private fun List<Spot>.turning(): Float {
    val near = size / 24
    val ways = indices.map { this[(it + near) % size] - this[it] }
    return ways.indices.sumOf { i ->
        val by = ways[(i + 1) % size].angle - ways[i].angle
        (by - TURN * round(by / TURN)).toDouble()
    }.toFloat() / TURN
}

/** The oval with the same middle, area and spread, and how far off the points are, as a share of its size. */
private fun oval(points: List<Spot>): Pair<Shape.Oval, Float> {
    // Sums over the area inside, so that it does not matter where the pen went slowly.
    val o = points.first()
    var area = 0f
    var mx = 0f
    var my = 0f
    var xx = 0f
    var yy = 0f
    var xy = 0f
    for (i in points.indices) {
        val a = points[i] - o
        val b = points[(i + 1) % points.size] - o
        val w = a.x * b.y - b.x * a.y
        area += w / 2
        mx += w * (a.x + b.x) / 6
        my += w * (a.y + b.y) / 6
        xx += w * (a.x * a.x + a.x * b.x + b.x * b.x) / 12
        yy += w * (a.y * a.y + a.y * b.y + b.y * b.y) / 12
        xy += w * (2 * a.x * a.y + a.x * b.y + b.x * a.y + 2 * b.x * b.y) / 24
    }
    if (abs(area) < 1e-3f) return Shape.Oval(o, Spot(1f, 0f), Spot(0f, 1f)) to 1f
    mx /= area
    my /= area
    xx = xx / area - mx * mx
    yy = yy / area - my * my
    xy = xy / area - mx * my
    val mean = (xx + yy) / 2
    val apart = hypot((xx - yy) / 2, xy)
    val wide = 2 * sqrt(max(mean + apart, 1e-6f))
    val slim = 2 * sqrt(max(mean - apart, 1e-6f))
    val turn = atan2(2 * xy, xx - yy) / 2
    val middle = o + Spot(mx, my)
    val fit = Shape.Oval(middle, Spot.towards(turn, wide), Spot.towards(turn + TURN / 4, slim))
    val off = points.map { p ->
        val d = p - middle
        val u = (d.x * cos(turn) + d.y * sin(turn)) / wide
        val v = (d.y * cos(turn) - d.x * sin(turn)) / slim
        val r = hypot(u, v)
        // How far along the ray to the middle, but no more than the way straight to the edge of a slim oval.
        abs(1 - 1 / max(r, 0.01f)) * d.length * min(1f, hypot(u, v) / hypot(u * slim / wide, v).coerceAtLeast(0.01f))
    }.let { sqrt(it.map { d -> d * d }.average().toFloat()) } / sqrt(wide * slim)
    val start = (points.first() - middle).angle
    val even = turn + toNearest(turn, TURN / 4).let { if (abs(it) < degrees(12f)) it else 0f }
    // A slanted oval is mostly a circle that went wrong.
    if (slim > (if (even == turn) 0.7f else 0.8f) * wide) return Shape.Oval(middle, Spot(sqrt(wide * slim), 0f), Spot(0f, sqrt(wide * slim)), start) to off
    return Shape.Oval(middle, Spot.towards(even, wide), Spot.towards(even + TURN / 4, slim), start - even) to off
}

private class Fit(val at: List<Spot>, val off: Float) {
    /** Whether it bulges nowhere inwards, and every corner is one. A bent side is easily taken for two. */
    fun clear(): Boolean {
        val sides = at.sides()
        val turns = sides.indices.map { i -> sides[i].let { a -> sides[(i + 1) % sides.size].let { b -> atan2(a.x * b.y - a.y * b.x, a.x * b.x + a.y * b.y) } } }
        val long = sides.map { it.length }
        return (turns.all { it > degrees(35f) } || turns.all { it < -degrees(35f) }) && long.min() > (if (at.size > 4) 0.3f else 0.15f) * long.max()
    }
}

/** Sums over a path, to know the best straight line through any piece of it at once. */
private class Sums(points: List<Spot>) {
    private val n = points.size
    private val s = Array(5) { DoubleArray(n + 1) }

    init {
        points.forEachIndexed { i, (x, y) ->
            val terms = doubleArrayOf(x.toDouble(), y.toDouble(), x.toDouble() * x, y.toDouble() * y, x.toDouble() * y)
            for (k in terms.indices) s[k][i + 1] = s[k][i] + terms[k]
        }
    }

    /** Middle, spread along x and y and both, of the points [from] until [to]. */
    private fun of(from: Int, to: Int): DoubleArray {
        val count = to - from
        val m = DoubleArray(5) { (s[it][to] - s[it][from]) / count }
        return doubleArrayOf(m[0], m[1], m[2] - m[0] * m[0], m[3] - m[1] * m[1], m[4] - m[0] * m[1])
    }

    /** The squared distances to the best line, added up. */
    fun off(from: Int, to: Int): Double {
        val (_, _, xx, yy, xy) = of(from, to)
        return max(0.0, (xx + yy) / 2 - hypot((xx - yy) / 2, xy)) * (to - from)
    }

    /** That line: a point on it and its direction. */
    fun line(from: Int, to: Int): Pair<Spot, Spot> {
        val (x, y, xx, yy, xy) = of(from, to)
        return Spot(x.toFloat(), y.toFloat()) to Spot.towards((atan2(2 * xy, xx - yy) / 2).toFloat(), 1f)
    }
}

/** Where to cut a path into [sides] pieces that are as straight as possible, both ends included, and how far off they are. */
private fun cuts(points: List<Spot>, sides: Int, off: (from: Int, to: Int) -> Double = Sums(points)::off): Pair<List<Int>, Double> {
    val n = points.size
    val shortest = max(3, n / (4 * sides))
    val cost = Array(sides + 1) { DoubleArray(n + 1) { Double.MAX_VALUE } }
    val from = Array(sides + 1) { IntArray(n + 1) }
    cost[0][0] = 0.0
    for (k in 1..sides) for (end in k * shortest..n) for (start in (k - 1) * shortest..end - shortest) {
        if (cost[k - 1][start] == Double.MAX_VALUE) continue
        val c = cost[k - 1][start] + off(start, end)
        if (c < cost[k][end]) {
            cost[k][end] = c
            from[k][end] = start
        }
    }
    val at = ArrayList<Int>()
    var end = n
    for (k in sides downTo 0) {
        at += end
        end = from[k][end]
    }
    return at.reversed() to cost[sides][n]
}

private fun <T> List<T>.from(start: Int) = drop(start) + take(start)

/** Where two lines meet, or null when they run nearly side by side. */
private fun meet(a: Pair<Spot, Spot>, b: Pair<Spot, Spot>): Spot? {
    val across = a.second.x * b.second.y - a.second.y * b.second.x
    if (abs(across) < 0.2f) return null
    val d = b.first - a.first
    return a.first + a.second * ((d.x * b.second.y - d.y * b.second.x) / across)
}

/** The best shape with this many corners. [size] is that of the drawing. */
private fun polygon(points: List<Spot>, sides: Int, size: Float): Fit? {
    // It has to start in a corner. The farthest point is about one; the corner after it is found better.
    val middle = points.middle()
    var turned = points.from(points.indices.maxBy { (points[it] - middle).length })
    repeat(2) { turned = turned.from(cuts(turned, sides).first[1]) }
    val (at, off) = cuts(turned, sides)
    val sums = Sums(turned)
    val lines = at.zipWithNext { a, b -> sums.line(a, b) }
    val corners = lines.indices.map { i ->
        val near = turned[at[i]]
        val meet = meet(lines[(i + sides - 1) % sides], lines[i]) ?: return null
        if ((meet - near).length > 0.8f * size) return null
        meet
    }
    return Fit(corners, (sqrt(off / points.size) / size).toFloat())
}

private fun List<Spot>.sides() = indices.map { this[(it + 1) % size] - this[it] }

/** The angle inside each corner. */
private fun List<Spot>.angles() = indices.map { between(this[(it + size - 1) % size] - this[it], this[(it + 1) % size] - this[it]) }

private fun List<Float>.even(within: Float) = max() < (1 + within) * min()

/** What was nearly regular, right-angled, level or equally long becomes so. */
private fun neat(at: List<Spot>): Shape {
    val sides = at.sides()
    val angles = at.angles()
    val middle = at.middle()
    fun shape(to: List<Spot>) = Shape.Corners(to, true)
    if (at.size != 4 && sides.map { it.length }.even(0.3f) && angles.even(0.35f)) return shape(regular(at))
    if (at.size == 3) return shape(triangle(at))
    if (at.size == 4) {
        if (angles.all { abs(it - TURN / 4) < degrees(16f) }) return shape(rectangle(at))
        val slanted = between(sides[0], sides[2] * -1f) < degrees(13f) && between(sides[1], sides[3] * -1f) < degrees(13f)
        if (slanted) {
            var a = (sides[0] - sides[2]) * 0.5f
            var b = (sides[1] - sides[3]) * 0.5f
            if (listOf(a.length, b.length).even(0.2f)) {
                // Equal sides make a diamond, which stands on its tip when it nearly does.
                val long = ((a + b) * 0.5f).level(10f)
                val short = (a - b) * 0.5f
                val square = Spot(-long.y, long.x) * (1f / long.length)
                val half = short.length * if (square.x * short.x + square.y * short.y > 0) 1 else -1
                a = long + square * half
                b = long - square * half
            } else {
                a = a.level(8f)
                b = b.level(8f)
            }
            val first = middle - (a + b) * 0.5f
            return shape(listOf(first, first + a, first + a + b, first + b))
        }
    }
    return shape(levelled(at, closed = true))
}

/** All sides and angles the same, with one side level when one nearly is. */
private fun regular(at: List<Spot>): List<Spot> {
    val n = at.size
    val middle = at.middle()
    val far = at.map { (it - middle).length }.average().toFloat()
    val way = if ((at.sides()[0]).let { s -> (at[0] - middle).let { it.x * s.y - it.y * s.x } } > 0) 1 else -1
    val first = (at[0] - middle).angle
    // The mean of how far each corner is ahead of its place.
    val ahead = at.indices.map { i -> ((at[i] - middle).angle - first - way * TURN * i / n).let { it - TURN * round(it / TURN) } }.average().toFloat()
    var turn = first + ahead
    val off = toNearest(turn + way * TURN / (2 * n) - TURN / 4, TURN / n)
    if (abs(off) < degrees(10f)) turn += off
    return List(n) { middle + Spot.towards(turn + way * TURN * it / n, far) }
}

private fun rectangle(at: List<Spot>): List<Spot> {
    val sides = at.sides()
    val middle = at.middle()
    var a = (sides[0] - sides[2]) * 0.5f
    var b = (sides[1] - sides[3]) * 0.5f
    val hand = if (a.x * b.y - a.y * b.x > 0) 1 else -1
    // Long sides show the direction better than short ones.
    var turn = (a * a.length + Spot(b.y, -b.x) * (hand * b.length)).angle
    var wide = a.length
    var tall = b.length
    val square = listOf(wide, tall).even(0.12f)
    // A square may also stand on its tip.
    val off = toNearest(turn, if (square) TURN / 8 else TURN / 4)
    if (abs(off) < degrees(10f)) turn += off
    if (square) {
        wide = (wide + tall) / 2
        tall = wide
    }
    a = Spot.towards(turn, wide)
    b = Spot.towards(turn + hand * TURN / 4, tall)
    val first = middle - (a + b) * 0.5f
    return listOf(first, first + a, first + a + b, first + b)
}

private fun triangle(at: List<Spot>): List<Spot> {
    val angles = at.angles()
    val right = angles.indices.minBy { abs(angles[it] - TURN / 4) }
    if (abs(angles[right] - TURN / 4) < degrees(9f)) {
        val corner = at[right]
        var a = at[(right + 1) % 3] - corner
        val b = at[(right + 2) % 3] - corner
        val hand = if (a.x * b.y - a.y * b.x > 0) 1 else -1
        var turn = (a * a.length + Spot(b.y, -b.x) * (hand * b.length)).angle
        val off = toNearest(turn, TURN / 4)
        if (abs(off) < degrees(9f)) turn += off
        a = Spot.towards(turn, a.length)
        return listOf(corner, corner + a, corner + Spot.towards(turn + hand * TURN / 4, b.length))
    }
    // Two equal sides: the tip goes over the middle of the third.
    val tip = angles.indices.minBy { abs(angles[(it + 1) % 3] - angles[(it + 2) % 3]) }
    if (abs(angles[(tip + 1) % 3] - angles[(tip + 2) % 3]) > degrees(9f)) return levelled(at, closed = true)
    val a = at[(tip + 1) % 3]
    val b = at[(tip + 2) % 3]
    val foot = (a + b) * 0.5f
    val half = ((b - a) * 0.5f).level(9f)
    val up = at[tip] - foot
    val square = Spot(-half.y, half.x) * (1f / half.length)
    val high = up.x * square.x + up.y * square.y
    return listOf(foot + square * high, foot - half, foot + half)
}

/** Sides that are nearly level or upright become so; the rest stays where it is. */
private fun levelled(at: List<Spot>, closed: Boolean): List<Spot> {
    val out = at.toMutableList()
    for (i in 0 until if (closed) at.size else at.size - 1) {
        val j = (i + 1) % at.size
        val way = (at[j] - at[i])
        val off = degrees(7f)
        if (abs(toNearest(way.angle, TURN / 2)) < off) {
            val y = (at[i].y + at[j].y) / 2
            out[i] = out[i].copy(y = y)
            out[j] = out[j].copy(y = y)
        } else if (abs(toNearest(way.angle + TURN / 4, TURN / 2)) < off) {
            val x = (at[i].x + at[j].x) / 2
            out[i] = out[i].copy(x = x)
            out[j] = out[j].copy(x = x)
        }
    }
    return out
}

// Stars

/** Five long lines that cross, drawn without lifting the pen. */
private fun fiveLines(points: List<Spot>): Shape? {
    val size = sqrt(points.map { (it - points.middle()).let { d -> d.x * d.x + d.y * d.y } }.average().toFloat())
    val tips = polygon(points, 5, size)?.takeIf { it.off < 0.11f }?.at ?: return null
    if (!tips.sides().map { it.length }.even(1f) || tips.angles().any { it > degrees(75f) }) return null
    val middle = tips.middle()
    val round = tips.sortedBy { (it - middle).angle }
    val star = regular(round).let { r -> r.indices.map { r[it * 2 % 5] } }
    return Shape.Corners(star, true)
}

/** The outline of a star: five corners far out, five closer to the middle. */
private fun outlinedStar(at: List<Spot>): Shape? {
    val middle = at.middle()
    val far = at.map { (it - middle).length }
    val first = if (far[0] > far[1]) 0 else 1
    val tips = List(5) { at[(first + 2 * it) % 10] }
    val dents = List(5) { at[(first + 2 * it + 1) % 10] }
    val out = tips.map { (it - middle).length }
    val inside = dents.map { (it - middle).length }
    if (inside.max() > 0.85f * out.min() || !out.even(0.8f)) return null
    val outer = regular(tips)
    val centre = outer.middle()
    val share = inside.average().toFloat() / out.average().toFloat()
    return Shape.Corners(List(10) { i -> if (i % 2 == 0) outer[i / 2] else centre + ((outer[i / 2] + outer[(i / 2 + 1) % 5]) * 0.5f - centre).let { it * (share * (outer[0] - centre).length / it.length) } }, true)
}

// Open shapes

/** The corners of a path of this many straight pieces, with its ends. Null when they fit worse than [most], a share of the size. */
private fun bent(path: List<Spot>, sides: Int, size: Float, most: Float): List<Spot>? {
    val (at, off) = cuts(path, sides)
    if (sqrt(off / path.size) > most * size) return null
    val sums = Sums(path)
    val lines = at.zipWithNext { a, b -> sums.line(a, b) }
    val inner = (1 until sides).map { i -> meet(lines[i - 1], lines[i])?.takeIf { (it - path[at[i]]).length < 0.15f * size } ?: path[at[i]] }
    return listOf(path.first()) + inner + path.last()
}

/** A path with a few corners. */
private fun openShape(path: List<Spot>, size: Float): Shape? {
    val corners = (2..4).firstNotNullOfOrNull { bent(path, it, size, if (it == 2) 0.02f else 0.012f) } ?: return null
    val ways = corners.zipWithNext { a, b -> b - a }
    // Corners that hardly turn were a bend, and pieces that turn right back are something else.
    if (ways.zipWithNext { a, b -> between(a, b) }.any { it < degrees(25f) || it > degrees(160f) }) return null
    if (ways.minOf { it.length } < 0.15f * size) return null
    return Shape.Corners(levelled(corners, closed = false), false)
}

private fun arrow(path: List<Spot>, size: Float): Shape? {
    // The pen goes back over its own line in the head, so what counts is the way from cut to cut and not the best line.
    fun off(from: Int, to: Int): Double {
        val a = path[from]
        val way = path[min(to, path.lastIndex)] - a
        val long = way.x * way.x + way.y * way.y
        return (from until to).sumOf { i ->
            val p = path[i] - a
            val t = if (long == 0f) 0f else ((p.x * way.x + p.y * way.y) / long).coerceIn(0f, 1f)
            (p - way * t).let { it.x * it.x + it.y * it.y }.toDouble()
        }
    }
    return listOf(4, 3).firstNotNullOfOrNull { sides ->
        val (at, off) = cuts(path, sides, ::off)
        if (sqrt(off / path.size) > 0.05f * size) null else arrow(at.map { path[min(it, path.lastIndex)] })
    }
}

/** One long line and a head: to one side, back to the tip or straight across, and to the other side. */
private fun arrow(at: List<Spot>): Shape? {
    if (at.size !in 4..5) return null
    val tip = at[1]
    val shaft = tip - at[0]
    val one = at[2] - tip
    val two = at.last() - tip
    if (at.size == 5 && (at[3] - tip).length > 0.45f * min(one.length, two.length)) return null
    val back = shaft * -1f
    fun side(barb: Spot) = back.x * barb.y - back.y * barb.x
    if (side(one) * side(two) >= 0) return null
    val angles = listOf(between(back, one), between(back, two))
    if (angles.any { it !in degrees(10f)..degrees(70f) }) return null
    val long = (one.length + two.length) / 2
    if (long > (if (at.size == 5) 0.65f else 0.45f) * shaft.length || long < 0.06f * shaft.length || !listOf(one.length, two.length).even(1.5f)) return null
    val way = shaft.level(4f)
    val end = at[0] + way
    val open = (angles.average().toFloat()).coerceIn(degrees(22f), degrees(45f)) * if (side(one) > 0) 1 else -1
    val behind = (way * -1f).angle
    return Shape.Corners(listOf(at[0], end, end + Spot.towards(behind + open, long), end, end + Spot.towards(behind - open, long)), false)
}
