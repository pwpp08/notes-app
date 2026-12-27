package io.github.pwpp08.notes.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.abs

/** Where sound comes from: the microphone, or a stand-in for tests. One channel of 16 bits. */
interface Sound {
    val rate: Int
    fun start()

    /** Waits for sound and puts it in [into]. Gives how many samples came. */
    fun read(into: ShortArray): Int
    fun stop()
    fun close()
}

class Mic : Sound {
    override val rate = 44_100

    /** The permission is asked for before a recording starts. */
    @SuppressLint("MissingPermission")
    private val record = AudioRecord(
        MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        // Half a second, so that nothing is lost while the tablet is busy.
        maxOf(rate, AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)),
    )

    override fun start() {
        if (record.state != AudioRecord.STATE_INITIALIZED) throw IOException("The microphone could not be opened")
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IOException("The microphone is in use")
    }

    /** Never waits without end: a microphone that gives nothing would otherwise keep the recording from being stopped. */
    override fun read(into: ShortArray): Int {
        val end = SystemClock.elapsedRealtime() + 3_000
        while (true) {
            val count = record.read(into, 0, into.size, AudioRecord.READ_NON_BLOCKING)
            if (count > 0) return count
            if (count < 0) throw IOException("The microphone stopped: $count")
            if (SystemClock.elapsedRealtime() > end) throw IOException("The microphone gives no sound")
            Thread.sleep(10)
        }
    }

    override fun stop() {
        if (record.state == AudioRecord.STATE_INITIALIZED) record.stop()
    }

    override fun close() = record.release()
}

/** A recording under way. [run] does the work on a thread of its own; the rest may be called from any. */
class Take(private val sound: Sound, private val file: File) {
    @Volatile var paused = false
    @Volatile private var ended = false
    @Volatile private var samples = 0L

    /** How loud it is now, from 0 to 1. */
    @Volatile var level = 0f
        private set

    /** Milliseconds recorded so far. */
    val position get() = samples * 1000 / sound.rate

    fun end() {
        ended = true
    }

    /** Records until [end]. What came before a problem stays in the file. */
    fun run() {
        var codec: MediaCodec? = null
        try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sound.rate, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 48_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME * 2)
                },
                null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
            )
            codec.start()
            file.outputStream().use { record(codec, it) }
            codec.stop()
        } finally {
            codec?.release()
            sound.close()
        }
    }

    private fun record(codec: MediaCodec, to: OutputStream) {
        val chunk = ShortArray(FRAME)
        var on = false
        var given = 0L
        try {
            while (!ended) {
                if (paused) {
                    if (on) sound.stop()
                    on = false
                    level = 0f
                    Thread.sleep(20)
                    continue
                }
                if (!on) sound.start()
                on = true
                val count = sound.read(chunk)
                give(codec, chunk, count, given, last = false)
                given += count
                samples = given
                level = (0 until count).maxOf { abs(chunk[it].toInt()) } / 32768f
                take(codec, to, untilEnd = false)
            }
        } finally {
            if (on) sound.stop()
            // Also after a problem, so that the last moments are not lost.
            give(codec, chunk, 0, given, last = true)
            take(codec, to, untilEnd = true)
        }
    }

    private fun give(codec: MediaCodec, chunk: ShortArray, count: Int, at: Long, last: Boolean) {
        val i = codec.dequeueInputBuffer(5_000_000)
        if (i < 0) throw IOException("The encoder is stuck")
        codec.getInputBuffer(i)!!.asShortBuffer().put(chunk, 0, count)
        codec.queueInputBuffer(i, 0, count * 2, at * 1_000_000 / sound.rate, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
    }

    private fun take(codec: MediaCodec, to: OutputStream, untilEnd: Boolean) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (untilEnd) 2_000_000 else 0)
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) return
            if (i < 0) continue
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val frame = ByteArray(info.size)
                codec.getOutputBuffer(i)!!.apply { position(info.offset) }.get(frame)
                Adts.write(to, frame, sound.rate)
            }
            codec.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }
}
