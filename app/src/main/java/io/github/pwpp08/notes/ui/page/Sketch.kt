package io.github.pwpp08.notes.ui.page

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.hypot

/**
 * Ink as plain lines along the pen's path. Needs no shapes, so it costs next to nothing: for
 * strokes about a pixel thick, for the map, and for the moment before a shape is ready.
 */
class Sketch {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private var lines = FloatArray(4096)
    private var used = 0

    /** Draws strokes no thinner than [least] pixels. */
    fun draw(canvas: Canvas, marks: List<Mark>, v: Viewport, least: Float) {
        for (m in marks) {
            val width = maxOf(m.width * v.scale, least)
            if (m.color != paint.color || width != paint.strokeWidth) {
                flush(canvas)
                paint.color = m.color
                paint.strokeWidth = width
            }
            // Separate lines would show where they overlap if they are see-through.
            val clear = m.color ushr 24 < 255
            if (clear) flush(canvas)
            follow(m, v)
            if (clear && used > 0) {
                path.rewind()
                path.moveTo(lines[0], lines[1])
                for (i in 0 until used step 4) path.lineTo(lines[i + 2], lines[i + 3])
                used = 0
                canvas.drawPath(path, paint)
            }
        }
        flush(canvas)
    }

    private fun flush(canvas: Canvas) {
        if (used > 0) canvas.drawLines(lines, 0, used, paint)
        used = 0
    }

    /** Goes along the stroke in steps of a pixel or more. */
    private fun follow(m: Mark, v: Viewport) {
        val p = m.trace.points
        if (p.isEmpty()) return
        val left = m.at.c.toDouble() * v.scale + v.x
        val top = m.at.f.toDouble() * v.scale + v.y
        fun x(i: Int) = ((m.at.a * p[i] + m.at.b * p[i + 1]) * v.scale + left).toFloat()
        fun y(i: Int) = ((m.at.d * p[i] + m.at.e * p[i + 1]) * v.scale + top).toFloat()
        var x0 = x(0)
        var y0 = y(0)
        val last = p.size - 2
        if (last == 0) line(x0, y0, x0 + 0.1f, y0)
        for (i in 2..last step 2) {
            val x1 = x(i)
            val y1 = y(i)
            if (i < last && hypot(x1 - x0, y1 - y0) < 1) continue
            line(x0, y0, x1, y1)
            x0 = x1
            y0 = y1
        }
    }

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float) {
        if (used + 4 > lines.size) lines = lines.copyOf(2 * lines.size)
        lines[used++] = x0
        lines[used++] = y0
        lines[used++] = x1
        lines[used++] = y1
    }
}
