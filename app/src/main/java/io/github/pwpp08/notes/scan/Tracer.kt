package io.github.pwpp08.notes.scan

import io.github.pwpp08.notes.data.Paper
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A photo of one sheet, cut out and upright, as 0xRRGGBB from left to right and top to bottom. */
class Photo(val width: Int, val height: Int, val pixels: IntArray)

/**
 * A line that was on the paper. [points] has x and y in turn, in the direction a hand would most
 * likely go. [color] is null for ordinary dark ink, [pressure] unless a hand wrote it on a screen.
 */
class TracedLine(val points: FloatArray, val width: Float, val color: Int?, val marker: Boolean = false, val pressure: FloatArray? = null)

/** What was on a sheet, in units of which the sheet is as wide as was asked for. */
class TracedPage(val width: Float, val height: Float, val paper: Paper, val lines: List<TracedLine>)

/** The longest side a photo is traced at, in pixels: a pen line is then four to six wide. */
const val TRACED_SIDE = 2200

/**
 * Turns a photo of handwriting into lines. Works without Android and without a connection: the
 * light is evened out, print such as ruled lines is taken away, and what is left is thinned to the
 * path the pen took. A sheet as wide as [across] comes out.
 */
fun trace(photo: Photo, across: Float): TracedPage {
    val sheet = Flat.of(photo)
    // Everything that is a matter of size below was set for a sheet of paper traced at full size.
    val unit = max(0.4f, max(photo.width, photo.height) / TRACED_SIDE.toFloat())
    val marked = Markers.find(sheet, unit)
    val paper = Print.remove(sheet, unit)
    val mask = inkOf(sheet, unit)
    val distance = distances(mask, sheet.width, sheet.height)
    dropEdges(mask, distance, sheet.width, sheet.height)
    thin(mask, sheet.width, sheet.height)
    val scale = across / photo.width
    val paths = Paths(mask, distance, sheet).all()
    val pens = Pens(paths)
    val lines = marked.map { TracedLine(it.points.scaled(scale), it.width * scale, seeThrough(it.color), marker = true) }
    val drawn = paths.mapIndexed { i, p -> TracedLine(p.smooth(unit).scaled(scale), pens.width(i) * scale, pens.color(i)) }
    return TracedPage(across, photo.height * scale, paper, lines + drawn.withoutSpecks())
}

/** What is left at the edges of highlighter and print: hair-thin and hardly longer than a dot, or as bright as a marker. */
private fun List<TracedLine>.withoutSpecks(): List<TracedLine> {
    if (isEmpty()) return this
    val usual = map { it.width }.sorted()[size / 2]
    return filterNot { l ->
        val t = Track(l.points)
        max(t.right - t.left, t.bottom - t.top) < 2.5f * usual && (l.width < 0.4f * usual || l.color != null && brightest(l.color) >= 235 && l.color shr 8 and 0xFF >= 200)
    }
}

/** The color with which a highlighter looks like [color] on white paper, and still lets things show through. */
private fun seeThrough(color: Int): Int {
    val cover = (1 - darkest(color) / 255f).coerceIn(0.4f, 0.6f)
    var made = (cover * 255).roundToInt()
    for (shift in intArrayOf(16, 8, 0)) made = made shl 8 or (255 - (255 - (color shr shift and 0xFF)) / cover).roundToInt().coerceIn(0, 255)
    return made
}

private fun FloatArray.scaled(by: Float) = FloatArray(size) { this[it] * by }

/** The photo as if the paper were evenly white. */
internal class Flat(val width: Int, val height: Int, val pixels: IntArray, val dark: ByteArray) {
    /** Where the paper has a printed line, whatever may be written over it. */
    val printed = BooleanArray(pixels.size)

    fun darkness(at: Int) = dark[at].toInt() and 0xFF

