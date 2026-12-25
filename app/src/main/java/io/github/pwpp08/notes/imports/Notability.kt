package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr
import java.io.IOException
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The width and the height of every page of a PDF inside the note, in any measure. */
internal typealias PdfSizes = (String) -> List<Pair<Float, Float>>

/**
 * Reads what Notability exports, `.note` or the newer `.ntb`. Neither layout is published. This
 * follows what Julia Evans (jvns.ca), github.com/nokcha0/Notability-notes-converter,
 * github.com/wakeupnemo/inkterop and github.com/ResulKarahasanMD/notability-export wrote about them.
 */
internal fun readNotability(zip: ZipFile, sizes: PdfSizes): OtherNote = try {
    val bundle = zip.entries().asSequence().map { it.name }.firstOrNull { it.substringAfterLast('/') == "noteBundle" }
    if (bundle != null) BundleReader(zip, bundle, sizes).note() else SessionReader(zip, sizes).note()
} catch (e: BufferUnderflowException) {
    throw ImportProblem(UNKNOWN_NOTABILITY, e)
} catch (e: IllegalArgumentException) {
    throw ImportProblem(UNKNOWN_NOTABILITY, e)
} catch (e: IndexOutOfBoundsException) {
    throw ImportProblem(UNKNOWN_NOTABILITY, e)
} catch (e: IOException) {
    throw ImportProblem(tr("That file could not be opened as a Notability note."), e)
}

private const val MOST = 200_000_000L

private fun ZipFile.read(name: String): ByteArray? = getEntry(name)?.let { entry ->
    if (entry.size > MOST) throw ImportProblem(tr("This Notability note is too large to import."))
    getInputStream(entry).use { it.readBytes() }
}

/** Points on the curve from the last one, in short straight pieces that do not repeat it. */
private fun curve(from: FloatArray, a: FloatArray, b: FloatArray, to: FloatArray): List<FloatArray> {
    val long = Math.hypot((a[0] - from[0]).toDouble(), (a[1] - from[1]).toDouble()) + Math.hypot((b[0] - a[0]).toDouble(), (b[1] - a[1]).toDouble()) +
        Math.hypot((to[0] - b[0]).toDouble(), (to[1] - b[1]).toDouble())
    val steps = if (long.isFinite()) (long / 2.5).toInt().coerceIn(1, 24) else 1
    return List(steps) { i ->
        val t = (i + 1f) / steps
        val u = 1 - t
        FloatArray(2) { k -> u * u * u * from[k] + 3 * u * u * t * a[k] + 3 * u * t * t * b[k] + t * t * t * to[k] }
    }
}

private class Line {
    val x = ArrayList<Float>()
    val y = ArrayList<Float>()
    val w = ArrayList<Float>()

    fun add(point: FloatArray, wide: Float) {
        x += point[0]
        y += point[1]
        w += wide
    }

    /** Up to [to], getting thicker or thinner on the way. */
    fun curveTo(a: FloatArray, b: FloatArray, to: FloatArray, wide: Float) {
        val before = w.last()
        val points = curve(floatArrayOf(x.last(), y.last()), a, b, to)
        points.forEachIndexed { i, p -> add(p, before + (wide - before) * (i + 1) / points.size) }
    }

    fun stroke(color: Int, marker: Boolean) = OtherStroke.of(x.toFloatArray(), y.toFloatArray(), w.toFloatArray(), color, marker)
}

private fun colorOf(red: Int, green: Int, blue: Int, solid: Int, marker: Boolean) =
    (if (marker) solid.takeIf { it in 1..0xE0 } ?: 0x80 else if (solid == 0) 0xFF else solid) shl 24 or (red shl 16) or (green shl 8) or blue

private fun OtherStroke.movedBy(dx: Float, dy: Float) = OtherStroke(FloatArray(x.size) { x[it] + dx }, FloatArray(y.size) { y[it] + dy }, pressure, time, color, size, marker)

/** A `.note`: one long sheet as wide as a page, where every page begins where the last one ended. */
private class SessionReader(private val zip: ZipFile, private val sizes: PdfSizes) {
    private val files = zip.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList()
    private var leftOut = 0

