package io.github.pwpp08.notes.imports

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Notability notes for tests, written the way the reader understands them. No real one was at hand. */
object MadeUpNotability {
    private class Uid(val at: Int)

    /** Apple's binary property list of maps, lists, words, numbers and bytes. */
    private fun plist(root: Any): ByteArray {
        val objects = ArrayList<Any>()
        val inside = ArrayList<List<Int>>()
        fun put(value: Any): Int {
            val at = objects.size
            objects += value
            inside += emptyList<Int>()
            inside[at] = when (value) {
                is Map<*, *> -> value.keys.map { put(it!!) } + value.values.map { put(it!!) }
                is List<*> -> value.map { put(it!!) }
                else -> emptyList()
            }
            return at
        }
        put(root)
        val out = ByteArrayOutputStream()
        out.write("bplist00".toByteArray())
        fun big(value: Long, size: Int) = ByteBuffer.allocate(8).putLong(value).array().let { out.write(it, 8 - size, size) }
        fun head(kind: Int, size: Int) {
            if (size < 15) out.write(kind shl 4 or size) else {
                out.write(kind shl 4 or 15)
                out.write(0x12)
                big(size.toLong(), 4)
            }
        }
        val places = objects.mapIndexed { i, value ->
            out.size().also {
                when (value) {
                    is Map<*, *> -> head(0xD, value.size)
                    is List<*> -> head(0xA, value.size)
                    is String -> if (value.all { it.code < 128 }) head(5, value.length).also { out.write(value.toByteArray()) } else head(6, value.length).also { out.write(value.toByteArray(Charsets.UTF_16BE)) }
                    is ByteArray -> head(4, value.size).also { out.write(value) }
                    is Double -> out.write(0x23).also { big(value.toBits(), 8) }
                    is Int -> out.write(0x13).also { big(value.toLong(), 8) }
                    is Uid -> out.write(0x83).also { big(value.at.toLong(), 4) }
                    else -> throw IllegalArgumentException("$value")
                }
                for (o in inside[i]) big(o.toLong(), 3)
            }
        }
        val table = out.size()
        for (at in places) big(at.toLong(), 4)
        out.write(byteArrayOf(0, 0, 0, 0, 0, 0, 4, 3))
        big(objects.size.toLong(), 8)
        big(0, 8)
        big(table.toLong(), 8)
        return out.toByteArray()
    }

    /** As Apple's archiver does it: every object once in one list, and its number where it is used. */
    fun archive(root: Map<String, Any>): ByteArray {
        val all = arrayListOf<Any>("\$null")
        fun put(value: Any): Any = when (value) {
            is Map<*, *> -> {
                val at = all.size
                all += ""
                all[at] = value.entries.associate { it.key!! to put(it.value!!) }
                Uid(at)
            }
            is List<*> -> put(mapOf("NS.objects" to Raw(value.map { put(it!!) })))
            is Raw -> value.list
            is String, is ByteArray -> Uid(all.size).also { all += value }
            else -> value
        }
        val top = put(root)
        return plist(mapOf("\$objects" to all, "\$top" to mapOf("root" to top)))
    }

    private class Raw(val list: List<Any>)

    /** Points of curves that go straight from one to the next. */
    fun curves(points: List<Pair<Double, Double>>) = points.take(1) + points.zipWithNext().flatMap { (a, b) ->
        fun part(t: Double) = a.first + (b.first - a.first) * t to a.second + (b.second - a.second) * t
        listOf(part(1 / 3.0), part(2 / 3.0), b)
    }

    class Ink(val points: List<Pair<Double, Double>>, val width: Float, val color: Int, val marker: Boolean = false)

    fun session(ink: List<Ink>, layout: List<Map<String, Any>>, media: List<Map<String, Any>>, words: String): ByteArray {
        val curves = ink.map { curves(it.points) }
        fun bytes(fill: Little.() -> Unit) = Little().apply(fill).done()
        val hand = mapOf(
            "curvesnumpoints" to bytes { curves.forEach { i32(it.size) } }, "curvespoints" to bytes { curves.flatten().forEach { f32(it.first).f32(it.second) } },
            "curveswidth" to bytes { ink.forEach { f32(it.width) } }, "curvescolors" to bytes { ink.forEach { u8(it.color shr 16).u8(it.color shr 8).u8(it.color).u8(it.color ushr 24) } },
            "curvesfractionalwidths" to bytes { ink.forEach { i -> i.points.indices.forEach { f32(1 + 0.5 * (it % 2)) } } }, "curvesstyles" to bytes { ink.forEach { u8(if (it.marker) 4 else 3) } },
        )
        return archive(
            mapOf(
                "richText" to mapOf(
                    "reflowState" to mapOf("pageWidthInDocumentCoordsKey" to 576.0), "Handwriting Overlay" to mapOf("SpatialHash" to hand),
                    "pageLayoutArray" to layout, "mediaObjects" to media, "attributedString" to mapOf("stringKey" to words),
                ),
            ),
        )
    }

