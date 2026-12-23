package io.github.pwpp08.notes.ui.page

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.pwpp08.notes.data.InkChange

/** What can be undone and redone while a page is open. */
class History(private val limit: Int = 200) {
    private val done = ArrayDeque<InkChange>()
    private val undone = ArrayDeque<InkChange>()

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    fun record(change: InkChange) {
        done.addLast(change)
        if (done.size > limit) done.removeFirst()
        undone.clear()
        refresh()
    }

    /** The change to apply, or null when there is nothing left. */
    fun undo(): InkChange? = done.removeLastOrNull()?.let {
        undone.addLast(it)
        refresh()
        it.undone()
    }

    fun redo(): InkChange? = undone.removeLastOrNull()?.also {
        done.addLast(it)
        refresh()
    }

    private fun refresh() {
        canUndo = done.isNotEmpty()
        canRedo = undone.isNotEmpty()
    }
}
