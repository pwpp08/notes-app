package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A part of a file, read from the front. The numbers are little-endian. */
internal class Part(whole: ByteBuffer) {
    private val from: ByteBuffer = whole.slice().order(ByteOrder.LITTLE_ENDIAN)
    val left get() = from.remaining()
    var at: Int
        get() = from.position()
        set(value) {
            from.position(value)
        }

    fun peek() = from.get(from.position()).toInt() and 0xFF
    fun u8() = from.get().toInt() and 0xFF
    fun u16() = from.short.toInt() and 0xFFFF
    fun i32() = from.int
    fun u32() = from.int.toLong() and 0xFFFFFFFFL
    fun i64() = from.long
    fun f32() = from.float
    fun skip(bytes: Int) {
        at += bytes
    }

    /** A length or a count: more than there is means that it was not one. */
    fun count(most: Int = left): Int = i32().also { if (it !in 0..most) throw unknownOneNote() }

    /** The next [size] bytes on their own. */
    fun part(size: Int): Part {
        if (size !in 0..left) throw unknownOneNote()
        return Part((from.duplicate() as ByteBuffer).also { it.limit(it.position() + size) }).also { skip(size) }
    }

    fun bytes(size: Int = left): ByteArray {
        if (size !in 0..left) throw unknownOneNote()
        return ByteArray(size).also { from.get(it) }
    }

    /** From the front again. */
    fun again() = apply { at = 0 }

    /** The [size] bytes at [start], wherever this one is. */
    fun cut(start: Long, size: Long): Part {
        if (start < 0 || size < 0 || start + size > from.limit()) throw unknownOneNote()
        return Part((from.duplicate() as ByteBuffer).also { it.position(start.toInt()).limit((start + size).toInt()) })
    }
}

internal fun unknownOneNote(cause: Throwable? = null) =
    ImportProblem(tr("This OneNote section is damaged or from a version that cannot be read yet. In OneNote, save it as a PDF and import that."), cause)

/** A name that is unique in every OneNote file: a GUID and a number. */
internal data class OneId(val high: Long, val low: Long, val number: Long) {
    val isNil get() = high == 0L && low == 0L && number == 0L

    companion object {
        val NIL = OneId(0, 0, 0)
    }
}

private fun Part.id(number: Long) = OneId(i64(), i64(), number)
private fun Part.wideId(): OneId = i64().let { high -> i64().let { low -> OneId(high, low, u32()) } }

/**
 * The properties of one object, by their number without the type. Words and numbers keep their
 * bytes, a reference became the objects or spaces it points at, and sets are lists of [OneProps].
 */
internal class OneProps(private val values: Map<Int, Any>) {
    private fun part(id: Int) = values[id] as? Part
    fun bytes(id: Int): Part? = part(id)?.again()
    fun float(id: Int): Float? = part(id)?.again()?.takeIf { it.left == 4 }?.f32()?.takeIf { it.isFinite() }
    fun number(id: Int): Int? = part(id)?.again()?.let { if (it.left == 4) it.i32() else if (it.left == 2) it.u16() else if (it.left == 1) it.u8() else null }
    fun yes(id: Int) = values[id] == true
    fun words(id: Int): String? = part(id)?.again()?.run { String(bytes(), Charsets.UTF_16LE).trimEnd('\u0000') }

    fun ids(id: Int): List<OneId> = (values[id] as? List<*>)?.filterIsInstance<OneId>().orEmpty()
    fun sets(id: Int): List<OneProps> = (values[id] as? List<*>)?.filterIsInstance<OneProps>().orEmpty()
}

/** One thing in a file. [kind] says what: a page, an outline, a stroke. */
internal class OneObject(val kind: Int, private val data: Part?, private val findObject: (Int, Long) -> OneId, private val findSpace: (Int, Long) -> OneId, val file: Part? = null) {
    val props: OneProps by lazy { if (data == null) OneProps(emptyMap()) else read(data.again()) }

