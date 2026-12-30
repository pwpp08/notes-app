package io.github.pwpp08.notes.ui.page

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Two draggable jaws lying on the page to measure the distance and angle between any two points
 * in millimeters or centimeters, independent of zoom. Not part of the document.
 */
data class Calipers(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    enum class Handle { Jaw1, Jaw2, Body }

    val distance: Float get() = hypot(x2 - x1, y2 - y1)
    val angle: Float get() = atan2(y2 - y1, x2 - x1)
    val degrees: Int get() = (-angle * 180f / PI.toFloat()).roundToInt().mod(180)
    val label: String get() = lengthName(distance)

    fun hit(px: Float, py: Float, v: Viewport, dp: Float): Handle? {
        val sx1 = x1 * v.scale + v.x
        val sy1 = y1 * v.scale + v.y
        val sx2 = x2 * v.scale + v.x
        val sy2 = y2 * v.scale + v.y
        if (hypot(px - sx1, py - sy1) <= 28f * dp) return Handle.Jaw1
        if (hypot(px - sx2, py - sy2) <= 28f * dp) return Handle.Jaw2
        val dx = sx2 - sx1
        val dy = sy2 - sy1
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1f) return null
        val t = (((px - sx1) * dx + (py - sy1) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = sx1 + t * dx
        val cy = sy1 + t * dy
        return if (hypot(px - cx, py - cy) <= 22f * dp) Handle.Body else null
    }

    fun drag(handle: Handle, dx: Float, dy: Float): Calipers = when (handle) {
        Handle.Body -> Calipers(x1 + dx, y1 + dy, x2 + dx, y2 + dy)
        Handle.Jaw1 -> {
            val nx = x1 + dx
            val ny = y1 + dy
            if (hypot(x2 - nx, y2 - ny) < MIN_SPAN) this else copy(x1 = nx, y1 = ny)
        }
        Handle.Jaw2 -> {
            val nx = x2 + dx
            val ny = y2 + dy
            if (hypot(nx - x1, ny - y1) < MIN_SPAN) this else copy(x2 = nx, y2 = ny)
        }
    }

    fun draw(canvas: Canvas, v: Viewport, dp: Float, colors: PaperColors, font: Typeface?) {
        val sx1 = x1 * v.scale + v.x
        val sy1 = y1 * v.scale + v.y
        val sx2 = x2 * v.scale + v.x
        val sy2 = y2 * v.scale + v.y
        val ang = atan2(sy2 - sy1, sx2 - sx1)
        val nx = -sin(ang)
        val ny = cos(ang)
        val jaw = 30f * dp
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val ink = if (colors.night) Color.WHITE else Color.BLACK

        // Perpendicular jaws at both ends.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * dp
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = colors.accent
        canvas.drawLine(sx1 - nx * jaw, sy1 - ny * jaw, sx1 + nx * jaw, sy1 + ny * jaw, paint)
        canvas.drawLine(sx2 - nx * jaw, sy2 - ny * jaw, sx2 + nx * jaw, sy2 + ny * jaw, paint)

        // Measurement bar connecting the jaws.
        paint.strokeWidth = 2f * dp
        canvas.drawLine(sx1, sy1, sx2, sy2, paint)

        // Tick marks along the bar.
        val screenDist = hypot(sx2 - sx1, sy2 - sy1)
        val stepPx = MILLIMETER * 5f * v.scale
        if (stepPx >= 6f * dp && screenDist > stepPx) {
            paint.strokeWidth = dp
            paint.color = ColorUtils.setAlphaComponent(ink, 0x90)
            val ux = cos(ang)
            val uy = sin(ang)
            var d = stepPx
            var i = 1
            while (d < screenDist - 4f * dp) {
                val tx = sx1 + ux * d
                val ty = sy1 + uy * d
                val tick = if (i % 2 == 0) 7f * dp else 4f * dp
                canvas.drawLine(tx - nx * tick, ty - ny * tick, tx + nx * tick, ty + ny * tick, paint)
                d += stepPx
                i++
            }
        }

        // Grab handles at both endpoints.
        for ((hx, hy) in listOf(sx1 to sy1, sx2 to sy2)) {
            paint.style = Paint.Style.FILL
            paint.color = colors.handle
            canvas.drawCircle(hx, hy, 10f * dp, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f * dp
            paint.color = colors.accent
            canvas.drawCircle(hx, hy, 10f * dp, paint)
        }

        // Upright pill readout centered between the jaws.
        val text = "$label \u00B7 $degrees\u00B0"
        paint.style = Paint.Style.FILL
        paint.typeface = font
        paint.textSize = 12.5f * dp
        paint.textAlign = Paint.Align.CENTER
        val textW = paint.measureText(text)
        val mx = (sx1 + sx2) / 2f
        val my = (sy1 + sy2) / 2f - 22f * dp
        val padX = 10f * dp
        val halfH = 13f * dp
        paint.color = colors.accent
        canvas.drawRoundRect(mx - textW / 2f - padX, my - halfH, mx + textW / 2f + padX, my + halfH, halfH, halfH, paint)
        paint.color = Color.WHITE
        canvas.drawText(text, mx, my + 4.5f * dp, paint)
    }

    companion object {
        const val MIN_SPAN = 4f
    }
}