    private class Sheet(val top: Double, val high: Double, val print: Pair<String, Int>?) {
        val strokes = ArrayList<OtherStroke>()
        val pictures = ArrayList<OtherPicture>()
        val texts = ArrayList<OtherText>()
    }

    fun note(): OtherNote {
        val session = files.first { it.substringAfterLast('/') == "Session.plist" }
        val folder = session.removeSuffix("Session.plist")
        val root = Archive(zip.read(session)!!).root
        val text = root.thing("richText") ?: throw ImportProblem(UNKNOWN_NOTABILITY)
        val wide = text.thing("reflowState")?.real("pageWidthInDocumentCoordsKey")?.takeIf { it in 50.0..100_000.0 } ?: 768.0
        val a4 = listOfNotNull(root.thing(PAPER), root.thing("documentPaperAttributes")).flatMap { it.allWords() }.any { it.contains("a4", ignoreCase = true) }
        val usual = wide * if (a4) 841.89 / 595.28 else 1.3125
        val sheets = sheets(root, text, folder, wide, usual)
        fun at(y: Double): Sheet {
            while (y >= sheets.last().run { top + high } && sheets.size < MOST_PAGES) sheets += Sheet(sheets.last().run { top + high }, usual, null)
            return sheets.lastOrNull { y >= it.top } ?: sheets.first()
        }
        // The edge where ink begins is a little to the right of where the page does.
        val edge = wide / 38.4

        for (stroke in ink(text)) {
            val on = at((stroke.y.min() + stroke.y.max()) / 2.0)
            on.strokes += stroke.movedBy(edge.toFloat(), -on.top.toFloat())
        }
        for (media in text.things("mediaObjects").sortedBy { it.real("zIndex") ?: 0.0 }) {
            val place = numbers(media["documentOrigin"])
            val size = numbers(media["unscaledContentSize"])
            if (place.size < 2 || size.size < 2 || size[0] <= 0 || size[1] <= 0) {
                leftOut++
                continue
            }
            val on = at(place[1] + size[1] / 2)
            val box = Box(place[0] + edge, place[1] - on.top, place[0] + edge + size[0], place[1] - on.top + size[1])
            // Some versions write it in another measure than its name says.
            val turn = (media.real("rotationDegrees") ?: 0.0).let { if (it != 0.0 && it > -6.3 && it < 6.3 && it != floor(it)) Math.toDegrees(it) else it }.toFloat()
            val words = media.thing("attributedString")?.words("stringKey") ?: media.thing("richText")?.thing("attributedString")?.words("stringKey")
            val picture = media.allWords(6).firstNotNullOfOrNull { said ->
                files.firstOrNull { it.startsWith(folder) && it.substringAfterLast('/') == said.substringAfterLast('/') && PICTURES.any { end -> it.endsWith(end, ignoreCase = true) } }
            }
            if (picture != null) {
                val crop = numbers(media["FigureCropRectKey"]).takeIf { it.size == 4 && it[2] >= 1 && it[3] >= 1 }
                on.pictures += OtherPicture(picture, box, turn, crop?.let { Box(it[0], it[1], it[0] + it[2], it[1] + it[3]) })
            } else if (!words.isNullOrBlank()) on.texts += OtherText(words.trimEnd(), null, box, turn) else leftOut++
        }
        val pages = sheets.map { s ->
            val prints = s.print?.let { listOf(OtherPrint(it.first, it.second, Box(0.0, 0.0, wide, s.high))) }.orEmpty()
            OtherPage(Math.round(wide).toInt(), Math.round(s.high).toInt(), prints = prints, strokes = s.strokes, pictures = s.pictures, texts = s.texts)
        }
        val body = text.thing("attributedString")?.words("stringKey")?.replace("\uFFFC", "")?.takeIf { it.isNotBlank() }
        return OtherNote(name(folder), body?.let { OtherText(it, null, Box(0.0, 0.0, wide, usual)) }, pages, leftOut)
    }

