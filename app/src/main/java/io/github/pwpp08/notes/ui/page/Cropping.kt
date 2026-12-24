package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.data.PlacedItem
import kotlin.math.cos
import kotlin.math.sin

/** The part of a picture that shows, as shares of its width and height. The file always stays whole. */
data class Crop(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    /** As it is saved. Null when nothing is cut off. */
    fun text() = if (this == Whole) null else "$left,$top,$right,$bottom"

    companion object {
        val Whole = Crop(0f, 0f, 1f, 1f)

        /** Anything that cannot be a crop shows the whole picture. */
        fun of(text: String?): Crop {
            val n = text?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 } ?: return Whole
            return Crop(n[0], n[1], n[2], n[3]).takeIf { it.left >= 0 && it.top >= 0 && it.right <= 1 && it.bottom <= 1 && it.left < it.right && it.top < it.bottom } ?: Whole
        }

        /** What [part] is of the [whole] picture. */
        fun of(part: Bounds, whole: Bounds): Crop {
            val wide = whole.right - whole.left
            val high = whole.bottom - whole.top
            // So that an edge pulled all the way out is not a hair short of it.
            fun share(at: Float) = if (at < 0.0005f) 0f else if (at > 0.9995f) 1f else at
            return Crop(
                share((part.left - whole.left) / wide), share((part.top - whole.top) / high),
                share((part.right - whole.left) / wide), share((part.bottom - whole.top) / high),
            )
        }
    }
}

/** Where the whole picture would lie when [box] is the part of it that shows. Both are turned around the middle of [box]. */
fun PlacedItem.wholeOf(box: Bounds): Bounds {
    if (crop == null) return box
    val c = Crop.of(crop)
    val wide = (box.right - box.left) / (c.right - c.left)
    val high = (box.bottom - box.top) / (c.bottom - c.top)
    val left = box.left - c.left * wide
    val top = box.top - c.top * high
    return Bounds(left, top, left + wide, top + high)
}

/** The long side the whole picture is shown at. */
val PlacedItem.wholeLength get() = wholeOf(Bounds(0f, 0f, width, height)).run { maxOf(right - left, bottom - top) }

/**
 * This box with the edges that are held moved by [dx] and [dy], which are measured along its sides.
 * It stays inside [whole], and no side gets shorter than [least] unless it was already.
 */
fun Bounds.cropped(whole: Bounds, hold: Hold.Edge, dx: Float, dy: Float, least: Float): Bounds {
    val wide = minOf(least, right - left)
    val high = minOf(least, bottom - top)
    return Bounds(
        if (hold.x < 0) (left + dx).coerceAtMost(right - wide).coerceAtLeast(whole.left) else left,
        if (hold.y < 0) (top + dy).coerceAtMost(bottom - high).coerceAtLeast(whole.top) else top,
        if (hold.x > 0) (right + dx).coerceAtLeast(left + wide).coerceAtMost(whole.right) else right,
        if (hold.y > 0) (bottom + dy).coerceAtLeast(top + high).coerceAtMost(whole.bottom) else bottom,
    )
}

/**
 * Items turn around their own middle, and that of [part] is not that of the box it was cut from,
 * [old]. This is where [part] has to be so that it still lies where it was seen.
 */
fun Bounds.cutFrom(old: Bounds, turn: Float): Bounds {
    val at = turning(old, turn)
    val dx = at.x(centerX, centerY) - centerX
    val dy = at.y(centerX, centerY) - centerY
    return Bounds(left + dx, top + dy, right + dx, bottom + dy)
}

/** The edges of a picture that is being cropped, in pixels before it is turned, and what can be held there. */
class CropBox(private val selection: Selection, v: Viewport, private val dp: Float) {
    val box = v.toScreen(selection.frame)

    fun holdAt(x: Float, y: Float): Hold? {
        val back = turning(box, -selection.turn)
        val px = back.x(x, y)
        val py = back.y(x, y)
        // In something small the middle can still be held, and neighbouring edges told apart.
        fun side(at: Float, from: Float, to: Float): Int? {
            val inner = minOf(24 * dp, (to - from) / 3)
            return when {
                at < from - 24 * dp || at > to + 24 * dp -> null
                at < from + inner -> -1
                at > to - inner -> 1
                else -> 0
            }
        }
        val sx = side(px, box.left, box.right) ?: return null
        val sy = side(py, box.top, box.bottom) ?: return null
        return if (sx == 0 && sy == 0) Hold.Middle else Hold.Edge(sx, sy)
    }

    /** Along the sides of the turned box, how far a drag on the screen goes. */
    fun along(dx: Float, dy: Float): Pair<Float, Float> {
        val c = cos(selection.turn)
        val s = sin(selection.turn)
        return dx * c + dy * s to dy * c - dx * s
    }
}
