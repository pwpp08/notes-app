package io.github.pwpp08.notes.scan

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One movement of the pen in pixels, x and y in turn. */
internal class Path(val points: FloatArray, val width: Float, val color: Int) {
    val length = (2 until points.size step 2).sumOf { hypot(points[it] - points[it - 2], points[it + 1] - points[it - 1]).toDouble() }.toFloat()
    private val left = points.filterIndexed { i, _ -> i % 2 == 0 }.min()
    private val right = points.filterIndexed { i, _ -> i % 2 == 0 }.max()
    private val top = points.filterIndexed { i, _ -> i % 2 == 1 }.min()
    private val bottom = points.filterIndexed { i, _ -> i % 2 == 1 }.max()

    fun away(o: Path) = hypot(max(0f, max(left - o.right, o.left - right)), max(0f, max(top - o.bottom, o.top - bottom)))

    /** Without the steps of the pixels, and with only as many points as the shape needs. */
    fun smooth(unit: Float): FloatArray {
        val n = points.size / 2
        if (n < 3) return points
        val closed = hypot(points[0] - points[2 * n - 2], points[1] - points[2 * n - 1]) < 1.5f && n > 8
        val reach = 4
        val s = 1.7f * max(1f, unit)
        val out = FloatArray(points.size)
        for (i in 0 until n) {
            // The ends stay where they are.
            val r = if (closed) reach else min(reach, min(i, n - 1 - i))
            var x = 0f
            var y = 0f
            var all = 0f
            for (k in -r..r) {
                val at = if (closed) Math.floorMod(i + k, n - 1) else i + k
                val by = exp(-k * k / (2 * s * s))
                x += by * points[2 * at]
                y += by * points[2 * at + 1]
                all += by
            }
            out[2 * i] = x / all
            out[2 * i + 1] = y / all
        }
        // Evenly apart, as a pen reports them.
        val step = 2.4f * max(1f, unit)
        val kept = ArrayList<Float>()
        kept += out[0]
        kept += out[1]
        for (i in 1 until n) if (i == n - 1 || hypot(out[2 * i] - kept[kept.size - 2], out[2 * i + 1] - kept[kept.size - 1]) >= step) {
            kept += out[2 * i]
            kept += out[2 * i + 1]
        }
        return kept.toFloatArray()
    }
}

/**
 * Follows thinned ink from end to end. Where lines cross, a pen goes straight on, so the two
 * branches that make the least of a turn belong together.
 */
internal class Paths(private val mask: BooleanArray, private val distance: ShortArray, private val sheet: Flat) {
    private val w = sheet.width
    private val around = intArrayOf(-w, 1, w, -1, -w + 1, w + 1, w - 1, -w - 1)

    /** Where lines end or meet. */
    private inner class Node(val spots: List<Int>) {
        var merged: Node? = null
        val top: Node get() = merged?.top ?: this
        val edges = ArrayList<Edge>()
        val x get() = spots.sumOf { it % w } / spots.size.toFloat()
        val y get() = spots.sumOf { it / w } / spots.size.toFloat()
        val radius get() = spots.maxOf { distance[it].toInt() } / 3f
    }

    private inner class Edge(val from: Node, val to: Node, val spots: IntArray) {
        val color = shade(spots)
        var dead = false
        val ends get() = from.top to to.top
    }

