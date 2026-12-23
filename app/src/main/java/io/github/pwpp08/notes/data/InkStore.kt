package io.github.pwpp08.notes.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Saves ink the moment it is made. Changes are written one after another in the order they
 * happened, in the app's own scope, so leaving a page never drops the last stroke.
 */
class InkStore(
    private val dao: InkDao,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val touched = mutableMapOf<String, Long>()

    init {
        scope.launch { for (write in queue) write() }
    }

    class OpenPage(val page: Page, val strokes: List<StrokeRow>)

    /** Reads the page once everything drawn so far is on disk. */
    suspend fun open(docId: String): OpenPage {
        finishWriting()
        val page = dao.firstPage(docId) ?: Page(newId(), docId, position = 0, createdAt = now()).also { dao.putPage(it) }
        return OpenPage(page, dao.strokes(page.id))
    }

    fun save(docId: String, change: InkChange) {
        queue.trySend {
            dao.apply(change)
            // "Edited" on the cards needs no better than half a minute.
            if (now() - (touched[docId] ?: 0) > 30_000) {
                touched[docId] = now()
                dao.touchDoc(docId, now())
            }
        }
    }

    suspend fun finishWriting() {
        val done = CompletableDeferred<Unit>()
        queue.trySend { done.complete(Unit) }
        done.await()
    }
}
