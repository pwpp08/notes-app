package io.github.pwpp08.notes.imports

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Little-endian bytes, for the files below. */
class Little {
    private val bytes = ByteArrayOutputStream()
    private fun put(size: Int, fill: ByteBuffer.() -> Unit) = apply { bytes.write(ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()) }
    val size get() = bytes.size()
    fun u8(v: Int) = put(1) { put(v.toByte()) }
    fun u16(v: Int) = put(2) { putShort(v.toShort()) }
    fun i32(v: Int) = put(4) { putInt(v) }
    fun i64(v: Long) = put(8) { putLong(v) }
    fun f32(v: Number) = put(4) { putFloat(v.toFloat()) }
    fun add(b: ByteArray) = apply { bytes.write(b) }
    fun done(): ByteArray = bytes.toByteArray()
}

fun File.zipOf(files: Map<String, ByteArray>) = also {
    ZipOutputStream(outputStream()).use { zip ->
        for ((name, bytes) in files) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
        }
    }
}

/** A message of a protocol buffer. Floats are written in 4 bytes, words and other messages with their length. */
class Proto(vararg fields: Pair<Int, Any?>) {
    private val out = Little()

    init {
        for ((field, value) in fields) when (value) {
            null -> Unit
            is Int -> varint(field.toLong() shl 3).also { varint(value.toLong()) }
            is Float -> varint(field.toLong() shl 3 or 5).also { out.f32(value) }
            else -> {
                val bytes = if (value is Proto) value.done() else if (value is String) value.toByteArray() else value as ByteArray
                varint(field.toLong() shl 3 or 2)
                varint(bytes.size.toLong())
                out.add(bytes)
            }
        }
    }

    private fun varint(value: Long) = varint(out, value)
    fun done() = out.done()

    companion object {
        private fun varint(out: Little, value: Long) {
            var left = value
            while (left ushr 7 != 0L) {
                out.u8((left and 0x7F or 0x80).toInt())
                left = left ushr 7
            }
            out.u8(left.toInt())
        }

        fun list(vararg all: Proto): ByteArray = Little().also { out -> for (one in all) one.done().let { varint(out, it.size.toLong()).also { _ -> out.add(it) } } }.done()
    }
}

/**
 * A Goodnotes document for tests, written the way the reader understands them. Only a file from the
 * real app can show whether Goodnotes writes them like this too.
 */
object MadeUpGoodnotes {
    /** The first piece as it is, the rest packed. Each repeats what the one before had, as real ones do. */
    fun packed(raw: ByteArray): ByteArray = Little().apply {
        val first = raw.copyOf(minOf(raw.size, 40))
        i32(0x2D347662).i32(first.size).add(first)
        if (raw.size > 40) {
            val rest = raw.copyOfRange(40, raw.size)
            val block = Little().u8(if (rest.size >= 15) 0xF0 else rest.size shl 4).apply {
                if (rest.size >= 15) {
                    var more = rest.size - 15
                    while (more >= 255) u8(255).also { more -= 255 }
                    u8(more)
                }
                add(rest)
            }.done()
            i32(0x31347662).i32(rest.size).i32(block.size).add(block)
        }
        i32(0x24347662)
    }.done()

    private fun table(signature: String, body: Little): ByteArray {
        val text = signature.toByteArray() + 0
        return Little().i32(0x006C7074).i32(8 + text.size + body.size).add(text).add(body.done()).done()
    }

    /** Ink as thick everywhere: a start and bends, each with the point it bends to. */
    fun ball(points: List<Pair<Double, Double>>, thick: Float) = table("vuA(v)A(S(uu))A(S(uuuu))vA(f)", Little().apply {
        u16(3).f32(thick)
        i32(points.size).u16(0).apply { repeat(points.size - 1) { u16(1) } }
        i32(1).f32(points[0].first).f32(points[0].second)
        i32(points.size - 1)
        for ((a, b) in points.zipWithNext()) f32((a.first + b.first) / 2).f32((a.second + b.second) / 2).f32(b.first).f32(b.second)
        u16(1).i32(0)
    })

    /** Ink that is thicker where the pen was pressed harder. The file has half of the width. */
    fun fountain(points: List<Triple<Double, Double, Double>>) = table("vA(v)A(u)A(u)A(v)A(v)A(u)A(u)A(u)A(u)A(v)", Little().apply {
        u16(3).i32(points.size).u16(0).apply { repeat(points.size - 1) { u16(1) } }
        i32(3).apply { points[0].let { f32(it.first).f32(it.second).f32(it.third / 2) } }
        i32(6 * (points.size - 1))
        for ((a, b) in points.zipWithNext()) f32((a.first + b.first) / 2).f32((a.second + b.second) / 2).f32((a.third + b.third) / 4).f32(b.first).f32(b.second).f32(b.third / 2)
        repeat(7) { i32(0) }
    })

    fun stroke(id: String, shape: ByteArray, red: Float = 0f, marker: Boolean = false, moved: Pair<Float, Float>? = null, erased: Boolean = false) = arrayOf(
        Proto(1 to id, 2 to Proto(1 to 1), 3 to if (erased) 1 else null, 16 to 25),
        Proto(
            7 to Proto(
                1 to id, 2 to packed(shape), 4 to Proto(1 to red.takeIf { it > 0 }, 4 to if (marker) 0.5f else 1f), 5 to if (marker) 1 else null,
                6 to moved?.let { Proto(1 to it.first, 2 to it.second) },
            ),
        ),
    )

    fun picture(id: String, file: String, x: Float, y: Float, wide: Float, high: Float) = arrayOf(
        Proto(1 to id, 2 to Proto(1 to 1), 4 to file), Proto(1 to Proto(1 to id, 3 to Proto(1 to Proto(1 to x, 2 to y), 2 to Proto(1 to wide, 2 to high)), 4 to file)),
    )

    fun words(id: String, words: String, x: Float, y: Float, wide: Float, high: Float) = arrayOf(
        Proto(1 to id, 2 to Proto(1 to 1)),
        Proto(
            21 to Proto(
                20 to Proto(1 to Proto(1 to x, 2 to y)), 21 to Proto(2 to Proto(1 to wide, 2 to high)),
                32 to Proto(1 to Proto(2 to packed(Proto(1 to Proto(1 to words)).done())), 2 to Proto(1 to wide, 2 to high)),
            ),
        ),
    )

    fun page(n: Int) = "0A0B0C0D-0000-4000-8000-0000000000%02X".format(16 * n)

    /** [order] says where a page stands. The ink of a page is in the file whose name is one higher. */
    fun paper(n: Int, order: String, pdf: String?, pdfPage: Int?, wide: Float = 1091f, high: Float = 1543f) = arrayOf(
        Proto(1 to "E$n", 54 to Proto(2 to page(n), 3 to Proto(1 to "L$n"), 4 to Proto(1 to order))),
        Proto(1 to "L$n", 2 to Proto(4 to pdf, 5 to pdfPage, 8 to Proto(1 to wide, 2 to high))),
    )

    fun ink(n: Int) = "notes/" + page(n).dropLast(1) + "1"
}
