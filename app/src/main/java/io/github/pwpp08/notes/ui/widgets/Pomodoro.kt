package io.github.pwpp08.notes.ui.widgets

import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.words.tr

/** Four turns of focus with short rests between them and a long one at the end, read from a timer's row. */
class Pomodoro(private val row: WidgetRow) {
    private val turn = (row.turn ?: 0).mod(8)
    val resting = turn % 2 == 1
    /** Which of the four turns of focus it is, or was just before the rest. */
    val round = turn / 2 + 1
    val running get() = row.startedAt != null
    val minutes = row.focusMinutes ?: 25
    val length = 60_000L * when {
        !resting -> minutes
        turn == 7 -> 15
        else -> 5
    }
    val label = when {
        !resting -> tr("focus {0}/4", turn / 2 + 1)
        turn == 7 -> tr("long break")
        else -> tr("break")
    }

    fun left(now: Long) = (length - (row.spent ?: 0) - (row.startedAt?.let { now - it } ?: 0)).coerceIn(0, length)

    fun toggled(now: Long) =
        if (running) row.copy(startedAt = null, spent = length - left(now)) else row.copy(startedAt = now)

    /** On to the next turn, which waits until it is started. */
    fun next() = row.copy(turn = (turn + 1) % 8, startedAt = null, spent = 0)

    fun reset() = row.copy(startedAt = null, spent = 0)

    fun lasting(minutes: Int) = row.copy(focusMinutes = minutes, turn = 0, startedAt = null, spent = 0)

    companion object {
        /** Rounded up, so that it says 0:00 only once the time is over. */
        fun clock(left: Long) = ((left + 999) / 1000).let { "%d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) }
    }
}