    companion object {
        fun of(photo: Photo): Flat {
            val (w, h) = photo.width to photo.height
            val side = max(16, max(w, h) / 50)
            val across = (w + side - 1) / side
            val down = (h + side - 1) / side
            // Paper is the bright part of any small area. Where writing is dense, the areas around it know better.
            val light = Array(3) { FloatArray(across * down) }
            val count = IntArray(256)
            for (c in 0..2) for (ty in 0 until down) for (tx in 0 until across) {
                count.fill(0)
                var all = 0
                for (y in ty * side until min(h, (ty + 1) * side)) for (x in tx * side until min(w, (tx + 1) * side)) {
                    count[photo.pixels[y * w + x] shr (16 - 8 * c) and 0xFF]++
                    all++
                }
                var left = all / 5
                var level = 255
                while (level > 1 && left >= count[level]) left -= count[level--]
                light[c][ty * across + tx] = level.toFloat()
            }
            for (c in 0..2) light[c] = soft(brighter(light[c], across, down), across, down)

            val out = IntArray(w * h)
            val dark = ByteArray(w * h)
            for (y in 0 until h) {
                val fy = ((y + 0.5f) / side - 0.5f).coerceIn(0f, down - 1f)
                val y0 = min(fy.toInt(), max(0, down - 2))
                val y1 = min(y0 + 1, down - 1)
                val ay = fy - y0
                for (x in 0 until w) {
                    val fx = ((x + 0.5f) / side - 0.5f).coerceIn(0f, across - 1f)
                    val x0 = min(fx.toInt(), max(0, across - 2))
                    val x1 = min(x0 + 1, across - 1)
                    val ax = fx - x0
                    val p = photo.pixels[y * w + x]
                    var made = 0
                    var least = 255
                    for (c in 0..2) {
                        val l = light[c]
                        val white = (l[y0 * across + x0] * (1 - ax) + l[y0 * across + x1] * ax) * (1 - ay) +
                            (l[y1 * across + x0] * (1 - ax) + l[y1 * across + x1] * ax) * ay
                        val v = min(255, ((p shr (16 - 8 * c) and 0xFF) * 255 / white).toInt())
                        made = made shl 8 or v
                        least = min(least, v)
                    }
                    out[y * w + x] = made
                    dark[y * w + x] = (255 - least).toByte()
                }
            }
            return Flat(w, h, out, dark)
        }

        private fun brighter(a: FloatArray, w: Int, h: Int) = FloatArray(a.size) { i ->
            val near = ArrayList<Float>(9)
            for (y in max(0, i / w - 1)..min(h - 1, i / w + 1)) for (x in max(0, i % w - 1)..min(w - 1, i % w + 1)) near += a[y * w + x]
            near.sort()
            max(a[i], near[near.size * 2 / 3])
        }

        private fun soft(a: FloatArray, w: Int, h: Int) = FloatArray(a.size) { i ->
            var sum = 0f
            var n = 0
            for (y in max(0, i / w - 1)..min(h - 1, i / w + 1)) for (x in max(0, i % w - 1)..min(w - 1, i % w + 1)) {
                sum += a[y * w + x]
                n++
            }
            sum / n
        }
    }
}

private fun brightest(p: Int) = max(p shr 16 and 0xFF, max(p shr 8 and 0xFF, p and 0xFF))
private fun darkest(p: Int) = min(p shr 16 and 0xFF, min(p shr 8 and 0xFF, p and 0xFF))
private fun colorful(p: Int) = brightest(p) - darkest(p)

/** How far ink is from black or gray, whatever it is thinned with: 0 for a pencil, about 0.2 for a dark blue pen, more for a red one. */
private fun tint(p: Int) = colorful(p) / (255f - darkest(p)).coerceAtLeast(1f)

/** Broad strokes of highlighter. Finding them also takes them away, so that the ink on them stands on white. */
internal object Markers {
    class Found(val points: FloatArray, val width: Float, val color: Int)

