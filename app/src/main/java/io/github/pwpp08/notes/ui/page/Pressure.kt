package io.github.pwpp08.notes.ui.page

import android.view.MotionEvent

/** The pressure at which a line is as thick as chosen. Follows from the range of our pen, 0.5 to 1.6 times. */
internal const val ORDINARY = 0.5f / 1.1f

internal fun pressedBy(share: Float, pressure: Float): Float {
    val safe = if (pressure.isFinite()) pressure else ORDINARY
    return (ORDINARY + (safe - ORDINARY) * share).coerceIn(0f, 1f)
}

/**
 * The same movement, pressed more or less hard, and with [guide] also moved. Changing what the pen
 * reports, and not the pen, leaves every line written before as it was. The guide gets every point of
 * [pointer] once and in order, [last] when the pen lifts there.
 */
internal fun MotionEvent.pressed(share: Float, guide: Guide? = null, pointer: Int = -1, last: Boolean = false): MotionEvent {
    val presses = share != 1f && getToolType(actionIndex).isPen()
    if (!presses && guide == null) return this
    val fingers = Array(pointerCount) { i -> MotionEvent.PointerProperties().also { getPointerProperties(i, it) } }
    fun at(moment: Int) = Array(pointerCount) { i ->
        MotionEvent.PointerCoords().also {
            if (moment < historySize) getHistoricalPointerCoords(i, moment, it) else getPointerCoords(i, it)
            if (presses) it.pressure = pressedBy(share, it.pressure)
            if (guide != null && fingers[i].id == pointer) {
                val to = if (last && moment == historySize) guide.end(it.x, it.y) else guide.move(it.x, it.y)
                it.x = to.x
                it.y = to.y
            }
        }
    }
    val first = if (historySize > 0) getHistoricalEventTime(0) else eventTime
    val made = MotionEvent.obtain(
        downTime, first, action, pointerCount, fingers, at(0), metaState, buttonState, xPrecision, yPrecision, deviceId, edgeFlags, source, flags,
    )
    for (moment in 1..historySize) made.addBatch(if (moment < historySize) getHistoricalEventTime(moment) else eventTime, at(moment), metaState)
    return made
}
