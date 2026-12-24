package io.github.pwpp08.notes.samsung

import java.io.File
import java.io.IOException
import java.nio.BufferUnderflowException
import java.util.zip.ZipFile

/** Why a note could not be read, in words for the person. */
class SamsungProblem(message: String, cause: Throwable? = null) : Exception(message, cause) {
    companion object {
        internal fun unknownLayout(cause: Throwable? = null) =
            SamsungProblem("This Samsung note is damaged or from a version that cannot be read yet. In Samsung Notes, save it as a PDF and import that.", cause)
    }
}

data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
}

/** Everything below is in Samsung's own measure, from the top left corner of the page. */
class SamsungNote(
    val title: String,
    /** Typed text that runs down the pages. */
    val body: SamsungText?,
    val pages: List<SamsungPage>,
    /** Things on the pages that this reader does not know, such as sound recordings. */
    val leftOut: Int,
) {
    companion object
}

class SamsungPage(
    val width: Int,
    val height: Int,
    val paper: SamsungPaper?,
    /** ARGB, or null for white. */
    val color: Int?,
    val prints: List<SamsungPrint>,
    val strokes: List<SamsungStroke>,
    val pictures: List<SamsungPicture>,
    val texts: List<SamsungText>,
) {
    val isEmpty get() = prints.isEmpty() && strokes.isEmpty() && pictures.isEmpty() && texts.isEmpty()
}

enum class SamsungPaper { Lines, Grid, Dots }

/** A page of a PDF that was written on. [file] is its name in the zip. */
class SamsungPrint(val file: String, val page: Int, val at: Box)

class SamsungStroke(
    val x: FloatArray,
    val y: FloatArray,
    /** Null when it has the same thickness everywhere. */
    val pressure: FloatArray?,
    /** Milliseconds, never going back. */
    val time: LongArray,
    val color: Int,
    val size: Float,
    val marker: Boolean,
)

/** [turn] is in degrees, around the middle. [crop] is the part to show, in pixels of the picture. */
class SamsungPicture(val file: String, val at: Box, val turn: Float, val crop: Box?)

/** [size] is null when nobody changed it. Colors and other styles are not read. */
class SamsungText(val text: String, val size: Float?, val at: Box, val turn: Float)

/**
 * Reads the file that Samsung Notes makes with "Save as file, Samsung Notes file": a zip with
 * one binary file for each page. Samsung has not published the layout. This follows what
 * github.com/squ1dd13/sdocx2pdf (MIT) and github.com/bxff/samsung-notes-format (MIT) found out.
 */
fun SamsungNote.Companion.read(file: File): SamsungNote = try {
    ZipFile(file).use { Reader(it).note() }
} catch (e: BufferUnderflowException) {
    throw SamsungProblem.unknownLayout(e)
} catch (e: IllegalArgumentException) {
    throw SamsungProblem.unknownLayout(e)
} catch (e: IOException) {
    throw SamsungProblem("That file could not be opened as a Samsung note.", e)
}

private class Reader(private val zip: ZipFile) {
    private var media = emptyMap<Int, String>()
    private var pens = emptyMap<Int, String>()
    private var leftOut = 0

    private fun bytes(name: String): Bytes? = zip.getEntry(name)?.let { entry ->
        if (entry.size > MOST) throw SamsungProblem("This Samsung note is too large to import.")
        Bytes(zip.getInputStream(entry).use { from -> from.readBytes() })
    }

    private class Things {
        val strokes = ArrayList<SamsungStroke>()
        val pictures = ArrayList<SamsungPicture>()
        val texts = ArrayList<SamsungText>()
    }

    fun note(): SamsungNote {
        val names = zip.entries().asSequence().map { it.name }.toList()
        val pageFiles = pageOrder().filter { it in names }.ifEmpty { names.filter { it.endsWith(".page") } }
        if (pageFiles.isEmpty()) throw SamsungProblem("That file could not be opened as a Samsung note.")
        media = media()

        var title = ""
        var body: SamsungText? = null
        val inline = HashMap<Int, Things>()
        bytes("note.note")?.let { from ->
            // Without this file the ink is still worth having.
            attempt {
                val (first, second) = head(from)
                attempt { title = things(first, 2, Things(), null).orEmpty().trim() }
                val before = Things()
                attempt { things(second, 2, before) { page -> inline.getOrPut(page) { Things() } } }
                body = before.texts.firstOrNull()
            }
        }
        val pages = pageFiles.mapIndexed { i, name -> page(bytes(name)!!, inline[i]) }
        return SamsungNote(title, body, pages, leftOut)
    }

