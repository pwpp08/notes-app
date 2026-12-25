package io.github.pwpp08.notes.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps what went wrong when the app last closed by itself. It stays on this device: only the
 * person can share it, after reading it. [about] is the version and the device, for its first line.
 */
class CrashReports(private val folder: File, private val about: String, private val now: () -> Long = System::currentTimeMillis) {
    /** [offer] is set until the person has seen it. */
    data class Report(val text: String, val offer: Boolean)

    // The name says whether it was seen, so that one move settles it even if the app closes again.
    private val unseen = File(folder, "crash-new.txt")
    private val seen = File(folder, "crash.txt")

    private val latest = MutableStateFlow(read())
    val report: StateFlow<Report?> = latest

    private fun read(): Report? = when {
        unseen.exists() -> Report(unseen.readText(), offer = true)
        seen.exists() -> Report(seen.readText(), offer = false)
        else -> null
    }

    /** From here on, whatever ends the app is written down first. Android then goes on as it always does. */
    fun watch() {
        val usual = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                keep("In ${thread.name}\n${describe(error)}")
            } catch (_: Throwable) {
                // Nothing may keep the first error from being dealt with.
            }
            usual?.uncaughtException(thread, error)
        }
    }

    /**
     * Looks for ends that the app cannot notice itself: a crash in C++, such as in the Ink library,
     * and being closed because it no longer answered. Android tells of these from version 11 on.
     */
    fun lookBack(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val looked = File(folder, "crash-looked")
            val before = if (looked.exists()) looked.readText().toLongOrNull() ?: 0 else 0
            val ends = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 5)
            looked.writeText("${ends.maxOfOrNull { it.timestamp } ?: before}")
            val end = ends.filter { it.timestamp > before }.sortedByDescending { it.timestamp }
                .find { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || it.reason == ApplicationExitInfo.REASON_ANR } ?: return
            if (end.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) keep("Crashed outside Kotlin, signal ${end.status}\n${end.description.orEmpty()}", end.timestamp)
            else keep("Did not answer\n${end.description.orEmpty()}\n${end.traceInputStream?.bufferedReader()?.useLines(::mainThread).orEmpty()}", end.timestamp)
        } catch (e: Exception) {
            Log.w("CrashReports", "Could not look back", e)
        }
    }

    private fun keep(what: String, at: Long = now()) {
        val text = "Notely $about\n${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(at))}\n\n${what.trim()}"
        folder.mkdirs()
        unseen.writeText(text)
        seen.delete()
        latest.value = Report(text, offer = true)
    }

    /** It is not offered again, but stays in the settings. */
    fun markSeen() {
        if (unseen.exists()) unseen.renameTo(seen)
        latest.value = latest.value?.copy(offer = false)
    }

    fun delete() {
        unseen.delete()
        seen.delete()
        latest.value = null
    }

    companion object {
        fun of(context: Context): CrashReports {
            val own = context.packageManager.getPackageInfo(context.packageName, 0)
            return CrashReports(context.noBackupFilesDir, "${own.versionName} (build ${PackageInfoCompat.getLongVersionCode(own)}) on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        }
    }
}

/** The error and what caused it, short enough for a chat message. */
internal fun describe(error: Throwable): String = generateSequence(error) { it.cause }.take(5).joinToString("\nCaused by ") { e ->
    // What could not be read as JSON is quoted in the message, and may be somebody's notes.
    val message = e.message?.takeIf { !e.javaClass.name.contains("json", ignoreCase = true) }?.lineSequence()?.first()?.take(200)
    e.javaClass.name + (if (message == null) "" else ": $message") + e.stackTrace.take(30).joinToString("") { "\n  at $it" }
}

/** The part of Android's list of threads that says what the screen was waiting for. */
internal fun mainThread(lines: Sequence<String>): String =
    lines.dropWhile { !it.startsWith("\"main\"") }.takeWhile { it.isNotBlank() }.take(60).joinToString("\n")
