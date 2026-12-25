package io.github.pwpp08.notes.together

import io.github.pwpp08.notes.data.DocType
import org.json.JSONObject
import java.io.IOException

/** Does what the functions for boards do, in memory. Each person gets a view of their own from [of]. */
class FakeBoards {
    private class Kept(val board: Board, val owner: String) {
        val rows = linkedMapOf<Pair<String, String>, BoardRow>()
        val files = mutableMapOf<String, ByteArray>()
        val people = linkedMapOf<String, String>()
        var head = 0L
    }

    private val boards = mutableMapOf<String, Kept>()
    var offline = false

    fun of(user: String): BoardServer = object : BoardServer {
        private fun <R> reach(work: () -> R): R = synchronized(boards) { if (offline) throw IOException("offline") else work() }
        private fun mine(board: String) = boards[board]?.takeIf { user in it.people }
        private fun Kept.seen() = board.run { Board(id, doc, code, name, type, owner == user) }

        override suspend fun start(doc: String, name: String, type: DocType, me: String) = reach {
            val kept = boards.values.find { it.board.doc == doc && user in it.people } ?: "CODE%04d".format(boards.size + 2).let { code ->
                Kept(Board("b${boards.size}", doc, code, name, type, true), user).also {
                    it.people[user] = me
                    boards[it.board.id] = it
                }
            }
            kept.seen()
        }

        override suspend fun join(code: String, me: String) = reach {
            boards.values.find { it.board.code == code.filter(Char::isLetterOrDigit).uppercase() }?.also { it.people[user] = me }?.seen()
        }

        override suspend fun push(board: String, rows: List<BoardRow>) = reach {
            mine(board)?.run {
                val before = head
                for (sent in rows) {
                    val row = BoardRow.of(JSONObject(sent.toJson().put("rev", 0).toString()))
                    val old = this.rows[row.table to row.id]
                    val data = if (row.gone) emptyMap() else old?.data.orEmpty() + row.data
                    if (old != null && old.gone == row.gone && BoardRow(row.table, row.id, row.gone, data).toJson().toString() == old.toJson().toString()) continue
                    this.rows[row.table to row.id] = BoardRow(row.table, row.id, row.gone, data, ++head)
                }
                BoardServer.Pushed(before, head)
            }
        }

        override suspend fun pull(board: String, after: Long, limit: Int) = reach {
            mine(board)?.run { BoardServer.Pulled(rows.values.filter { it.rev > after }.sortedBy { it.rev }.take(limit), people.filterKeys { it != user }.values.sorted()) }
        }

        override suspend fun putFile(board: String, name: String, content: ByteArray) = reach {
            mine(board)?.files?.putIfAbsent(name, content)
            Unit
        }

        override suspend fun getFile(board: String, name: String) = reach { mine(board)?.files?.get(name) }

        override suspend fun leave(board: String) = reach {
            if (boards[board]?.owner == user) boards.remove(board) else boards[board]?.people?.remove(user)
            Unit
        }
    }
}
