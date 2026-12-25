package io.github.pwpp08.notes.data

import android.database.sqlite.SQLiteFullException
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * A few megabytes kept for the day the storage is full. Giving them back lets the app save what is
 * being written, and gives the person time to make room.
 */
class Spare(private val file: File, private val size: Int = 16 shl 20, private val room: () -> Long = { file.parentFile?.usableSpace ?: 0 }) {
    /** Sets the room aside while there is plenty, and gives it back when the device is about to be full. True when it is. */
    fun check(): Boolean {
        val left = room()
        // Real bytes, because a file with nothing in it takes no room.
        if (left > 20L * size && file.length() < size) try {
            file.outputStream().use { out -> ByteArray(1 shl 16) { (it * 31).toByte() }.let { part -> repeat(size / part.size) { out.write(part) } } }
        } catch (e: IOException) {
            Log.w("Spare", "No room set aside", e)
            file.delete()
        }
        if (left < size) give()
        return left < size
    }

    /** Whether there was anything to give. */
    fun give(): Boolean = file.exists() && file.delete()
}

/** Whether SQLite had no room to write. */
internal fun Throwable.isFull() = generateSequence(this) { it.cause }.take(10).any { it is SQLiteFullException || it.message.orEmpty().let { m -> "SQLITE_FULL" in m || "database or disk is full" in m } }