    fun find(sheet: Flat, unit: Float): List<Found> {
        val (w, h) = sheet.width to sheet.height
        val bright = BooleanArray(w * h) { sheet.pixels[it].let { p -> brightest(p) >= 205 && colorful(p) >= 42 } }
        // A pen's line is never this broad, not even its pale edge.
        val r = (5 * unit).roundToInt().coerceAtLeast(2)
        val core = spread(shrink(bright, w, h, r), w, h, r)
        val found = ArrayList<Found>()
        // Writing under the marker cuts it into pieces.
        val wide = (14 * unit).roundToInt()
        for (part in parts(shrink(spread(core, w, h, wide), w, h, wide), w, h)) {
            var (l, t) = w to h
            var (rr, b) = 0 to 0
            for (at in part) {
                l = min(l, at % w)
                rr = max(rr, at % w)
                t = min(t, at / w)
                b = max(b, at / w)
            }
            if (rr - l < 40 * unit || part.size < 700 * unit * unit) continue
            val color = middle(part.filter { core[it] }.toIntArray(), sheet)
            // Pen on it is darker than the marker itself.
            val reach = (3 * unit).roundToInt()
            val step = (12 * unit).roundToInt().coerceAtLeast(4)
            val top = IntArray((rr - l) / step + 1) { h }
            val bottom = IntArray(top.size) { -1 }
            for (at in part) ((at % w - l) / step).let { top[it] = min(top[it], at / w); bottom[it] = max(bottom[it], at / w) }
            // Words under the marker leave holes in it, so everything between its edges counts.
            val area = (max(0, l - reach)..min(w - 1, rr + reach)).flatMap { x ->
                val slot = ((x - l) / step).coerceIn(0, top.lastIndex)
                (max(0, top[slot] - reach)..min(h - 1, bottom[slot] + reach)).map { it * w + x }
            }
            for (at in area) {
                val p = sheet.pixels[at]
                var made = 0
                for (shift in intArrayOf(16, 8, 0)) made = made shl 8 or min(255, (p shr shift and 0xFF) * 255 / max(1, color shr shift and 0xFF))
                sheet.pixels[at] = made
                sheet.dark[at] = (255 - darkest(made)).toByte()
            }
            found += strokes(top, bottom, l, rr, step, unit, color)
        }
        return found
    }

    private fun strokes(top: IntArray, bottom: IntArray, l: Int, r: Int, step: Int, unit: Float, color: Int): List<Found> {
        val slots = top.size
        val tall = (0 until slots).filter { bottom[it] >= 0 }.map { bottom[it] - top[it] + 1 }.sorted().let { it[it.size / 2] }
        // Several lines that were marked together.
        val rows = max(1, (tall / (75 * unit)).roundToInt())
        return List(rows) { row ->
            val points = ArrayList<Float>()
            for (s in 0 until slots) if (bottom[s] >= 0) {
                points += min(r.toFloat(), l + (s + 0.5f) * step)
                points += top[s] + (bottom[s] - top[s] + 1) * (row + 0.5f) / rows
            }
            Found(points.toFloatArray(), tall.toFloat() / rows, color)
        }.filter { it.points.size >= 4 }
    }

    private fun middle(part: IntArray, sheet: Flat): Int {
        var made = 0
        for (shift in intArrayOf(16, 8, 0)) {
            val count = IntArray(256)
            for (at in part) count[sheet.pixels[at] shr shift and 0xFF]++
            var left = part.size / 2
            var v = 0
            while (left >= count[v]) left -= count[v++]
            made = made shl 8 or v
        }
        return made
    }

    private fun shrink(a: BooleanArray, w: Int, h: Int, r: Int) = slide(slide(a, w, h, r, 1, all = true), w, h, r, w, all = true)
    private fun spread(a: BooleanArray, w: Int, h: Int, r: Int) = slide(slide(a, w, h, r, 1, all = false), w, h, r, w, all = false)

    /** Whether all, or any, of the pixels up to [r] away in one direction are set. */
    private fun slide(a: BooleanArray, w: Int, h: Int, r: Int, step: Int, all: Boolean): BooleanArray {
        val out = BooleanArray(a.size)
        val (lanes, long) = if (step == 1) h to w else w to h
        for (lane in 0 until lanes) {
            val start = if (step == 1) lane * w else lane
            var set = 0
            for (i in 0 until min(r, long)) if (a[start + i * step]) set++
            for (i in 0 until long) {
                if (i + r < long && a[start + (i + r) * step]) set++
                if (i - r - 1 >= 0 && a[start + (i - r - 1) * step]) set--
                out[start + i * step] = if (all) set == 2 * r + 1 else set > 0
            }
        }
        return out
    }
}