    private fun name(folder: String): String {
        val about = try {
            zip.read(folder + "metadata.plist")?.let { Archive(it).root.words("noteName") }
        } catch (_: ImportProblem) {
            null
        }
        return about?.takeIf { it.isNotBlank() } ?: folder.trimEnd('/').substringAfterLast('/')
    }

    /** Which page stands where. A page of a PDF is as tall as it has to be to fill the width. */
    private fun sheets(root: Archive.Thing, text: Archive.Thing, folder: String, wide: Double, usual: Double): MutableList<Sheet> {
        val layout = root.thing(PAPER)?.things("pageLayoutArray").orEmpty().ifEmpty { text.things("pageLayoutArray") }
        val pdfs = files.filter { it.startsWith(folder + "PDFs/") && it.endsWith(".pdf", ignoreCase = true) }
        fun file(page: Archive.Thing) = page.allWords().firstNotNullOfOrNull { said -> pdfs.firstOrNull { it.substringAfterLast('/').removeSuffix(".pdf") == said.substringAfterLast('/').removeSuffix(".pdf") } }
        fun number(page: Archive.Thing) = page.names.filter { it.contains("page", ignoreCase = true) }.sortedByDescending { it.contains("number", ignoreCase = true) }
            .firstNotNullOfOrNull { page.real(it) }?.toInt()

        val listed = layout.map { page -> file(page)?.let { it to (number(page) ?: 0) } }
        // They are counted from one, unless there is a zero.
        val first = if (listed.any { it?.second == 0 }) 0 else 1
        val prints = if (listed.any { it != null }) listed.map { p -> p?.let { it.first to maxOf(0, it.second - first) } }
        else listed.ifEmpty { listOf(null) }.let { blank -> pdfs.singleOrNull()?.let { pdf -> List(maxOf(sizes(pdf).size, 1)) { pdf to it } } ?: blank }

        val sheets = ArrayList<Sheet>()
        var top = 0.0
        for (print in prints.take(MOST_PAGES)) {
            val size = print?.let { sizes(it.first).getOrNull(it.second) }
            val high = size?.takeIf { it.first > 0 && it.second > 0 }?.let { ceil(wide * it.second / it.first) } ?: usual
            sheets += Sheet(top, high, print.takeIf { size != null })
            top += high
        }
        return sheets
    }

    /** All curves stand in a few long lists: how many points each has, then all points of all of them. */
    private fun ink(text: Archive.Thing): List<OtherStroke> {
        val from = (text.thing("Handwriting Overlay") ?: return emptyList()).let { it.thing("SpatialHash") ?: it }
        fun list(name: String) = ByteBuffer.wrap(from.bytes(name) ?: ByteArray(0)).order(ByteOrder.LITTLE_ENDIAN)
        val counts = list("curvesnumpoints").asIntBuffer()
        val points = list("curvespoints").asFloatBuffer()
        val widths = list("curveswidth").asFloatBuffer()
        val shares = list("curvesfractionalwidths").asFloatBuffer()
        val colors = list("curvescolors")
        val styles = from.bytes("curvesstyles")?.takeIf { it.size == counts.capacity() }
        val anchors = (0 until counts.capacity()).sumOf { (counts[it] - 1).coerceAtLeast(0) / 3 + 1 }
        val varied = shares.capacity() == anchors
        val found = ArrayList<OtherStroke>()
        var at = 0
        var share = 0
        for (i in 0 until counts.capacity()) {
            val n = counts[i]
            if (n < 1 || at + n > points.capacity() / 2) {
                leftOut++
                break
            }
            fun point(k: Int) = (at + k).let { floatArrayOf(points[2 * it], points[2 * it + 1]) }
            val wide = if (i < widths.capacity()) widths[i] else 2f
            fun thick(k: Int) = wide * if (varied) shares[share + k] else 1f
            val line = Line()
            line.add(point(0), thick(0))
            for (k in 0 until (n - 1) / 3) line.curveTo(point(3 * k + 1), point(3 * k + 2), point(3 * k + 3), thick(k + 1))
            at += n
            share += (n - 1) / 3 + 1
            val rgba = if (4 * i + 3 < colors.capacity()) List(4) { colors[4 * i + it].toInt() and 0xFF } else listOf(0, 0, 0, 0xFF)
            val marker = if (styles != null) styles[i].toInt() == HIGHLIGHTER else rgba[3] in 1..0xC8
            line.stroke(colorOf(rgba[0], rgba[1], rgba[2], rgba[3], marker), marker)?.let { found += it } ?: leftOut++
        }
        from.bytes("shapes")?.takeIf { it.isNotEmpty() }?.let { found += shapes(it) }
        return found
    }

