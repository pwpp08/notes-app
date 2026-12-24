package io.github.pwpp08.notes.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException

/** Plays one recording at a time. Use from the screen's thread. */
class Player(context: Context, private val files: File) {
    var recording by mutableStateOf<Recording?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    /** In milliseconds. While it plays, [tick] keeps it up to date. */
    var position by mutableLongStateOf(0)
        private set

    private var player: MediaPlayer? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sort = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(sort)
        .setOnAudioFocusChangeListener { if (it <= 0) pause() }.build()

    /** False when its file is not on this tablet, such as one still being downloaded. */
    fun open(wanted: Recording, at: Long, play: Boolean): Boolean {
        if (wanted.id != recording?.id) {
            close()
            val file = File(files, wanted.file ?: return false)
            if (!file.exists()) return false
            val new = MediaPlayer()
            try {
                new.setAudioAttributes(sort)
                new.setDataSource(file.path)
                // From the tablet's own disk, so this is a matter of milliseconds.
                new.prepare()
            } catch (e: IOException) {
                Log.e("Player", "Could not open a recording", e)
                new.release()
                return false
            }
            new.setOnCompletionListener {
                playing = false
                position = wanted.length ?: position
                audio.abandonAudioFocusRequest(focus)
            }
            player = new
            recording = wanted
        }
        seek(at)
        if (play) play()
        return true
    }

    fun play() {
        val p = player ?: return
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        val length = recording?.length ?: 0
        if (position >= length - 200) seek(0)
        // Setting a speed also starts it.
        p.playbackParams = p.playbackParams.setSpeed(speed)
        p.start()
        playing = true
    }

    fun pause() {
        if (!playing) return
        player?.pause()
        playing = false
        audio.abandonAudioFocusRequest(focus)
    }

    fun seek(to: Long) {
        position = to.coerceIn(0, recording?.length ?: 0)
        player?.seekTo(position, MediaPlayer.SEEK_CLOSEST)
    }

    fun faster() {
        speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
        if (playing) player?.let { it.playbackParams = it.playbackParams.setSpeed(speed) }
    }

    fun tick() {
        if (playing) player?.let { position = it.currentPosition.toLong() }
    }

    fun close() {
        pause()
        player?.release()
        player = null
        recording = null
        position = 0
    }

    private companion object {
        val speeds = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
    }
}
