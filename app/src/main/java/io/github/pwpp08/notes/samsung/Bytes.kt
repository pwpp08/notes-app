package io.github.pwpp08.notes.samsung

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads the little-endian numbers and words of a Samsung Notes file, one after another. */
internal class Bytes(private val all: ByteArray) {
    private val from = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN)
    var at: Int
        get() = from.position()
        set(value) {
            from.position(value)
        }
    val left get() = from.remaining()

    fun u8() = from.get().toInt() and 0xFF
    fun u16() = from.short.toInt() and 0xFFFF
    fun i32() = from.int
    fun i64() = from.long
    fun f32() = from.float
    fun f64() = from.double

    /** A length, a count or an offset. Larger than the file means that it was not one. */
    fun count(): Int = i32().also { if (it < 0 || it > all.size) throw SamsungProblem.unknownLayout() }

    fun skip(bytes: Int) {
        at += bytes
    }

    /** On and off switches, in as many bytes as the first one says. Those past the 32nd mean nothing here. */
    fun flags(): Int {
        val size = u8()
        if (size > 8) throw SamsungProblem.unknownLayout()
        return (0 until size).fold(0) { sum, i -> if (i < 4) sum or (u8() shl (8 * i)) else sum.also { skip(1) } }
    }

    private fun wide(letters: Int): String {
        if (2 * letters > left) throw SamsungProblem.unknownLayout()
        return String(all, at, 2 * letters, Charsets.UTF_16LE).also { skip(2 * letters) }
    }

    fun words() = wide(u16())
    fun longWords() = wide(count())
    fun narrow() = u16().let { size -> if (size > left) throw SamsungProblem.unknownLayout() else String(all, at, size, Charsets.UTF_8).also { skip(size) } }

    /** The next [size] bytes on their own. */
    fun part(size: Int): Bytes {
        if (size > left) throw SamsungProblem.unknownLayout()
        return Bytes(all.copyOfRange(at, at + size)).also { skip(size) }
    }

    fun box() = Box(f64(), f64(), f64(), f64())
    fun wholeBox() = Box(i32().toDouble(), i32().toDouble(), i32().toDouble(), i32().toDouble())

    /** Blue, green, red and opacity, as Samsung writes them, turned into Android's order. */
    fun color(): Int = i32()
}

/** One block of an object: its [flags] and which optional [fields] follow at the place [optional]. */
internal class Block(private val from: Bytes, type: Int) {
    private val start = from.at
    private val end = start + from.count()
    private val optional: Int
    val flags: Int
    private var fields: Int

    init {
        if (from.u16() != type) throw SamsungProblem.unknownLayout()
        optional = from.count()
        flags = from.flags()
        fields = from.flags()
        if (optional == 0) fields = 0
    }

    /** Goes to the optional fields, which are then asked for in the order they are written. */
    fun toFields() {
        if (optional != 0) from.at = start + optional
    }

    fun has(field: Int) = fields shr field and 1 == 1

    fun close() {
        from.at = end
    }
}
