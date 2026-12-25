package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr
import java.io.IOException
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import kotlin.math.cos
import kotlin.math.sin

internal fun unknownGoodnotes(cause: Throwable? = null) =
    ImportProblem(tr("This Goodnotes file is damaged or from a version that cannot be read yet. In Goodnotes, export it as a PDF and import that."), cause)

/**
 * Reads what Goodnotes 5 and 6 export as a "Goodnotes document": a zip with one file of ink for each
 * page and one that tells what was done to the document. Goodnotes has not published the layout. This
 * follows what github.com/Taylor-Nilsen/goodnotes-codec (MIT) and others found out.
 */
internal fun readGoodnotes(zip: ZipFile): OtherNote = try {
    GoodnotesReader(zip).note()
} catch (e: BufferUnderflowException) {
    throw unknownGoodnotes(e)
} catch (e: IllegalArgumentException) {
    throw unknownGoodnotes(e)
} catch (e: IndexOutOfBoundsException) {
    throw unknownGoodnotes(e)
} catch (e: IOException) {
    throw ImportProblem(tr("That file could not be opened as a Goodnotes document."), e)
}

/** One message of a protocol buffer. A field holds a number, or bytes that may be words or another message. */
internal class Message(from: Part) {
    private val fields = HashMap<Int, MutableList<Any>>()

    init {
        while (from.left > 0) {
            val key = varint(from).toInt()
            val value: Any = when (key and 7) {
                0 -> varint(from)
                1 -> Double.fromBits(from.i64())
                2 -> piece(from)
                5 -> from.f32().toDouble()
                else -> throw unknownGoodnotes()
            }
            if (key ushr 3 == 0) throw unknownGoodnotes()
            fields.getOrPut(key ushr 3) { ArrayList(1) } += value
        }
    }

    val names: Set<Int> get() = fields.keys
    fun number(field: Int): Long = fields[field]?.lastOrNull() as? Long ?: 0
    operator fun contains(field: Int) = field in fields

    /** Zero is left out when it is written, so nothing there means zero. */
    fun real(field: Int): Double = fields[field]?.lastOrNull() as? Double ?: 0.0
    fun hasReal(field: Int) = fields[field]?.lastOrNull() is Double
    fun bytes(field: Int): Part? = (fields[field]?.lastOrNull() as? Part)?.again()
    fun words(field: Int): String? = bytes(field)?.let { String(it.bytes(), Charsets.UTF_8) }
    fun message(field: Int): Message? = bytes(field)?.let(::orNull)
    fun messages(field: Int): List<Message> = fields[field].orEmpty().mapNotNull { (it as? Part)?.again()?.let(::orNull) }

    /** Everything that can be read as words, however deep. */
    fun allWords(deep: Int = 0): List<String> = if (deep > 6) emptyList() else fields.values.flatten().filterIsInstance<Part>().flatMap { part ->
        val inside = orNull(part.again())?.allWords(deep + 1).orEmpty()
        val self = String(part.again().bytes(), Charsets.UTF_8)
        if (self.isNotEmpty() && '\uFFFD' !in self) inside + self else inside
    }

    companion object {
        fun varint(from: Part): Long {
            var value = 0L
            for (i in 0..9) {
                val b = from.u8()
                value = value or ((b and 0x7F).toLong() shl (7 * i))
                if (b < 0x80) return value
            }
            throw unknownGoodnotes()
        }

        fun piece(from: Part): Part = varint(from).let { if (it !in 0..from.left) throw unknownGoodnotes() else from.part(it.toInt()) }

        /** Bytes do not say whether they are a message. */
        fun orNull(from: Part): Message? = try {
            Message(from)
        } catch (_: BufferUnderflowException) {
            null
        } catch (_: ImportProblem) {
            null
        }

        /** Messages one after another, each with its length before it. */
        fun list(from: Part): List<Message> = buildList { while (from.left > 0) add(Message(piece(from))) }
    }
}

