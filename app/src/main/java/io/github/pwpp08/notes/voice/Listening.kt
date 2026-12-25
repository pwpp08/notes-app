package io.github.pwpp08.notes.voice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ink stays marked for this long after the moment it was written, in milliseconds. */
private const val MARKED = 4_000

internal val Mark.written get() = Written(row.id, row.recordedAt ?: 0, reach ?: Bounds(0f, 0f, 0f, 0f))

/** Ties the player to the ink on the open page. */
class Listening(
    val voice: Voice,
    val player: Player,
    private val editor: PageEditor,
    private val scope: CoroutineScope,
    private val onNotice: (String) -> Unit,
) {
    /** The page on the screen, once there is one. */
    internal var view by mutableStateOf<PageView?>(null)

    /** The recording that was just made, until it is said whether it goes on the page. */
    var ended by mutableStateOf<Recording?>(null)

    /** A recording that the list in the side panel should open. */
    var look by mutableStateOf<String?>(null)

    private fun wordAround(mark: Mark): List<Written> {
        val box = mark.reach ?: return listOf(mark.written)
        val near = editor.marksIn(box.grown(500f)).filter { it.row.recording == mark.row.recording && it.row.pageId == mark.row.pageId && it.reach != null }
        return wordOf(mark.written, near.map { it.written })
    }

    /** Goes to when the ink at this point of the document was written. False when there is none that was recorded. */
    fun jump(x: Float, y: Float, reach: Float): Boolean {
        // While recording, the sound would end up in the recording.
        if (voice.live != null) return false
        val mark = editor.marksIn(Bounds(x, y, x, y).grown(reach)).filter { it.row.recording != null && it.row.recordedAt != null }
            .map { it to distance(x, y, it.path) - it.width / 2 }.filter { it.second <= reach }.minByOrNull { it.second }?.first ?: return false
        val at = wordAround(mark).minOf { it.at }
        // The first tap only gets it ready: nobody wants a lecture to start talking in the next one.
        val play = player.recording != null
        scope.launch {
            val recording = voice.recording(mark.row.recording!!)
            when {
                recording == null -> onNotice(tr("The recording of this was deleted."))
                !player.open(recording, at, play) -> onNotice(MISSING)
            }
        }
        return true
    }

    fun open(recording: Recording, at: Long = 0, play: Boolean = true) {
        if (voice.live == null && !player.open(recording, at, play)) onNotice(MISSING)
    }

    /** What the button of a small player on the page does. */
    fun toggle(id: String) {
        if (voice.live != null) return onNotice(tr("Stop recording first."))
        if (player.recording?.id == id) return if (player.playing) player.pause() else player.play()
        scope.launch { voice.recording(id)?.let { open(it) } }
    }

    /** The small player of a recording on the open document, if it has one. */
    fun placed(recording: Recording) = editor.items.find { it.recording == recording.id }

    /** Puts a small player on the page, or shows the one that is there. */
    fun place(recording: Recording) {
        val page = view ?: return
        val there = placed(recording)
        if (there == null) editor.placePlayer(recording, page) else page.reveal(editor.reachOf(there))
    }

    private var sorted: List<Mark> = emptyList()
    private var sortedFor: Pair<String, Int>? = null

    /** Around the word that was being written at the moment that is played, or null when the pen rested. */
    fun boxNow(): Bounds? {
        val recording = player.recording?.id ?: return null
        val version = editor.version
        // A jump may land a hair before the moment it was meant for.
        val now = player.position + 150
        if (sortedFor != recording to version) {
            sorted = editor.marks.filter { it.row.recording == recording && it.row.recordedAt != null && it.reach != null }.sortedBy { it.row.recordedAt }
            sortedFor = recording to version
        }
        val next = sorted.binarySearch { if (it.row.recordedAt!! <= now) -1 else 1 }.let { -it - 1 }
        val mark = sorted.getOrNull(next - 1)?.takeIf { now - it.row.recordedAt!! < MARKED } ?: return null
        return wordAround(mark).map { it.box }.reduce(Bounds::plus)
    }

    private companion object {
        val MISSING get() = tr("This recording is still on its way to this device.")
    }
}

@Composable
fun rememberListening(editor: PageEditor, view: PageView?, onNotice: (String) -> Unit): Listening {
    val voice = LocalVoice.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listening = remember(voice, editor) { Listening(voice, Player(context, voice.files), editor, scope, onNotice) }
    LaunchedEffect(listening, view) { listening.view = view }
    val player = listening.player
    DisposableEffect(player) { onDispose { player.close() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LaunchedEffect(player.playing) {
        while (player.playing) {
            player.tick()
            delay(100)
        }
    }
    LaunchedEffect(listening) {
        var before: Voice.Live? = null
        snapshotFlow { voice.live }.collect { live ->
            if (live != null) player.close()
            listening.ended = if (live != null) null else before?.let { voice.recording(it.recording.id) }?.takeIf { it.file != null }
            before = live
        }
    }
    LaunchedEffect(listening, view) { if (view != null) snapshotFlow { listening.boxNow() }.collect { view.heard = it } }
    val problem = voice.problem
    LaunchedEffect(problem) {
        if (problem != null) {
            onNotice(problem)
            voice.problem = null
        }
    }
    return listening
}
