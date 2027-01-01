package io.github.pwpp08.notes.ui.page

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The dots of a thickness slider, in millimeters and equally far apart whatever lies between them:
 * a tenth is a lot for a fine pen and nothing for a broad one.
 */
class Stops(private vararg val all: Float) {
    val count get() = all.size
    val range get() = all.first()..all.last()

    /** Where a thickness is along the slider, from 0 to 1. Between two dots when it was set finer than those. */
    fun placeOf(size: Float): Float {
        val next = all.indexOfFirst { it >= size }
        if (next == 0) return 0f
        if (next < 0) return 1f
        return (next - 1 + (size - all[next - 1]) / (all[next] - all[next - 1])) / (all.size - 1)
    }

    /** The dot nearest to there. */
    fun at(place: Float): Float = all[(place.coerceIn(0f, 1f) * (all.size - 1)).roundToInt()]

    /** One tap on plus or minus. It starts from what is shown, so that every tap changes the number. */
    fun step(size: Float, thicker: Boolean): Float {
        val from = millimeters(size).toFloat()
        // Going down from where the steps change takes the finer ones.
        val by = when {
            if (thicker) from < 0.5f else from <= 0.5f -> 0.05f
            if (thicker) from < 2f else from <= 2f -> 0.1f
            else -> 0.5f
        }
        val steps = (from / by).let { if (abs(it - it.roundToInt()) < 0.01f) it.roundToInt().toFloat() else it }
        val to = if (thicker) floor(steps) + 1 else ceil(steps) - 1
        return ((to * by * 100).roundToInt() / 100f).coerceIn(range)
    }
}

val penStops = Stops(0.15f, 0.3f, 0.5f, 0.7f, 1f, 1.5f, 2.2f, 3.5f, 5f, 7.5f)
val highlighterStops = Stops(1.5f, 2f, 3f, 4.5f, 6.5f, 7.5f)

/** As short as it can be said: 0.15, 0.6, 3. */
fun millimeters(size: Float): String =
    (if (size < 0.5f) "%.2f" else "%.1f").format(Locale.ROOT, size).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