/** What Apple's compression writes: blocks of LZ4, each with its sizes in front, that may point back into the ones before. */
internal fun unpackApple(from: Part): ByteArray {
    var out = ByteArray(1024)
    var n = 0
    fun room(more: Int) {
        if (more < 0 || n + more > MOST_UNPACKED) throw unknownGoodnotes()
        if (n + more > out.size) out = out.copyOf(maxOf(2 * out.size, n + more))
    }
    while (true) when (from.i32()) {
        0x24347662 -> return out.copyOf(n) // bv4$
        0x2D347662 -> from.bytes(from.count()).let { // bv4-
            room(it.size)
            it.copyInto(out, n)
            n += it.size
        }
        0x31347662 -> { // bv41
            room(from.i32())
            val block = from.part(from.count())
            fun more(first: Int): Int {
                var sum = first
                if (first == 15) do {
                    val b = block.u8()
                    sum += b
                } while (b == 255)
                return sum
            }
            while (block.left > 0) {
                val token = block.u8()
                val plain = more(token shr 4)
                room(plain)
                block.bytes(plain).copyInto(out, n)
                n += plain
                if (block.left == 0) break
                val back = block.u16()
                val again = more(token and 15) + 4
                if (back == 0 || back > n) throw unknownGoodnotes()
                room(again)
                repeat(again) {
                    out[n] = out[n - back]
                    n++
                }
            }
        }
        else -> throw unknownGoodnotes()
    }
}

private const val MOST_UNPACKED = 200_000_000

/** Numbers in the order a [signature] says, the way the `tpl` library writes them: v and u are whole numbers, f is not. */
internal class Table(from: Part) {
    val signature: String

    /** Every top-level piece: a single number or all the numbers of a list, one after another. */
    val parts: List<FloatArray>

    init {
        if (from.i32() != 0x006C7074) throw unknownGoodnotes()
        from.skip(4)
        signature = buildString { while (true) append((from.u8().takeIf { it != 0 } ?: break).toChar()) }
        var at = 0
        parts = buildList {
            while (at < signature.length) {
                if (signature[at] == 'A') {
                    val end = closing(at + 1)
                    val each = signature.substring(at + 2, end).filter { it in "vuf" }
                    val count = from.count()
                    add(FloatArray(Math.multiplyExact(count, each.length)) { number(from, each[it % each.length]) })
                    at = end + 1
                } else add(floatArrayOf(number(from, signature[at++])))
            }
        }
    }

    private fun closing(open: Int): Int {
        var deep = 0
        for (i in open until signature.length) {
            if (signature[i] == '(') deep++
            if (signature[i] == ')' && --deep == 0) return i
        }
        throw unknownGoodnotes()
    }

    private fun number(from: Part, kind: Char) = when (kind) {
        'v' -> from.u16().toFloat()
        'u', 'f' -> from.f32()
        else -> throw unknownGoodnotes()
    }
}

private class GoodnotesReader(private val zip: ZipFile) {
    private var leftOut = 0
    private val files = zip.entries().asSequence().map { it.name }.toSet()
    private val names = files.filter { it.substringBeforeLast('/', "").endsWith("notes") }.associateBy { it.substringAfterLast('/').uppercase() }
    private val attached = files.filter { it.substringBeforeLast('/', "").endsWith("attachments") }.associateBy { it.substringAfterLast('/').uppercase() }

    private fun part(name: String) = zip.getEntry(name)?.let { entry ->
        if (entry.size > MOST) throw ImportProblem(tr("This Goodnotes file is too large to import."))
        Part(ByteBuffer.wrap(zip.getInputStream(entry).use { it.readBytes() }))
    }

    private fun messages(end: String): List<Message> = files.firstOrNull { it.endsWith(end) }?.let(::part)?.let { from ->
        buildList {
            // What was read before something unknown is still worth having.
            try {
                while (from.left > 0) Message.orNull(Message.piece(from))?.let(::add)
            } catch (_: ImportProblem) {
            } catch (_: BufferUnderflowException) {
            }
        }
    }.orEmpty()

    /** The sheet a page is on: a page of a PDF, as large as the document says. */
    private class Sheet(val file: String?, val page: Long, val wide: Double, val high: Double)

    private class Leaf(val id: String) {
        var sheet: String? = null
        var order: String? = null
    }