/** The ruled lines or squares printed on the paper. */
internal object Print {
    fun remove(sheet: Flat, unit: Float): Paper {
        // Both are looked for before either is taken away, or the second would be full of holes.
        val across = Ruling.of(sheet, unit, lying = true)
        val down = Ruling.of(sheet, unit, lying = false)
        across?.erase()
        down?.erase()
        return if (across != null && down != null) Paper.Grid else if (across != null) Paper.Lines else Paper.Blank
    }

    /** Lines of print in one direction. [rows] says for each where it is in each of the [bands] the sheet is cut into. */
    private class Ruling(val side: Side, val rows: List<FloatArray>, val levels: List<Pair<Int, Float>>, val thick: Int) {
        fun erase() {
            val reach = thick / 2 + 2
            for ((row, level) in rows.zip(levels)) for (i in 0 until side.long) {
                val at = ((i + 0.5f) * BANDS / side.long - 0.5f).coerceIn(0f, BANDS - 1f)
                val k = min(at.toInt(), BANDS - 2)
                val on = if (row[k].isNaN()) row[k + 1] else if (row[k + 1].isNaN()) row[k] else row[k] + (row[k + 1] - row[k]) * (at - k)
                if (on.isNaN()) continue
                val lane = on.roundToInt()
                for (l in lane - reach..lane + reach) side.printed(l, i)
                // The print wanders a little within a band. What stands out on either side of it is ink that crosses.
                var from = (lane - reach..lane + reach).filter { side.dark(it, i) >= FAINT }.minByOrNull { abs(it - lane) } ?: continue
                var to = from
                while (to - from <= thick + 2 && side.dark(from - 1, i) >= FAINT) from--
                while (to - from <= thick + 2 && side.dark(to + 1, i) >= FAINT) to++
                if (to - from + 1 > thick + 2) continue
                val core = (from..to).maxBy { side.dark(it, i) }
                if (side.dark(core, i) < level.first * 1.3f + 8 && side.tint(core, i) < level.second + 0.13f) for (l in from..to) side.clear(l, i)
            }
        }

