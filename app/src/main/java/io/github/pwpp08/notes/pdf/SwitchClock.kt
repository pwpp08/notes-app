package io.github.pwpp08.notes.pdf

import android.os.SystemClock
import android.util.Log

/** Temporary: where the time of a tab switch goes. */
object SwitchClock {
    var at = 0L
    private val seen = mutableSetOf<String>()
    fun start() {
        at = SystemClock.uptimeMillis()
        seen.clear()
    }
    fun mark(step: String) {
        if (at != 0L && seen.add(step)) Log.i("NotesTiming", "step $step ${SystemClock.uptimeMillis() - at}")
    }
}