    /** One thing that cannot be read is no reason to do without the others. */
    private inline fun attempt(read: () -> Unit) {
        try {
            read()
        } catch (_: BufferUnderflowException) {
            leftOut++
        } catch (_: IllegalArgumentException) {
            leftOut++
        } catch (_: SamsungProblem) {
            leftOut++
        }
    }

    private fun pageOrder(): List<String> {
        val from = bytes("pageIdInfo.dat") ?: return emptyList()
        return try {
            from.skip(32)
            List(from.u16()) { from.words().also { from.skip(32) } + ".page" }
        } catch (_: BufferUnderflowException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: SamsungProblem) {
            emptyList()
        }
    }

    /** The names of pictures and PDFs by the number the pages use for them. */
    private fun media(): Map<Int, String> {
        val from = bytes("media/mediaInfo.dat") ?: return emptyMap()
        val found = HashMap<Int, String>()
        attempt {
            val size = from.left
            from.at = size - 4
            val newer = from.i32() == EOFX
            from.at = if (newer) 4 else 0
            repeat(from.u16()) {
                val end = if (newer) from.count().let { it + from.at } else 0
                found[from.i32()] = "media/" + from.words()
                if (newer) from.at = end else from.skip(64 + 2 + 8)
            }
        }
        return found
    }

    /** Learns the names of the pens and gives back the bytes of the title and of the typed text. */
    private fun head(from: Bytes): Pair<Bytes, Bytes> {
        val optional = from.count()
        from.flags()
        val fields = from.flags()
        from.i32()
        from.words()
        from.skip(4 + 8 + 8 + 4 + 4 + 4 + 4 + 4)
        val title = from.part(from.count())
        val body = from.part(from.count())
        attempt {
            from.at = optional
            fun has(field: Int) = fields shr field and 1 == 1
            if (has(0)) from.words()
            if (has(1)) {
                from.skip(8)
                from.words()
            }
            if (has(2)) {
                repeat(3) { from.words() }
                from.skip(4)
            }
            if (has(3)) from.skip(16)
            if (has(6)) from.words()
            if (has(7)) from.skip(4)
            if (has(9)) from.skip(12)
            if (has(10) && from.count() > 0) pens = (0 until from.u16()).associate { from.i32() to from.words() }
        }
        return title to body
    }

    private fun page(from: Bytes, inline: Things?): SamsungPage {
        val end = from.count()
        val optional = from.count()
        from.flags()
        val fields = from.flags()
        fun has(field: Int) = fields shr field and 1 == 1
        from.skip(4)
        val width = from.i32()
        val height = from.i32()
        if (width !in 1..100_000 || height !in 1..10_000_000) throw SamsungProblem.unknownLayout()
        from.skip(8)
        from.words()
        from.skip(8)
        val version = from.i32()

        var color: Int? = null
        var paper: SamsungPaper? = null
        val prints = ArrayList<SamsungPrint>()
        attempt {
            from.at = optional
            if (has(0)) from.skip(32)
            if (has(1)) repeat(from.u16()) { from.words() }
            if (has(2)) from.words()
            if (has(3)) from.skip(4)
            if (has(4)) from.skip(4)
            if (has(5)) color = from.color()
            if (has(6)) from.skip(4)
            if (has(7)) from.skip(4)
            if (has(8)) repeat(from.u16()) {
                val file = media[from.i32()]
                val page = from.i32()
                val at = if (version < 2034) from.box() else from.wholeBox()
                if (file == null) leftOut++ else prints += SamsungPrint(file, page, at)
            }
            if (has(9)) paper = when (from.i32()) {
                in 1..3 -> SamsungPaper.Lines
                in 4..6 -> SamsungPaper.Grid
                in 7..9 -> SamsungPaper.Dots
                else -> null
            }
        }

        from.at = end
        val found = inline ?: Things()
        val layers = from.u16()
        from.skip(2)
        repeat(layers) {
            val start = from.at
            val size = from.count()
            from.skip(4)
            val hidden = from.flags() and 1 == 1
            from.at = start + size
            repeat(from.count()) {
                val type = from.u8()
                if (from.u16() != 0) throw SamsungProblem.unknownLayout()
                val thing = from.part(from.count())
                if (!hidden) attempt { things(thing, type, found, null) }
            }
            from.skip(32)
        }
        return SamsungPage(width, height, paper, color, prints, found.strokes, found.pictures, found.texts)
    }