        companion object {
            private class Chain(var last: Int, val at: FloatArray = FloatArray(BANDS) { Float.NaN }) {
                val seen get() = at.count { !it.isNaN() }
                /** Works out the bands where it could not be seen, those past its ends only when [beyond] is set. */
                fun fill(beyond: Boolean = true) {
                    val known = at.indices.filter { !at[it].isNaN() }
                    for (i in at.indices) if (at[i].isNaN()) {
                        val a = known.lastOrNull { it < i } ?: known[0]
                        val b = known.firstOrNull { it > i } ?: known.last()
                        val (p, q) = if (a != b && a < i && b > i) a to b else if (i < known[0]) known[0] to known[min(3, known.size - 1)] else known[max(0, known.size - 4)] to known.last()
                        if (beyond || i in known[0]..known.last()) at[i] = at[p] + (at[q] - at[p]) * (i - p) / max(1, q - p)
                    }
                }
            }

            /** Null when nothing is printed in this direction. */
            fun of(sheet: Flat, unit: Float, lying: Boolean): Ruling? {
                val side = Side(sheet, lying)
                val most = (8 * unit).roundToInt().coerceAtLeast(3)
                val chains = ArrayList<Chain>()
                val thicks = IntArray(most + 1)
                val levels = IntArray(256)
                for (band in 0 until BANDS) {
                    val (start, end) = band * side.long / BANDS to (band + 1) * side.long / BANDS
                    // How much of the band each lane has of something as thin as a printed line.
                    val hits = IntArray(side.lanes)
                    for (i in start until end) {
                        var lane = 0
                        while (lane < side.lanes) {
                            if (side.dark(lane, i) < FAINT) { lane++; continue }
                            val from = lane
                            while (lane < side.lanes && side.dark(lane, i) >= FAINT) lane++
                            if (lane - from <= most) hits[(from + lane - 1) / 2]++
                        }
                    }
                    val near = (2 * unit).roundToInt().coerceAtLeast(1)
                    fun sum(l: Int) = (max(0, l - near)..min(side.lanes - 1, l + near)).sumOf { hits[it] }
                    var lane = 0
                    while (lane < side.lanes) {
                        if (sum(lane) < 0.55f * (end - start)) { lane++; continue }
                        val best = (lane..min(side.lanes - 1, lane + 3 * near)).maxBy { sum(it) }
                        val middle = (max(0, best - near)..min(side.lanes - 1, best + near)).let { r -> r.sumOf { it * hits[it] } / r.sumOf { hits[it] }.toFloat() }
                        val on = chains.filter { band - it.last in 1..5 && abs(it.at[it.last] - middle) <= (3 + 1.5f * (band - it.last)) * unit }.minByOrNull { abs(it.at[it.last] - middle) }
                        (on ?: Chain(band).also { chains += it }).let { it.at[band] = middle; it.last = band }
                        lane = best + 3 * near
                    }
                }
                val long = chains.filter { it.seen >= 0.5f * BANDS }.sortedByDescending { it.seen }
                if (long.size < 5) return null
                fun middle(c: Chain) = c.at.filter { !it.isNaN() }.average()
                val apart = long.map(::middle).sorted().zipWithNext { a, b -> b - a }.sorted().let { it[it.size / 2] }
                // A long line somebody drew lies between the printed ones.
                val kept = ArrayList<Chain>()
                for (c in long) if (kept.all { abs(middle(it) - middle(c)) > 0.7 * apart }) kept += c
                val gaps = kept.map(::middle).sorted().zipWithNext { a, b -> b - a }
                fun fits(gap: Double) = (gap / apart).let { abs(it - it.roundToInt()) < 0.17 }
                // Text on blank paper has lines too, but no print is as even.
                if (kept.size < 5 || gaps.count(::fits) < 0.75 * gaps.size) return null
                // Where much is written, only pieces of a printed line show. They are where the next one is due.
                for (c in kept) c.fill()
                val sure = kept.toList()
                for (c in chains.sortedByDescending { it.seen }) if (c.seen >= 4 && c !in long) {
                    fun away(o: Chain) = c.at.indices.filter { !c.at[it].isNaN() && !o.at[it].isNaN() }.map { (c.at[it] - o.at[it]).toDouble() }.ifEmpty { listOf(1e9) }.average()
                    val nearest = sure.map(::away).minBy { abs(it) }
                    if (!fits(nearest)) continue
                    val same = kept.drop(sure.size).find { abs(away(it)) < 0.3 * apart }
                    if (same == null) kept += c else for (i in c.at.indices) if (same.at[i].isNaN()) same.at[i] = c.at[i]
                }
                for (c in kept.drop(sure.size)) c.fill(beyond = false)
                val own = kept.map { c ->
                    levels.fill(0)
                    val tints = ArrayList<Float>()
                    for (i in 0 until side.long step 3) {
                        val lane = c.at[i * BANDS / side.long].let { if (it.isNaN()) return@let null else it.roundToInt() } ?: continue
                        val run = (lane - most..lane + most).filter { side.dark(it, i) >= FAINT }
                        if (run.isEmpty() || run.size > most) continue
                        thicks[run.size]++
                        val core = run.maxBy { side.dark(it, i) }
                        levels[side.dark(core, i)]++
                        tints += side.tint(core, i)
                    }
                    middle(levels) to (tints.sorted().getOrNull(tints.size / 2) ?: 0f)
                }
                return Ruling(side, kept.map { it.at }, own, middle(thicks))
            }

            private fun middle(count: IntArray): Int {
                var left = count.sum() / 2
                var v = 0
                while (v < count.lastIndex && left >= count[v]) left -= count[v++]
                return v
            }
        }
    }

