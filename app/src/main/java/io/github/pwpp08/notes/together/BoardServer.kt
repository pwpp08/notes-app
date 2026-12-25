package io.github.pwpp08.notes.together

import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.sync.Calls
import io.github.pwpp08.notes.sync.Session
import io.github.pwpp08.notes.sync.toJson
import io.github.pwpp08.notes.sync.toValues
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Base64

/** A document that several people write on. */
class Board(val id: String, val doc: String, val code: String, val name: String, val type: DocType, val own: Boolean)

/** A page, a stroke or an item of a board, as somebody last left it. [gone] once it was taken away. */
class BoardRow(val table: String, val id: String, val gone: Boolean, val data: Map<String, Any?>, val rev: Long = 0) {
    fun toJson(): JSONObject = JSONObject().put("tbl", table).put("id", id).put("gone", gone).put("data", data.toJson())

    companion object {
        fun of(json: JSONObject) = json.run { BoardRow(getString("tbl"), getString("id"), getBoolean("gone"), getJSONObject("data").toValues(), getLong("rev")) }
    }
}

/** Null from [push] and [pull] means that the board has ended, or that this person left it. */
interface BoardServer {
    class Pushed(val before: Long, val head: Long)

    /** [people] are the others who have the board open right now. */
    class Pulled(val rows: List<BoardRow>, val people: List<String>)

    suspend fun start(doc: String, name: String, type: DocType, me: String): Board

    /** Null when no board has this code. */
    suspend fun join(code: String, me: String): Board?
    suspend fun push(board: String, rows: List<BoardRow>): Pushed?
    suspend fun pull(board: String, after: Long, limit: Int): Pulled?
    suspend fun putFile(board: String, name: String, content: ByteArray)
    suspend fun getFile(board: String, name: String): ByteArray?

    /** Ends the board for everybody when it is this person's own. */
    suspend fun leave(board: String)
}

/** The functions in supabase/migrations/20261225160000_boards.sql. */
class SupabaseBoards(session: Session) : Calls(session), BoardServer {
    override suspend fun start(doc: String, name: String, type: DocType, me: String) =
        board(ask("board_start", "p_doc" to doc, "p_name" to name, "p_type" to type.name, "p_me" to me) as JSONObject)

    override suspend fun join(code: String, me: String) = (ask("board_join", "p_code" to code, "p_me" to me) as? JSONObject)?.let(::board)

    override suspend fun push(board: String, rows: List<BoardRow>) =
        (ask("board_push", "p_board" to board, "p_rows" to JSONArray(rows.map { it.toJson() })) as? JSONObject)
            ?.let { BoardServer.Pushed(it.getLong("before"), it.getLong("head")) }

    override suspend fun pull(board: String, after: Long, limit: Int) =
        (ask("board_pull", "p_board" to board, "p_after" to after, "p_limit" to limit) as? JSONObject)?.let { answer ->
            val rows = answer.getJSONArray("rows")
            val people = answer.getJSONArray("people")
            BoardServer.Pulled(List(rows.length()) { BoardRow.of(rows.getJSONObject(it)) }, List(people.length()) { people.getString(it) })
        }

    override suspend fun putFile(board: String, name: String, content: ByteArray) {
        ask("board_put_file", "p_board" to board, "p_name" to name, "p_data" to Base64.getEncoder().encodeToString(content))
    }

    override suspend fun getFile(board: String, name: String) =
        (ask("board_get_file", "p_board" to board, "p_name" to name) as? String)?.let { Base64.getDecoder().decode(it) }

    override suspend fun leave(board: String) {
        ask("board_leave", "p_board" to board)
    }

    private suspend fun ask(name: String, vararg given: Pair<String, Any>): Any? =
        rpc(name, JSONObject(given.toMap())).ifBlank { "null" }.let { JSONTokener(it).nextValue() }

    private fun board(json: JSONObject) =
        json.run { Board(getString("id"), getString("doc"), getString("code"), getString("name"), DocType.valueOf(getString("type")), getBoolean("own")) }
}
