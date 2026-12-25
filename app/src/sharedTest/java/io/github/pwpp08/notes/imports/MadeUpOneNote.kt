package io.github.pwpp08.notes.imports

/**
 * A OneNote section for tests, laid out like those of OneNote for Windows: a header, then lists of
 * small nodes that point at each other. The reader was tried on files of real versions of OneNote too,
 * but those have names of people in them, so they cannot be kept here.
 */
class MadeUpOneNote {
    /** One object: what it is, its numbers and words, and the objects it leads to. */
    class Thing(val kind: Int, val values: Map<Int, ByteArray> = emptyMap(), val to: Map<Int, List<Int>> = emptyMap(), val spaces: Map<Int, List<Int>> = emptyMap(), val file: ByteArray? = null)

    private val out = Little()
    private val space = guidBytes("11111111-2222-3333-4444-555555555555")

    private fun id(number: Int) = Little().add(space).i32(number).done()
    private fun put(bytes: ByteArray) = (out.size to bytes.size).also { out.add(bytes) }

    private fun node(type: Int, body: ByteArray = ByteArray(0), at: Pair<Int, Int>? = null, list: Boolean = false): ByteArray {
        val place = at?.let { Little().i32(it.first).i32(it.second).done() } ?: ByteArray(0)
        val head = type or (4 + place.size + body.size shl 10) or (1 shl 23) or ((if (at == null) 0 else if (list) 2 else 1) shl 27)
        return Little().i32(head).add(place).add(body).done()
    }

    private var lists = 16

    /** A list in one piece, with nothing after it. */
    private fun nodes(vararg all: ByteArray): Pair<Int, Int> {
        val body = Little().i64(-0x5BA9854E0A080B3CL).i32(lists++).i32(0)
        for (n in all) body.add(n)
        return put(body.add(node(0x0FF)).i64(-1).i32(0).i64(-0x743DEA3C7DCC45B5L).done())
    }

    private fun data(thing: Thing): ByteArray {
        val all = thing.to.values.flatten()
        val spaces = thing.spaces.values.flatten()
        val body = Little().i32(all.size or if (spaces.isEmpty()) Int.MIN_VALUE else 0)
        // A short name is a number and the place of its GUID in the table, which is always the first here.
        for (o in all) body.i32(o)
        if (spaces.isNotEmpty()) body.i32(spaces.size or Int.MIN_VALUE).also { for (s in spaces) body.i32(s) }
        body.u16(thing.values.size + thing.to.size + thing.spaces.size)
        for ((name, bytes) in thing.values) body.i32(name or ((if (bytes.size == 4) 5 else 7) shl 26))
        for (name in thing.to.keys) body.i32(name or (9 shl 26))
        for (name in thing.spaces.keys) body.i32(name or (0xB shl 26))
        for (bytes in thing.values.values) (if (bytes.size == 4) body else body.i32(bytes.size)).add(bytes)
        for (ids in thing.to.values + thing.spaces.values) body.i32(ids.size)
        return body.done()
    }

    private val kept = ArrayList<ByteArray>()

    /** A space with one revision of [things], of which the first is the root. */
    private fun space(number: Int, things: Map<Int, Thing>): ByteArray {
        val declared = things.map { (id, thing) ->
            if (thing.file != null) {
                val file = "66666666-7777-8888-9999-%012X".format(kept.size)
                val name = "<ifndf>{$file}"
                val at = put(Little().add(ByteArray(16)).i64(thing.file.size.toLong()).add(ByteArray(12)).add(thing.file).add(ByteArray(16)).done())
                kept += node(0x094, guidBytes(file), at)
                node(0x072, Little().i32(id).i32(thing.kind).u8(1).i32(name.length).add(name.toByteArray(Charsets.UTF_16LE)).i32(0).done())
            } else node(0x0A4, Little().i32(id).i32(thing.kind).u8(0).u8(1).done(), put(data(thing)))
        }
        val table = arrayOf(node(0x022), node(0x024, Little().i32(0).add(space).done()), node(0x028))
        val group = nodes(node(0x0B4, id(900)), *table, *declared.toTypedArray(), node(0x0B8))
        val revision = nodes(
            node(0x014, id(number) + Little().i32(0).done()), node(0x01E, id(800) + ByteArray(20) + Little().i32(1).u16(0).done()),
            node(0x0B0, id(900), group, list = true), node(0x05A, id(things.keys.first()) + Little().i32(1).done()), node(0x01C),
        )
        return node(0x008, id(number), nodes(node(0x00C, id(number)), node(0x010, at = revision, list = true)), list = true)
    }