    fun all(): List<Path> {
        val nodeAt = HashMap<Int, Node>()
        val nodes = ArrayList<Node>()
        val set = mask.indices.filter { mask[it] }
        fun near(at: Int) = around.count { mask[at + it] }
        val fork = BooleanArray(mask.size)
        for (at in set) if (near(at) >= 3) fork[at] = true
        for (part in parts(fork, w, sheet.height)) Node(part.toList()).let { n -> nodes += n; for (s in part) nodeAt[s] = n }
        for (at in set) if (near(at) <= 1) Node(listOf(at)).let { nodes += it; nodeAt[at] = it }

        val edges = ArrayList<Edge>()
        val used = BooleanArray(mask.size)
        for (node in nodes.toList()) for (start in node.spots) for (d in around) {
            var at = start + d
            if (!mask[at] || used[at] || nodeAt[at] === node) continue
            val met = nodeAt[at]
            if (met != null) {
                // Two that touch. Each pair is seen from both sides.
                if (System.identityHashCode(met) > System.identityHashCode(node)) edges += Edge(node, met, IntArray(0))
                continue
            }
            val spots = ArrayList<Int>()
            var before = start
            var end: Node? = null
            while (true) {
                used[at] = true
                spots += at
                val next = around.map { at + it }.filter { mask[it] && it != before && !used[it] || nodeAt[it] != null && it != before }
                    .let { all -> all.firstOrNull { nodeAt[it] != null && (nodeAt[it] !== node || spots.size > 2) } ?: all.firstOrNull { nodeAt[it] == null } } ?: break
                before = at
                at = next
                end = nodeAt[at]
                if (end != null) break
            }
            edges += Edge(node, end ?: Node(listOf(at)).also { nodes += it }, spots.toIntArray())
        }
        val paths = ArrayList<Path>()
        // Rings, which have neither ends nor forks.
        for (first in set) if (!used[first] && nodeAt[first] == null) {
            val spots = arrayListOf(first)
            used[first] = true
            while (true) {
                val at = spots.last()
                val next = around.map { at + it }.firstOrNull { mask[it] && !used[it] } ?: break
                used[next] = true
                spots += next
            }
            spots += first
            paths += path(spots.map { it % w + 0.5f to it / w + 0.5f }, spots.toIntArray(), ring = true)
        }

        for (e in edges) {
            e.from.edges += e
            e.to.edges += e
        }
        // Thinning leaves little hairs where the edge of the ink was rough.
        for (e in edges) {
            val (tip, root) = if (e.from.edges.size == 1) e.from to e.to else if (e.to.edges.size == 1) e.to to e.from else continue
            if (root.edges.size < 3 || e.spots.size > 0.5f * root.radius) continue
            e.dead = true
            root.edges -= e
            tip.edges -= e
        }
        // Two lines that cross at a slant share a short piece, so one crossing looks like two forks.
        for (e in edges) {
            val (a, b) = e.ends
            if (e.dead || a === b || a.edges.size < 3 || b.edges.size < 3 || e.spots.size > 1.7f * max(a.radius, b.radius)) continue
            e.dead = true
            b.merged = a
            a.edges += b.edges
            a.edges.removeAll { it === e }
        }
        // Which edge goes on as which, at each node.
        val onward = HashMap<Pair<Edge, Node>, Edge>()
        for (node in nodes) if (node.merged == null) {
            val here = node.edges.distinct().filter { !it.dead }
            if (here.size < 2) continue
            val pairs = ArrayList<Triple<Edge, Edge, Float>>()
            for (i in here.indices) for (j in i + 1 until here.size) {
                if (here[i].ends.run { first === second } || here[j].ends.run { first === second }) continue
                pairs += Triple(here[i], here[j], turn(here[i], here[j], node) + 0.006f * unlike(here[i].color, here[j].color))
            }
            val taken = HashSet<Edge>()
            for ((a, b, cost) in pairs.sortedBy { it.third }) {
                // With only two left, it is one line, whatever its bend.
                if (cost > (if (here.size == 2) 9f else 1.15f)) break
                if (a in taken || b in taken) continue
                taken += a
                taken += b
                onward[a to node] = b
                onward[b to node] = a
            }
        }
        val done = HashSet<Edge>()
        // From loose ends first; what is left after that are rings.
        for (loose in listOf(true, false)) for (e in edges) {
            if (e.dead || e in done) continue
            val (a, b) = e.ends
            val start = if (!loose || (e to a) !in onward) a else if ((e to b) !in onward) b else continue
            val line = ArrayList<Pair<Float, Float>>()
            val spots = ArrayList<Int>()
            var edge = e
            var node = start
            if (node.edges.size != 2) line += node.x + 0.5f to node.y + 0.5f
            while (done.add(edge)) {
                val forward = edge.from.top === node
                val own = if (forward) edge.spots else edge.spots.reversedArray()
                for (s in own) line += s % w + 0.5f to s / w + 0.5f
                spots += own.toList()
                node = edge.ends.run { if (forward) second else first }
                edge = onward[edge to node] ?: break
            }
            if ((edge to node) !in onward) line += node.x + 0.5f to node.y + 0.5f
            if (spots.isEmpty()) spots += node.spots
            paths += path(line, spots.toIntArray(), ring = false)
        }
        // A dot with nothing around it.
        for (n in nodes) if (n.edges.isEmpty() && n.merged == null && edges.none { it.from === n || it.to === n }) {
            paths += path(listOf(n.x + 0.5f to n.y + 0.5f, n.x + 1f to n.y + 0.5f), n.spots.toIntArray(), ring = false)
        }
        return paths
    }

