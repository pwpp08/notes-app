package io.github.pwpp08.notes.update

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A version that can be fetched. [sha256] tells whether the file arrived whole. */
data class Update(val version: Int, val name: String, val size: Long, val sha256: String, val notes: String = "") {
    val megabytes get() = (size + 999_999) / 1_000_000

    fun json(): String = JSONObject().put("version", version).put("name", name).put("size", size).put("sha256", sha256).put("notes", notes).toString()

    companion object {
        fun of(json: String): Update = try {
            val o = JSONObject(json)
            Update(o.getInt("version"), o.getString("name"), o.getLong("size"), o.getString("sha256"), o.optString("notes").trim())
        } catch (e: JSONException) {
            throw IOException("Not a version file", e)
        }
    }
}

/** Where new versions come from. Both calls block, so use them on an IO thread. */
interface UpdateSource {
    /** The newest version there is, or null when none was published yet. */
    fun newest(): Update?

    /** Puts the install file at [to]. [onBytes] hears how much has arrived. */
    fun fetch(update: Update, to: File, onBytes: (Long) -> Unit)
}

/**
 * The repository's releases hold the install files; the build publishes them as `build-<number>`.
 * Its plain download addresses need no key and do not count against GitHub's limit for its API.
 */
class GitHubReleases(private val releases: String = "https://github.com/pwpp08/notes-app/releases") : UpdateSource {
    override fun newest(): Update? = open("$releases/latest/download/version.json") { call ->
        if (call.responseCode == 404) null else Update.of(call.checked().inputStream.bufferedReader().use { it.readText() })
    }

    override fun fetch(update: Update, to: File, onBytes: (Long) -> Unit) = open("$releases/download/build-${update.version}/notes.apk") { call ->
        call.checked().inputStream.use { from ->
            to.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val count = from.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    total += count
                    if (total > update.size) throw IOException("The file is longer than announced")
                    onBytes(total)
                }
            }
        }
    }

    private fun <T> open(address: String, use: (HttpURLConnection) -> T): T {
        val call = URL(address).openConnection() as HttpURLConnection
        call.connectTimeout = 15_000
        call.readTimeout = 30_000
        return try {
            use(call)
        } finally {
            call.disconnect()
        }
    }

    private fun HttpURLConnection.checked() = apply { if (responseCode != 200) throw IOException("GitHub answered $responseCode") }
}

internal fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { from ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = from.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