    /** The sheet, or the sheet on its side, so that lines always go along [long]. */
    private class Side(private val sheet: Flat, private val lying: Boolean) {
        val lanes = if (lying) sheet.height else sheet.width
        val long = if (lying) sheet.width else sheet.height
        private fun at(lane: Int, i: Int) = if (lying) lane * sheet.width + i else i * sheet.width + lane
        fun dark(lane: Int, i: Int) = if (lane !in 0 until lanes || i !in 0 until long) 0 else sheet.darkness(at(lane, i))
        fun tint(lane: Int, i: Int) = tint(sheet.pixels[at(lane, i)])
        fun clear(lane: Int, i: Int) { sheet.dark[at(lane, i)] = 0 }
        fun printed(lane: Int, i: Int) { if (lane in 0 until lanes) sheet.printed[at(lane, i)] = true }
    }

    private const val FAINT = 16
    private const val BANDS = 24
}

/** Which pixels are ink. */
internal fun inkOf(sheet: Flat, unit: Float): BooleanArray {
    val (w, h) = sheet.width to sheet.height
    val count = IntArray(256)
    for (at in sheet.dark.indices) count[sheet.darkness(at)]++
    // How dark this pen is: a pencil needs a lower bar than a felt pen.
    val some = (45..255).sumOf { count[it] }
    var left = some / 4
    var level = 255
    while (level > 45 && left >= count[level]) left -= count[level--]
    val sure = (level * 0.55f).coerceIn(48f, 110f)
    val likely = sure * 0.7f
    val mask = BooleanArray(w * h) { sheet.darkness(it) >= likely }
    val edge = (0.01f * w).toInt()
    val out = BooleanArray(w * h)
    for (part in parts(mask, w, h)) {
        if (part.size < 9 * unit * unit || part.count { sheet.darkness(it) >= sure } < 0.12f * part.size) continue
        // What shines through from the other side is paler than all that was written here.
        if (part.count { sheet.darkness(it) >= 0.62f * level || tint(sheet.pixels[it]) > 0.25f } < 0.1f * part.size) continue
        var (l, t) = w to h
        var (r, b) = 0 to 0
        for (at in part) {
            l = min(l, at % w)
            r = max(r, at % w)
            t = min(t, at / w)
            b = max(b, at / w)
        }
        // A crumb of a printed line.
        if (max(r - l, b - t) < 50 * unit && part.count { sheet.printed[it] } > 0.8f * part.size) continue
        // The shadow beside the sheet, or what lies under it.
        if (r < edge || l > w - edge || b < edge || t > h - edge) continue
        for (at in part) out[at] = true
    }
    return out
}

/** The pixels of each connected part. */
internal fun parts(mask: BooleanArray, w: Int, h: Int): Sequence<IntArray> = sequence {
    val left = mask.copyOf()
    var stack = IntArray(1024)
    var part = IntArray(1024)
    for (from in left.indices) if (left[from]) {
        var n = 1
        var size = 0
        stack[0] = from
        left[from] = false
        while (n > 0) {
            val at = stack[--n]
            if (size == part.size) part = part.copyOf(2 * size)
            part[size++] = at
            val (x, y) = at % w to at / w
            for (ny in max(0, y - 1)..min(h - 1, y + 1)) for (nx in max(0, x - 1)..min(w - 1, x + 1)) {
                val next = ny * w + nx
                if (left[next]) {
                    left[next] = false
                    if (n == stack.size) stack = stack.copyOf(2 * n)
                    stack[n++] = next
                }
            }
        }
        yield(part.copyOf(size))
    }
}