    /**
     * Reads one object into [found] and returns the text on it. [pageOf] gives the place for what
     * stands between typed words, by page; null when that cannot be.
     */
    private fun things(from: Bytes, type: Int, found: Things, pageOf: ((Int) -> Things)?): String? {
        if (type !in listOf(1, 2, 3, 7, 8)) {
            leftOut++
            return null
        }
        val base = Base(from)
        if (type == 1) {
            stroke(from)?.let { found.strokes += it }
            return null
        }
        val line = Line(from)
        if (type == 8) {
            val block = Block(from, 8)
            from.skip(2)
            from.skip(from.u8() * 16)
            found.strokes += line.drawn(listOf(from.f64() to from.f64(), from.f64() to from.f64()), arrows = true)
            block.close()
            return null
        }
        val block = Block(from, 7)
        from.skip(4)
        val at = from.box()
        val turn = from.f32()
        val outline = from.part(from.count()).let { if (it.left == 0) emptyList() else outline(it) }
        block.toFields()
        val text = if (block.has(0)) text(from.part(from.count()), base.version, pageOf) else null
        if (type == 3) {
            if (block.has(1)) from.skip(1)
            for (field in 2..4) if (block.has(field)) from.skip(4)
            var file: String? = null
            if (block.has(5)) {
                from.skip(4)
                if (from.u8() == 2) {
                    from.skip(1)
                    file = media[from.i32()]
                }
            }
            block.close()
            val picture = Block(from, 3)
            picture.toFields()
            val part = if (picture.has(1)) from.wholeBox() else null
            // Only a picture that knows its uncut size was cut.
            val crop = part.takeIf { picture.has(17) }
            if (file == null) leftOut++ else found.pictures += SamsungPicture(file, at, turn, crop?.takeIf { it.width >= 1 && it.height >= 1 })
        } else {
            if (type == 7) for (path in outline) if (path.size > 1) found.strokes += line.drawn(path, arrows = false)
            if (text != null && text.first.isNotBlank()) found.texts += SamsungText(text.first, text.second, at, turn)
        }
        return text?.first
    }

    /** What every object begins with. */
    private class Base(from: Bytes) {
        val version: Int
        val page: Int?

        init {
            val block = Block(from, 0)
            version = from.i32()
            from.narrow()
            from.skip(8 + 32 + 4 + 1)
            block.toFields()
            page = if (block.has(20)) pageIn(from, block) else null
            block.close()
        }

        private fun pageIn(from: Bytes, block: Block): Int? {
            if (block.has(0)) from.skip(4)
            if (block.has(1)) from.skip(16 * from.u16())
            if (block.has(2)) from.words()
            if (block.has(3)) bundle(from)
            if (block.has(4)) from.words()
            if (block.has(5)) bundle(from)
            if (block.has(6)) from.skip(4)
            if (block.has(7)) from.skip(8)
            if (block.has(8)) from.skip(8)
            if (block.has(13)) from.skip(8)
            if (block.has(14)) from.skip(8)
            if (block.has(15)) from.skip(1)
            if (block.has(16)) from.skip(20)
            if (block.has(17)) from.skip(4)
            if (block.has(18)) from.skip(16)
            if (block.has(19)) from.words()
            return from.i32()
        }