    // [MS-ONESTORE] 2.1.1: the ids first, then the properties that use them up in order.
    private fun read(from: Part): OneProps {
        var head = from.i32()
        fun ids(find: (Int, Long) -> OneId) = List((head and 0xFFFFFF).also { if (it > from.left / 4) throw unknownOneNote() }) { find(it, from.u32()) }
        val objects = ids(findObject).iterator()
        var spaces = emptyList<OneId>().iterator()
        if (head >= 0) {
            head = from.i32()
            val more = head shr 30 and 1 == 1
            spaces = ids(findSpace).iterator()
            if (more) {
                head = from.i32()
                from.skip(4 * (head and 0xFFFFFF))
            }
        }
        return set(from, objects, spaces, 0)
    }

    private fun set(from: Part, objects: Iterator<OneId>, spaces: Iterator<OneId>, deep: Int): OneProps {
        if (deep > 8) throw unknownOneNote()
        fun take(ids: Iterator<OneId>, n: Int) = List(n) { if (ids.hasNext()) ids.next() else OneId.NIL }
        val names = List(from.u16()) { from.i32() }
        return OneProps(names.associate { name ->
            (name and 0x3FFFFFF) to when (name ushr 26 and 0x1F) {
                1 -> false
                2 -> name < 0
                3 -> from.part(1)
                4 -> from.part(2)
                5 -> from.part(4)
                6 -> from.part(8)
                7 -> from.part(from.count())
                8 -> take(objects, 1)
                9 -> take(objects, from.count(1_000_000))
                0xA -> take(spaces, 1)
                0xB -> take(spaces, from.count(1_000_000))
                0xC -> false
                0xD -> false.also { from.skip(4) }
                0x10 -> {
                    val n = from.count()
                    if (n > 0) from.skip(4)
                    List(n) { set(from, objects, spaces, deep + 1) }
                }
                0x11 -> listOf(set(from, objects, spaces, deep + 1))
                else -> throw unknownOneNote()
            }
        })
    }
}

/** Everything that belongs together, such as one page: its [root] and what that leads to. */
internal class OneSpace(val root: OneId?, private val find: (OneId) -> OneObject?) {
    operator fun get(id: OneId): OneObject? = if (id.isNil) null else find(id)
}

/** A whole section: the space with the list of pages, and the others by their names. */
internal class OneStore(val root: OneSpace, private val find: (OneId) -> OneSpace?) {
    fun space(id: OneId): OneSpace? = if (id.isNil) null else find(id)

    companion object {
        private val DESKTOP = guid("109ADD3F-911B-49F5-A5D0-1791EDC8AED8")

        private fun guid(text: String): Pair<Long, Long> = Part(ByteBuffer.wrap(guidBytes(text))).run { i64() to i64() }

        /** Reads what OneNote for Windows saves, and what OneNote on the web and the phone hand out. */
        fun read(file: ByteBuffer): OneStore {
            val from = Part(file)
            if (from.left < 1024) throw unknownOneNote()
            from.skip(32)
            val old = from.i64() to from.i64()
            val format = from.i64() to from.i64()
            return if (format == DESKTOP && old == 0L to 0L) Desktop(from).store() else Packaged(from).store()
        }

        internal val DEFAULT_ROOT = guid("4A3717F8-1C14-49E7-9526-81D942DE1741").let { OneId(it.first, it.second, 1) }
        internal val FIRST_SPACE = guid("84DEFAB9-AAA3-4A0D-A3A8-520C77AC7073").let { OneId(it.first, it.second, 2) }
    }
}

