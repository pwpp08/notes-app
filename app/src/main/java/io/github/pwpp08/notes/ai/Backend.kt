package io.github.pwpp08.notes.ai

import io.github.pwpp08.notes.words.tr
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Something went wrong in a way worth telling. [message] is a sentence fit to show. */
class TutorProblem(
    override val message: String, val signIn: Boolean = false, cause: Throwable? = null,
    /** The app's free quota is used up, and a Gemini key of one's own would get past that. */
    val wantsKey: Boolean = false,
) : Exception(message, cause)

/**
 * The app's server. Both values are public by design: the key only names the project, and
 * what a person may do is decided by who is signed in. The Gemini key is never here.
 */
class Backend(val url: String, val key: String) {
    /** False until the project exists. */
    val ready get() = url.isNotEmpty()

    /** Opens a call that has not been sent yet. Use on an IO thread. */
    fun open(method: String, path: String, token: String? = null): HttpURLConnection {
        if (!ready) throw TutorProblem(tr("The tutor isn't connected to its server yet."))
        return (URL(url + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            // The model may think for a while before its first word.
            readTimeout = 120_000
            setRequestProperty("apikey", key)
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }
    }

    companion object {
        val Real = Backend("https://fugpqrwsdqsvjrsskbpu.supabase.co", "sb_publishable_oEMH5Ppbv8J9DzTCYVKWMA_pHWKX_el")
    }
}

fun offline(e: IOException) = TutorProblem(tr("No connection to the tutor. Check that you are online and try again."), cause = e)

/** Sends the person's own Gemini key along, for this call only. Never in the address, which servers write down. */
fun HttpURLConnection.bring(key: OwnKey.Saved?): HttpURLConnection = apply { if (key != null) setRequestProperty("X-Gemini-Key", key.value) }

/** The same for a key from NVIDIA, and which of its models to ask. */
fun HttpURLConnection.bringNvidia(key: String, model: NvidiaModel): HttpURLConnection = apply {
    setRequestProperty("X-Nvidia-Key", key)
    setRequestProperty("X-Nvidia-Model", model.id)
}

/** The answer's text, whether it went well or not. */
fun HttpURLConnection.body(): String =
    (if (responseCode < 400) inputStream else errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()

fun HttpURLConnection.send(body: String): HttpURLConnection = apply {
    setRequestProperty("Content-Type", "application/json")
    doOutput = true
    val bytes = body.toByteArray()
    setFixedLengthStreamingMode(bytes.size)
    outputStream.use { it.write(bytes) }
}
