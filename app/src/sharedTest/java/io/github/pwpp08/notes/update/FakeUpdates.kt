package io.github.pwpp08.notes.update

import java.io.File
import java.io.IOException

/** Stands in for GitHub. */
class FakeSource(var version: Int?, var file: ByteArray = ByteArray(300_000) { it.toByte() }) : UpdateSource {
    var online = true
    var notes = ""
    var fetched = 0

    /** Called halfway through a download. */
    var halfway: () -> Unit = {}

    override fun newest(): Update? {
        if (!online) throw IOException("offline")
        return version?.let { Update(it, "0.1.$it", file.size.toLong(), digest(file), notes) }
    }

    override fun fetch(update: Update, to: File, onBytes: (Long) -> Unit) {
        fetched++
        val half = file.size / 2
        to.writeBytes(file.copyOf(half))
        onBytes(half.toLong())
        halfway()
        if (!online) throw IOException("offline")
        to.appendBytes(file.copyOfRange(half, file.size))
        onBytes(file.size.toLong())
    }

    private fun digest(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** Stands in for Android's installer. */
class FakeInstaller(var allowed: Boolean = true) : Updates.Installer {
    val handed = mutableListOf<String>()
    override fun allowed() = allowed
    override suspend fun install(file: File) {
        handed += file.name
    }
}
