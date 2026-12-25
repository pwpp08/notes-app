package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr
import java.nio.ByteBuffer

private fun unknownNotability() = ImportProblem(UNKNOWN_NOTABILITY)
internal val UNKNOWN_NOTABILITY get() = tr("This Notability note is damaged or from a version that cannot be read yet. In Notability, export it as a PDF and import that.")

/**
 * What an app on an iPad saved with Apple's NSKeyedArchiver: a binary property list where every
 * object stands once in a list, and others say its number. Gives plain maps, lists, words and
 * numbers, looked up as they are asked for, because objects can point at each other in circles.
 */
internal class Archive(from: ByteArray) {
    private class Number(val at: Int)

    private val all = ByteBuffer.wrap(from)
    private val wide: Int
    private val places: IntArray
    private val objects: List<Any?>
    private val top: Any?

    init {
        if (from.size < 40 || String(from, 0, 6, Charsets.US_ASCII) != "bplist") throw unknownNotability()
        val end = from.size - 32
        val step = from[end + 6].toInt()
        wide = from[end + 7].toInt()
        val count = all.getLong(end + 8)
        val root = all.getLong(end + 16)
        val table = all.getLong(end + 24)
        if (step !in 1..8 || wide !in 1..8 || count !in 1..from.size || root !in 0 until count || table < 0 || table + count * step > end) throw unknownNotability()
        places = IntArray(count.toInt()) { whole(table.toInt() + it * step, step).also { at -> if (at !in 0 until end) throw unknownNotability() }.toInt() }
        val whole = read(root.toInt(), 0) as? Map<*, *> ?: throw unknownNotability()
        val kept = whole["\$objects"] as? List<*>
        // Not every property list was made by an archiver.
        objects = kept ?: listOf(whole)
        top = if (kept == null) whole else whole["\$top"]
    }

    private fun whole(at: Int, size: Int) = (0 until size).fold(0L) { sum, i -> sum shl 8 or (all.get(at + i).toLong() and 0xFF) }

    private fun read(index: Int, deep: Int): Any? {
        if (deep > 60) throw unknownNotability()
        var at = places.getOrElse(index) { throw unknownNotability() }
        val mark = all.get(at++).toInt() and 0xFF
        val low = mark and 15
        fun size(): Int {
            if (low != 15) return low
            val bytes = 1 shl (all.get(at++).toInt() and 15)
            val size = whole(at, bytes)
            at += bytes
            if (size !in 0..all.capacity()) throw unknownNotability()
            return size.toInt()
        }
        return when (mark shr 4) {
            0 -> if (low == 9) true else if (low == 8) false else null
            1 -> whole(at + maxOf(0, (1 shl low) - 8), minOf(8, 1 shl low))
            2 -> if (low == 2) all.getFloat(at).toDouble() else all.getDouble(at)
            3 -> all.getDouble(at)
            4 -> size().let { n -> ByteArray(n) { all.get(at + it) } }
            5 -> size().let { n -> String(ByteArray(n) { all.get(at + it) }, Charsets.US_ASCII) }
            6 -> size().let { n -> String(CharArray(n) { all.getChar(at + 2 * it) }) }
            8 -> Number(whole(at, low + 1).toInt())
            0xA, 0xC -> size().let { n -> List(n) { read(whole(at + it * wide, wide).toInt(), deep + 1) } }
            0xD -> size().let { n -> (0 until n).associate { read(whole(at + it * wide, wide).toInt(), deep + 1) to read(whole(at + (n + it) * wide, wide).toInt(), deep + 1) } }
            else -> throw unknownNotability()
        }
    }

    private fun known(value: Any?): Any? = when (value) {
        is Number -> known(objects.getOrNull(value.at)).takeUnless { it == "\$null" }
        else -> value
    }

    /** One object of the app, by the names it gave to what is in it. */
    inner class Thing(private val fields: Map<*, *>) {
        val names: List<String> get() = if ("NS.keys" in fields) list(fields["NS.keys"]).map { it.toString() } else fields.keys.filterIsInstance<String>().filter { !it.startsWith("$") }

        operator fun get(name: String): Any? {
            if ("NS.keys" in fields && name !in fields) {
                val at = list(fields["NS.keys"]).indexOf(name)
                return if (at < 0) null else list(fields["NS.objects"]).getOrNull(at)
            }
            return open(fields[name])
        }

        fun thing(name: String) = this[name] as? Thing
        fun words(name: String) = this[name] as? String
        fun real(name: String) = (this[name] as? kotlin.Number)?.toDouble()
        fun bytes(name: String) = this[name] as? ByteArray
        fun things(name: String): List<Thing> = (this[name] as? List<*>)?.filterIsInstance<Thing>().orEmpty()

        /** The kind of object. */
        val kind: String get() = ((known(fields["\$class"]) as? Map<*, *>)?.get("\$classname") as? String).orEmpty()

        /** Every word in it and in what it holds. */
        fun allWords(deep: Int = 4): List<String> = if (deep == 0) emptyList() else names.flatMap { inside(this[it], deep) }
        private fun inside(value: Any?, deep: Int): List<String> = when (value) {
            is String -> listOf(value)
            is Thing -> value.allWords(deep - 1)
            is List<*> -> value.take(1000).flatMap { inside(it, deep - 1) }
            else -> emptyList()
        }
    }

    private fun list(value: Any?): List<Any?> = (known(value) as? List<*>).orEmpty().map(::open)

    /** Words, numbers, bytes and lists as they are, and everything else as a [Thing]. */
    private fun open(value: Any?): Any? = when (val it = known(value)) {
        is List<*> -> it.map(::open)
        is Map<*, *> -> when {
            "NS.string" in it -> open(it["NS.string"])
            "NS.data" in it -> open(it["NS.data"])
            "NS.keys" !in it && "NS.objects" in it -> list(it["NS.objects"])
            else -> Thing(it)
        }
        else -> it
    }

    val root: Thing get() = (open(top) as? Thing ?: throw unknownNotability()).let { it.thing("root") ?: it }
}
