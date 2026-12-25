package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** A note, and the pictures and PDFs in it by the names it uses for them. */
internal class ReadNote(val note: OtherNote, val open: (String) -> InputStream?)

/**
 * Reads one section of a OneNote notebook, a `.one` file. Its pages follow each other in one
 * document. Microsoft describes the file in [MS-ONESTORE] and [MS-ONE]; the numbers of ink are not
 * in there and come from github.com/msiemens/onenote.rs. No code was taken from it.
 */
internal fun readOneNote(file: File): ReadNote = try {
    // Mapped rather than read, because a section with recordings can be larger than the memory for it.
    val all = RandomAccessFile(file, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
    readOneNote(all)
} catch (e: IOException) {
    throw ImportProblem(tr("That file could not be opened as a OneNote section."), e)
}

internal fun readOneNote(all: ByteBuffer): ReadNote = try {
    OneNoteReader(OneStore.read(all)).read()
} catch (e: BufferUnderflowException) {
    throw unknownOneNote(e)
} catch (e: IllegalArgumentException) {
    throw unknownOneNote(e)
} catch (e: IndexOutOfBoundsException) {
    throw unknownOneNote(e)
}

private class OneNoteReader(private val store: OneStore) {
    private val pictures = HashMap<String, Part>()
    private var leftOut = 0

    fun read(): ReadNote {
        val root = store.root
        val section = root.root?.let { root[it] } ?: throw unknownOneNote()
        val pages = ArrayList<OtherPage>()
        for (series in section.props.ids(CHILDREN)) for (id in root[series]?.props?.ids(PAGES).orEmpty()) attempt {
            store.space(id)?.let { space -> page(space)?.let { pages += it } }
        }
        if (pages.isEmpty()) throw ImportProblem(tr("There are no pages in that OneNote section."))
        return ReadNote(OtherNote("", null, pages, leftOut)) { name -> pictures[name]?.let { ByteArrayInputStream(it.again().bytes()) } }
    }

    /** One thing that cannot be read is no reason to do without the others. */
    private inline fun attempt(read: () -> Unit) = try {
        read()
    } catch (_: BufferUnderflowException) {
        leftOut++
    } catch (_: IllegalArgumentException) {
        leftOut++
    } catch (_: IndexOutOfBoundsException) {
        leftOut++
    } catch (_: ImportProblem) {
        leftOut++
    }

    /** What is on a page, in half inches, OneNote's own measure. A page has no edges, so they are found last. */
    private class Things {
        val strokes = ArrayList<Line>()
        val pictures = ArrayList<OtherPicture>()
        val texts = ArrayList<OtherText>()
    }

    private class Line(val x: FloatArray, val y: FloatArray, val pressure: FloatArray?, val color: Int, val size: Float, val marker: Boolean) {
        fun moved(byX: Float, byY: Float) = Line(FloatArray(x.size) { x[it] + byX }, FloatArray(y.size) { y[it] + byY }, pressure, color, size, marker)
    }

    private fun page(space: OneSpace): OtherPage? {
        val manifest = space.root?.let { space[it] } ?: return null
        val page = (if (manifest.kind == PAGE) manifest else manifest.props.ids(CONTENT).firstNotNullOfOrNull { space[it] }) ?: return null
        val on = Things()
        for (id in page.props.ids(TITLE) + page.props.ids(CHILDREN)) attempt { placed(space, space[id], on, 0f, 0f) }
        val all = on.strokes.flatMap { s -> listOf(s.x.min() to s.y.min(), s.x.max() to s.y.max()) } +
            on.pictures.flatMap { listOf(it.at.left.toFloat() to it.at.top.toFloat(), it.at.right.toFloat() to it.at.bottom.toFloat()) } +
            on.texts.flatMap { listOf(it.at.left.toFloat() to it.at.top.toFloat(), it.at.right.toFloat() to it.at.bottom.toFloat()) }
        if (all.isEmpty()) return null
        // Ink can go above and to the left of where a page begins.
        val left = minOf(0f, all.minOf { it.first } - EDGE)
        val top = minOf(0f, all.minOf { it.second } - EDGE)
        val wide = maxOf(PAGE_WIDE, all.maxOf { it.first } + EDGE - left).coerceAtMost(MOST)
        val high = maxOf(wide * 1.414f, all.maxOf { it.second } + EDGE - top).coerceAtMost(MOST)
        fun Box.here() = Box((this.left - left) * FINE, (this.top - top) * FINE, (right - left) * FINE, (bottom - top) * FINE)
        return OtherPage(
            (wide * FINE).toInt(), (high * FINE).toInt(),
            strokes = on.strokes.map { s ->
                OtherStroke(
                    FloatArray(s.x.size) { (s.x[it] - left) * FINE }, FloatArray(s.y.size) { (s.y[it] - top) * FINE }, s.pressure,
                    LongArray(s.x.size) { 8L * it }, s.color, s.size * FINE, s.marker,
                )
            },
            pictures = on.pictures.map { OtherPicture(it.file, it.at.here()) },
            // Kept as a share of the page, so that it stays as large beside the ink.
            texts = on.texts.map { OtherText(it.text, (it.size ?: USUAL) / wide, it.at.here()) },
        )
    }

    /** Something that has its own place on the page. */
    private fun placed(space: OneSpace, thing: OneObject?, on: Things, fromX: Float, fromY: Float) {
        val props = thing?.props ?: return
        val x = fromX + (props.float(ACROSS) ?: 0f)
        val y = fromY + (props.float(DOWN) ?: 0f)
        when (thing.kind) {
            INK -> ink(space, thing, on, x, y, 0)
            IMAGE -> picture(space, thing, on, x, y)
            TITLES -> {
                var down = y
                for (id in props.ids(CHILDREN)) down = outline(space, space[id] ?: continue, on, x, down)
            }
            OUTLINE -> outline(space, thing, on, x, y)
            else -> leftOut++
        }
    }

    /** Typed words and what stands between them, from the top down. Gives back where it ended. */
    private fun outline(space: OneSpace, outline: OneObject, on: Things, x: Float, y: Float): Float {
        val flow = Flow(on, x, y, (outline.props.float(MAX_WIDE) ?: 13f).coerceIn(2f, 40f))
        elements(space, outline.props.ids(CHILDREN), flow, 0)
        flow.finish()
        return flow.y
    }

    /** Collects lines of text until something else comes. */
    private class Flow(val on: Things, val x: Float, var y: Float, val wide: Float) {
        private val lines = ArrayList<String>()
        private var size = 0f

        fun text(line: String, points: Float) {
            // Text of another size gets a box of its own.
            val new = points / 36
            if (lines.isNotEmpty() && new != size) finish()
            size = new
            lines += line
        }

        fun finish() {
            val words = lines.joinToString("\n")
            val rows = lines.sumOf { 1 + (it.length * size * 0.5f / wide).toInt() }
            lines.clear()
            if (words.isBlank()) return
            val high = rows * size * 1.35f
            on.texts += OtherText(words.trimEnd(), size, Box(x.toDouble(), y.toDouble(), (x + wide).toDouble(), (y + high).toDouble()))
            y += high
        }
    }

    private fun elements(space: OneSpace, ids: List<OneId>, flow: Flow, deep: Int) {
        if (deep > 40) return
        for (id in ids) attempt {
            val element = space[id] ?: return@attempt
            val listed = element.props.ids(LIST).isNotEmpty()
            for (part in element.props.ids(CONTENT)) attempt { content(space, space[part], flow, deep, listed) }
            // A group only holds elements that are further to the right.
            elements(space, element.props.ids(CHILDREN), flow, deep + 1)
        }
    }

    private fun content(space: OneSpace, thing: OneObject?, flow: Flow, deep: Int, listed: Boolean) {
        when (thing?.kind) {
            null -> Unit
            TEXT -> text(space, thing, flow, "    ".repeat(deep) + if (listed) "\u2022 " else "")
            TABLE -> for (row in thing.props.ids(CHILDREN)) {
                val cells = space[row]?.props?.ids(CHILDREN).orEmpty().map { cell -> words(space, space[cell]?.props?.ids(CHILDREN).orEmpty(), 0) }
                flow.text(cells.joinToString("  |  "), POINTS)
            }
            IMAGE -> {
                flow.finish()
                flow.y += picture(space, thing, flow.on, flow.x, flow.y)
            }
            INK -> {
                flow.finish()
                val own = Things()
                ink(space, thing, own, 0f, 0f, 0)
                flow.y += settle(own.strokes, flow, flow.x, flow.y).second
            }
            else -> leftOut++
        }
    }

    /** The words in a cell of a table, on one line. */
    private fun words(space: OneSpace, ids: List<OneId>, deep: Int): String = if (deep > 10) "" else ids.mapNotNull { space[it] }.flatMap { element ->
        element.props.ids(CONTENT).mapNotNull { space[it] }.map { if (it.kind == TEXT) said(it) else "".also { leftOut++ } } + words(space, element.props.ids(CHILDREN), deep + 1)
    }.filter { it.isNotBlank() }.joinToString(" ")

    private fun said(text: OneObject) = (text.props.words(WORDS) ?: text.props.bytes(NARROW_WORDS)?.run { String(bytes(), Charsets.ISO_8859_1).trimEnd('\u0000') }).orEmpty()
        // Behind this sign stands the address of a link rather than words.
        .replace(Regex("\uFDDFHYPERLINK \"[^\"]*\""), "").replace('\u000B', '\n')

    private fun text(space: OneSpace, thing: OneObject, flow: Flow, before: String) {
        val props = thing.props
        val styles = props.ids(RUN_STYLES).map { space[it]?.props }
        val written = props.ids(RUN_THINGS)
        if (written.isEmpty()) {
            val style = styles.firstOrNull { it?.number(FONT_SIZE) != null } ?: props.ids(STYLE).firstOrNull()?.let { space[it]?.props }
            val points = (style?.number(FONT_SIZE) ?: 0) / 2f
            val words = said(thing)
            flow.text(if (words.isBlank()) "" else before + words, points.takeIf { it in 4f..200f } ?: POINTS)
            return
        }
        // Handwriting that OneNote put into a line, word by word.
        flow.finish()
        val sets = props.sets(RUN_DATA)
        val inks = written.iterator()
        var x = flow.x
        var tall = 0f
        for ((i, style) in styles.withIndex()) {
            if (style?.yes(IS_THING) != true) continue
            when (style.number(THING)) {
                LINE_END -> {
                    flow.y += tall.coerceAtLeast(0.4f)
                    x = flow.x
                    tall = 0f
                }
                SPACE -> x += sets.getOrNull(i)?.float(SPACE_WIDE) ?: 0.2f
                null -> if (inks.hasNext()) {
                    val own = Things()
                    strokes(space, inks.next(), own, 0f, 0f, 1f, 1f)
                    if (x > flow.x + flow.wide) {
                        flow.y += tall
                        x = flow.x
                        tall = 0f
                    }
                    val (wide, high) = settle(own.strokes, flow, x, flow.y)
                    x += wide
                    tall = maxOf(tall, high)
                }
            }
        }
        flow.y += tall
    }

    /** Puts ink that belongs into the text at a place, and says how much room it takes. */
    private fun settle(ink: List<Line>, flow: Flow, x: Float, y: Float): Pair<Float, Float> {
        if (ink.isEmpty()) return 0f to 0f
        val (left, top) = ink.minOf { it.x.min() } to ink.minOf { it.y.min() }
        flow.on.strokes += ink.map { it.moved(x - left, y - top) }
        return ink.maxOf { it.x.max() } - left to ink.maxOf { it.y.max() } - top
    }

    /** Gives back how tall it is. */
    private fun picture(space: OneSpace, thing: OneObject, on: Things, x: Float, y: Float): Float {
        val id = thing.props.ids(PICTURE).firstOrNull() ?: thing.props.ids(WEB_PICTURE).firstOrNull()
        val file = id?.let { space[it]?.file }
        val wide = thing.props.float(PICTURE_WIDE) ?: thing.props.float(MAX_WIDE)
        val high = thing.props.float(PICTURE_HIGH) ?: thing.props.float(MAX_HIGH)
        if (file == null || wide == null || high == null || wide <= 0 || high <= 0) {
            leftOut++
            return 0f
        }
        val name = "${pictures.size}"
        pictures[name] = file
        on.pictures += OtherPicture(name, Box(x.toDouble(), y.toDouble(), (x + wide).toDouble(), (y + high).toDouble()))
        return high
    }

    private fun ink(space: OneSpace, thing: OneObject, on: Things, x: Float, y: Float, deep: Int) {
        val props = thing.props
        val data = props.ids(INK_DATA).firstOrNull()
        if (data != null) return strokes(space, data, on, x, y, props.float(SCALE_X) ?: 1f, props.float(SCALE_Y) ?: 1f)
        // Drawings can be kept in groups, each with a place of its own.
        if (deep < 20) for (id in props.ids(CONTENT)) {
            val inside = space[id]?.takeIf { it.kind == INK } ?: continue
            ink(space, inside, on, inside.props.float(ACROSS) ?: x, inside.props.float(DOWN) ?: y, deep + 1)
        }
    }

    private fun strokes(space: OneSpace, data: OneId, on: Things, x: Float, y: Float, scaleX: Float, scaleY: Float) {
        for (id in space[data]?.props?.ids(STROKES).orEmpty()) attempt {
            val stroke = space[id]?.props ?: return@attempt
            val pen = stroke.ids(PEN).firstOrNull()?.let { space[it]?.props } ?: return@attempt
            stroke(stroke.bytes(PATH) ?: return@attempt, pen, x, y, scaleX, scaleY)?.let { on.strokes += it }
        }
    }

    private fun stroke(path: Part, pen: OneProps, x: Float, y: Float, scaleX: Float, scaleY: Float): Line? {
        val sides = pen.bytes(DIMENSIONS) ?: return null
        val names = List(sides.left / 32) { sides.bytes(16).toList().also { sides.skip(16) } }
        sides.again()
        val values = numbers(path)
        if (names.isEmpty() || values.isEmpty()) return null
        val n = values.size / names.size
        /** All values of one kind stand together, each as the step from the one before. */
        fun side(name: List<Byte>): LongArray? = names.indexOf(name).takeIf { it >= 0 }?.let { at ->
            var sum = 0L
            LongArray(n) { i -> (sum + values[at * n + i]).also { sum = it } }
        }
        val across = side(X) ?: return null
        val down = side(Y) ?: return null
        if (n == 0) return null
        val hard = if (pen.yes(IGNORES_PRESSURE)) null else side(PRESSURE)
        val top = names.indexOf(PRESSURE).takeIf { it >= 0 }?.let {
            sides.at = 32 * it + 20
            sides.i32()
        } ?: 0
        val color = pen.number(INK_COLOR)?.takeIf { it ushr 24 == 0 } ?: 0
        val marker = pen.number(MIXING) == MIXES || (pen.number(CLEAR) ?: 0) in 1..254
        val solid = if (marker) 0x80 else 0xFF
        // Windows writes colors as blue, green, red.
        val argb = solid shl 24 or (color and 0xFF shl 16) or (color and 0xFF00) or (color shr 16 and 0xFF)
        val size = (pen.float(INK_WIDE) ?: 35f) / INK_UNITS
        return Line(
            FloatArray(n) { x + across[it] * scaleX / INK_UNITS }, FloatArray(n) { y + down[it] * scaleY / INK_UNITS },
            if (hard == null || top <= 0 || marker || hard.all { it == hard[0] }) null else FloatArray(n) { (hard[it].toFloat() / top).coerceIn(0f, 1f) },
            argb, size, marker,
        )
    }

    /** [MS-ISF], multi-byte encoding: seven bits in a byte, and the sign in the lowest one. The first says how many follow. */
    private fun numbers(from: Part): LongArray {
        fun next(): Long {
            var value = 0L
            for (i in 0..9) {
                val b = from.u8()
                value = value or ((b and 0x7F).toLong() shl (7 * i))
                if (b < 0x80) return value
            }
            throw unknownOneNote()
        }
        val n = next() shr 1
        if (n !in 0..from.left) throw unknownOneNote()
        return LongArray(n.toInt()) { next().let { if (it and 1 == 1L) -(it ushr 1) else it ushr 1 } }
    }

    private companion object {
        // What a thing is, [MS-ONE] 2.1.13.
        const val PAGE = 0x0006000B
        const val OUTLINE = 0x0006000C
        const val TEXT = 0x0006000E
        const val IMAGE = 0x00060011
        const val INK = 0x00060014
        const val TABLE = 0x00060022
        const val TITLES = 0x0006002C

        // Its properties, [MS-ONE] 2.1.12.
        const val PAGES = 0x1D63
        const val CHILDREN = 0x1C20
        const val CONTENT = 0x1C1F
        const val TITLE = 0x1D5F
        const val LIST = 0x1C26
        const val ACROSS = 0x1C14
        const val DOWN = 0x1C15
        const val MAX_WIDE = 0x1C1B
        const val MAX_HIGH = 0x1C1C
        const val PICTURE = 0x1C3F
        const val WEB_PICTURE = 0x34C8
        const val PICTURE_WIDE = 0x34CD
        const val PICTURE_HIGH = 0x34CE
        const val WORDS = 0x1C22
        const val NARROW_WORDS = 0x3498
        const val STYLE = 0x342C
        const val FONT_SIZE = 0x1C0B
        const val RUN_STYLES = 0x1E13
        const val RUN_THINGS = 0x3458
        const val RUN_DATA = 0x3499
        const val IS_THING = 0x1E22
        const val THING = 0x3457
        const val SPACE_WIDE = 0x1C27
        const val SPACE = 0x00020026
        const val LINE_END = 0x00020027
        const val INK_DATA = 0x3415
        const val STROKES = 0x3416
        const val PATH = 0x340B
        const val PEN = 0x3409
        const val DIMENSIONS = 0x340A
        const val INK_WIDE = 0x340D
        const val INK_COLOR = 0x340F
        const val IGNORES_PRESSURE = 0x3411
        const val MIXING = 0x3413
        const val CLEAR = 0x3414
        const val SCALE_X = 0x1C46
        const val SCALE_Y = 0x1C47

        /** A highlighter only makes darker what is under it. */
        const val MIXES = 9

        val X = guidBytes("598A6A8F-52C0-4BA0-93AF-AF357411A561").toList()
        val Y = guidBytes("B53F9F75-04E0-4498-A7EE-C30DBB5A9011").toList()
        val PRESSURE = guidBytes("7307502D-F9F4-4E18-B3F2-2CE1B1A3610C").toList()

        /** Ink is measured in hundredths of a millimeter. */
        const val INK_UNITS = 1270f

        /** A usual page is as wide as a sheet of paper, 8.5 inches. */
        const val PAGE_WIDE = 17f
        const val EDGE = 0.4f
        const val MOST = 2000f
        const val POINTS = 11f
        const val USUAL = POINTS / 36

        /** Steps in half an inch, since pages have whole numbers for their size. */
        const val FINE = 100f
    }
}