/** How far each pixel of ink is from the edge of the ink, in thirds of a pixel. */
internal fun distances(mask: BooleanArray, w: Int, h: Int): ShortArray {
    val d = ShortArray(w * h) { if (mask[it]) 3000 else 0 }
    fun near(at: Int, x: Int, y: Int, by: Int) = if (x < 0 || y < 0 || x >= w || y >= h) by else d[y * w + x] + by
    for (y in 0 until h) for (x in 0 until w) (y * w + x).let { at ->
        if (mask[at]) d[at] = minOf(d[at].toInt(), min(near(at, x - 1, y, 3), near(at, x, y - 1, 3)), min(near(at, x - 1, y - 1, 4), near(at, x + 1, y - 1, 4))).toShort()
    }
    for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) (y * w + x).let { at ->
        if (mask[at]) d[at] = minOf(d[at].toInt(), min(near(at, x + 1, y, 3), near(at, x, y + 1, 3)), min(near(at, x + 1, y + 1, 4), near(at, x - 1, y + 1, 4))).toShort()
    }
    return d
}

/** Takes away what is much broader than a pen and near the edge: a spiral, a clip or the table under the sheet. */
private fun dropEdges(mask: BooleanArray, distance: ShortArray, w: Int, h: Int) {
    val usual = distance.indices.filter { mask[it] }.map { distance[it].toInt() }.sorted().let { if (it.isEmpty()) return else it[it.size * 3 / 4] }
    for (part in parts(mask, w, h)) {
        val near = part.minOf { minOf(it % w, w - 1 - it % w, it / w, h - 1 - it / w) }
        if (near > 0.03f * w) continue
        if (part.maxOf { distance[it].toInt() } > 2.2f * usual && part.count { distance[it] > 1.5f * usual } > 0.15f * part.size) for (at in part) mask[at] = false
    }
}

/** Eats away at ink from all sides until lines one pixel wide are left (Zhang and Suen, 1984). */
internal fun thin(mask: BooleanArray, w: Int, h: Int) {
    for (x in 0 until w) { mask[x] = false; mask[(h - 1) * w + x] = false }
    for (y in 0 until h) { mask[y * w] = false; mask[y * w + w - 1] = false }
    val around = intArrayOf(-w, -w + 1, 1, w + 1, w, w - 1, -1, -w - 1)
    var todo = mask.indices.filter { mask[it] }.toIntArray()
    val gone = ArrayList<Int>()
    do {
        var any = false
        for (turn in 0..1) {
            gone.clear()
            for (at in todo) {
                if (!mask[at]) continue
                var set = 0
                var starts = 0
                for (i in 0..7) {
                    val here = mask[at + around[i]]
                    if (here) set++ else if (mask[at + around[(i + 1) % 8]]) starts++
                }
                if (set !in 2..6 || starts != 1) continue
                val n = mask[at - w]
                val e = mask[at + 1]
                val s = mask[at + w]
                val v = mask[at - 1]
                if (if (turn == 0) !(n && e && s) && !(e && s && v) else !(n && e && v) && !(n && s && v)) gone += at
            }
            for (at in gone) mask[at] = false
            if (gone.isNotEmpty()) any = true
        }
        if (any) todo = todo.filter { mask[it] }.toIntArray()
    } while (any)
    // Corners of a staircase are not needed to hold the line together, and would look like forks.
    for (at in todo) {
        val n = mask[at - w]
        val e = mask[at + 1]
        val s = mask[at + w]
        val v = mask[at - 1]
        val corner = n && e && !mask[at + w - 1] && !s && !v || e && s && !mask[at - w - 1] && !n && !v ||
            s && v && !mask[at - w + 1] && !n && !e || v && n && !mask[at + w + 1] && !s && !e
        if (corner) mask[at] = false
    }
}

/** Which pens were used. Every line of one pen gets the same color and, if it is about right, the same width. */
private class Pens(private val paths: List<Path>) {
    private class Ink(val hue: Float, var color: Int)

    private val usual = paths.filter { it.length > 8 }.map { it.width }.sorted().let { if (it.isEmpty()) 4f else it[it.size / 2] }
    private val inks = ArrayList<Ink>()
    private val inkOf = arrayOfNulls<Ink>(paths.size)

    init {
        val hues = FloatArray(360)
        for (p in paths) if (tinted(p.color)) hues[hue(p.color).toInt() % 360] += p.length
        val all = hues.sum()
        while (true) {
            // The strongest color that is not near one already found.
            val best = (0 until 360).maxByOrNull { h -> if (inks.any { apart(it.hue, h.toFloat()) < 32 }) -1f else (-12..12).sumOf { hues[(h + it + 360) % 360].toDouble() }.toFloat() } ?: break
            val weight = if (inks.any { apart(it.hue, best.toFloat()) < 32 }) 0f else (-12..12).sumOf { hues[(best + it + 360) % 360].toDouble() }.toFloat()
            if (weight < 40 || weight < 0.01f * all || inks.size == 8) break
            inks += Ink(best.toFloat(), 0)
        }
        for ((i, p) in paths.withIndex()) if (tinted(p.color)) inkOf[i] = inks.minByOrNull { apart(it.hue, hue(p.color)) }?.takeIf { apart(it.hue, hue(p.color)) < 45 }
        for (ink in inks) {
            val own = paths.indices.filter { inkOf[it] === ink }.map { paths[it] }.filter { it.length > 10 }.ifEmpty { continue }
            fun middle(shift: Int) = own.map { it.color shr shift and 0xFF }.sorted().let { it[it.size / 2] }
            ink.color = vivid(middle(16), middle(8), middle(0))
        }
        // The dot of an i is too small to tell its color. It has that of the letter.
        val large = paths.indices.filter { paths[it].length >= SURE * usual }
        for (i in paths.indices) if (paths[i].length < SURE * usual) {
            val p = paths[i]
            val near = large.minByOrNull { p.away(paths[it]) } ?: continue
            if (p.away(paths[near]) < 12 * usual) inkOf[i] = inkOf[near]
        }
        // A dark blue pen looks black here and there. The words around it tell.
        val first = inkOf.copyOf()
        for (i in paths.indices) if (tint(paths[i].color).let { it in 0.06f..0.24f || it < 0.4f && brightest(paths[i].color) < 110 } || paths[i].length < SURE * usual) {
            val votes = HashMap<Ink?, Float>()
            for (j in large) paths[i].away(paths[j]).let { if (it < 25 * usual) votes.merge(first[j], min(paths[j].length, 25 * usual) / (1 + it / usual) * exp(-9 * abs(tint(paths[i].color) - tint(paths[j].color))), Float::plus) }
            inkOf[i] = votes.maxByOrNull { it.value }?.key ?: continue
        }
    }

    fun color(i: Int): Int? = inkOf[i]?.color?.takeIf { it != 0 }?.let { 0xFF000000.toInt() or it }
    fun width(i: Int) = paths[i].width.let { if (it in 0.6f * usual..1.5f * usual) usual else it }

    private fun tinted(p: Int) = colorful(p) >= 16 && tint(p) >= if (brightest(p) < 110) 0.24f else 0.15f
    private fun apart(a: Float, b: Float) = abs(a - b).let { min(it, 360 - it) }

    private fun hue(p: Int): Float {
        val r = p shr 16 and 0xFF
        val g = p shr 8 and 0xFF
        val b = p and 0xFF
        val span = colorful(p).coerceAtLeast(1).toFloat()
        val h = when (brightest(p)) {
            r -> (g - b) / span
            g -> 2 + (b - r) / span
            else -> 4 + (r - g) / span
        }
        return (h * 60 + 360) % 360
    }

    /** A thin line on a photo has some of the paper's white in it, and of the gray of its own shadow. */
    private fun vivid(r: Int, g: Int, b: Int): Int {
        val gray = 0.6f * (255 - maxOf(r, g, b))
        val by = 215 / (255 - minOf(r, g, b) - gray).coerceAtLeast(1f)
        fun of(v: Int) = (255 - (255 - v - gray) * by).roundToInt().coerceIn(0, 255)
        return of(r) shl 16 or (of(g) shl 8) or of(b)
    }

    private companion object {
        /** How long a line has to be to show its color, in widths of the pen. */
        const val SURE = 4
    }
}
