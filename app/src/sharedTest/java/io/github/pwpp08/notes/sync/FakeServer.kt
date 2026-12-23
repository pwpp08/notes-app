package io.github.pwpp08.notes.sync

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException

class TestSession(user: String?, override val url: String = "", var token: String? = "token") : Session {
    override val key = "key"
    override val userId = MutableStateFlow(user)
    override fun forget() {
        userId.value = null
    }
    override suspend fun token() = token.takeIf { userId.value != null }
}

/** Does what sync_push and sync_pull do, in memory. */
class FakeServer(private val session: TestSession) : SyncServer {
    private class Account(val rows: MutableMap<Pair<String, String>, RowState> = mutableMapOf(), var head: Long = 0)

    private val accounts = mutableMapOf<String, Account>()
    private val account get() = accounts.getOrPut(session.userId.value!!) { Account() }
    val files = mutableMapOf<Pair<String, String>, ByteArray>()
    var offline = false
    var pulls = 0
    var pushed = 0

    /** Runs once, just before the next push arrives. */
    var beforePush: (suspend () -> Unit)? = null

    private fun reach() {
        if (offline) throw IOException("offline")
    }

    override suspend fun push(rows: List<RowState>): SyncServer.Pushed {
        beforePush?.let {
            beforePush = null
            it()
        }
        reach()
        val before = account.head
        val taken = rows.map { sent ->
            val row = RowState.of(JSONObject(sent.toJson().toString()))
            val old = account.rows[row.table to row.id]
            if (old != null && old.rev != row.rev) return@map null
            val (data, at) = if (row.exists) old?.data.orEmpty() + row.data to old?.at.orEmpty() + row.at else emptyMap<String, Any?>() to emptyMap()
            account.rows[row.table to row.id] = RowState(row.table, row.id, row.born, row.dead, data, at, ++account.head)
            pushed++
            account.head
        }
        return SyncServer.Pushed(before, account.head, taken)
    }

    override suspend fun pull(after: Long, limit: Int): List<RowState> {
        reach()
        return account.rows.values.filter { it.rev > after }.sortedBy { it.rev }.take(limit).also { pulls += it.size }
            .map { RowState.of(JSONObject(it.toJson().toString())) }
    }

    override suspend fun upload(folder: String, name: String, file: File) {
        reach()
        files[folder to name] = file.readBytes()
    }

    override suspend fun download(folder: String, name: String, to: File): Boolean {
        reach()
        to.writeBytes(files[folder to name] ?: return false)
        return true
    }

    override suspend fun delete(files: List<Pair<String, String>>) = files.forEach { this.files.remove(it) }

    override suspend fun deleteAccount() {
        reach()
        accounts.remove(session.userId.value)
        files.clear()
    }
}