    /** How sharply a pen would have to turn to go from one edge into the other: 0 for straight on. */
    private fun turn(a: Edge, b: Edge, at: Node): Float {
        val (ax, ay) = leaving(a, at)
        val (bx, by) = leaving(b, at)
        return Math.PI.toFloat() - acos((ax * bx + ay * by).coerceIn(-1f, 1f))
    }

    private fun leaving(e: Edge, at: Node): Pair<Float, Float> {
        val far = (3 + 2.5f * at.radius).toInt()
        val spots = if (e.from.top === at) e.spots.toList() else e.spots.reversed()
        val other = e.ends.run { if (first === at) second else first }
        // Close to a crossing the thinned lines are pulled towards each other, so that part is left out.
        val near = spots.getOrNull(min(at.radius.toInt(), spots.size / 3))
        val end = spots.getOrNull(min(far, spots.size - 1))
        val (x0, y0) = near?.let { it % w + 0f to it / w + 0f } ?: (at.x to at.y)
        val (x1, y1) = end?.takeIf { it != near }?.let { it % w + 0f to it / w + 0f } ?: (other.x to other.y)
        val size = hypot(x1 - x0, y1 - y0)
        return if (size == 0f) 0f to 0f else (x1 - x0) / size to (y1 - y0) / size
    }

    private fun unlike(a: Int, b: Int) = if (a < 0 || b < 0) 0f else sqrt(
        listOf(16, 8, 0).sumOf { ((a shr it and 0xFF) - (b shr it and 0xFF)).let { d -> d * d } }.toFloat(),
    ).let { max(0f, it - 40) }

    /** The color in the middle of the line, where it is not mixed with the paper. -1 when there is no line. */
    private fun shade(spots: IntArray): Int {
        if (spots.isEmpty()) return -1
        var made = 0
        val darkest = spots.sortedByDescending { sheet.darkness(it) }.let { it.subList(0, (it.size + 1) / 2) }
        for (shift in intArrayOf(16, 8, 0)) made = made shl 8 or darkest.map { sheet.pixels[it] shr shift and 0xFF }.sorted().let { it[it.size / 2] }
        return made
    }

    private fun path(line: List<Pair<Float, Float>>, spots: IntArray, ring: Boolean): Path {
        val (x0, y0) = line.first()
        val (x1, y1) = line.last()
        // Hands go down and to the right.
        val back = !ring && if (abs(y1 - y0) > 1.2f * abs(x1 - x0)) y1 < y0 else x1 < x0
        val ordered = if (back) line.asReversed() else line
        val wide = spots.map { distance[it].toInt() }.sorted().let { it[it.size / 2] } * 2 / 3f - 1
        return Path(FloatArray(2 * ordered.size) { i -> ordered[i / 2].run { if (i % 2 == 0) first else second } }, max(1f, wide), shade(spots))
    }
}
