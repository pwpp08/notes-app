package io.github.pwpp08.notes.ai

import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.time.Instant
import java.time.format.DateTimeParseException

/** A bit of an answer, as it arrives. */
sealed interface Piece {
    data class Words(val text: String) : Piece
    /** The pages a search answer rests on, and Google's own suggestions to show with them. */
    data class Sources(val pages: List<Page>, val html: String?) : Piece {
        data class Page(val title: String, val url: String)
    }
    /** The answer ended before it was finished. */
    data class CutOff(val why: String) : Piece
}

data class Usage(val used: Int, val limit: Int)
data class Uploaded(val uri: String, val expiresAt: Long)

/** The function that asks Gemini. Tests use a stand-in. Everything here throws [TutorProblem]. */
interface TutorServer {
    /** [question] is what supabase/functions/ask expects. */
    fun ask(question: JSONObject): Flow<Piece>
    suspend fun upload(file: File, mimeType: String): Uploaded
    suspend fun usage(): Usage
    /** Whether Google takes this key. Throws when it doesn't. */
    suspend fun check(key: String)
    /** Whether NVIDIA takes this key for [model]. Throws when it doesn't. */
    suspend fun checkNvidia(key: String, model: NvidiaModel)
}

class SupabaseTutorServer(private val account: Account) : TutorServer {
    private val path = "/functions/v1/ask"

    private suspend fun token(): String {
        if (!account.backend.ready) throw TutorProblem(tr("The tutor isn't connected to its server yet."))
        return account.token() ?: throw TutorProblem(tr("Sign in to use the tutor."), signIn = true)
    }

    private fun refused(call: HttpURLConnection): TutorProblem {
        val said = try { JSONObject(call.body()) } catch (_: JSONException) { JSONObject() }
        if (said.optBoolean("ownKey")) account.wantsKey.value = true
        return TutorProblem(
            said.optString("message").ifEmpty { tr("The tutor is not answering. Try again in a minute.") },
            signIn = call.responseCode == 401, wantsKey = said.optBoolean("ownKey"),
        )
    }

    override fun ask(question: JSONObject): Flow<Piece> = callbackFlow {
        val token = token()
        // One or the other: whoever is asked gets no key of the other.
        val nvidia = if (question.optString("action") in NVIDIA_ACTIONS) account.nvidia.now() else null
        val call = account.backend.open("POST", path, token)
        if (nvidia == null) call.bring(account.ownKey.get()) else call.bringNvidia(nvidia.first.value, nvidia.second)
        // Reading blocks, so it runs beside this and stops when the call is closed under it.
        launch {
            try {
                call.send(question.toString())
                if (call.responseCode != 200) throw refused(call)
                // A server from before the trial would answer with Gemini without saying so.
                if (nvidia != null && call.getHeaderField("x-model") != nvidia.second.id) throw TutorProblem(tr("The server can't use NVIDIA yet. Try again later."))
                call.inputStream.bufferedReader().useLines { lines ->
                    for (piece in pieces(lines)) send(piece)
                }
                close()
            } catch (e: IOException) {
                close(offline(e))
            } catch (e: TutorProblem) {
                close(e)
            }
        }
        awaitClose { call.disconnect() }
    }.flowOn(Dispatchers.IO)

    override suspend fun upload(file: File, mimeType: String): Uploaded {
        val token = token()
        val key = account.ownKey.get()
        return withContext(Dispatchers.IO) {
            try {
                val call = account.backend.open("POST", "$path/file", token).bring(key)
                call.setRequestProperty("Content-Type", mimeType)
                call.doOutput = true
                call.setFixedLengthStreamingMode(file.length())
                call.outputStream.use { to -> file.inputStream().use { it.copyTo(to) } }
                if (call.responseCode != 200) throw refused(call)
                JSONObject(call.body()).run { Uploaded(getString("uri"), Instant.parse(getString("expiresAt")).toEpochMilli()) }
            } catch (e: IOException) {
                throw offline(e)
            } catch (_: JSONException) {
                throw TutorProblem(tr("The tutor is not answering. Try again in a minute."))
            } catch (_: DateTimeParseException) {
                throw TutorProblem(tr("The tutor is not answering. Try again in a minute."))
            }
        }
    }

