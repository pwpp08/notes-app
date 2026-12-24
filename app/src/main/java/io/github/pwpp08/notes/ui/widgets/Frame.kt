package io.github.pwpp08.notes.ui.widgets

import kotlin.math.abs

/** Where a widget is, in dp. */
data class Frame(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right get() = x + width
    val bottom get() = y + height

    fun overlaps(other: Frame) = x < other.right && other.x < right && y < other.bottom && other.y < bottom

    fun grown(by: Float) = Frame(x - by, y - by, width + 2 * by, height + 2 * by)

    /**
     * Moved in from outside an area, and made smaller if it must be, but never below the least
     * it can work with: the keyboard may leave little room, and then a part goes under it.
     */
    fun within(areaWidth: Float, areaHeight: Float, minWidth: Float = 0f, minHeight: Float = 0f): Frame {
        val w = minOf(width, maxOf(areaWidth, minWidth))
        val h = minOf(height, maxOf(areaHeight, minHeight))
        return Frame(x.coerceIn(0f, maxOf(0f, areaWidth - w)), y.coerceIn(0f, maxOf(0f, areaHeight - h)), w, h)
    }

    /** Pulled to the nearest edges, and so into corners, when let go close to them. */
    fun snapped(areaWidth: Float, areaHeight: Float) = copy(
        x = near(x, width, areaWidth),
        y = near(y, height, areaHeight),
    )

    private fun near(at: Float, size: Float, area: Float): Float {
        val far = area - size - EDGE
        return when {
            abs(at - EDGE) < PULL -> EDGE
            abs(at - far) < PULL && far > 0 -> far
            else -> at
        }
    }

    companion object {
        /** The gap that is kept to the edges. */
        const val EDGE = 12f
        private const val PULL = 40f

        /** The first corner that is free, or else the first gap, or a little below and beside the last widget. */
        fun free(width: Float, height: Float, taken: List<Frame>, areaWidth: Float, areaHeight: Float): Frame {
            val right = areaWidth - width - EDGE
            val bottom = areaHeight - height - EDGE
            val gaps = generateSequence(EDGE) { it + EDGE }.takeWhile { it <= bottom }
                .flatMap { y -> generateSequence(EDGE) { it + EDGE }.takeWhile { it <= right }.map { x -> x to y } }
            val places = (sequenceOf(right to EDGE, EDGE to EDGE, right to bottom, EDGE to bottom) + gaps)
                .map { (x, y) -> Frame(x, y, width, height).within(areaWidth, areaHeight) }
            places.find { place -> taken.none { it.overlaps(place.grown(EDGE - 1)) } }?.let { return it }
            val last = taken.last()
            return Frame(last.x + 32, last.y + 32, width, height).within(areaWidth, areaHeight)
        }
    }
}