    private fun shapes(from: ByteArray): List<OtherStroke> {
        val root = try {
            Archive(from).root
        } catch (_: ImportProblem) {
            leftOut++
            return emptyList()
        }
        val kinds = (root["kinds"] as? List<*>).orEmpty()
        return root.things("shapes").mapIndexedNotNull { i, shape ->
            val kind = kinds.getOrNull(i)?.toString().orEmpty()
            val ends = listOf(numbers(shape["startPt"]), numbers(shape["endPt"]))
            val box = numbers(shape["rect"])
            val corners = numbers(shape["points"]).chunked(2).filter { it.size == 2 }
            val line = when {
                corners.size > 1 -> if (shape["isClosed"] == true) corners + listOf(corners.first()) else corners
                ends.all { it.size == 2 } -> ends
                box.size == 4 && (kind.contains("circle") || kind.contains("ellipse")) ->
                    List(49) { Math.toRadians(it * 7.5) }.map { listOf(box[0] + box[2] / 2 * (1 + cos(it)), box[1] + box[3] / 2 * (1 + sin(it))) }
                box.size == 4 -> listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1, 0 to 0).map { (x, y) -> listOf(box[0] + x * box[2], box[1] + y * box[3]) }
                else -> emptyList()
            }
            val look = shape.thing("appearance") ?: shape
            val rgba = numbers(look.thing("strokeColor")?.get("rgba") ?: look["strokeColor"]).takeIf { it.size >= 3 }?.map { (it.coerceIn(0.0, 1.0) * 255).toInt() } ?: listOf(0, 0, 0)
            val thick = (look.real("strokeWidth") ?: 2.0).toFloat()
            if (line.isEmpty()) null.also { leftOut++ } else OtherStroke.of(
                FloatArray(line.size) { line[it][0].toFloat() }, FloatArray(line.size) { line[it][1].toFloat() }, FloatArray(line.size) { thick },
                colorOf(rgba[0], rgba[1], rgba[2], 0xFF, false), false,
            )
        }
    }

    /** Places are written as words, such as `{12.5, 40}`, or as lists of numbers. */
    private fun numbers(value: Any?): List<Double> = when (value) {
        is String -> NUMBER.findAll(value).mapNotNull { it.value.toDoubleOrNull() }.toList()
        is List<*> -> value.flatMap(::numbers)
        is Number -> listOf(value.toDouble())
        is Archive.Thing -> listOf("NS.pointval", "NS.sizeval", "NS.rectval").firstNotNullOfOrNull { value.words(it) }?.let(::numbers).orEmpty()
        else -> emptyList()
    }.filter { it.isFinite() }

    private companion object {
        const val PAPER = "NBNoteTakingSessionDocumentPaperLayoutModelKey"
        const val HIGHLIGHTER = 4
        const val MOST_PAGES = 5000
        val PICTURES = listOf(".png", ".jpg", ".jpeg", ".heic", ".gif", ".webp", ".tiff")
        val NUMBER = Regex("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?")
    }
}

/** A `.ntb`: a list of everything that was done to the note, in Google's FlatBuffers. */
private class BundleReader(private val zip: ZipFile, private val bundle: String, private val sizes: PdfSizes) {
    private val from = ByteBuffer.wrap(zip.read(bundle)!!).order(ByteOrder.LITTLE_ENDIAN)
    private var leftOut = 0

