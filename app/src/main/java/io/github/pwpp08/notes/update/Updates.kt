package io.github.pwpp08.notes.update

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Looks for a newer version, fetches it and has it installed. On Wi-Fi the file comes by itself
 * and the person is asked once it is ready; on mobile data they are asked before it is fetched.
 * The file is deleted as soon as the new version runs.
 */
class Updates(
    /** The version that is running. */
    val current: Int,
    val currentName: String,
    private val folder: File,
    private val settings: SharedPreferences,
    private val source: UpdateSource,
    private val installer: Installer,
    /** False on mobile data, where 60 MB may cost money. */
    private val freeNetwork: () -> Boolean,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val tryAgainAfter: Long = 30_000,
) {
    data class State(
        val step: Step = Step.Resting,
        /** The newer version, once one was found. */
        val update: Update? = null,
        /** How much of the file is here, from 0 to 1. */
        val progress: Float = 0f,
        /** What went wrong or what was found out, fit to show. */
        val message: String? = null,
        /** Whether to come up with it, rather than wait for the person to ask. */
        val offer: Boolean = false,
    )

    enum class Step { Resting, Looking, Found, Fetching, Ready, Installing }

    /** Hands an install file to Android. */
    interface Installer {
        /** Whether the person lets this app install others. */
        fun allowed(): Boolean

        /** Returns when Android has the file. How it went arrives at [Updates.installed]. */
        suspend fun install(file: File)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var work: Job? = null
    private var looked: Long? = null

    /** How often it tried in vain since it last got through. */
    private var failed = 0

    /** Deletes install files that are no newer than this app, so also the one it was just installed from. */
    fun cleanUp() {
        for (file in folder.listFiles().orEmpty()) if ((file.name.removeSuffix(APK).toIntOrNull() ?: 0) <= current) file.delete()
    }

    /** Looks when the app is opened, but not more than once an hour. */
    fun lookNowAndThen() {
        val since = looked?.let { now() - it }
        if (!_state.value.offer && (since == null || since !in 0 until HOUR)) look(asked = false)
    }

    /** [asked]: the person pressed a button, so they hear the outcome, whatever it is. */
    fun look(asked: Boolean) {
        val before = _state.value
        if (work?.isActive == true || before.step == Step.Installing) return
        // What is already known stays on screen while looking for something newer still.
        if (before.update == null) _state.value = State(Step.Looking)
        work = scope.launch {
            val newest = try {
                withContext(Dispatchers.IO) {
                    cleanUp()
                    source.newest()
                }
            } catch (e: IOException) {
                Log.i(TAG, "Could not look for a new version", e)
                _state.value = before.copy(message = if (asked) tr("Could not look for a new version. Check that you are online and try again.") else before.message)
                // A tablet that has just woken up needs a moment to find its Wi-Fi.
                if (!asked && ++failed <= 5) scope.launch {
                    delay(tryAgainAfter)
                    lookNowAndThen()
                }
                return@launch
            }
            looked = now()
            failed = 0
            when {
                newest == null || newest.version <= current -> _state.value = State(message = if (asked) tr("You have the newest version.") else null)
                withContext(Dispatchers.IO) { isHere(newest) } -> ready(newest)
                freeNetwork() -> fetchNow(newest)
                else -> _state.value = State(Step.Found, newest, offer = !putOff(newest))
            }
        }
    }

    /** Fetches what was found, on any network. */
    fun fetch() {
        val update = _state.value.update ?: return
        if (_state.value.step != Step.Found) return
        restart { fetchNow(update) }
    }

    private suspend fun fetchNow(update: Update) {
        _state.value = State(Step.Fetching, update)
        try {
            withContext(Dispatchers.IO) {
                folder.mkdirs()
                // Whatever is in there is older than what is about to come.
                folder.listFiles()?.forEach { it.delete() }
                val half = File(folder, "half")
                source.fetch(update, half) { bytes ->
                    val progress = (bytes.toFloat() / update.size).coerceIn(0f, 1f)
                    // One step per percent, or the screen would be drawn again for every block.
                    if (progress - _state.value.progress >= 0.01f) _state.update { it.copy(progress = progress) }
                }
                if (half.length() != update.size || !half.sha256().equals(update.sha256, ignoreCase = true) || !half.renameTo(fileOf(update))) {
                    half.delete()
                    throw IOException("The file did not arrive whole")
                }
            }
            ready(update)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.i(TAG, "Could not fetch version ${update.version}", e)
            _state.value = State(Step.Found, update, message = tr("The download stopped. Check that you are online and try again."))
        }
    }

    private fun ready(update: Update) {
        _state.value = State(Step.Ready, update, offer = !putOff(update))
    }

    val mayInstall get() = installer.allowed()

    /** The app closes when this goes well: Android replaces it. */
    fun install() {
        val update = _state.value.update ?: return
        if (_state.value.step != Step.Ready) return
        _state.value = State(Step.Installing, update)
        restart {
            try {
                // Android may have emptied the cache in the meantime.
                if (!withContext(Dispatchers.IO) { isHere(update) }) return@restart fetchNow(update)
                installer.install(fileOf(update))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not hand over version ${update.version}", e)
                installed(tr("The update could not be installed. Try again."))
            }
        }
    }

    /** What the person asks for goes before looking for something newer still. */
    private fun restart(what: suspend () -> Unit) {
        work?.cancel()
        work = scope.launch { what() }
    }

    /** Android is done without replacing the app. [problem] is null when the person said no. */
    fun installed(problem: String?) {
        val update = _state.value.update ?: return
        _state.value = State(Step.Ready, update, message = problem)
    }

    /** The popup was closed. The same version does not come up again for a day. */
    fun later() {
        val state = _state.value
        if (state.update != null) settings.edit {
            putInt(PUT_OFF, state.update.version)
            putLong(PUT_OFF_AT, now())
        }
        _state.value = state.copy(offer = false, message = null)
    }

    private fun putOff(update: Update) =
        settings.getInt(PUT_OFF, 0) == update.version && now() - settings.getLong(PUT_OFF_AT, 0) in 0 until DAY

    private fun fileOf(update: Update) = File(folder, "${update.version}$APK")

    private fun isHere(update: Update) = fileOf(update).let { it.length() == update.size && it.sha256().equals(update.sha256, ignoreCase = true) }

    private companion object {
        const val TAG = "Updates"
        const val APK = ".apk"
        const val PUT_OFF = "update-put-off"
        const val PUT_OFF_AT = "update-put-off-at"
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }
}
