package io.github.pwpp08.notes.ui.page

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import kotlin.math.hypot

/** How long the pen has to stay where it is, in milliseconds. */
private const val STILL = 500L

/** Notices when a pen that has drawn something stays where it is, and says so with its last event. */
class Rest(private val view: View, private val dp: Float, private val onRest: (MotionEvent) -> Unit) {
    /** Where the pen has been, x and y in turn, in pixels. */
    val path = ArrayList<Float>()

    private var last: MotionEvent? = null
    private var x = 0f
    private var y = 0f

    /** No hand is quite still, and a finger less so than a pen. */
    private var near = 0f

    private val wait = Runnable {
        val then = last ?: return@Runnable
        // The same place at a later time, because the pen says nothing while it does not move.
        val pointers = Array(then.pointerCount) { i -> MotionEvent.PointerProperties().also { then.getPointerProperties(i, it) } }
        val places = Array(then.pointerCount) { i -> MotionEvent.PointerCoords().also { then.getPointerCoords(i, it) } }
        val now = then.run {
            MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, pointerCount, pointers, places,
                metaState, buttonState, xPrecision, yPrecision, deviceId, edgeFlags, source, flags,
            )
        }
        onRest(now)
        now.recycle()
    }

    fun start(event: MotionEvent, index: Int) {
        stop()
        path.clear()
        near = (if (event.getToolType(index).isPen()) 5 else 9) * dp
        x = event.getX(index)
        y = event.getY(index)
        path += x
        path += y
        keep(event)
        view.postDelayed(wait, STILL)
    }

    fun move(event: MotionEvent, index: Int) {
        if (last == null) return
        for (h in 0 until event.historySize) to(event.getHistoricalX(index, h), event.getHistoricalY(index, h))
        to(event.getX(index), event.getY(index))
        keep(event)
    }

    private fun to(toX: Float, toY: Float) {
        path += toX
        path += toY
        if (hypot(toX - x, toY - y) < near) return
        x = toX
        y = toY
        view.removeCallbacks(wait)
        view.postDelayed(wait, STILL)
    }

    fun stop() {
        view.removeCallbacks(wait)
        last?.recycle()
        last = null
    }

    private fun keep(event: MotionEvent) {
        last?.recycle()
        last = MotionEvent.obtain(event)
    }
}

/**
 * The movement that draws this shape, as if by the pen that drew [like], pressed evenly.
 * Ink rounds a path off over a fiftieth of a second, so the pen waits longer than that at each corner.
 */
fun Shape.inputs(like: StrokeInputBatch): StrokeInputBatch {
    val pressure = if (!like.hasPressure()) StrokeInput.NO_PRESSURE else StrokeInput().let { at ->
        // The middle one, which says little about where the pen came down or lifted.
        val all = (0 until like.size).map { like.populate(it, at).pressure }.sorted()
        all[all.size / 2]
    }
    val unit = if (like.hasStrokeUnitLength()) like.getStrokeUnitLengthCm() else StrokeInput.NO_STROKE_UNIT_LENGTH
    val out = MutableStrokeInputBatch()
    var time = 0L
    fun add(at: Spot) = out.add(like.getToolType(), at.x, at.y, time, unit, pressure)
    for ((i, stretch) in stretches().withIndex()) {
        if (i == 0) add(stretch.first())
        time += CORNER
        add(stretch.first())
        for (at in stretch.drop(1)) {
            time += 8
            add(at)
        }
    }
    time += CORNER
    add(stretches().last().last())
    return out.toImmutable()
}

private const val CORNER = 32L
