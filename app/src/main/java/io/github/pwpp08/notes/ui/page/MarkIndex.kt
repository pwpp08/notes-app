package io.github.pwpp08.notes.ui.page

import kotlin.math.floor

/** Finds strokes by place, so that looking at one corner of a canvas costs the same however much is on it. */
class MarkIndex(marks: List<Mark> = emptyList()) {
    private val squares = HashMap<Long, ArrayList<Mark>>()

    /** Strokes over so many squares that they are quicker to look at every time. */
    private val wide = ArrayList<Mark>()

    init {
        marks.forEach(::add)
    }

    private class Span(b: Bounds) {
        val left = square(b.left)
        val top = square(b.top)
        val right = square(b.right)
        val bottom = square(b.bottom)
        val count get() = (right - left + 1L) * (bottom - top + 1L)
    }

    fun add(mark: Mark) {
        val span = Span(mark.reach ?: return)
        if (span.count > 64) wide += mark
        else for (y in span.top..span.bottom) for (x in span.left..span.right) squares.getOrPut(key(x, y)) { ArrayList() } += mark
    }

    fun remove(mark: Mark) {
        val span = Span(mark.reach ?: return)
        if (span.count > 64) wide -= mark
        else for (y in span.top..span.bottom) for (x in span.left..span.right) squares[key(x, y)]?.let {
            it -= mark
            if (it.isEmpty()) squares -= key(x, y)
        }
    }

    /** Every stroke that may show in [area], in drawing order. */
    fun find(area: Bounds): List<Mark> {
        val found = ArrayList<Mark>()
        val span = Span(area)
        for (m in wide) if (m.reach?.touches(area) == true) found += m
        fun look(x: Int, y: Int, marks: List<Mark>) {
            for (m in marks) {
                val reach = m.reach ?: continue
                // Taken only in the first square that it shares with the area, so that nothing comes twice.
                if (reach.touches(area) && x == maxOf(square(reach.left), span.left) && y == maxOf(square(reach.top), span.top)) found += m
            }
        }
        if (span.count > squares.size) {
            for ((key, marks) in squares) {
                val x = (key shr 32).toInt()
                val y = key.toInt()
                if (x in span.left..span.right && y in span.top..span.bottom) look(x, y, marks)
            }
        } else {
            for (y in span.top..span.bottom) for (x in span.left..span.right) squares[key(x, y)]?.let { look(x, y, it) }
        }
        return found.sortedWith(Mark.drawingOrder)
    }

    private companion object {
        fun square(at: Float) = floor(at / 512).toInt()
        fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xFFFFFFFFL)
    }
}
