package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.data.Affine
import kotlin.math.max
import kotlin.math.min

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
    fun touches(other: Bounds) =
        left <= other.right && other.left <= right && top <= other.bottom && other.top <= bottom

    fun grown(by: Float) = Bounds(left - by, top - by, right + by, bottom + by)
    operator fun plus(other: Bounds) =
        Bounds(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))

    /** The upright box around this one after [change]. */
    fun after(change: Affine): Bounds {
        val xs = listOf(change.x(left, top), change.x(right, top), change.x(left, bottom), change.x(right, bottom))
        val ys = listOf(change.y(left, top), change.y(right, top), change.y(left, bottom), change.y(right, bottom))
        return Bounds(xs.min(), ys.min(), xs.max(), ys.max())
    }
}

/** Where the page sits on screen. [scale] is pixels per page unit; a unit is 1dp at 100%. */
data class Viewport(val scale: Float, val x: Float, val y: Float) {
    fun toPageX(screen: Float) = (screen - x) / scale
    fun toPageY(screen: Float) = (screen - y) / scale
    fun toScreen(b: Bounds) =
        Bounds(b.left * scale + x, b.top * scale + y, b.right * scale + x, b.bottom * scale + y)

    /** What shows on a screen of this size. */
    fun seen(width: Int, height: Int) = Bounds(toPageX(0f), toPageY(0f), toPageX(width.toFloat()), toPageY(height.toFloat()))

    /** Drags by ([dx], [dy]) and zooms by [zoom] around the point under the fingers. */
    fun moved(dx: Float, dy: Float, zoom: Float, atX: Float, atY: Float, limits: ClosedFloatingPointRange<Float>): Viewport {
        val next = (scale * zoom).coerceIn(limits)
        val real = next / scale
        return Viewport(next, atX + dx - (atX - x) * real, atY + dy - (atY - y) * real)
    }

    /** Keeps some of [page] in view, so it cannot be lost off the edge. [sides] is the margin left and right of it. One that is not as high as the screen lies at the top, or in the [middle]. */
    fun keeping(page: Bounds, width: Float, height: Float, margin: Float, sides: Float = margin, middle: Boolean = false): Viewport {
        val s = toScreen(page)
        fun fit(start: Float, end: Float, space: Float, margin: Float) =
            if (end - start + 2 * margin <= space) (space - (end - start)) / 2 - start
            else (margin - start).coerceAtMost(0f) + (space - margin - end).coerceAtLeast(0f)
        return copy(x = x + fit(s.left, s.right, width, sides), y = y + if (!middle && s.bottom - s.top + 2 * margin <= height) margin - s.top else fit(s.top, s.bottom, height, margin))
    }
}

/** A closed loop drawn by hand, as x and y in turn. */
class Loop(val points: FloatArray) {
    val bounds: Bounds? = if (points.size < 6) null else {
        val xs = points.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = points.filterIndexed { i, _ -> i % 2 == 1 }
        Bounds(xs.min(), ys.min(), xs.max(), ys.max())
    }

    fun contains(x: Float, y: Float): Boolean {
        if (bounds?.contains(x, y) != true) return false
        var inside = false
        var j = points.size - 2
        for (i in points.indices step 2) {
            val (xi, yi) = points[i] to points[i + 1]
            val (xj, yj) = points[j] to points[j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** A stroke counts as circled when most of it is inside, so a sloppy loop still works. */
    fun holds(stroke: FloatArray): Boolean {
        if (stroke.isEmpty()) return false
        val inside = (stroke.indices step 2).count { contains(stroke[it], stroke[it + 1]) }
        return inside * 2 >= 0.7f * stroke.size
    }
}
