package io.github.pwpp08.notes.voice

import io.github.pwpp08.notes.ai.Account
import io.github.pwpp08.notes.ai.OwnKey
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.ai.body
import io.github.pwpp08.notes.ai.bring
import io.github.pwpp08.notes.ai.offline
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection

/** Turns speech into words with their times. Throws [TutorProblem] with something to tell the person. */
fun interface Transcriber {
    /** [sound] is an m4a file, ten minutes or so. Times count from its start. */
    suspend fun words(sound: File): List<Word>
}

/** Has Google's Gemini do it, by way of the app's server: supabase/functions/transcribe. */
class GeminiTranscriber(private val account: Account) : Transcriber {
    private suspend fun call(method: String, path: String, key: OwnKey.Saved?, sound: File? = null): Pair<Int, JSONObject> {
        val token = account.token() ?: throw TutorProblem(tr("Sign in to turn recordings into text."), signIn = true)
        return withContext(Dispatchers.IO) {
            try {
                val call: HttpURLConnection = account.backend.open(method, "/functions/v1/transcribe$path", token).bring(key)
                if (sound != null) {
                    call.setRequestProperty("Content-Type", "audio/m4a")
                    call.doOutput = true
                    call.setFixedLengthStreamingMode(sound.length())
                    call.outputStream.use { to -> sound.inputStream().use { it.copyTo(to) } }
                }
                val text = call.body()
                call.responseCode to try { JSONObject(text) } catch (_: JSONException) { JSONObject() }
            } catch (e: IOException) {
                throw offline(e)
            }
        }
    }

    private fun refused(status: Int, answer: JSONObject) = TutorProblem(
        // 404 without words of its own comes from the platform: the function is not there yet.
        answer.optString("message").takeIf { it.isNotEmpty() && status != 404 } ?: tr("Turning recordings into text isn't working right now. Try again later."),
        signIn = status == 401,
        wantsKey = answer.optBoolean("ownKey"),
    )

    /** Google is often busy for a moment, so that is worth another try or three before the person hears of it. */
    override suspend fun words(sound: File): List<Word> {
        for (wait in listOf(15_000L, 45_000L, 120_000L)) {
            try {
                return ask(sound)
            } catch (e: TutorProblem) {
                throw told(e)
            } catch (_: Busy) {
                delay(wait)
            }
        }
        return try {
            ask(sound)
        } catch (e: TutorProblem) {
            throw told(e)
        } catch (e: Busy) {
            // Only now, so that a short spell of too many requests does not bring up the popup.
            throw told(e.problem)
        }
    }

    private fun told(problem: TutorProblem) = problem.also { if (it.wantsKey) account.wantsKey.value = true }

    private class Busy(val problem: TutorProblem) : Exception(problem)

    private suspend fun ask(sound: File): List<Word> {
        // The text can only be fetched with the key it was started with.
        val key = account.ownKey.get()
        val (status, started) = call("POST", "", key, sound)
        if (status == 503) throw Busy(refused(status, started))
        if (status != 202) throw refused(status, started)
        val id = started.getString("id")
        var misses = 0
        // Ten minutes of speech usually take less than one.
        repeat(150) { i ->
            delay(if (i < 10) 3_000 else 6_000)
            val (code, answer) = try {
                call("GET", "?id=$id", key)
            } catch (e: TutorProblem) {
                // A short break in the connection must not throw away what is being worked on.
                if (e.signIn || ++misses > 10) throw e
                return@repeat
            }
            when (code) {
                200 -> return wordsOf(answer.getJSONArray("words").toString())
                202 -> Unit
                503 -> throw Busy(refused(code, answer))
                else -> throw refused(code, answer)
            }
        }
        throw TutorProblem(tr("Google is taking too long. Try again later."))
    }
}
