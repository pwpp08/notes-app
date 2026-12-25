package io.github.pwpp08.notes.ui.page

import kotlin.math.hypot

/** Moves the points that the pen reports before they become ink, in pixels. One is made for each stroke. */
interface Guide {
    fun move(x: Float, y: Float): Spot

    /** The same for where the pen lifts. */
    fun end(x: Float, y: Float): Spot = move(x, y)

    /** Whether it can be asked for points that are only a guess of where the pen goes next. */
    val foresees get() = true
}

/** Keeps a line at the height where it began. */
class Level(private val y: Float) : Guide {
    override fun move(x: Float, y: Float) = Spot(x, this.y)
}

/**
 * Pulls the ink along behind the pen on a [string] of this length: what shakes less than that does
 * nothing. When the pen lifts, the line runs on to it, so that letters are not cut short.
 */
class Steady(x: Float, y: Float, private val string: Float) : Guide {
    private var at = Spot(x, y)

    override fun move(x: Float, y: Float): Spot {
        val far = hypot(x - at.x, y - at.y)
        if (far > string) {
            val by = (far - string) / far
            at = Spot(at.x + (x - at.x) * by, at.y + (y - at.y) * by)
        }
        return at
    }

    override fun end(x: Float, y: Float) = Spot(x, y)

    override val foresees get() = false

    companion object {
        /** The longest string, in dp on the screen: a hand shakes the same at every zoom. Letters stay readable with it. */
        const val LONGEST = 7f
    }
}