    /** [pages] by the number of their space, from 2 on. */
    fun write(pages: Map<Int, Map<Int, Thing>>): ByteArray {
        out.add(ByteArray(1024))
        val section = mapOf(1 to Thing(0x00060007, to = mapOf(0x1C20 to listOf(2))), 2 to Thing(0x00060008, spaces = mapOf(0x1D63 to pages.keys.toList())))
        val spaces = listOf(space(1, section)) + pages.map { (n, things) -> space(n, things) }
        val top = nodes(node(0x004, id(1)), *spaces.toTypedArray(), node(0x090, at = nodes(*kept.toTypedArray()), list = true))
        val all = out.done()
        val head = Little().add(guidBytes("7B5C52E4-D88C-4DA7-AEB1-5378D02996D3")).add(ByteArray(32)).add(guidBytes("109ADD3F-911B-49F5-A5D0-1791EDC8AED8")).done()
        head.copyInto(all)
        Little().i64(top.first.toLong()).i32(top.second).done().copyInto(all, 172)
        return all
    }

    companion object {
        fun float(v: Float) = Little().f32(v).done()
        fun words(v: String) = v.toByteArray(Charsets.UTF_16LE) + ByteArray(2)

        /** Ink through [points] in hundredths of a millimeter: every number is the step from the one before. */
        fun path(points: List<Pair<Int, Int>>): ByteArray = Little().apply {
            fun put(value: Int) {
                var left = if (value < 0) (-value shl 1) or 1 else value shl 1
                while (left > 127) u8(left and 0x7F or 0x80).also { left = left shr 7 }
                u8(left)
            }
            put(2 * points.size)
            for (side in listOf(points.map { it.first }, points.map { it.second })) side.forEachIndexed { i, v -> put(if (i == 0) v else v - side[i - 1]) }
        }.done()

        val sides = guidBytes("598A6A8F-52C0-4BA0-93AF-AF357411A561") + ByteArray(16) + guidBytes("B53F9F75-04E0-4498-A7EE-C30DBB5A9011") + ByteArray(16)

        /** A page with a line of text, ink and a picture. */
        fun page(words: String, ink: List<Pair<Int, Int>>, picture: ByteArray) = linkedMapOf(
            1 to Thing(0x00060037, to = mapOf(0x1C1F to listOf(2))),
            2 to Thing(0x0006000B, to = mapOf(0x1C20 to listOf(3, 6, 10))),
            3 to Thing(0x0006000C, mapOf(0x1C14 to float(1f), 0x1C15 to float(2f)), mapOf(0x1C20 to listOf(4))),
            4 to Thing(0x0006000D, to = mapOf(0x1C1F to listOf(5))),
            5 to Thing(0x0006000E, mapOf(0x1C22 to words(words))),
            6 to Thing(0x00060014, mapOf(0x1C14 to float(2f), 0x1C15 to float(4f)), mapOf(0x3415 to listOf(7))),
            7 to Thing(0x0002003B, to = mapOf(0x3416 to listOf(8))),
            8 to Thing(0x00020047, mapOf(0x340B to path(ink)), mapOf(0x3409 to listOf(9))),
            // Windows writes blue first.
            9 to Thing(0x00120048, mapOf(0x340A to sides, 0x340D to float(127f), 0x340F to Little().i32(0x0000FF).done())),
            10 to Thing(0x00060011, mapOf(0x1C14 to float(3f), 0x1C15 to float(8f), 0x34CD to float(4f), 0x34CE to float(2f)), mapOf(0x1C3F to listOf(11))),
            11 to Thing(0x00080039, file = picture),
        )
    }
}
