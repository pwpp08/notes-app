package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeRow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Copied ink and items, in the measure of the document they were copied from. */
class Copied(val strokes: List<StrokeRow> = emptyList(), val items: List<PlacedItem> = emptyList()) {
    val isEmpty get() = strokes.isEmpty() && items.isEmpty()
}

/**
 * What is selected: strokes and items by id. [frame] is the box around it before it is turned.
 * Only a single item has a [turn], so that its box lies along its edges.
 */
class Selection(
    val ids: Set<String>,
    val frame: Bounds,
    val turn: Float = 0f,
    val hasInk: Boolean = true,
    val onlyInk: Boolean = hasInk,
    /** A single digital table, whose side handles make it wider or narrower. */
    val rewraps: Boolean = false,
) {
    /** The upright box around all of it. */
    val bounds = frame.turned(turn)
}

/**
 * This item made [width] by [height], turned as it is. Its upper corner on the side away from the
 * one that is dragged, the [left] or the right one, stays where it is.
 */
fun PlacedItem.resized(width: Float, height: Float, left: Boolean): PlacedItem {
    // How far the middle goes, along the edges of the item.
    val along = (width - this.width) / 2 * if (left) -1 else 1
    val down = (height - this.height) / 2
    val cx = x + this.width / 2 + along * cos(turn) - down * sin(turn)
    val cy = y + this.height / 2 + along * sin(turn) + down * cos(turn)
    return copy(x = cx - width / 2, y = cy - height / 2, width = width, height = height)
}

/** Turns around the middle of [box]. */
fun turning(box: Bounds, turn: Float) = if (turn == 0f) Affine() else Affine.rotate(turn, box.centerX, box.centerY)

/** The upright box around this one after a turn around its middle. */
fun Bounds.turned(turn: Float) = if (turn == 0f) this else after(turning(this, turn))

/** Whether a point is on this box once it is turned. */
fun Bounds.holds(x: Float, y: Float, turn: Float): Boolean {
    val back = turning(this, -turn)
    return contains(back.x(x, y), back.y(x, y))
}

/** Points spread evenly over the turned box, x and y in turn, so a lasso can judge it as it does a stroke. */
fun Bounds.spread(turn: Float): FloatArray {
    val at = turning(this, turn)
    return FloatArray(50) { i ->
        val x = left + (right - left) * (i / 2 % 5) / 4
        val y = top + (bottom - top) * (i / 10) / 4
        if (i % 2 == 0) at.x(x, y) else at.y(x, y)
    }
}

/** This box moved along with its middle and resized evenly. The turn in [change] is left to [turnOf]. */
fun Bounds.placed(change: Affine): Bounds {
    val by = hypot(change.a, change.d)
    val x = change.x(centerX, centerY)
    val y = change.y(centerX, centerY)
    val w = (right - left) * by / 2
    val h = (bottom - top) * by / 2
    return Bounds(x - w, y - h, x + w, y + h)
}

fun turnOf(change: Affine) = atan2(change.d, change.a)

/** Eases a turn onto the nearest quarter, counting from how things already lie. */
fun settledTurn(before: Float, turn: Float): Float {
    val quarter = PI.toFloat() / 2
    val nearest = ((before + turn) / quarter).roundToInt() * quarter
    return if (abs(before + turn - nearest) < 0.05f) nearest - before else turn
}

/**
 * Where a new picture goes: around a point, no larger than fits well in [view], which is what
 * the screen shows, and wholly on the [paper] when there is a sheet.
 */
fun placeFor(width: Int, height: Int, x: Float, y: Float, view: Bounds, paper: Bounds?): Bounds {
    fun fit(room: Bounds, part: Float) = minOf(part * (room.right - room.left) / width, part * (room.bottom - room.top) / height)
    val by = minOf(1f, fit(view, 0.6f), if (paper == null) 1f else fit(paper, 0.9f))
    val w = width * by
    val h = height * by
    val left = (x - w / 2).let { if (paper == null) it else it.coerceIn(paper.left, paper.right - w) }
    val top = (y - h / 2).let { if (paper == null) it else it.coerceIn(paper.top, paper.bottom - h) }
    return Bounds(left, top, left + w, top + h)
}

/** What a touch on a selection takes hold of. */
sealed interface Hold {
    data object Middle : Hold
    data object Knob : Hold

    /** A corner. The opposite one, at this point of the document, stays where it is. */
    data class Corner(val anchorX: Float, val anchorY: Float) : Hold

    /** An edge of a picture being cropped, or two of them at a corner: -1 for left or top, 1 for right or bottom. */
    data class Edge(val x: Int, val y: Int) : Hold

    /** Left or right side handle, to reflow handwriting or a digital table into a new width. */
    data class Side(val left: Boolean) : Hold

    /** Bottom handle on handwriting of several lines, to set the gap between them. */
    data object Foot : Hold
}

/** The box around a selection in pixels, before it is turned around its middle, and its handles. */
class SelectionBox(private val selection: Selection, v: Viewport, private val dp: Float, lined: Boolean = false) {
    val box = v.toScreen(selection.frame).grown(8 * dp)
    val knobY = box.top - 28 * dp

    /** Clockwise, so the one opposite is two further. */
    val corners = box.run { listOf(left to top, right to top, right to bottom, left to bottom) }

    /** Left and right side handles for reflowing, when only strokes or a digital table are selected. */
    val sides: List<Pair<Float, Float>> =
        if (selection.onlyInk || selection.rewraps) listOf(box.left to box.centerY, box.right to box.centerY) else emptyList()

    /** The bottom handle, on handwriting of several lines ([lined]). */
    val foot: Pair<Float, Float>? = if (selection.onlyInk && lined) box.centerX to box.bottom else null

    fun holdAt(x: Float, y: Float): Hold? {
        val back = turning(box, -selection.turn)
        val px = back.x(x, y)
        val py = back.y(x, y)
        if (hypot(px - box.centerX, py - knobY) < 24 * dp) return Hold.Knob
        val inside = box.contains(px, py)
        // Small selections (e.g. a dot on an 'i' or an arrowhead) must stay easy to drag from inside;
        // their corners remain grabbable from just outside the box.
        val wide = box.right - box.left
        val high = box.bottom - box.top
        val reach = if (inside) {
            if (minOf(wide, high) < 48 * dp) 0f
            else minOf(24 * dp, (wide - 28 * dp) / 2, (high - 28 * dp) / 2).coerceAtLeast(0f)
        } else 24 * dp
        if (reach > 0f) {
            val corner = corners.indexOfFirst { (cx, cy) -> hypot(px - cx, py - cy) < reach }
            if (corner >= 0) return selection.frame.run {
                val ax = if (corner == 0 || corner == 3) right else left
                val ay = if (corner < 2) bottom else top
                turning(this, selection.turn).let { Hold.Corner(it.x(ax, ay), it.y(ax, ay)) }
            }
            val side = sides.indexOfFirst { (sx, sy) -> hypot(px - sx, py - sy) < reach }
            if (side >= 0) return Hold.Side(left = side == 0)
            foot?.let { (fx, fy) -> if (hypot(px - fx, py - fy) < reach) return Hold.Foot }
        }
        return if (inside) Hold.Middle else null
    }
}
