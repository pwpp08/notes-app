package io.github.pwpp08.notes.voice

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay

internal fun clock(ms: Long): String = DateUtils.formatElapsedTime(ms / 1000)

/** Starts recording in a document, after asking for the microphone the first time. */
@Composable
fun rememberRecord(docId: String, onNotice: (String) -> Unit): () -> Unit {
    val voice = LocalVoice.current
    val context = LocalContext.current
    val asking = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) voice.start(docId) else onNotice(tr("Notely may not use the microphone. You can allow it in Android's settings, under Apps."))
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.start(docId)
        else asking.launch(Manifest.permission.RECORD_AUDIO)
    }
}

/** Shows what is being recorded or played, at the bottom of the page. Nothing when there is neither. */
@Composable
fun VoiceBar(listening: Listening, modifier: Modifier) {
    val live = listening.voice.live
    val recording = listening.player.recording
    if (live == null && recording == null) return Offer(listening, modifier)
    BoxWithConstraints(modifier) {
        val look = Modifier.tray().stopTaps().clip(NotesShapes.control).background(colors.surface)
        // Beside the open panel of an upright tablet the slider needs a line of its own.
        if (live == null && recording != null && maxWidth < 420.dp && !LocalRoom.current.phone) Column(look.width(IntrinsicSize.Min)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Place(listening.player, recording) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Start(listening.player)
                Box(Modifier.weight(1f))
                End(listening.player)
            }
        } else Row(look, verticalAlignment = Alignment.CenterVertically) {
            if (live != null) Recording(live, listening.voice)
            else if (recording != null) {
                Start(listening.player)
                Place(listening.player, recording)
                End(listening.player)
            }
        }
    }
}

/** For a while after a recording ends: whether it should stay on the page as a small player. */
@Composable
private fun Offer(listening: Listening, modifier: Modifier) {
    val ended = listening.ended ?: return
    LaunchedEffect(ended) {
        delay(12_000)
        listening.ended = null
    }
    Row(
        modifier.tray().stopTaps().clip(NotesShapes.control).background(colors.surface).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Txt(tr("Recording saved"))
        Button(tr("Put on page"), {
            listening.ended = null
            listening.place(ended)
        })
        IconButton(R.drawable.ic_x, tr("Close"), { listening.ended = null })
    }
}

@Composable
private fun Recording(live: Voice.Live, voice: Voice) {
    var position by remember(live) { mutableLongStateOf(live.position) }
    var level by remember(live) { mutableFloatStateOf(0f) }
    LaunchedEffect(live) {
        while (true) {
            position = live.position
            level = maxOf(live.level, level * 0.7f)
            delay(100)
        }
    }
    val red = colors.red
    val quiet = colors.ink3
    // The dot grows with the sound, so it shows that something is heard.
    Canvas(Modifier.padding(start = 6.dp).size(36.dp)) {
        if (!live.paused) drawCircle(red.copy(alpha = .25f), radius = (6 + 12 * minOf(1f, level * 1.6f)).dp.toPx())
        drawCircle(if (live.paused) quiet else red, radius = 6.dp.toPx())
    }
    Txt(clock(position), Modifier.width(64.dp).semantics { contentDescription = tr("Recorded so far") }, NotesType.bodyStrong)
    if (live.ending) Txt(tr("Saving\u2026"), Modifier.padding(end = 14.dp), color = colors.ink3)
    else {
        IconButton(if (live.paused) R.drawable.ic_mic else R.drawable.ic_pause, if (live.paused) tr("Go on recording") else tr("Pause recording"), { live.pause(!live.paused) })
        IconButton(R.drawable.ic_square, tr("Stop recording"), voice::stop, tint = red)
    }
}

@Composable
private fun Start(player: Player) {
    IconButton(if (player.playing) R.drawable.ic_pause else R.drawable.ic_play, if (player.playing) tr("Pause") else tr("Play"), { if (player.playing) player.pause() else player.play() })
    IconButton(R.drawable.ic_rotate_ccw, tr("Back 10 seconds"), { player.seek(player.position - 10_000) })
}

@Composable
private fun RowScope.Place(player: Player, recording: Recording) {
    val length = maxOf(1, recording.length ?: 1)
    Txt(clock(player.position), Modifier.padding(start = 4.dp).widthIn(min = 44.dp), NotesType.caption)
    Slider(player, length, Modifier.weight(1f, fill = false).width(190.dp).height(48.dp))
    if (!LocalRoom.current.phone) Txt(clock(length), Modifier.widthIn(min = 44.dp), NotesType.caption, colors.ink3)
}

@Composable
private fun End(player: Player) {
    Box(
        Modifier.size(56.dp, 48.dp).clickable(role = Role.Button, onClickLabel = tr("Change speed"), onClick = player::faster),
        contentAlignment = Alignment.Center,
    ) { Txt("${"%.2f".format(java.util.Locale.ROOT, player.speed).trimEnd('0').trimEnd('.')}\u00D7", style = NotesType.caption.copy(textAlign = TextAlign.Center)) }
    IconButton(R.drawable.ic_x, tr("Close player"), player::close)
}

/** The place in the recording. A tap or a drag goes elsewhere; the sound follows when the finger lets go. */
@Composable
private fun Slider(player: Player, length: Long, modifier: Modifier) {
    var dragged by remember(player) { mutableStateOf<Float?>(null) }
    val total by rememberUpdatedState(length)
    val at = dragged ?: (player.position.toFloat() / length).coerceIn(0f, 1f)
    val back = colors.key
    val front = colors.ink
    fun go(to: Float) = player.seek((to.coerceIn(0f, 1f) * total).toLong())
    Canvas(
        modifier.semantics {
            contentDescription = tr("Place in the recording")
            progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
            setProgress { go(it); true }
        }.pointerInput(player) { detectTapGestures { go((it.x - EDGE.toPx()) / (size.width - 2 * EDGE.toPx())) } }
            .pointerInput(player) {
                fun part(x: Float) = ((x - EDGE.toPx()) / (size.width - 2 * EDGE.toPx())).coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { dragged = part(it.x) },
                    onDragEnd = { dragged?.let(::go); dragged = null },
                    onDragCancel = { dragged = null },
                ) { change, _ ->
                    change.consume()
                    dragged = part(change.position.x)
                }
            },
    ) {
        val left = EDGE.toPx()
        val x = left + (size.width - 2 * left) * at
        drawLine(back, Offset(left, center.y), Offset(size.width - left, center.y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(front, Offset(left, center.y), Offset(x, center.y), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(front, 7.dp.toPx(), Offset(x, center.y))
    }
}

private val EDGE = 14.dp
