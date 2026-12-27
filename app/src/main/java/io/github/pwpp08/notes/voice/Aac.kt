package io.github.pwpp08.notes.voice

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/** Every AAC frame holds this many samples. */
const val FRAME = 1024

/**
 * AAC as a plain row of frames, each behind a small header of its own (ADTS). Unlike an m4a
 * file it needs no ending, so whatever was written before the app or the tablet went down
 * can still be read.
 */
object Adts {
    private val rates = listOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    fun write(to: OutputStream, frame: ByteArray, rate: Int) {
        val size = frame.size + 7
        val index = rates.indexOf(rate)
        require(index >= 0 && size < 1 shl 13)
        to.write(
            byteArrayOf(
                0xFF.toByte(), 0xF1.toByte(),
                // Low complexity, the rate, and one channel.
                (1 shl 6 or (index shl 2)).toByte(), (1 shl 6 or (size shr 11)).toByte(),
                (size shr 3).toByte(), (size and 7 shl 5 or 0x1F).toByte(), 0xFC.toByte(),
            ),
        )
        to.write(frame)
    }

    /** How a player has to be told what the frames are. */
    fun config(rate: Int) = (2 shl 11 or (rates.indexOf(rate) shl 7) or (1 shl 3)).let { byteArrayOf((it shr 8).toByte(), it.toByte()) }

    /** Hands out whole frames with their rate. One that was cut short at the end is left out. */
    fun read(from: InputStream, use: (frame: ByteArray, rate: Int) -> Unit) {
        val head = ByteArray(7)
        while (from.readNBytesOf(head) == head.size) {
            fun at(i: Int) = head[i].toInt() and 0xFF
            if (at(0) != 0xFF || at(1) and 0xF6 != 0xF0) throw IOException("Not an AAC frame")
            if (at(1) and 1 == 0) throw IOException("Checksums are not written here")
            val rate = rates.getOrNull(at(2) shr 2 and 0xF) ?: throw IOException("Unknown sample rate")
            val size = (at(3) and 3 shl 11 or (at(4) shl 3) or (at(5) shr 5)) - head.size
            if (size <= 0) throw IOException("Not an AAC frame")
            val frame = ByteArray(size)
            if (from.readNBytesOf(frame) < size) return
            use(frame, rate)
        }
    }

    // InputStream.readNBytes is only in Android 13 and later.
    private fun InputStream.readNBytesOf(into: ByteArray): Int {
        var done = 0
        while (done < into.size) {
            val more = read(into, done, into.size - done)
            if (more < 0) break
            done += more
        }
        return done
    }
}

/** Packs recorded frames into an m4a file, which can be played from any point. Gives its length in milliseconds, 0 for none. */
fun pack(frames: File, into: File): Long {
    val muxer = MediaMuxer(into.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var track = -1
    var count = 0L
    var length = 0L
    try {
        try {
            frames.inputStream().buffered().use { from ->
                Adts.read(from) { frame, rate ->
                    if (track < 0) {
                        track = muxer.addTrack(
                            MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply { setByteBuffer("csd-0", ByteBuffer.wrap(Adts.config(rate))) },
                        )
                        muxer.start()
                    }
                    val info = MediaCodec.BufferInfo().apply { set(0, frame.size, count * FRAME * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_KEY_FRAME) }
                    muxer.writeSampleData(track, ByteBuffer.wrap(frame), info)
                    count++
                    length = count * FRAME * 1000 / rate
                }
            }
        } catch (e: IOException) {
            // A tablet that went down may have left rubbish at the end. What came before it is good.
            if (count == 0L) throw e
        }
        if (track >= 0) muxer.stop()
    } finally {
        muxer.release()
    }
    return length
}

/**
 * Copies the time from [start] until [end] of an m4a file into one of its own. Gives the time its
 * first frame has in the whole. Not plain frames, though those would be simpler: they don't say how
 * long they last, and Google then guesses too little and leaves out the end.
 */
fun cut(from: File, start: Long, end: Long, into: File): Long {
    val file = MediaExtractor()
    try {
        file.setDataSource(from.path)
        val track = (0 until file.trackCount).firstOrNull { file.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC }
            ?: throw EOFException("No sound in ${from.name}")
        file.selectTrack(track)
        file.seekTo(start * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val first = maxOf(0, file.sampleTime)
        val muxer = MediaMuxer(into.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var written = false
        try {
            val copy = muxer.addTrack(file.getTrackFormat(track))
            muxer.start()
            val buffer = ByteBuffer.allocate(1 shl 13)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val size = file.readSampleData(buffer, 0)
                if (size < 0 || file.sampleTime >= end * 1000) break
                info.set(0, size, file.sampleTime - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(copy, buffer, info)
                written = true
                file.advance()
            }
            if (written) muxer.stop()
        } finally {
            muxer.release()
        }
        if (!written) into.delete()
        return if (written) first / 1000 else -1L
    } finally {
        file.release()
    }
}