/** A GUID as Microsoft writes it: the first three numbers little-endian. */
internal fun guidBytes(text: String): ByteArray {
    val b = text.replace("-", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    for ((i, j) in listOf(0 to 3, 1 to 2, 4 to 5, 6 to 7)) b[i] = b[j].also { b[j] = b[i] }
    return b
}

/**
 * [MS-ONESTORE] 2.3 to 2.6, what OneNote for Windows writes: lists of small nodes, chained through
 * the file. Each space has revisions, and each revision says only what changed since the one before.
 */
private class Desktop(private val file: Part) {
    /** Where a node points: bytes at [start]. */
    private class Place(val start: Long, val size: Long)

    private class Node(val type: Int, val to: Place?, val body: Part)

    private class Revision(val before: OneId, val objects: HashMap<OneId, OneObject> = HashMap(), var root: OneId? = null)

    /** How many nodes of each list were really finished when the file was last closed. */
    private val finished = HashMap<Int, Int>()
    private val files = HashMap<String, Place>()

    fun store(): OneStore {
        file.at = 96
        val transactions = file.i32()
        file.at = 160
        transactions(wide(file), transactions)
        file.at = 172
        val top = nodes(wide(file))
        val spaces = HashMap<OneId, Place>()
        var first: OneId? = null
        for (node in top) when (node.type) {
            0x004 -> first = node.body.wideId()
            0x008 -> node.to?.let { spaces[node.body.wideId()] = it }
            0x090 -> node.to?.let { list -> for (n in nodes(list)) if (n.type == 0x094 && n.to != null) files[guid(n.body)] = n.to }
        }
        val read = HashMap<OneId, OneSpace?>()
        fun space(id: OneId) = read.getOrPut(id) { spaces[id]?.let(::space) }
        return OneStore(first?.let(::space) ?: throw unknownOneNote(), ::space)
    }

    private fun guid(from: Part) = from.bytes(16).joinToString("") { "%02x".format(it) }

    /** An offset in 8 bytes and a size in 4. */
    private fun wide(from: Part) = Place(from.i64(), from.u32())

    private fun cut(place: Place) = file.cut(place.start, place.size)

    private fun transactions(first: Place, count: Int) {
        var place = first
        var seen = 0
        val visited = HashSet<Long>()
        while (seen < count && place.start > 0 && place.size > 12 && visited.add(place.start)) {
            val from = cut(place)
            while (seen < count && from.left >= 12 + 8) {
                val list = from.i32()
                val nodes = from.i32()
                if (list == 1) seen++ else if (list != 0) finished[list] = nodes
            }
            from.at = place.size.toInt() - 12
            place = wide(from)
        }
    }

    private fun nodes(first: Place): List<Node> {
        val found = ArrayList<Node>()
        var place = first
        val visited = HashSet<Long>()
        var room = Int.MAX_VALUE
        while (place.start > 0 && place.size > 36 && visited.add(place.start)) {
            val from = cut(place)
            if (from.i64() != MAGIC) throw unknownOneNote()
            val list = from.i32()
            if (found.isEmpty()) room = finished[list] ?: Int.MAX_VALUE
            from.skip(4)
            val end = place.size.toInt() - 20
            while (found.size < room && end - from.at >= 4) {
                val head = from.i32()
                val type = head and 0x3FF
                if (type == 0x0FF || type == 0) break
                val size = head ushr 10 and 0x1FFF
                val body = from.part(size - 4)
                val base = head ushr 27 and 0xF
                found += Node(type, if (base == 0) null else narrow(body, head ushr 23 and 3, head ushr 25 and 3), body)
            }
            from.at = end
            place = wide(from)
        }
        return found
    }

    private fun narrow(from: Part, start: Int, size: Int): Place? {
        val at = when (start) {
            0 -> from.i64()
            1 -> from.u32().let { if (it == 0xFFFFFFFFL) -1 else it }
            2 -> from.u16().toLong() * 8
            else -> from.u32() * 8
        }
        val long = when (size) {
            0 -> from.u32()
            1 -> from.i64()
            2 -> from.u8().toLong() * 8
            else -> from.u16().toLong() * 8
        }
        return if (at < 0) null else Place(at, long)
    }

    private fun space(manifests: Place): OneSpace? {
        // Only the last list of revisions counts.
        val list = nodes(manifests).lastOrNull { it.type == 0x010 }?.to ?: return null
        val revisions = HashMap<OneId, Revision>()
        var now: Revision? = null
        var shown: OneId? = null
        var table = HashMap<Int, OneId>()
        for (node in nodes(list)) when (node.type) {
            0x01B, 0x01E, 0x01F -> {
                val id = node.body.wideId()
                val before = node.body.wideId()
                if (node.type == 0x01B) node.body.skip(8)
                val role = node.body.i32()
                node.body.skip(2)
                val context = if (node.type == 0x01F) node.body.wideId() else OneId.NIL
                now = Revision(before).also { revisions[id] = it }
                if (role == 1 && context.isNil) shown = id
                table = HashMap()
            }
            0x05C, 0x05D -> {
                val id = node.body.wideId()
                val role = node.body.i32()
                if (role == 1 && (node.type == 0x05C || node.body.wideId().isNil)) shown = id
            }
            0x021, 0x022 -> table = HashMap()
            0x024 -> table.named(node.body)
            0x059 -> {
                val id = table.find(node.body.u32())
                if (node.body.i32() == 1) now?.root = id
            }
            0x05A -> {
                val id = node.body.wideId()
                if (node.body.i32() == 1) now?.root = id
            }
            0x07C -> throw ImportProblem(tr("This OneNote section has a password. Take the password off in OneNote, then export it again."))
            0x0B0 -> node.to?.let { group(it, now ?: throw unknownOneNote()) }
            in OBJECTS -> now?.let { declared(node, table, it) }
        }
        val chain = generateSequence(revisions[shown ?: return null]) { r -> revisions[r.before].takeIf { !r.before.isNil } }.take(100_000).toList()
        return OneSpace(chain.firstNotNullOfOrNull { it.root }) { id -> chain.firstNotNullOfOrNull { it.objects[id] } }
    }

    private fun HashMap<Int, OneId>.named(from: Part) {
        val index = from.i32()
        this[index] = from.id(0)
    }

    /** A short name: a number in 8 bits and the place of its GUID in the table. */
    private fun HashMap<Int, OneId>.find(short: Long): OneId = if (short == 0L) OneId.NIL else this[(short shr 8).toInt()]?.copy(number = short and 0xFF) ?: OneId.NIL

    private fun group(list: Place, into: Revision) {
        var table = HashMap<Int, OneId>()
        for (node in nodes(list)) when (node.type) {
            0x021, 0x022 -> table = HashMap()
            0x024 -> table.named(node.body)
            in OBJECTS -> declared(node, table, into)
        }
    }

    private fun declared(node: Node, table: HashMap<Int, OneId>, into: Revision) {
        val id = table.find(node.body.u32())
        val kind = node.body.i32()
        val find = { _: Int, short: Long -> table.find(short) }
        into.objects[id] = if (node.type == 0x072 || node.type == 0x073) {
            node.body.skip(if (node.type == 0x072) 1 else 4)
            val name = String(node.body.bytes(2 * node.body.count()), Charsets.UTF_16LE).trimEnd('\u0000')
            val at = if (name.startsWith("<ifndf>{")) files[guidBytes(name.substring(8, 44)).joinToString("") { "%02x".format(it) }] else null
            // A header with the length stands before the bytes of the file.
            val inside = at?.let(::cut)?.let {
                it.at = 16
                val long = it.i64()
                it.cut(36, long)
            }
            OneObject(kind, null, find, find, inside)
        } else OneObject(kind, node.to?.let(::cut), find, find)
    }

    private companion object {
        const val MAGIC = -0x5BA9854E0A080B3CL
        val OBJECTS = setOf(0x0A4, 0x0A5, 0x0C4, 0x0C5, 0x072, 0x073, 0x02D, 0x02E)
    }
}

/**
 * [MS-ONESTORE] 2.7 and [MS-FSSHTTPB], what OneNote on the web, the phone and OneDrive hand out:
 * the same objects, packed the way they are sent to a server.
 */
private class Packaged(private val file: Part) {
    private class Thing(val objects: List<OneId>, val cells: List<Cell>, val data: Part?, val blob: OneId?)
    private class Manifest(val before: OneId, val roots: List<Pair<OneId, OneId>>, val groups: List<OneId>)

    private data class Cell(val context: OneId, val space: OneId)

    private val cells = HashMap<Cell, OneId>()
    private val revisions = HashMap<OneId, OneId>()
    private val roots = HashMap<OneId, Cell>()
    private val cellManifests = HashMap<OneId, OneId>()
    private val manifests = HashMap<OneId, Manifest>()
    private val groups = HashMap<OneId, Map<Pair<OneId, Long>, Thing>>()
    private val blobs = HashMap<OneId, Part>()

    fun store(): OneStore {
        file.at = 64
        if (file.i32() != 0) throw unknownOneNote()
        expect(PACKAGE)
        id()
        file.skip(16)
        expect(ELEMENTS)
        file.skip(1)
        while (!ends(ELEMENTS)) element()
        val read = HashMap<Cell, OneSpace?>()
        fun space(cell: Cell) = read.getOrPut(cell) { spaceOf(cell) }
        val first = roots[OneStore.FIRST_SPACE] ?: throw unknownOneNote()
        val named = cells.keys.associateBy { it.space }
        return OneStore(space(first) ?: throw unknownOneNote()) { id -> names[id]?.let(::space) ?: named[id]?.let(::space) }
    }

    // Numbers that take as few bytes as they need.

    private fun number(): Long {
        val first = file.peek()
        if (first == 0) return 0L.also { file.skip(1) }
        val bytes = Integer.numberOfTrailingZeros(first) + 1
        if (bytes == 8) return file.run {
            skip(1)
            i64()
        }
        var value = 0L
        repeat(bytes) { value = value or (file.u8().toLong() shl (8 * it)) }
        return value shr bytes
    }

    private fun id(): OneId {
        val first = file.u8()
        return when {
            first == 0 -> OneId.NIL
            first and 7 == 4 -> file.id((first shr 3).toLong())
            first and 0x3F == 32 -> (file.u8().toLong() shl 2 or (first shr 6).toLong()).let { file.id(it) }
            first and 0x7F == 64 -> (file.u16().toLong() shl 1 or (first shr 7).toLong()).let { file.id(it) }
            first == 128 -> file.u32().let { file.id(it) }
            else -> throw unknownOneNote()
        }
    }

    private fun cell() = id().let { Cell(it, id()) }
    private fun serial() {
        if (file.u8() != 0) file.skip(24)
    }

    private fun <T> many(read: () -> T): List<T> = List(number().also { if (it !in 0..file.left) throw unknownOneNote() }.toInt()) { read() }
    private fun blob() = number().let { if (it !in 0..file.left) throw unknownOneNote() else file.part(it.toInt()) }

    /** The start of something, in 2 or 4 bytes: gives what it is. */
    private fun start(): Int {
        if (file.peek() and 3 == 0) return file.u16() shr 3 and 0x3F
        if (file.peek() and 3 != 2) throw unknownOneNote()
        val head = file.i32()
        if (head ushr 17 == 0x7FFF) number()
        return head ushr 3 and 0x3FFF
    }

    private fun expect(type: Int) {
        if (start() != type) throw unknownOneNote()
    }

    private fun ends(type: Int) = (file.peek() == (type shl 2 or 1)).also { if (it) file.skip(1) }

    private fun element() {
        expect(ELEMENT)
        val id = id()
        serial()
        when (number()) {
            1L -> while (!ends(ELEMENT)) when (start()) {
                0x11 -> {
                    id()
                    serial()
                }
                0x0E -> {
                    val cell = cell()
                    cells[cell] = id()
                    serial()
                }
                0x0D -> {
                    val revision = id()
                    revisions[revision] = id()
                    serial()
                }
                else -> throw unknownOneNote()
            }
            2L -> {
                expect(0x0C)
                file.skip(16)
                while (!ends(ELEMENT)) {
                    expect(0x07)
                    val root = id()
                    roots[root] = cell()
                }
            }
            3L -> {
                expect(0x0B)
                cellManifests[id] = id()
                if (!ends(ELEMENT)) throw unknownOneNote()
            }
            4L -> {
                expect(0x1A)
                id()
                val before = id()
                val roots = ArrayList<Pair<OneId, OneId>>()
                val parts = ArrayList<OneId>()
                while (!ends(ELEMENT)) when (start()) {
                    0x0A -> roots += id() to id()
                    0x19 -> parts += id()
                    else -> throw unknownOneNote()
                }
                manifests[id] = Manifest(before, roots, parts)
            }
            5L -> groups[id] = group()
            6L -> {
                expect(0x6A)
                id()
                val size = number()
                number()
                number()
                if (size !in 0..file.left) throw unknownOneNote()
                file.skip(size.toInt())
                ends(ELEMENT)
            }
            0x0AL -> {
                expect(0x02)
                blobs[id] = blob()
                if (!ends(ELEMENT)) throw unknownOneNote()
            }
            else -> throw unknownOneNote()
        }
    }

    private fun group(): Map<Pair<OneId, Long>, Thing> {
        expect(0x1D)
        val names = ArrayList<Pair<OneId, Long>>()
        while (!ends(0x1D)) {
            val type = start()
            val id = id()
            if (type == 0x05) id() else if (type != 0x18) throw unknownOneNote()
            names += id to number()
            repeat(if (type == 0x18) 3 else 2) { number() }
        }
        var next = start()
        if (next == 0x79) {
            while (!ends(0x79)) {
                expect(0x78)
                number()
            }
            next = start()
        }
        if (next != 0x1E) throw unknownOneNote()
        val things = ArrayList<Thing>()
        while (!ends(0x1E)) {
            val type = start()
            val objects = many(::id)
            val cells = many(::cell)
            things += when (type) {
                0x16 -> Thing(objects, cells, blob(), null)
                0x1C -> Thing(objects, cells, null, id())
                0x03 -> Thing(objects, cells, null, null).also { number() }
                else -> throw unknownOneNote()
            }
        }
        if (!ends(ELEMENT)) throw unknownOneNote()
        return names.zip(things).toMap()
    }

    /** Spaces are pointed at by a cell. Its name stands for it outside of here. */
    private val names = HashMap<OneId, Cell>()

    private fun spaceOf(cell: Cell): OneSpace? {
        val manifest = cells[cell] ?: return null
        fun known(id: OneId) = revisions[id] ?: id.takeIf { it in manifests }
        var at = cellManifests[manifest]?.let(::known) ?: known(manifest)
        val chain = ArrayList<Manifest>()
        while (at != null) {
            val m = manifests[at] ?: break
            if (chain.size > 100_000) throw unknownOneNote()
            chain += m
            at = m.before.takeIf { !it.isNil }?.let(::known)
        }
        val root = chain.firstNotNullOfOrNull { m -> m.roots.firstOrNull { it.first == OneStore.DEFAULT_ROOT }?.second } ?: return null
        val parts = chain.flatMap { it.groups }.mapNotNull { groups[it] }
        val made = HashMap<OneId, OneObject?>()
        return OneSpace(root) { id -> made.getOrPut(id) { parts.firstOrNull { (id to DATA) in it }?.let { objectIn(it, id, cell) } } }
    }

    private fun objectIn(group: Map<Pair<OneId, Long>, Thing>, id: OneId, home: Cell): OneObject {
        val thing = group.getValue(id to DATA)
        val spaces = thing.cells.filter { it.space != home.space }
        for (s in spaces) names[s.space] = s
        return OneObject(
            group[id to KIND]?.data?.again()?.i32() ?: 0, thing.data,
            { i, _ -> thing.objects.getOrNull(i) ?: OneId.NIL }, { i, _ -> spaces.getOrNull(i)?.space ?: OneId.NIL },
            group[id to FILE]?.blob?.let { blobs[it] }?.again(),
        )
    }

    private companion object {
        const val PACKAGE = 0x7A
        const val ELEMENTS = 0x15
        const val ELEMENT = 0x01

        const val DATA = 1L
        const val FILE = 2L
        const val KIND = 4L
    }
}