    fun note(): OtherNote {
        val events = messages("index.events.pb")
        var title = ""
        val leaves = LinkedHashMap<String, Leaf>()
        val sheets = HashMap<String, Message>()
        val gone = HashSet<String>()
        for (event in events) for (kind in event.names) {
            val body = event.message(kind) ?: continue
            when (kind) {
                30, 31 -> body.message(2)?.words(1)?.takeIf { it.isNotBlank() }?.let { title = it }
                2 -> event.words(1)?.uppercase()?.let { id ->
                    // Later ones can say only what changed.
                    if (body.message(8) != null || body.words(4) != null || id !in sheets) sheets[id] = body
                }
                54 -> body.words(2)?.uppercase()?.let { id ->
                    val leaf = leaves.getOrPut(id) { Leaf(id) }
                    body.message(3)?.words(1)?.let { leaf.sheet = it.uppercase() }
                    body.message(4)?.words(1)?.let { leaf.order = it }
                }
                163 -> event.words(1)?.uppercase()?.let { gone += it }
            }
        }
        // Zero is not written, so one page without a number says how they are counted.
        val fromZero = sheets.values.any { it.words(4)?.uppercase() in attached && 5 !in it }
        val taken = HashSet<String>()
        val pages = ArrayList<OtherPage>()
        for (leaf in leaves.values.filter { it.id !in gone }.sortedWith(compareBy(nullsLast()) { it.order })) {
            val ink = inkOf(leaf.id, events)
            if (ink != null && !taken.add(ink)) continue
            val on = leaf.sheet?.let { sheets[it] }
            val size = on?.message(8)
            pages += page(
                ink, Sheet(on?.words(4)?.uppercase()?.let { attached[it] }, (on?.number(5) ?: 0) - if (fromZero) 0 else 1, size?.real(1) ?: 0.0, size?.real(2) ?: 0.0),
            )
        }
        if (pages.isEmpty()) {
            val order = messages("index.notes.pb").mapNotNull { m -> m.words(2)?.takeIf { it in files } ?: m.words(1)?.uppercase()?.let { names[it] } }
            for (name in order.ifEmpty { names.values }.distinct()) pages += page(name, Sheet(null, 0, 0.0, 0.0))
        }
        if (pages.isEmpty()) throw unknownGoodnotes()
        return OtherNote(title, null, pages, leftOut)
    }

    /** The file with the ink of a page has a name that is one higher, or the document says which one it is. */
    private fun inkOf(page: String, events: List<Message>): String? {
        next(page)?.let { names[it] }?.let { return it }
        for (event in events) for (kind in event.names) if (kind in LINKS) {
            val said = event.message(kind)?.allWords().orEmpty().map { it.uppercase() } + event.words(1).orEmpty().uppercase()
            if (page in said) said.firstOrNull { it != page && it in names }?.let { return names[it] }
        }
        return names[page]
    }

    private fun next(id: String): String? {
        val digits = id.replace("-", "")
        if (digits.length != 32 || digits.any { it !in "0123456789ABCDEF" }) return null
        val sum = (digits.toBigInteger(16) + 1.toBigInteger()).toString(16).uppercase().padStart(32, '0')
        return if (sum.length > 32) null else listOf(0 to 8, 8 to 12, 12 to 16, 16 to 20, 20 to 32).joinToString("-") { sum.substring(it.first, it.second) }
    }

    private class Things {
        val strokes = ArrayList<OtherStroke>()
        val pictures = ArrayList<OtherPicture>()
        val texts = ArrayList<OtherText>()
    }

    private fun page(name: String?, sheet: Sheet): OtherPage {
        val on = Things()
        val known = sheet.wide > 1 && sheet.high > 1 && sheet.wide < 100_000 && sheet.high < 100_000
        val (wide, high) = if (known) sheet.wide to sheet.high else A4
        if (name != null) things(name, on, wide)
        val prints = sheet.file?.let { listOf(OtherPrint(it, maxOf(0, sheet.page).toInt(), Box(0.0, 0.0, wide, high))) }.orEmpty()
        return OtherPage(Math.round(wide).toInt(), Math.round(high).toInt(), prints = prints, strokes = on.strokes, pictures = on.pictures, texts = on.texts)
    }

    /** What is on a page, from the back to the front: first a message about a thing, then the thing. */
    private fun things(name: String, on: Things, wide: Double) {
        val from = part(name) ?: return
        while (from.left > 0) {
            val head: Message
            val thing: Message
            try {
                head = Message(Message.piece(from))
                if (from.left == 0) break
                thing = Message(Message.piece(from))
            } catch (_: BufferUnderflowException) {
                leftOut++
                return
            } catch (_: ImportProblem) {
                leftOut++
                return
            }
            // What was erased stays in the file.
            if (head.number(3) == 1L) continue
            for (kind in thing.names) try {
                val body = thing.message(kind) ?: continue
                when (kind) {
                    7 -> stroke(body)?.let { on.strokes += it }
                    1 -> picture(head, body, on)
                    21 -> box(body, on, wide)
                    // The inside of a shape. Its edge is a stroke of its own.
                    9 -> Unit
                    else -> leftOut++
                }
            } catch (_: BufferUnderflowException) {
                leftOut++
            } catch (_: IllegalArgumentException) {
                leftOut++
            } catch (_: IndexOutOfBoundsException) {
                leftOut++
            } catch (_: ArithmeticException) {
                leftOut++
            } catch (_: ImportProblem) {
                leftOut++
            }
        }
    }