    /** Tables of numbers with the place of each value in front, as FlatBuffers has them. Everything stands after what points at it. */
    private class Flat {
        private var bytes = ByteArray(1 shl 16)
        private var size = 4
        private val all get() = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        private fun room(n: Int) = size.also { size += n }

        /** A table of values: bytes stand in it, and what is far away gets an offset of four bytes. */
        fun table(slots: Map<Int, Any>): Int {
            val index = room(4 + 2 * (slots.keys.max() + 1))
            val at = room(4)
            all.putInt(at, at - index).putShort(index, (at - index).toShort())
            val far = ArrayList<Pair<Int, Any>>()
            for ((slot, value) in slots) {
                all.putShort(index + 4 + 2 * slot, (size - at).toShort())
                if (value is ByteArray) value.copyInto(bytes, room(value.size)) else far += room(4) to value
            }
            for ((place, value) in far) all.putInt(place, write(value) - place)
            return at
        }

        @Suppress("UNCHECKED_CAST")
        private fun write(value: Any): Int = when (value) {
            is Map<*, *> -> table(value as Map<Int, Any>)
            is List<*> -> room(4 + 4 * value.size).also { at ->
                all.putInt(at, value.size)
                value.forEachIndexed { i, one -> (at + 4 + 4 * i).let { all.putInt(it, write(one!!) - it) } }
            }
            is Blob -> room(4 + value.bytes.size).also { at -> all.putInt(at, value.count).let { _ -> value.bytes.copyInto(bytes, at + 4) } }
            else -> throw IllegalArgumentException("$value")
        }

        fun done(root: Int) = bytes.copyOf(size).also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(0, root) }
    }

    private class Blob(val count: Int, val bytes: ByteArray)

    private fun event(number: Int, type: Int, payload: Map<Int, Any>) = mapOf(0 to Little().i32(0).i32(number).done(), 4 to byteArrayOf(type.toByte()), 5 to payload)

    /** [cut] is the place where the eraser went through. */
    fun stroke(number: Int, page: Int, points: List<Pair<Double, Double>>, marker: Boolean = false, cut: Int? = null): Map<Int, Any> {
        val (x, y) = points.first()
        val path = Little().u8(1).u16(points.size).u8(3).i64(0)
        fun node() = path.u16(0x3C00).u16(0x3C00).u8(0xFF).u8(0)
        node()
        for ((i, step) in points.zipWithNext().withIndex()) {
            val (a, b) = step
            path.u8(if (i == cut) 3 else 0)
            if (i != cut) for (t in listOf(1 / 3.0, 2 / 3.0)) path.f32(a.first + (b.first - a.first) * t - x).f32(a.second + (b.second - a.second) * t - y)
            path.f32(b.first - x).f32(b.second - y)
            node()
        }
        val payload = mapOf(
            0 to Little().i32(page).i32(1).i32(0).done(), 1 to Little().f32(x).f32(y).done(), 4 to byteArrayOf(if (marker) 2 else 0), 7 to byteArrayOf(0, 0, -1, -1),
            8 to Little().f32(4f).done(), 9 to Blob(path.size, path.done()),
        )
        return event(number, 15, payload)
    }

    fun about(title: String) = event(1, 1, mapOf(0 to mapOf(0 to Blob(title.length, title.toByteArray())), 1 to mapOf(0 to mapOf(3 to Little().f32(600f).f32(800f).done()))))
    fun erase(number: Int, erased: Int) = event(number, 25, mapOf(1 to Blob(1, Little().i32(0).i32(erased).done())))
    fun bundle(vararg events: Map<Int, Any>): ByteArray = Flat().let { it.done(it.table(mapOf(6 to events.toList()))) }
}
