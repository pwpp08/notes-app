package io.github.pwpp08.notes.ui.page

import android.os.SystemClock
import android.view.MotionEvent

/**
 * What the app knows about the pen beyond a single touch. Fed by the activity, which sees
 * every event first, including the pen hovering above the screen.
 */
object SPen {
    private var lastSeen = 0L
    private var heldInSamsungsWay = false

    /** The pen is on or just above the screen, so any touch is likely to be the hand holding it. */
    val isNear get() = SystemClock.uptimeMillis() - lastSeen < 500

    /**
     * Some Samsung tablets send their own action numbers while the pen's button is held.
     * They are turned back into Android's, which is all the rest of the app understands.
     */
    fun read(event: MotionEvent): MotionEvent {
        if (event.getToolType(event.actionIndex).isPen()) lastSeen = SystemClock.uptimeMillis()
        val usual = when (event.actionMasked) {
            211 -> MotionEvent.ACTION_DOWN
            212 -> MotionEvent.ACTION_UP
            213 -> MotionEvent.ACTION_MOVE
            214 -> MotionEvent.ACTION_CANCEL
            else -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) heldInSamsungsWay = false
                return event
            }
        }
        heldInSamsungsWay = true
        return MotionEvent.obtain(event).apply { action = usual }
    }

    /** The other end of the pen, on pens that have an eraser there. */
    fun erases(event: MotionEvent, index: Int) = event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER

    fun buttonHeld(event: MotionEvent, index: Int) = event.getToolType(index).isPen() && (heldInSamsungsWay ||
        event.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY) != 0)
}

fun Int.isPen() = this == MotionEvent.TOOL_TYPE_STYLUS || this == MotionEvent.TOOL_TYPE_ERASER
