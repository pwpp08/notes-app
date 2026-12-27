package io.github.pwpp08.notes.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Saves ink the moment it is made. Changes are written one after another in the order they
 * happened, in the app's own scope, so leaving a page never drops the last stroke.
 */
class InkStore(
    private val dao: InkDao,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val spare: Spare? = null,
) {
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val touched = mutableMapOf<String, Long>()

    private val written = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The id of each document that has just changed on disk, for whoever shows it elsewhere. */
    val saved: SharedFlow<String> = written

    private val _full = MutableStateFlow(false)

    /** The device has no room left. What was drawn waits in here until there is some. */
    val full: StateFlow<Boolean> = _full.asStateFlow()

    /** Tries again until it is on disk. Everything after it waits, so the order stays. */
    private suspend fun untilSaved(write: suspend () -> Unit) {
        while (true) try {
            return write()
        } catch (e: Exception) {
            if (!e.isFull()) throw e
            _full.value = true
            if (spare == null || !withContext(Dispatchers.IO) { spare.give() }) delay(RETRY)
        }
    }

    private suspend fun checkRoom() {
        _full.value = spare != null && withContext(Dispatchers.IO) { spare.check() }
    }

    init {
        scope.launch {
            checkRoom()
            for (write in queue) write()
        }
    }

    class Contents(val pages: List<Page>, val strokes: List<StrokeRow>, val items: List<PlacedItem>)

    /** Reads a document once everything drawn so far is on disk. */
    suspend fun open(docId: String): Contents {
        finishWriting()
        val pages = dao.pages(docId).ifEmpty {
            listOf(Page(newId(), docId, position = 0, createdAt = now())).also { dao.putPages(it) }
        }
        return Contents(pages, dao.strokes(docId), dao.items(docId))
    }

    /** All pages of a document, but what is on them only for one: [pageId], or else the first. Changes nothing. */
    suspend fun glance(docId: String, pageId: String?): Contents {
        finishWriting()
        val pages = dao.pages(docId)
        val page = pages.find { it.id == pageId } ?: pages.firstOrNull() ?: return Contents(pages, emptyList(), emptyList())
        return Contents(pages, dao.strokesOn(page.id), dao.itemsOn(page.id))
    }

    private val _arrived = MutableStateFlow(0)

    /**
     * Goes up when pages, ink or items came in from another tablet or a backup. An open document
     * has to look again whenever this is not what it was before the document was read.
     */
    val arrived: StateFlow<Int> = _arrived.asStateFlow()

    fun changedElsewhere() = _arrived.update { it + 1 }

    /** What is saved now, without adding a page when there is none. */
    suspend fun read(docId: String): Contents {
        finishWriting()
        return Contents(dao.pages(docId), dao.strokes(docId), dao.items(docId))
    }

    fun save(docId: String, change: InkChange) {
        queue.trySend {
            untilSaved { dao.apply(change) }
            written.tryEmit(docId)
            // "Edited" on the cards needs no better than half a minute.
            if (now() - (touched[docId] ?: 0) > 30_000) {
                touched[docId] = now()
                untilSaved { dao.touchDoc(docId, now()) }
                checkRoom()
            } else if (_full.value) checkRoom()
        }
    }

    suspend fun finishWriting() {
        val done = CompletableDeferred<Unit>()
        queue.trySend { done.complete(Unit) }
        done.await()
    }

    private companion object {
        const val RETRY = 2_000L
    }
}