        private fun bundle(from: Bytes) {
            val kinds = from.u8()
            if (kinds and 1 != 0) repeat(from.u16()) {
                from.narrow()
                from.words()
            }
            if (kinds and 2 != 0) repeat(from.u16()) {
                from.narrow()
                from.skip(4)
            }
            if (kinds and 4 != 0) repeat(from.u16()) {
                from.narrow()
                repeat(from.u16()) { from.words() }
            }
            if (kinds and 8 != 0) repeat(from.u16()) {
                from.narrow()
                from.skip(from.count())
            }
        }
    }

    /** How the edge of a shape is drawn. */
    private class Line(from: Bytes) {
        private var color = 0xFF000000.toInt()
        private var width = 2f
        private var starts = false
        private var ends = false

        init {
            val block = Block(from, 6)
            block.toFields()
            if (block.has(2)) from.part(from.count()).let {
                it.flags()
                it.skip(1)
                color = it.color()
            }
            if (block.has(3)) from.part(from.count()).let {
                width = it.f32()
                it.skip(4)
                starts = it.u8() != 0
                it.skip(1)
                ends = it.u8() != 0
            }
            block.close()
        }

        fun drawn(points: List<Pair<Double, Double>>, arrows: Boolean): SamsungStroke {
            var all = points
            if (arrows && points.size > 1) {
                if (ends) all = all + head(all[all.size - 2], all.last())
                if (starts) all = head(points[1], points[0]).reversed() + all
            }
            return SamsungStroke(
                FloatArray(all.size) { all[it].first.toFloat() }, FloatArray(all.size) { all[it].second.toFloat() }, null,
                LongArray(all.size) { 5L * it }, color, width, false,
            )
        }

        /** An open arrowhead, drawn on from the tip. */
        private fun head(before: Pair<Double, Double>, tip: Pair<Double, Double>): List<Pair<Double, Double>> {
            val angle = Math.atan2(tip.second - before.second, tip.first - before.first)
            val long = width * 3.0 + 10
            fun side(by: Double) = tip.first - long * Math.cos(angle + by) to tip.second - long * Math.sin(angle + by)
            return listOf(side(0.45), tip, side(-0.45))
        }
    }

    private fun stroke(from: Bytes): SamsungStroke? {
        val block = Block(from, 1)
        val packed = block.flags and 1 != 0
        val tilted = block.flags and 4 != 0
        val even = block.flags and 16 != 0
        val n = from.u16()
        if (n == 0) return null
        val x = FloatArray(n)
        val y = FloatArray(n)
        val pressure = FloatArray(n)
        val time = LongArray(n)
        if (packed) {
            var atX = from.f64()
            var atY = from.f64()
            for (i in 0 until n) {
                if (i > 0) {
                    atX += step(from.u16(), 32)
                    atY += step(from.u16(), 32)
                }
                x[i] = atX.toFloat()
                y[i] = atY.toFloat()
            }
            var hard = from.f32().toDouble()
            for (i in 0 until n) {
                if (i > 0) hard += step(from.u16(), 4096)
                pressure[i] = hard.toFloat()
            }
            time[0] = from.i32().toLong() and 0xFFFFFFFFL
            for (i in 1 until n) time[i] = time[i - 1] + from.u16()
            if (tilted) from.skip(2 * (4 + 2 * (n - 1)))
        } else {
            for (i in 0 until n) {
                x[i] = from.f64().toFloat()
                y[i] = from.f64().toFloat()
            }
            for (i in 0 until n) pressure[i] = from.f32()
            for (i in 0 until n) time[i] = from.i32().toLong() and 0xFFFFFFFFL
            if (tilted) from.skip(8 * n)
        }
        from.skip(2)
        block.toFields()
        if (block.has(1)) from.skip(4)
        var color = if (block.has(2)) from.color() else 0xFF000000.toInt()
        val size = if (block.has(3)) from.f32() else 4f
        if (block.has(4)) from.skip(4)
        // What field 5 looks like is not known, so the pen cannot be read past it.
        val pen = if (block.has(7) && !block.has(5)) pens[from.i32()].orEmpty().substringAfterLast('.') else ""
        val marker = "Marker" in pen || "Highlighter" in pen
        // These two always let through what is under them, whatever their color says.
        if ((pen == "Marker4" || pen == "StraightHighlighter") && color ushr 24 > 0x80) color = color and 0xFFFFFF or (0x80 shl 24)
        if (x.any { !it.isFinite() } || y.any { !it.isFinite() } || !size.isFinite() || size <= 0) return null
        return SamsungStroke(x, y, pressure.takeUnless { even || marker || it.any { p -> !p.isFinite() } }, time, color, size, marker)
    }

