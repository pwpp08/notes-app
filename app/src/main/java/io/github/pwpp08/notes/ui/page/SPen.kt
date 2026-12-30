package io.github.pwpp08.notes.ui.page

import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * What the app knows about the pen beyond a single touch. Fed by the activity, which sees
 * every event first, including the pen hovering above the screen.
 */
object SPen {
    private const val STYLUS_BUTTONS = MotionEvent.BUTTON_STYLUS_PRIMARY or
        MotionEvent.BUTTON_STYLUS_SECONDARY or
        MotionEvent.BUTTON_TERTIARY or
        MotionEvent.BUTTON_SECONDARY

    private var lastSeen = 0L
    private var heldInSamsungsWay = false
    private var keyButtonHeld = false

    private val button = PressTwice()

    /** Called after two quick presses of the button with the pen above the screen. The open page listens. */
    var onPressTwice: (() -> Unit)? = null

    /** The pen is on or just above the screen, so any touch is likely to be the hand holding it. */
    val isNear get() = SystemClock.uptimeMillis() - lastSeen < 500

    /**
     * Some Samsung tablets send their own action numbers while the pen's button is held.
     * They are turned back into Android's, which is all the rest of the app understands.
     */
    fun read(event: MotionEvent): MotionEvent {
        if (hasPen(event)) lastSeen = SystemClock.uptimeMillis()
        watchButton(event)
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
        heldInSamsungsWay = usual != MotionEvent.ACTION_CANCEL && usual != MotionEvent.ACTION_UP
        return MotionEvent.obtain(event).apply { action = usual }
    }

    private fun hasPen(event: MotionEvent): Boolean {
        for (i in 0 until event.pointerCount) {
            if (event.getToolType(i).isPen()) return true
        }
        return false
    }

    /**
     * Modern Android styluses (USI 2.0, Xiaomi, OnePlus, Lenovo, Huawei, Wacom, Boox) often report barrel
     * and tail buttons as KeyEvents rather than MotionEvent.buttonState.
     */
    fun readKey(event: KeyEvent): Boolean = readKey(event.action, event.keyCode, event.repeatCount, event.eventTime)

    fun readKey(action: Int, keyCode: Int, repeatCount: Int, eventTime: Long): Boolean {
        if (!keyCode.isStylusKey()) return false
        val near = isNear
        when (action) {
            KeyEvent.ACTION_DOWN -> {
                if (repeatCount == 0) {
                    keyButtonHeld = true
                    if (near && button.sees(true, above = true, at = eventTime)) onPressTwice?.invoke()
                }
                return near
            }
            KeyEvent.ACTION_UP -> {
                keyButtonHeld = false
                button.sees(false, above = near, at = eventTime)
                return near
            }
            else -> return false
        }
    }

    private fun watchButton(event: MotionEvent) {
        if (!hasPen(event)) return
        val above = when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE -> true
            // It comes before a touch too, and does not say reliably whether the button is held.
            MotionEvent.ACTION_HOVER_EXIT -> return
            else -> false
        }
        val held = event.buttonState and STYLUS_BUTTONS != 0
        // Prevent Samsung's vendor action flag from sticking after hover resumes without the button pressed.
        if (above && !held) heldInSamsungsWay = false
        if (button.sees(held, above, event.eventTime)) onPressTwice?.invoke()
    }

    /** The other end of the pen, on pens that have an eraser there. */
    fun erases(event: MotionEvent, index: Int) = event.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER

    fun buttonHeld(event: MotionEvent, index: Int) = buttonHeld(event.getToolType(index), event.buttonState)

    fun buttonHeld(toolType: Int, buttonState: Int) = toolType.isPen() &&
        (heldInSamsungsWay || keyButtonHeld || buttonState and STYLUS_BUTTONS != 0)
}

/** Tells two quick presses from the stream of reports on whether the button is held. */
class PressTwice {
    private var held = false
    private var first: Long? = null

    /** Whether this report completes the second press. A press while the pen writes does not count. */
    fun sees(held: Boolean, above: Boolean, at: Long): Boolean {
        val pressed = held && !this.held
        this.held = held
        if (!above) first = null
        if (!above || !pressed) return false
        val twice = first?.let { at - it <= 500 } == true
        first = if (twice) null else at
        return twice
    }
}

fun Int.isPen() = this == MotionEvent.TOOL_TYPE_STYLUS || this == MotionEvent.TOOL_TYPE_ERASER

fun Int.isStylusKey() = this == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY ||
    this == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY ||
    this == KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY ||
    this == KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL
