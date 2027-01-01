package io.github.pwpp08.notes.ui.page

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot

/** A part of a page to take along, in the measure of the document. */
data class Piece(val leaf: Leaf, val area: Bounds)

/** Closer than this, in page units, two things belong together. Lines of a paragraph are about 7 apart. */
private const val ASIDE = 14f
private const val BELOW = 10f

/** The most between two lines of a table, or of the grid behind a chart. */
private const val ROW = 75f

/** The names along an axis, and what is measured, stand this close to a chart. */
private const val NAMES = 28f

/** A piece this large a share of the page is the page itself, or a frame around it. */
private const val MOSTLY = 0.7f

/**
 * What of a page is not empty paper, in coarse cells of [side] page units, counted from [left] and
 * [top]. Finds the picture, chart, table or paragraph at a point by the empty space around it.
 */
class Stencil(private val columns: Int, private val rows: Int, private val side: Float, private val left: Float, private val top: Float, private val ink: BooleanArray) {
    init {
        require(ink.size == columns * rows)
    }

    /** The boxes around what lies apart from the rest, in the measure of the document. */
    val boxes: List<Bounds> by lazy { ruled(apart()) }

    /** Every cell with ink reaches out half the way, and what then touches is one thing. */
    private fun apart(): List<Bounds> {
        val near = spread(ink, (ASIDE / side / 2).toInt(), (BELOW / side / 2).toInt())
        val seen = BooleanArray(near.size)
        val todo = IntArray(near.size)
        val found = ArrayList<Bounds>()
        for (first in near.indices) {
            if (!near[first] || seen[first]) continue
            var l = columns
            var t = rows
            var r = -1
            var b = -1
            var end = 0
            fun visit(cell: Int) {
                if (near[cell] && !seen[cell]) {
                    seen[cell] = true
                    todo[end++] = cell
                }
            }
            visit(first)
            var at = 0
            while (at < end) {
                val cell = todo[at++]
                val x = cell % columns
                val y = cell / columns
                if (ink[cell]) {
                    l = minOf(l, x)
                    r = maxOf(r, x)
                    t = minOf(t, y)
                    b = maxOf(b, y)
                }
                if (x > 0) visit(cell - 1)
                if (x < columns - 1) visit(cell + 1)
                if (y > 0) visit(cell - columns)
                if (y < rows - 1) visit(cell + columns)
            }
            if (r >= 0) found += Bounds(left + l * side, top + t * side, left + (r + 1) * side, top + (b + 1) * side)
        }
        return found
    }

    /** Long thin lines from left to right, from the top down. Text has none, and what is filled is thicker. */
    private fun rules(): List<Bounds> {
        val done = ArrayList<IntArray>()
        for (y in 0 until rows) {
            var x = 0
            while (x < columns) {
                val from = x
                while (x < columns && ink[y * columns + x]) x++
                if ((x - from) * side >= 80) {
                    // Goes on from the row above, as the same line or as something filled.
                    val above = done.find { it[3] == y && it[0] < x && it[2] > from }
                    if (above == null) done += intArrayOf(from, y, x, y + 1) else {
                        above[0] = minOf(above[0], from)
                        above[2] = maxOf(above[2], x)
                        above[3] = y + 1
                    }
                }
                x++
            }
        }
        return done.filter { it[3] - it[1] <= 3 }.map { (l, t, r, b) -> Bounds(left + l * side, top + t * side, left + r * side, top + b * side) }
    }

    /** Puts together what only lines connect: the rows of a table, or a chart and the grid behind it. */
    private fun ruled(boxes: List<Bounds>): List<Bounds> {
        val left = rules().toMutableList()
        val tables = ArrayList<Bounds>()
        while (left.isNotEmpty()) {
            val first = left.removeAt(0)
            var table = first
            for (next in left.toList()) if ((abs(next.left - table.left) < 6 || abs(next.right - table.right) < 6) && next.top - table.bottom < ROW) {
                table += next
                left -= next
            }
            // One line alone may as well lie under a heading or above a footnote.
            if (table != first) tables += table
        }
        if (tables.isEmpty()) return boxes
        var rest = boxes
        val whole = tables.map { table ->
            // The headings stand above the first line.
            val near = table.copy(top = table.top - BELOW - side)
            // The numbers of an axis stand outside the grid.
            val own = rest.filter { it.touches(near) && it.left >= table.left - 3 * ASIDE && it.right <= table.right + 3 * ASIDE }
            rest = rest - own.toSet()
            val whole = own.fold(table, Bounds::plus)
            // Single words, since a line as wide as the table is a paragraph.
            val names = rest.filter {
                it.bottom - it.top < 18 && it.right - it.left < 0.6f * (whole.right - whole.left) &&
                    it.left >= whole.left - ASIDE && it.right <= whole.right + ASIDE &&
                    it.top < whole.bottom + NAMES && it.bottom > whole.top - NAMES
            }
            rest = rest - names.toSet()
            names.fold(whole, Bounds::plus)
        }
        return rest + whole
    }

    private fun spread(from: BooleanArray, across: Int, down: Int): BooleanArray {
        fun along(from: BooleanArray, lines: Int, length: Int, by: Int, cell: (line: Int, at: Int) -> Int) = BooleanArray(from.size).also { to ->
            for (line in 0 until lines) {
                var last = -1
                for (at in 0 until length) if (from[cell(line, at)]) {
                    for (i in maxOf(last + 1, at - by)..minOf(length - 1, at + by)) to[cell(line, i)] = true
                    last = minOf(length - 1, at + by)
                }
            }
        }
        return along(along(from, rows, columns, across) { y, x -> y * columns + x }, columns, rows, down) { x, y -> y * columns + x }
    }

    /** What lies at a point, or close to it. Null on empty paper. */
    fun at(x: Float, y: Float): Bounds? {
        val page = columns * side * rows * side
        fun Bounds.size() = (right - left) * (bottom - top)
        val here = boxes.filter { it.contains(x, y) }
        // Inside a chart lie words of its own, so the larger one is meant, unless that is the page's frame.
        var piece = here.filter { it.size() < MOSTLY * page }.maxByOrNull { it.size() } ?: here.minByOrNull { it.size() }
            ?: boxes.map { it to hypot(maxOf(it.left - x, x - it.right, 0f), maxOf(it.top - y, y - it.bottom, 0f)) }.filter { it.second < 12f }.minByOrNull { it.second }?.first
            ?: return null
        // What reaches into it belongs to it, such as a label that sticks out.
        while (true) {
            val more = boxes.filter { it.touches(piece) && it.size() < piece.size() }.fold(piece, Bounds::plus)
            if (more == piece) return piece
            piece = more
        }
    }

    companion object {
        /** Of things whose places are known. */
        fun of(things: List<Bounds>, area: Bounds): Stencil {
            val side = maxOf(area.right - area.left, area.bottom - area.top) / 600
            val columns = ceil((area.right - area.left) / side).toInt().coerceAtLeast(1)
            val rows = ceil((area.bottom - area.top) / side).toInt().coerceAtLeast(1)
            val ink = BooleanArray(columns * rows)
            for (thing in things) {
                if (!thing.touches(area)) continue
                fun cell(at: Float, from: Float, most: Int) = ((at - from) / side).toInt().coerceIn(0, most - 1)
                for (y in cell(thing.top, area.top, rows)..cell(thing.bottom, area.top, rows)) {
                    ink.fill(true, y * columns + cell(thing.left, area.left, columns), y * columns + cell(thing.right, area.left, columns) + 1)
                }
            }
            return Stencil(columns, rows, side, area.left, area.top, ink)
        }

        /** Of pixels, ARGB. The color most common along the edges is taken for the paper. */
        fun of(pixels: IntArray, width: Int, height: Int, area: Bounds): Stencil {
            val edges = (0 until width).flatMap { listOf(pixels[it], pixels[(height - 1) * width + it]) } +
                (0 until height).flatMap { listOf(pixels[it * width], pixels[it * width + width - 1]) }
            // Shades that differ a little, as in a scan, count as one.
            val paper = edges.groupBy { it and 0xF0F0F0 }.maxBy { it.value.size }.value.let { it[it.size / 2] }
            fun off(a: Int, by: Int) = abs((a shr by and 0xFF) - (paper shr by and 0xFF))
            val ink = BooleanArray(pixels.size) { i -> pixels[i].let { off(it, 16) + off(it, 8) + off(it, 0) } > 60 }
            return Stencil(width, height, (area.right - area.left) / width, area.left, area.top, ink)
        }
    }
}

/** Looks for pieces on an open document, and remembers the page it looked at last. */
class PieceFinder(private val view: PageView) {
    private var last: Triple<Any, Int, Stencil>? = null

    suspend fun at(x: Float, y: Float): Piece? {
        val leaf = view.editor.leafNear(x, y)
        val stencil = stencil(leaf)
        val found = withContext(Dispatchers.Default) { stencil.at(x, y) } ?: return null
        // A little air around it, without leaving the page.
        val area = found.grown(5f).let { if (view.type.paged) it.within(leaf.bounds) else it }
        return Piece(leaf, area)
    }

    private suspend fun stencil(leaf: Leaf): Stencil {
        val editor = view.editor
        val area = if (view.type.paged) leaf.bounds else view.viewport.seen(view.width, view.height)
        val key: Any = if (view.type.paged) leaf.page.id else area
        // An open PDF arrives later than its page, and until then the page looks empty.
        last?.let { (of, version, stencil) -> if (of == key && version == editor.version && stencil.boxes.isNotEmpty()) return stencil }
        val version = editor.version
        val made = if (leaf.page.pdfPage != null) {
            val picture = pictureOf(view, area, most = 600f, leaves = listOf(leaf))
            withContext(Dispatchers.Default) {
                val pixels = IntArray(picture.width * picture.height)
                picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
                Stencil.of(pixels, picture.width, picture.height, area)
            }
        } else {
            // The print of squared paper would tie everything together, so only what lies on it counts.
            val things = editor.itemsIn(area).filter { it.pageId == leaf.page.id }.map(editor::reachOf) +
                editor.marksIn(area).filter { it.row.pageId == leaf.page.id }.mapNotNull { it.reach }
            withContext(Dispatchers.Default) { Stencil.of(things, area) }
        }
        last = Triple(key, version, made)
        return made
    }
}

/** The part of this box that is inside [other]. */
fun Bounds.within(other: Bounds) = Bounds(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))

/**
 * Where a [piece] lands when it is let go of at a point of the document. [holdX] and [holdY] say at
 * which share of it the finger holds it. It keeps its size, times [by], but always fits on the [paper].
 */
fun landing(piece: Bounds, x: Float, y: Float, holdX: Float, holdY: Float, by: Float, paper: Bounds?): Bounds {
    val wide = piece.right - piece.left
    val high = piece.bottom - piece.top
    val fit = if (paper == null) by else minOf(by, 0.9f * (paper.right - paper.left) / wide, 0.9f * (paper.bottom - paper.top) / high)
    val w = wide * fit
    val h = high * fit
    val left = (x - holdX * w).let { if (paper == null) it else it.coerceIn(paper.left, paper.right - w) }
    val top = (y - holdY * h).let { if (paper == null) it else it.coerceIn(paper.top, paper.bottom - h) }
    return Bounds(left, top, left + w, top + h)
}
