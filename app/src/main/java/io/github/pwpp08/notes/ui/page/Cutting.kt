package io.github.pwpp08.notes.ui.page

import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import java.io.ByteArrayOutputStream
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** A stretch of a path. 2.5 is halfway between its third and its fourth point. */
data class Stretch(val from: Double, val to: Double)

/**
 * What is left of a path, x and y in turn, after something round of this [radius] went straight
 * from one point to another over it. Points can lie far apart in fast writing, so it is cut
 * between them. The whole path when nothing was touched.
 */
fun spared(path: FloatArray, x0: Float, y0: Float, x1: Float, y1: Float, radius: Float): List<Stretch> {
    val count = path.size / 2
    if (count == 0) return emptyList()
    if (count == 1) return if (under(path[0], path[1], path[0], path[1], x0, y0, x1, y1, radius) != null) emptyList() else listOf(Stretch(0.0, 0.0))
    val left = ArrayList<Stretch>()
    var from = 0.0
    for (i in 0 until count - 1) {
        val gone = under(path[2 * i], path[2 * i + 1], path[2 * i + 2], path[2 * i + 3], x0, y0, x1, y1, radius) ?: continue
        if (i + gone.from > from) left += Stretch(from, i + gone.from)
        from = maxOf(from, i + gone.to)
    }
    if (from < count - 1) left += Stretch(from, count - 1.0)
    return left
}

/**
 * The part of the way from a to b, from 0 to 1, that comes closer than [radius] to the line from
 * c to d. It is in one piece, because everything that close to a line has no dents.
 */
private fun under(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float, radius: Float): Stretch? {
    var from = Double.MAX_VALUE
    var to = -Double.MAX_VALUE
    fun add(a: Double, b: Double) {
        val start = maxOf(a, 0.0)
        val end = minOf(b, 1.0)
        if (start > end) return
        from = minOf(from, start)
        to = maxOf(to, end)
    }
    val vx = (bx - ax).toDouble()
    val vy = (by - ay).toDouble()
    val long = vx * vx + vy * vy
    fun round(mx: Float, my: Float) {
        val ox = (ax - mx).toDouble()
        val oy = (ay - my).toDouble()
        val c = ox * ox + oy * oy - radius.toDouble() * radius
        if (long == 0.0) return if (c < 0) add(0.0, 1.0) else Unit
        val half = ox * vx + oy * vy
        val root = half * half - long * c
        if (root > 0) add((-half - sqrt(root)) / long, (-half + sqrt(root)) / long)
    }
    round(cx, cy)
    round(dx, dy)
    val ex = (dx - cx).toDouble()
    val ey = (dy - cy).toDouble()
    val far = hypot(ex, ey)
    if (far > 0) {
        // The straight part between the two round ends, along and across the way from c to d.
        var start = 0.0
        var end = 1.0
        fun within(at: Double, by: Double, least: Double, most: Double) {
            if (by == 0.0) {
                if (at <= least || at >= most) end = -1.0
                return
            }
            val a = (least - at) / by
            val b = (most - at) / by
            start = maxOf(start, minOf(a, b))
            end = minOf(end, maxOf(a, b))
        }
        within(((ax - cx) * ex + (ay - cy) * ey) / far, (vx * ex + vy * ey) / far, 0.0, far)
        within(((ay - cy) * ex - (ax - cx) * ey) / far, (vy * ex - vx * ey) / far, -radius.toDouble(), radius.toDouble())
        if (start < end) add(start, end)
    }
    // Less than this is where the last cut ended, not a new one.
    return Stretch(from, to).takeIf { to - from > 1e-4 || long == 0.0 && to >= from }
}

/** How long a stretch of a path is. */
fun FloatArray.lengthOf(part: Stretch): Double {
    fun x(at: Double) = floor(at).toInt().coerceIn(0, maxOf(size / 2 - 2, 0)).let { i -> this[2 * i] + (at - i) * (this[minOf(2 * i + 2, size - 2)] - this[2 * i]) }
    fun y(at: Double) = floor(at).toInt().coerceIn(0, maxOf(size / 2 - 2, 0)).let { i -> this[2 * i + 1] + (at - i) * (this[minOf(2 * i + 3, size - 1)] - this[2 * i + 1]) }
    var long = 0.0
    var last = part.from
    while (last < part.to) {
        val next = minOf(floor(last) + 1, part.to)
        long += hypot(x(next) - x(last), y(next) - y(last))
        last = next
    }
    return long
}

/** A stretch of what the pen did, starting at time 0, and how many milliseconds into the whole it began. */
fun StrokeInputBatch.part(part: Stretch): Pair<StrokeInputBatch, Long> {
    val a = StrokeInput()
    val b = StrokeInput()
    val out = MutableStrokeInputBatch()
    val unit = if (hasStrokeUnitLength()) getStrokeUnitLengthCm() else StrokeInput.NO_STROKE_UNIT_LENGTH
    var began = -1L
    var lastX = Float.NaN
    var lastY = Float.NaN
    fun add(at: Double) {
        val i = floor(at).toInt().coerceIn(0, size - 1)
        populate(i, a)
        populate(minOf(i + 1, size - 1), b)
        val share = (at - i).toFloat()
        fun between(from: Float, to: Float) = from + share * (to - from)
        val time = (a.elapsedTimeMillis + (at - i) * (b.elapsedTimeMillis - a.elapsedTimeMillis)).roundToLong()
        if (began < 0) began = time
        val x = between(a.x, b.x)
        val y = between(a.y, b.y)
        // Ink takes no point twice.
        if (x == lastX && y == lastY) return
        lastX = x
        lastY = y
        out.add(
            getToolType(), x, y, time - began, unit,
            if (hasPressure()) between(a.pressure, b.pressure) else StrokeInput.NO_PRESSURE,
            if (hasTilt()) between(a.tiltRadians, b.tiltRadians) else StrokeInput.NO_TILT,
            // An angle has no middle that is easy to tell, and the next one is close.
            if (hasOrientation()) a.orientationRadians else StrokeInput.NO_ORIENTATION,
        )
    }
    add(part.from)
    var next = floor(part.from) + 1
    while (next < part.to) add(next++)
    if (part.to > part.from) add(part.to)
    return out.toImmutable() to began
}

fun StrokeInputBatch.bytes(): ByteArray = ByteArrayOutputStream().also { encode(it) }.toByteArray()
