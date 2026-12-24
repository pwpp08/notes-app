package io.github.pwpp08.notes.sync

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException

/** Keeps this tablet and the account alike. Works offline: whatever changed waits until there is a connection. */
class Sync(
    tables: Tables,
    private val session: Session,
    private val server: SyncServer,
    /** Holds the folders named in [Synced.files]. */
    private val root: File,
    /** Finishes writing what is still in memory. */
    private val settle: suspend () -> Unit = {},
    /** After another tablet's changes came in: the tables they were in, and the folders and spaces deleted for good. */
    private val onArrived: suspend (altered: Set<String>, deleted: Set<String>) -> Unit = { _, _ -> },
    private val now: () -> Long = System::currentTimeMillis,
) {
    sealed interface State {
        data object SignedOut : State
        data object Working : State
        data class Done(val at: Long) : State

        /** No connection. It is tried again by itself. */
        data object Offline : State

        /** The notes here were last synced with another account, so mixing them needs a yes. */
        data object OtherAccount : State
        data object Failed : State
    }

    private val changes = Changes(tables)
    private val files = Files(tables, server, root, now)
    private val busy = Mutex()
    private val _state = MutableStateFlow<State>(State.SignedOut)
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Syncs when someone signs in or opens the app, a few seconds after each pause in
     * writing, and every minute while the app is on screen.
     */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope, onScreen: StateFlow<Boolean>, edits: Flow<Unit>) {
        scope.launch {
            combine(session.userId, onScreen) { user, shown -> user to shown }.collectLatest { (user, shown) ->
                if (user == null) {
                    _state.value = State.SignedOut
                    return@collectLatest
                }
                // Leaving the app sends the last changes; coming back fetches new ones.
                scope.launch { run() }
                while (shown) {
                    delay(60_000)
                    scope.launch { run() }
                }
            }
        }
        scope.launch { edits.debounce(4_000).collect { if (session.userId.value != null && changes.anyWaiting()) run() } }
    }

    suspend fun run() = busy.withLock {
        val user = session.userId.value
        if (user == null) {
            _state.value = State.SignedOut
            return@withLock
        }
        attempt {
            val last = changes.account()
            if (last != null && last != user) return@attempt State.OtherAccount
            settle()
            val starter = if (last == null) changes.untouchedSpace() else null
            if (last == null) changes.startOver(user)
            changes.noticeNewTables()
            if (starter != null) {
                fetch()
                changes.preferOtherSpaces(starter)
            }
            exchange()
            files.exchange()
            State.Done(now())
        }
    }

    /** Adds the notes on this tablet to the account that is signed in now. */
    suspend fun useThisAccount() {
        busy.withLock { changes.startOver(session.userId.value ?: return) }
        run()
    }

    /** Deletes the account and everything on the server. The notes on this tablet stay. */
    suspend fun deleteAccount(): Boolean = busy.withLock {
        attempt {
            server.deleteAccount()
            changes.startOver(null)
            session.forget()
            State.SignedOut
        }
        _state.value == State.SignedOut
    }

    private suspend fun attempt(work: suspend () -> State) {
        _state.value = State.Working
        _state.value = try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.i("Sync", "No connection", e)
            State.Offline
        } catch (e: Exception) {
            Log.e("Sync", "Could not sync", e)
            State.Failed
        }
    }

    private suspend fun exchange() {
        // Another tablet may be sending at the same time, so a few rounds can be needed.
        repeat(20) {
            fetch()
            if (send()) return
        }
        throw IOException("Another tablet keeps changing the same rows")
    }

    private suspend fun fetch() {
        var cursor = changes.cursor()
        while (true) {
            val rows = server.pull(cursor, PULL)
            if (rows.isEmpty()) break
            cursor = rows.last().rev
            changes.receive(rows, cursor)
        }
        val altered = changes.apply()
        if (altered.isEmpty()) return
        onArrived(altered, changes.deletedIds("spaces") + changes.deletedIds("folders"))
    }

    /** False when another tablet was first with some row, which then has to be fetched and merged. */
    private suspend fun send(): Boolean {
        while (true) {
            val batch = changes.waiting()
            if (batch.isEmpty()) return true
            val answer = server.push(batch.map { it.state })
            changes.sent(batch.zip(answer.taken).mapNotNull { (row, rev) -> rev?.let { row to it } })
            // Nobody else wrote in between, so there is no need to fetch back what was just sent.
            if (answer.before == changes.cursor()) changes.moveCursor(answer.head)
            if (null in answer.taken) return false
        }
    }

    private companion object {
        const val PULL = 500
    }
}
