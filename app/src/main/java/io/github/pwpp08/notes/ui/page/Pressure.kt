package io.github.pwpp08.notes.ui.page

import android.view.MotionEvent

/** The pressure at which a line is as thick as chosen. Follows from the range of our pen, 0.5 to 1.6 times. */
internal const val ORDINARY = 0.5f / 1.1f

internal fun pressedBy(share: Float, pressure: Float) = (ORDINARY + (pressure - ORDINARY) * share).coerceIn(0f, 1f)

/**
 * The same movement, pressed more or less hard. Changing what the pen reports, and not the pen,
 * leaves every line written before as it was.
 */
internal fun MotionEvent.pressed(share: Float): MotionEvent {
    if (share == 1f || !getToolType(actionIndex).isPen()) return this
    val fingers = Array(pointerCount) { i -> MotionEvent.PointerProperties().also { getPointerProperties(i, it) } }
    fun at(moment: Int) = Array(pointerCount) { i ->
        MotionEvent.PointerCoords().also {
            if (moment < historySize) getHistoricalPointerCoords(i, moment, it) else getPointerCoords(i, it)
            it.pressure = pressedBy(share, it.pressure)
        }
    }
    val first = if (historySize > 0) getHistoricalEventTime(0) else eventTime
    val made = MotionEvent.obtain(
        downTime, first, action, pointerCount, fingers, at(0), metaState, buttonState, xPrecision, yPrecision, deviceId, edgeFlags, source, flags,
    )
    for (moment in 1..historySize) made.addBatch(if (moment < historySize) getHistoricalEventTime(moment) else eventTime, at(moment), metaState)
    return made
}
