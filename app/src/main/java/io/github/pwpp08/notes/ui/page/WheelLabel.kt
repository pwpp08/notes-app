package io.github.pwpp08.notes.ui.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.cos
import kotlin.math.sin

/** One curved band of the tool wheel, from its first to its last button. */
internal class WheelBand(val radius: Float, val width: Float, val startDeg: Float, val endDeg: Float) {
    val outer get() = radius + width / 2f

    /** Whether any of the band lies in [box]. Looks at points close enough together that no label fits between them. */
    fun meets(box: Rect, center: Offset): Boolean {
        // The rounded ends reach past the middle of the first and last button.
        val end = Math.toDegrees((width * 0.7f / radius).toDouble()).toFloat()
        val steps = ((endDeg - startDeg + 2 * end) / 2f).toInt() + 1
        for (i in 0..steps) {
            val rad = Math.toRadians((startDeg - end + (endDeg - startDeg + 2 * end) * i / steps).toDouble())
            for (j in 0..6) {
                val r = radius + width * (j / 6f - 0.5f)
                if (box.contains(center + Offset(cos(rad).toFloat() * r, sin(rad).toFloat() * r))) return true
            }
        }
        return false
    }
}

/**
 * Where the name of the tool under the pen goes: beside the [bands], never on them or on the button
 * in the middle. Above the wheel if there is room, because the hand that holds the pen covers what is below.
 */
internal fun wheelLabelAt(label: Size, center: Offset, bands: List<WheelBand>, screen: Size, gap: Float): Offset {
    fun fitX(x: Float) = x.coerceIn(gap, maxOf(gap, screen.width - label.width - gap))
    fun fitY(y: Float) = y.coerceIn(gap, maxOf(gap, screen.height - label.height - gap))
    val middle = Offset(center.x - label.width / 2f, center.y - label.height / 2f)
    val reaches = bands.map { it.outer + gap }.sorted()
    val spots = reaches.map { Offset(fitX(middle.x), center.y - it - label.height) } +
        reaches.map { Offset(fitX(middle.x), center.y + it) } +
        reaches.map { Offset(center.x + it, fitY(middle.y)) } +
        reaches.map { Offset(center.x - it - label.width, fitY(middle.y)) }
    val inside = Rect(Offset.Zero, screen)
    return spots.firstOrNull { at ->
        val box = Rect(at, label)
        box.left >= inside.left && box.top >= inside.top && box.right <= inside.right && box.bottom <= inside.bottom &&
            bands.none { it.meets(box.inflate(gap / 2f), center) }
    } ?: Offset(fitX(middle.x), fitY(center.y - reaches.last() - label.height))
}
