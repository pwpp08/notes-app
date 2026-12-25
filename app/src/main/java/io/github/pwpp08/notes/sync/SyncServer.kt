package io.github.pwpp08.notes.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Who is signed in, and where. */
interface Session {
    val url: String
    val key: String

    /** Null while signed out. */
    val userId: StateFlow<String?>

    /** A token that is still valid, or null when signed out. Throws an IOException when there is no connection. */
    suspend fun token(): String?

    /** Signs out on this tablet without asking the server, once the account is gone. */
    fun forget()
}

/** The server refused. Trying the same again will not help. */
class RefusedException(val status: Int, message: String) : Exception(message)

interface SyncServer {
    /** [taken] has the new number of each row in turn, or null where another tablet was first. */
    class Pushed(val before: Long, val head: Long, val taken: List<Long?>)

    suspend fun push(rows: List<RowState>): Pushed
    suspend fun pull(after: Long, limit: Int): List<RowState>
    suspend fun upload(folder: String, name: String, file: File)

    /** False when the server does not have it, or not yet. */
    suspend fun download(folder: String, name: String, to: File): Boolean
    suspend fun delete(files: List<Pair<String, String>>)
    suspend fun deleteAccount()
}

/** The functions in supabase/migrations and supabase/functions/delete-account. */
class SupabaseServer(private val session: Session) : Calls(session), SyncServer {
    override suspend fun push(rows: List<RowState>): SyncServer.Pushed {
        val answer = JSONObject(rpc("sync_push", JSONObject().put("p_rows", JSONArray(rows.map { it.toJson() }))))
        val taken = answer.getJSONArray("taken")
        return SyncServer.Pushed(
            answer.getLong("before"), answer.getLong("head"),
            List(taken.length()) { if (taken.isNull(it)) null else taken.getLong(it) },
        )
    }

    override suspend fun pull(after: Long, limit: Int): List<RowState> {
        val rows = JSONArray(rpc("sync_pull", JSONObject().put("p_after", after).put("p_limit", limit)))
        return List(rows.length()) { RowState.of(rows.getJSONObject(it)) }
    }

    override suspend fun upload(folder: String, name: String, file: File) = call("POST", "/storage/v1/object/files/${path(folder, name)}") { http ->
        http.setRequestProperty("content-type", "application/octet-stream")
        // The same name always means the same content, so sending it twice is harmless.
        http.setRequestProperty("x-upsert", "true")
        http.doOutput = true
        http.setFixedLengthStreamingMode(file.length())
        http.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        http.answer()
        Unit
    }

    override suspend fun download(folder: String, name: String, to: File): Boolean = try {
        call("GET", "/storage/v1/object/authenticated/files/${path(folder, name)}") { http ->
            http.check()
            http.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
            if (http.contentLengthLong >= 0 && http.contentLengthLong != to.length()) throw IOException("The download was cut short")
        }
        true
    } catch (e: RefusedException) {
        // Storage answers 400 as well as 404 for a file that is not there.
        if (e.status == 404 || e.status == 400 && "not" in e.message.orEmpty().lowercase()) false else throw e
    }

    override suspend fun delete(files: List<Pair<String, String>>) {
        val names = JSONArray(files.map { (folder, name) -> path(folder, name) })
        send("DELETE", "/storage/v1/object/files", JSONObject().put("prefixes", names))
    }

    override suspend fun deleteAccount() {
        send("POST", "/functions/v1/delete-account", JSONObject())
    }

    private fun path(folder: String, name: String) = "${session.userId.value ?: throw signedOut()}/$folder/$name"
}

/** Calls to the server in the name of whoever is signed in. */
abstract class Calls(private val session: Session) {
    /** Runs a function of the database. */
    protected suspend fun rpc(name: String, body: JSONObject) = send("POST", "/rest/v1/rpc/$name", body)

    protected suspend fun send(method: String, path: String, body: JSONObject): String = call(method, path) { http ->
        http.setRequestProperty("content-type", "application/json")
        http.doOutput = true
        http.outputStream.use { it.write(body.toString().toByteArray()) }
        http.answer()
    }

    protected suspend fun <R> call(method: String, path: String, use: (HttpURLConnection) -> R): R {
        val token = session.token() ?: throw signedOut()
        return withContext(Dispatchers.IO) {
            val http = URL(session.url.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                http.requestMethod = method
                http.connectTimeout = 15_000
                http.readTimeout = 60_000
                http.setRequestProperty("apikey", session.key)
                http.setRequestProperty("authorization", "Bearer $token")
                use(http)
            } finally {
                http.disconnect()
            }
        }
    }

    protected fun signedOut() = RefusedException(401, "Signed out")

    protected fun HttpURLConnection.answer(): String {
        check()
        return inputStream.use { it.readBytes().decodeToString() }
    }

    protected fun HttpURLConnection.check() {
        val status = responseCode
        if (status in 200..299) return
        val text = errorStream?.use { it.readBytes().decodeToString() }.orEmpty().take(500)
        // Busy and broken servers recover, so those count as being offline.
        if (status == 408 || status == 429 || status >= 500) throw IOException("The server answered $status: $text")
        throw RefusedException(status, text)
    }
}