    /** A table says for each of its slots where the value stands, if there is one. */
    private inner class Table(private val at: Int) {
        private val slots = at - from.getInt(at)
        private val size = from.getShort(slots).toInt() and 0xFFFF

        fun place(slot: Int): Int? = (4 + 2 * slot).takeIf { it + 2 <= size }?.let { from.getShort(slots + it).toInt() and 0xFFFF }?.takeIf { it != 0 }?.let { at + it }
        private fun far(slot: Int) = place(slot)?.let { it + from.getInt(it) }
        fun table(slot: Int) = far(slot)?.let { Table(it) }
        fun u8(slot: Int) = place(slot)?.let { from.get(it).toInt() and 0xFF }
        fun f32(slot: Int, index: Int = 0) = place(slot)?.let { from.getFloat(it + 4 * index) }
        fun i32(slot: Int, index: Int = 0) = place(slot)?.let { from.getInt(it + 4 * index) }

        /** Where a list begins, and how many it has. */
        fun list(slot: Int): Pair<Int, Int>? = far(slot)?.let { it + 4 to from.getInt(it) }?.takeIf { it.second >= 0 && it.first + it.second <= from.capacity() }
        fun tables(slot: Int) = list(slot)?.let { (start, n) -> List(n) { (start + 4 * it).let { p -> Table(p + from.getInt(p)) } } }.orEmpty()
        fun words(slot: Int) = list(slot)?.let { (start, n) -> String(ByteArray(n) { from.get(start + it) }, Charsets.UTF_8) }
    }