    private fun colorOf(m: Message?, marker: Boolean): Int {
        if (m == null) return 0xFF000000.toInt()
        fun part(field: Int) = Math.round(m.real(field).coerceIn(0.0, 1.0) * 255).toInt()
        // A highlighter lets through what is under it.
        val solid = if (marker) part(4).takeIf { it in 1..0xE0 } ?: 0x80 else if (part(4) == 0) 0xFF else part(4)
        return solid shl 24 or (part(1) shl 16) or (part(2) shl 8) or part(3)
    }

    private class Path {
        val x = ArrayList<Float>()
        val y = ArrayList<Float>()
        val w = ArrayList<Float>()

        fun add(atX: Float, atY: Float, wide: Float) {
            x += atX
            y += atY
            w += wide
        }

        /** A bend from the last point, cut into short straight pieces. */
        fun bend(cx: Float, cy: Float, cw: Float, toX: Float, toY: Float, toW: Float) {
            val (fromX, fromY, fromW) = Triple(x.last(), y.last(), w.last())
            val long = Math.hypot((cx - fromX).toDouble(), (cy - fromY).toDouble()) + Math.hypot((toX - cx).toDouble(), (toY - cy).toDouble())
            val steps = (long / 6).toInt().coerceIn(1, 24)
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                fun mix(a: Float, b: Float, c: Float) = (1 - t) * (1 - t) * a + 2 * t * (1 - t) * b + t * t * c
                add(mix(fromX, cx, toX), mix(fromY, cy, toY), mix(fromW, cw, toW))
            }
        }
    }

    private fun stroke(body: Message): OtherStroke? {
        val table = Table(Part(ByteBuffer.wrap(unpackApple(body.bytes(2) ?: return null))))
        val marker = body.number(5) == 1L
        val path = Path()
        val lead = table.signature.indexOf("A(")
        val thick = if (lead > 1) table.parts[1][0] else 0f
        val (kinds, moves, bends) = Triple(table.parts[lead], table.parts[lead + 1], table.parts[lead + 2])
        // How many numbers each step has tells what they are.
        val starts = kinds.count { it == 0f }.let { if (it == 0) 0 else moves.size / it }
        val turns = kinds.count { it == 1f }.let { if (it == 0) 0 else bends.size / it }
        var (move, bend) = 0 to 0
        var width: (FloatArray, Int) -> Float = { _, _ -> thick * EVEN }
        // A width for each point is half of it. The pencil has how hard it was pressed as the last of five.
        if (starts == 3) width = { all, at -> 2 * all[at + 2] }
        if (starts == 5) width = { all, at -> thick * EVEN * (0.3f + 0.7f * all[at + 4].coerceIn(0f, 1f)) }
        if (starts !in listOf(2, 3, 5)) throw unknownGoodnotes()
        for (kind in kinds) if (kind == 0f) {
            // Two pieces of one stroke are only seen when shapes are cut. The way between them is not worth a line.
            if (path.x.isNotEmpty()) break
            path.add(moves[move], moves[move + 1], width(moves, move))
            move += starts
        } else if (kind == 1f) {
            val size = starts
            val at = bend + if (starts == 5) turns - 10 else 0
            if (path.x.isEmpty() || turns < 2 * size) throw unknownGoodnotes()
            path.bend(bends[at], bends[at + 1], width(bends, at), bends[at + size], bends[at + size + 1], width(bends, at + size))
            bend += turns
        }
        val moved = body.message(6)
        val (dx, dy) = (moved?.real(1)?.toFloat() ?: 0f) to (moved?.real(2)?.toFloat() ?: 0f)
        val color = colorOf(body.message(4), marker)
        return OtherStroke.of(FloatArray(path.x.size) { path.x[it] + dx }, FloatArray(path.y.size) { path.y[it] + dy }, path.w.toFloatArray(), color, marker)
    }

    private fun picture(head: Message, body: Message, on: Things) {
        val file = listOfNotNull(body.words(4), head.words(7), head.words(4)).firstNotNullOfOrNull { attached[it.uppercase()] }
        val place = body.message(3)
        val (middle, size) = place?.message(1) to place?.message(2)
        if (file == null || middle == null || size == null) {
            leftOut++
            return
        }
        val (w, h) = size.real(1) to size.real(2)
        val (x, y) = middle.real(1) to middle.real(2)
        on.pictures += OtherPicture(file, Box(x - w / 2, y - h / 2, x + w / 2, y + h / 2), Math.toDegrees(place!!.real(3)).toFloat())
    }

    /** A text box or a drawn shape, which can have words in it too. */
    private fun box(body: Message, on: Things, page: Double) {
        val place = body.message(20)
        val at = place?.message(1) ?: Message(Part(ByteBuffer.allocate(0)))
        val words = body.message(32)
        val measured = words?.message(2)
        val fixed = body.message(21)?.message(2)
        val scale = place?.takeIf { it.hasReal(3) }?.real(3)?.takeIf { it in 0.01..100.0 } ?: 1.0
        val (w, h) = ((fixed ?: measured)?.real(1) ?: 0.0) * scale to ((fixed ?: measured)?.real(2) ?: 0.0) * scale
        if (!w.isFinite() || !h.isFinite() || w <= 0 || h <= 0) throw unknownGoodnotes()
        val (x, y) = at.real(1) to at.real(2)
        if (31 in body) edge(body, x, y, w, h)?.let { on.strokes += it }
        val said = words?.message(1)?.bytes(2)?.let(::typed).orEmpty()
        if (said.isNotBlank()) {
            // Letters are not measured in the file in a way that is known, so the size follows from the room they take.
            val rows = said.trimEnd().lines().size
            val tall = ((measured?.real(2) ?: h) * scale / rows / 1.25).coerceIn(page * 0.012, page * 0.06)
            on.texts += OtherText(said.trimEnd(), (tall / page).toFloat(), Box(x, y, x + w, y + h))
        }
    }

    private fun typed(from: Part): String {
        val packed = from.left > 4 && from.i32().let { it == 0x31347662 || it == 0x2D347662 }
        val text = Message(if (packed) Part(ByteBuffer.wrap(unpackApple(from.again()))) else from.again())
        // The words are in pieces, each with how it looks.
        return text.names.sorted().map { field -> text.messages(field).filter { 1 in it }.mapNotNull { it.words(1) }.joinToString("") }.maxByOrNull { it.length }.orEmpty()
    }

    private fun edge(body: Message, x: Double, y: Double, w: Double, h: Double): OtherStroke? {
        val shape = body.message(22) ?: return null
        val line = body.message(31) ?: return null
        val corners = when {
            3 in shape -> shape.message(3)!!.messages(1).map { x + it.real(1) * w to y + it.real(2) * h }
            2 in shape -> List(49) { Math.toRadians(it * 7.5) }.map { x + w / 2 * (1 + cos(it)) to y + h / 2 * (1 + sin(it)) }
            else -> listOf(x to y, x + w to y, x + w to y + h, x to y + h)
        }
        if (corners.size < 2) return null
        val all = if (2 in shape) corners else corners + corners.first()
        val inside = line.names.sorted().mapNotNull { line.message(it) }
        val color = inside.firstOrNull { m -> m.names.all { it in 1..4 && m.hasReal(it) } }
        val thick = line.names.sorted().firstOrNull { line.hasReal(it) }?.let { line.real(it) }?.takeIf { it in 0.1..100.0 } ?: 2.0
        val solid = colorOf(color, false)
        // No line at all is written as one that cannot be seen.
        if (color != null && !color.hasReal(4)) return null
        return OtherStroke.of(
            FloatArray(all.size) { all[it].first.toFloat() }, FloatArray(all.size) { all[it].second.toFloat() }, FloatArray(all.size) { thick.toFloat() }, solid, false,
        )
    }

    private companion object {
        const val MOST = 200_000_000L

        /** How thick ink without pressure is drawn, for one that is as thick as 1 in the file: half a point, and a point is 11/6. */
        const val EVEN = 11f / 12

        /** The size of an A4 page in the measure of most documents. */
        val A4 = 1091.0 to 1543.0
        val LINKS = setOf(10, 102, 104, 105)
    }
}
