package io.github.pwpp08.notes.imports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A batch that has come in: what [ImportedFiles] holds and where it was put. */
class FinishedImport(val files: ImportedFiles, val spaceId: String, val folderId: String?, val pairWith: String?)

/**
 * Takes files in on the app's own time, so turning the tablet or leaving a screen does not stop
 * a batch halfway. Batches wait for each other. The screen reads [at] and takes [finished].
 */
class Imports(private val scope: CoroutineScope) {
    /** Which file is being read and how many there are, or null when nothing is. */
    var at by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var finished by mutableStateOf<FinishedImport?>(null)
    private val turn = Mutex()

    fun start(spaceId: String, folderId: String?, pairWith: String? = null, run: suspend (onFile: (Int, Int) -> Unit) -> ImportedFiles) {
        scope.launch {
            turn.withLock {
                try {
                    val files = run { number, of -> at = number to of }
                    finished = FinishedImport(files, spaceId, folderId, pairWith)
                } finally {
                    at = null
                }
            }
        }
    }
}
