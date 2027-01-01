package io.github.pwpp08.notes.ui.draw

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/*
 * A drawing is a picture on the page that can be opened and drawn on again. What the pen did is
 * kept inside the picture's own PNG, so it is copied, synced and backed up with the picture, needs
 * no table of its own, and versions of the app that don't know it show the picture.
 */

/** The end of the name of a picture that holds its drawing. */
const val DRAWING_SUFFIX = ".drawing.png"

fun isDrawing(image: String?) = image?.endsWith(DRAWING_SUFFIX) == true

/** One line as the pen made it. [tool] is the key of a [DrawTool] and [inputs] is Ink's own format. */
class DrawnLine(val tool: String, val color: Int, val size: Float, val inputs: ByteArray)

/**
 * All of a drawing, in units of its own, one for each dp of the screen it was begun on. [wide] by
 * [high] is the paper it was drawn on. The picture shows the part from [left], [top] that is
 * [shownWide] by [shownHigh].
 */
class DrawingData(
    val wide: Float, val high: Float,
    val left: Float = 0f, val top: Float = 0f, val shownWide: Float = wide, val shownHigh: Float = high,
    val lines: List<DrawnLine> = emptyList(),
) {
    fun bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(out)).use { to ->
            to.writeInt(VERSION)
            for (f in floatArrayOf(wide, high, left, top, shownWide, shownHigh)) to.writeFloat(f)
            to.writeInt(lines.size)
            for (line in lines) {
                to.writeUTF(line.tool)
                to.writeInt(line.color)
                to.writeFloat(line.size)
                to.writeInt(line.inputs.size)
                to.write(line.inputs)
            }
        }
        return out.toByteArray()
    }

    companion object {
        private const val VERSION = 1

        /** More than anybody draws, and little enough that a damaged file cannot fill the memory. */
        private const val MOST = 1 shl 24

        /** Null for what is damaged or from a newer version. */
        fun of(bytes: ByteArray): DrawingData? = try {
            DataInputStream(GZIPInputStream(ByteArrayInputStream(bytes))).use { from ->
                if (from.readInt() != VERSION) return null
                val f = FloatArray(6) { from.readFloat() }
                if (f.any { !it.isFinite() } || f[0] <= 0 || f[1] <= 0 || f[4] <= 0 || f[5] <= 0) return null
                val count = from.readInt()
                if (count !in 0..MOST) return null
                val lines = ArrayList<DrawnLine>()
                repeat(count) {
                    val tool = from.readUTF()
                    val color = from.readInt()
                    val size = from.readFloat()
                    val length = from.readInt()
                    if (length !in 0..MOST || !size.isFinite() || size <= 0) return null
                    lines += DrawnLine(tool, color, size, ByteArray(length).also(from::readFully))
                }
                DrawingData(f[0], f[1], f[2], f[3], f[4], f[5], lines)
            }
        } catch (_: IOException) {
            null
        }
    }
}

/** The chunk of a PNG that holds a drawing: not needed to show it, private, and safe to copy. */
private const val CHUNK = "noTe"

/** The length of a PNG's signature. */
private const val HEAD = 8

private fun ByteArray.number(at: Int) = (0..3).fold(0) { sum, i -> sum shl 8 or (this[at + i].toInt() and 0xFF) }

private fun number(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())

/** Where the chunk called [name] begins, or -1. */
private fun chunkAt(png: ByteArray, name: String): Int {
    var at = HEAD
    while (at + 12 <= png.size) {
        val length = png.number(at)
        if (length < 0 || length > png.size - at - 12) return -1
        if (String(png, at + 4, 4, Charsets.US_ASCII) == name) return at
        at += 12 + length
    }
    return -1
}

/** This PNG with [data] in it, before its last chunk. */
fun withDrawing(png: ByteArray, data: ByteArray): ByteArray {
    val end = chunkAt(png, "IEND")
    require(end >= 0) { "Not a PNG" }
    val named = CHUNK.toByteArray(Charsets.US_ASCII) + data
    val check = CRC32().apply { update(named) }.value.toInt()
    return png.copyOfRange(0, end) + number(data.size) + named + number(check) + png.copyOfRange(end, png.size)
}

/** The drawing inside a PNG, or null when there is none. */
fun drawingIn(png: ByteArray): ByteArray? {
    val at = chunkAt(png, CHUNK)
    return if (at < 0) null else png.copyOfRange(at + 8, at + 8 + png.number(at))
}
