package io.github.pwpp08.notes.ui.page

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withRotation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Page units in a millimeter, on a sheet that is printed as A4. */
const val MILLIMETER = 4f

/** How far on both sides of its middle line the ruler reaches, and to both ends, in dp. */
private const val HALF = 36f
private const val LONG = 330f

/** Within this of a round angle, in radians, it lies at that. Less than a degree, or 14 could not be set. */
private const val SETTLES = 0.015f

/**
 * A ruler lying on the page, with its middle at [x] and [y] in the measure of the document and
 * turned by [turn]. It is as large on the screen at every zoom, and its marks follow the page. Not
 * part of the document.
 */
data class Ruler(val x: Float, val y: Float, private val turned: Float = 0f) {
    /** Settles at every 15 degrees. */
    val turn: Float
        get() {
            val step = PI.toFloat() / 12
            val nearest = (turned / step).roundToInt() * step
            return if (abs(turned - nearest) < SETTLES) nearest else turned
        }

    /** From 0 to 179, counting up against the clock as on paper. */
    val degrees get() = (-turn * 180 / PI.toFloat()).roundToInt().mod(180)

    fun moved(dx: Float, dy: Float, by: Float) = Ruler(x + dx, y + dy, turned + by)

    /** How far a point on the screen is along the ruler from its middle, and across it, in pixels. */
    private fun at(px: Float, py: Float, v: Viewport): Spot {
        val dx = px - (x * v.scale + v.x)
        val dy = py - (y * v.scale + v.y)
        return Spot(dx * cos(turn) + dy * sin(turn), dy * cos(turn) - dx * sin(turn))
    }

    fun holds(px: Float, py: Float, v: Viewport, dp: Float) = at(px, py, v).let { abs(it.x) < LONG * dp && abs(it.y) < HALF * dp }

    /** What keeps a line that starts here on the nearer edge, or null when it starts too far from both. [thick] is that of the line in pixels. */
    fun guide(px: Float, py: Float, v: Viewport, dp: Float, thick: Float): OnEdge? {
        val at = at(px, py, v)
        if (abs(at.x) > (LONG + 16) * dp || abs(at.y) > (HALF + 16) * dp) return null
        val off = (HALF * dp + thick / 2) * if (at.y < 0) -1 else 1
        return OnEdge(x * v.scale + v.x - sin(turn) * off, y * v.scale + v.y + cos(turn) * off, cos(turn), sin(turn))
    }

    fun draw(canvas: Canvas, v: Viewport, dp: Float, colors: PaperColors, font: Typeface?) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val mx = x * v.scale + v.x
        val my = y * v.scale + v.y
        val ink = if (colors.night) Color.WHITE else Color.BLACK
        canvas.withRotation(turn * 180 / PI.toFloat(), mx, my) {
            val left = mx - LONG * dp
            val right = mx + LONG * dp
            val top = my - HALF * dp
            val bottom = my + HALF * dp
            paint.color = ColorUtils.setAlphaComponent(colors.handle, 0xE0)
            drawRoundRect(left, top, right, bottom, 8 * dp, 8 * dp, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp
            paint.color = ColorUtils.setAlphaComponent(ink, 0x40)
            drawRoundRect(left, top, right, bottom, 8 * dp, 8 * dp, paint)
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.setAlphaComponent(ink, 0xB0)
            paint.typeface = font
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 11 * dp
            // Marks closer than this run together.
            val step = listOf(1, 5, 10, 50, 100, 500, 1000).firstOrNull { it * MILLIMETER * v.scale >= 4 * dp } ?: return@withRotation
            val named = listOf(10, 50, 100, 500, 1000, 5000).firstOrNull { it >= step && it * MILLIMETER * v.scale >= 26 * dp } ?: 5000
            val start = left + 12 * dp
            var n = 0
            while (true) {
                val at = start + n * MILLIMETER * v.scale
                if (at > right - 12 * dp) break
                val long = (if (n % named == 0) 12 else if (n % (5 * step) == 0) 9 else 5) * dp
                drawRect(at - dp / 2, top, at + dp / 2, top + long, paint)
                drawRect(at - dp / 2, bottom - long, at + dp / 2, bottom, paint)
                if (n % named == 0) drawText("${n / 10}", at, top + 24 * dp, paint)
                n += step
            }
            paint.color = colors.accent
            drawCircle(mx, my + 4 * dp, 17 * dp, paint)
            paint.color = Color.WHITE
            paint.textSize = 13 * dp
            // Upright however the ruler lies.
            withRotation(-turn * 180 / PI.toFloat(), mx, my + 4 * dp) { drawText("$degrees\u00B0", mx + 1.5f * dp, my + 8.5f * dp, paint) }
        }
    }
}

/** Keeps a line on an edge that goes through a point in the direction [dx], [dy], in pixels. */
class OnEdge(private val x: Float, private val y: Float, private val dx: Float, private val dy: Float) : Guide {
    override fun move(x: Float, y: Float): Spot {
        val far = (x - this.x) * dx + (y - this.y) * dy
        return Spot(this.x + far * dx, this.y + far * dy)
    }
}

/** A length on the page as it is on paper. */
fun lengthName(units: Float): String = (units / MILLIMETER).let { mm -> if (mm < 100) "${mm.roundToInt()} mm" else "%.1f cm".format(java.util.Locale.ROOT, mm / 10) }