    fun note(): OtherNote {
        val events = Table(from.getInt(0)).tables(6)
        // What was changed is written again under the same number, and the last one counts.
        val last = LinkedHashMap<Long, Table>()
        val gone = HashSet<Long>()
        for (event in events) attempt {
            val number = event.place(0)?.let { from.getLong(it) } ?: return@attempt
            last[number] = event
        }
        for (event in last.values) if (event.u8(4) == ERASED) attempt { gone += erased(event.table(5) ?: return@attempt, last.keys) }

        var title = ""
        var (wide, high) = 612f to 792f
        val said = ArrayList<String>()
        val pdf = zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith(bundle.removeSuffix("noteBundle") + "assets/") }.map { it.name }.filter(::isPdf).toList().singleOrNull()
        val printed = pdf?.let(sizes).orEmpty()
        val ink = sortedMapOf<Int, ArrayList<OtherStroke>>()
        for ((number, event) in last) if (number !in gone) attempt {
            val payload = event.table(5) ?: return@attempt
            when (event.u8(4)) {
                ABOUT -> {
                    payload.table(0)?.words(0)?.let { title = it }
                    payload.table(1)?.table(0)?.let { paper ->
                        val (w, h) = (paper.f32(3) ?: 0f) to (paper.f32(3, 1) ?: 0f)
                        if (w in 50f..100_000f && h in 50f..100_000f) {
                            wide = w
                            high = h
                        }
                    }
                }
                INK -> {
                    val page = payload.i32(0)?.takeIf { it in 0..4999 } ?: 0
                    ink.getOrPut(page) { ArrayList() } += ink(payload)
                }
                TEXT -> (0..12).firstNotNullOfOrNull { slot -> attempted { payload.words(slot) }?.takeIf { w -> w.isNotBlank() && w.none { it == '\uFFFD' || it < ' ' && it !in "\n\t\r" } } }?.let { said += it } ?: leftOut++
                PICTURE, SHAPE -> leftOut++
            }
        }
        val pages = List(maxOf((ink.keys.maxOrNull() ?: 0) + 1, printed.size)) { i ->
            val tall = printed.getOrNull(i)?.takeIf { it.first > 0 }?.let { wide * it.second / it.first } ?: high
            val prints = if (i < printed.size) listOf(OtherPrint(pdf!!, i, Box(0.0, 0.0, wide.toDouble(), tall.toDouble()))) else emptyList()
            OtherPage(Math.round(wide), Math.round(tall), prints = prints, strokes = ink[i].orEmpty())
        }
        val body = said.joinToString("\n").takeIf { it.isNotBlank() }?.let { OtherText(it, null, Box(0.0, 0.0, wide.toDouble(), high.toDouble())) }
        return OtherNote(title, body, pages, leftOut)
    }

    private fun isPdf(name: String) = zip.getInputStream(zip.getEntry(name)).use { String(ByteArray(5) { _ -> it.read().toByte() }, Charsets.US_ASCII) == "%PDF-" }

    private inline fun attempt(read: () -> Unit) = try {
        read()
    } catch (_: BufferUnderflowException) {
        leftOut++
    } catch (_: IndexOutOfBoundsException) {
        leftOut++
    } catch (_: IllegalArgumentException) {
        leftOut++
    }

    private inline fun <T> attempted(read: () -> T): T? = try {
        read()
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** The numbers of what was erased. Which slot has them is not known, but they are all numbers of events. */
    private fun erased(payload: Table, known: Set<Long>): List<Long> = (0..6).firstNotNullOfOrNull { slot ->
        attempted { payload.list(slot)?.let { (start, n) -> List(n) { from.getLong(start + 8 * it) } }?.takeIf { it.isNotEmpty() && known.containsAll(it) } }
    }.orEmpty()

    private fun half(at: Int): Float {
        val bits = from.getShort(at).toInt() and 0xFFFF
        val (up, rest) = (bits shr 10 and 0x1F) to (bits and 0x3FF)
        val size = when (up) {
            0 -> rest / 16_777_216f
            31 -> Float.NaN
            else -> Math.scalb(1 + rest / 1024f, up - 15)
        }
        return if (bits and 0x8000 != 0) -size else size
    }

    /** One stroke, or several where the eraser went through it. */
    private fun ink(payload: Table): List<OtherStroke> {
        val (x, y) = (payload.f32(1) ?: 0f) to (payload.f32(1, 1) ?: 0f)
        val marker = payload.u8(4) == 2
        val rgba = payload.place(7)?.let { at -> List(4) { from.get(at + it).toInt() and 0xFF } } ?: listOf(0, 0, 0, 0xFF)
        val wide = payload.f32(8) ?: 3.1875f
        val (start, size) = payload.list(9) ?: return emptyList()
        val floats = from.get(start).toInt() == 1
        // Where the eraser cut, the next piece begins at a point of its own. Whether two others stand before it
        // is only seen by coming out at the end.
        val lines = lines(start, start + size, floats, x, y, wide, 1) ?: lines(start, start + size, floats, x, y, wide, 3) ?: throw IllegalArgumentException("Unknown path")
        return lines.mapNotNull { it.stroke(colorOf(rgba[0], rgba[1], rgba[2], rgba[3], marker), marker) }
    }

    /** Null when it does not end where the bytes do. */
    private fun lines(start: Int, end: Int, floats: Boolean, x: Float, y: Float, wide: Float, atCut: Int): List<Line>? {
        var at = start + if (floats) 12 else 8
        val step = if (floats) 4 else 2
        fun number() = (if (floats) from.getFloat(at) else half(at)).also { at += step }
        fun point() = floatArrayOf(x + number(), y + number())
        val lines = arrayListOf(Line())
        // Every point has its width, force and tilt in 6 bytes. A byte then says how it goes on; after the last there is none.
        lines.last().add(floatArrayOf(x, y), half(at) * wide)
        while (at + 6 < end) {
            val command = from.get(at + 6).toInt()
            at += 7
            val pairs = when (command) {
                0 -> 3
                6 -> 1
                3 -> atCut
                7 -> 1
                else -> return null
            }
            if (at + 2 * step * pairs + 6 > end) return null
            val points = List(pairs) { point() }
            val thick = half(at) * wide
            when (command) {
                0 -> lines.last().curveTo(points[0], points[1], points[2], thick)
                6 -> lines.last().add(points[0], thick)
                else -> lines += Line().also { it.add(points.last(), thick) }
            }
        }
        return lines.takeIf { at + 6 == end }
    }

    private companion object {
        const val ABOUT = 1
        const val TEXT = 8
        const val INK = 15
        const val SHAPE = 18
        const val PICTURE = 22
        const val ERASED = 25
    }
}
