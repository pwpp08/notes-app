package io.github.pwpp08.notes.samsung

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes Samsung notes for tests, the way [read] understands them. Only a file from a real tablet
 * can show whether Samsung writes them like this too.
 */
class MadeUpNote(private val title: String, private val body: String? = null, private val media: Map<String, ByteArray> = emptyMap()) {
    private class Out {
        val bytes = ByteArrayOutputStream()
        private fun put(size: Int, fill: ByteBuffer.() -> Unit) = apply { bytes.write(ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()) }
        fun u8(v: Int) = put(1) { put(v.toByte()) }
        fun u16(v: Int) = put(2) { putShort(v.toShort()) }
        fun i32(v: Int) = put(4) { putInt(v) }
        fun f32(v: Float) = put(4) { putFloat(v) }
        fun f64(v: Double) = put(8) { putDouble(v) }
        fun zeros(n: Int) = put(n) {}
        fun add(b: ByteArray) = apply { bytes.write(b) }
        fun words(s: String) = u16(s.length).add(s.toByteArray(Charsets.UTF_16LE))
        fun flags(v: Int) = u8(4).i32(v)
        fun box(b: Box) = f64(b.left).f64(b.top).f64(b.right).f64(b.bottom)
        fun done(): ByteArray = bytes.toByteArray()
    }

    private fun out(fill: Out.() -> Unit) = Out().apply(fill).done()

    private fun block(type: Int, fields: Int, fixed: ByteArray, optional: ByteArray, flags: Int = 0): ByteArray {
        val before = 4 + 2 + 4 + 5 + 5
        return out {
            i32(before + fixed.size + optional.size).u16(type).i32(if (fields == 0) 0 else before + fixed.size)
            flags(flags).flags(fields).add(fixed).add(optional)
        }
    }

    private fun base() = block(0, 0, out { i32(2000).u16(0).zeros(45) }, ByteArray(0))

    private fun typed(text: String) = out { i32(text.length).add(text.toByteArray(Charsets.UTF_16LE)).i32(0).i32(0).zeros(17).u16(0) }

    private fun shape(at: Box, text: String?, file: Int? = null) = base() + block(6, 0, ByteArray(0), ByteArray(0)) + block(
        7, (if (text != null) 1 else 0) or (if (file != null) 32 else 0),
        out { zeros(4).box(at).f32(0f).i32(0) },
        out {
            if (text != null) typed(text).let { i32(it.size).add(it) }
            if (file != null) zeros(4).u8(2).zeros(1).i32(file)
        },
    )

    private class Sheet(val width: Int, val height: Int, val paper: Int?, val print: Pair<String, List<Box>>?, val things: List<Pair<Int, ByteArray>>)

    private val pages = ArrayList<Sheet>()

    inner class Things {
        internal val all = ArrayList<Pair<Int, ByteArray>>()

        fun ink(points: List<Pair<Double, Double>>, color: Int, size: Float, marker: Boolean = false) {
            all += 1 to base() + block(
                1, 4 or 8 or 128,
                out {
                    u16(points.size)
                    for ((x, y) in points) f64(x).f64(y)
                    for (i in points.indices) f32(0.3f + 0.5f * i / points.size)
                    for (i in points.indices) i32(8 * i)
                    zeros(2)
                },
                out { i32(color).f32(size).i32(if (marker) 1 else 0) },
            )
        }

        fun picture(file: String, at: Box) {
            all += 3 to shape(at, null, media.keys.indexOf(file)) + block(3, 0, ByteArray(0), ByteArray(0))
        }

        fun text(text: String, at: Box) {
            all += 2 to shape(at, text)
        }

        fun unknown() {
            all += 10 to ByteArray(8)
        }
    }

    /** [prints] are the places of the pages of the PDF [pdf], one after another. */
    fun page(width: Int, height: Int, paper: Int? = null, pdf: String? = null, prints: List<Box> = emptyList(), draw: Things.() -> Unit = {}) = apply {
        pages += Sheet(width, height, paper, pdf?.let { it to prints }, Things().apply(draw).all)
    }

    private fun bytes(page: Sheet): ByteArray {
        val optional = out {
            page.print?.let { (file, places) ->
                u16(places.size)
                places.forEachIndexed { i, at -> i32(media.keys.indexOf(file)).i32(i).box(at) }
            }
            page.paper?.let { i32(it) }
        }
        val before = 4 + 4 + 5 + 5 + 4 + 8 + 8 + 2 + 8 + 4
        return out {
            i32(before + optional.size).i32(before).flags(0).flags((if (page.print != null) 256 else 0) or (if (page.paper != null) 512 else 0))
            zeros(4).i32(page.width).i32(page.height).zeros(8).words("").zeros(8).i32(2000).add(optional)
            u16(1).zeros(2)
            i32(4 + 4 + 5).zeros(4).flags(0)
            i32(page.things.size)
            for ((type, thing) in page.things) u8(type).u16(0).i32(thing.size).add(thing)
            zeros(32)
        }
    }

    private fun note(): ByteArray {
        val title = shape(Box(0.0, 0.0, 1.0, 1.0), title)
        val body = shape(Box(0.0, 0.0, 1.0, 1.0), body.orEmpty())
        val before = 4 + 5 + 5 + 4 + 2 + 40 + 4 + title.size + 4 + body.size
        return out {
            i32(before).flags(0).flags(1024).i32(0).words("").zeros(40).i32(title.size).add(title).i32(body.size).add(body)
            i32(1).u16(2).i32(0).words("com.samsung.android.sdk.pen.pen.preload.FountainPen").i32(1).words("com.samsung.android.sdk.pen.pen.preload.Marker")
        }
    }

    fun writeTo(file: File) = file.apply {
        ZipOutputStream(outputStream()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
            put("note.note", note())
            put("pageIdInfo.dat", out {
                zeros(32).u16(pages.size)
                for (i in pages.indices) words("page$i").zeros(32)
            })
            pages.forEachIndexed { i, page -> put("page$i.page", bytes(page)) }
            put("media/mediaInfo.dat", out {
                u16(media.size)
                media.keys.forEachIndexed { i, name -> i32(i).words(name).zeros(74) }
                zeros(4)
            })
            for ((name, bytes) in media) put("media/$name", bytes)
        }
    }
}