    override suspend fun usage(): Usage {
        val token = token()
        return withContext(Dispatchers.IO) {
            try {
                val call = account.backend.open("GET", path, token)
                if (call.responseCode != 200) throw refused(call)
                JSONObject(call.body()).run { Usage(getInt("used"), getInt("limit")) }
            } catch (e: IOException) {
                throw offline(e)
            } catch (_: JSONException) {
                throw TutorProblem(tr("The tutor is not answering. Try again in a minute."))
            }
        }
    }

    override suspend fun check(key: String) {
        val token = token()
        withContext(Dispatchers.IO) {
            try {
                val call = account.backend.open("GET", "$path/key", token).bring(OwnKey.Saved(key, "", ""))
                if (call.responseCode != 200) throw refused(call)
                // A server from before own keys answers with the month's use, and would not use the key.
                if (!JSONObject(call.body()).optBoolean("works")) throw TutorProblem(tr("The server can't use your own key yet. Try again later."))
            } catch (e: IOException) {
                throw offline(e)
            } catch (_: JSONException) {
                throw TutorProblem(tr("The tutor is not answering. Try again in a minute."))
            }
        }
    }

    override suspend fun checkNvidia(key: String, model: NvidiaModel) {
        val token = token()
        withContext(Dispatchers.IO) {
            try {
                val call = account.backend.open("GET", "$path/key", token).bringNvidia(key, model)
                // A server from before the trial knows no such key and says 400.
                if (call.responseCode == 400 || (call.responseCode == 200 && JSONObject(call.body()).optString("model") != model.id)) {
                    throw TutorProblem(tr("The server can't use NVIDIA yet. Try again later."))
                }
                if (call.responseCode != 200) throw refused(call)
            } catch (e: IOException) {
                throw offline(e)
            } catch (_: JSONException) {
                throw TutorProblem(tr("The tutor is not answering. Try again in a minute."))
            }
        }
    }
}

/** Reads Gemini's event stream: one JSON object after each "data:". */
internal fun pieces(lines: Sequence<String>): Sequence<Piece> = sequence {
    var spoke = false
    var ended = false
    for (line in lines) {
        if (!line.startsWith("data:")) continue
        val event = try { JSONObject(line.removePrefix("data:").trim()) } catch (_: JSONException) { continue }
        val answer = event.optJSONArray("candidates")?.optJSONObject(0)
        if (answer == null) {
            if (event.optJSONObject("promptFeedback")?.has("blockReason") == true) throw TutorProblem(tr("The tutor can't answer that one."))
            continue
        }
        val text = answer.optJSONObject("content")?.optJSONArray("parts").objects()
            .filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
        if (text.isNotEmpty()) {
            spoke = true
            yield(Piece.Words(text))
        }
        answer.optJSONObject("groundingMetadata")?.let { yield(sources(it)) }
        when (answer.optString("finishReason")) {
            "" -> Unit
            "STOP" -> ended = true
            "MAX_TOKENS" -> {
                ended = true
                yield(Piece.CutOff(tr("The answer was too long and stops here.")))
            }
            else -> if (spoke) {
                ended = true
                yield(Piece.CutOff(tr("The tutor stopped here.")))
            } else throw TutorProblem(tr("The tutor can't answer that one."))
        }
    }
    if (!spoke) throw TutorProblem(tr("The tutor had no answer. Try again."))
    if (!ended) yield(Piece.CutOff(tr("The connection was lost, so the answer stops here.")))
}

private fun sources(found: JSONObject) = Piece.Sources(
    found.optJSONArray("groundingChunks").objects().mapNotNull { it.optJSONObject("web") }
        .map { Piece.Sources.Page(it.optString("title").ifEmpty { it.optString("uri") }, it.optString("uri")) }
        .filter { it.url.startsWith("https://") }.distinctBy { it.title },
    found.optJSONObject("searchEntryPoint")?.optString("renderedContent")?.ifEmpty { null },
)

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