    /** A sign, then a number with a fixed point. */
    private fun step(word: Int, parts: Int): Double = (word and 0x7FFF).toDouble() / parts * if (word and 0x8000 != 0) -1 else 1

    /** The words, and their size if one was chosen for the beginning. */
    private fun text(from: Bytes, version: Int, pageOf: ((Int) -> Things)?): Pair<String, Float?> {
        val words = from.longWords()
        var size: Float? = null
        repeat(from.count()) {
            val span = from.part(from.u16())
            val kind = span.i32()
            val start = span.i32()
            span.skip(8)
            if (kind == 3 && start == 0 && span.left >= 4) size = span.f32().takeIf { it in 4f..200f }
        }
        repeat(from.count()) { from.skip(from.u16()) }
        from.skip(16 + 1)
        from.skip(8 * from.u16())
        if (version >= 2035 && from.left >= 8) {
            val any = from.i32() and 1 == 1
            from.skip(4)
            if (any) repeat(from.count()) {
                val between = from.part(from.count())
                val length = between.count()
                val type = between.i32()
                val thing = between.part(length)
                attempt {
                    val page = Base(thing).page ?: 0
                    thing.at = 0
                    if (pageOf == null) leftOut++ else things(thing, type, pageOf(page), null)
                }
            }
        }
        // Stands where something other than text was put between the words.
        return words.replace("\uFFFC", "") to size
    }

    /** The lines of a shape, with its curves cut into short straight pieces. */
    private fun outline(from: Bytes): List<List<Pair<Double, Double>>> {
        val paths = ArrayList<MutableList<Pair<Double, Double>>>()
        fun point() = from.f64() to from.f64()
        fun path() = paths.lastOrNull() ?: throw SamsungProblem.unknownLayout()
        fun arc(box: Box, start: Double, sweep: Double) = List(33) { i ->
            val angle = Math.toRadians(start + sweep * i / 32)
            (box.left + box.right) / 2 + box.width / 2 * Math.cos(angle) to (box.top + box.bottom) / 2 + box.height / 2 * Math.sin(angle)
        }
        repeat(from.count()) {
            when (from.u8()) {
                1 -> paths += mutableListOf(point())
                2 -> path() += point()
                3 -> {
                    val (a, b, c) = Triple(path().last(), point(), point())
                    for (i in 1..12) (i / 12.0).let { t ->
                        fun mix(p: Double, q: Double, r: Double) = (1 - t) * (1 - t) * p + 2 * t * (1 - t) * q + t * t * r
                        path() += mix(a.first, b.first, c.first) to mix(a.second, b.second, c.second)
                    }
                }
                4 -> {
                    val a = path().last()
                    val (b, c, d) = Triple(point(), point(), point())
                    for (i in 1..16) (i / 16.0).let { t ->
                        val u = 1 - t
                        fun mix(p: Double, q: Double, r: Double, s: Double) = u * u * u * p + 3 * u * u * t * q + 3 * u * t * t * r + t * t * t * s
                        path() += mix(a.first, b.first, c.first, d.first) to mix(a.second, b.second, c.second, d.second)
                    }
                }
                5 -> arc(from.box(), from.f64(), from.f64()).let { if (paths.isEmpty()) paths += it.toMutableList() else path() += it }
                6 -> path().let { it += it.first() }
                7 -> paths += arc(from.box(), 0.0, 360.0).toMutableList()
                else -> throw SamsungProblem.unknownLayout()
            }
        }
        return paths
    }

    private companion object {
        /** No page comes near this; a larger one would not fit in memory. */
        const val MOST = 100_000_000L
        const val EOFX = 0x58464F45
    }
}
