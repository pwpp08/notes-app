package io.github.pwpp08.notes.scan

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** A handwriting nobody has, so that tests need no real person's notes. [lean] is how far letters tip over, [wide] how broad they are. */
class MadeUpHand(private val lean: Float = 0f, private val wide: Float = 1f, seed: Int = 1) {
    private val dice = Random(seed)

    /** The strokes of each word. [size] is the height of a small letter, [y] the line it stands on. */
    fun words(text: String, x: Float, y: Float, size: Float): List<InkedWord> {
        val unit = size / 4
        var at = x
        return text.split(' ').map { word ->
            val tracks = word.flatMap { c ->
                val strokes = LETTERS.getValue(c).split('|').map { s -> s.split(' ').map { p -> p.split(',').let { (a, b) -> a.toFloat() to b.toFloat() } } }
                val grow = 0.95f + dice.nextFloat() * 0.1f
                val left = at
                at += (strokes.maxOf { s -> s.maxOf { it.first } } + 1.3f) * wide * unit
                strokes.map { s ->
                    Track(curve(s).flatMap { (a, b) -> listOf(left + (a * wide + (6 - b) * lean) * grow * unit, y + (b - 6) * grow * unit) }.toFloatArray())
                }
            }
            at += 3 * unit
            InkedWord(word, tracks)
        }
    }

    /** A soft line through all corners. */
    private fun curve(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (p.size < 3) return if (p.size < 2) p else List(7) { p[0].first + (p[1].first - p[0].first) * it / 6 to p[0].second + (p[1].second - p[0].second) * it / 6 }
        return p.indices.drop(1).flatMap { i ->
            val (a, b) = p[max(0, i - 2)] to p[i - 1]
            val (c, d) = p[i] to p[min(p.lastIndex, i + 1)]
            fun mid(t: Float, a: Float, b: Float, c: Float, d: Float) =
                0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
            List(6) { k -> k / 6f }.map { t -> mid(t, a.first, b.first, c.first, d.first) to mid(t, a.second, b.second, c.second, d.second) }
        } + p.last()
    }

    companion object {
        /** Small letters reach from 2 to 6, tall ones up to 0 and tails down to 8. */
        private val LETTERS = mapOf(
            'a' to "3.6,2.4 2,2 0.3,3 0.2,5 1.6,6 3.2,5 3.6,2.4 3.5,5 4,6", 'b' to "0.3,0 0.3,3 0.4,6 0.6,3.4 2,2.2 3.4,3.4 3,5.6 1.4,6 0.4,5.2",
            'c' to "3.4,2.8 2,2 0.4,3 0.2,5 1.6,6 3.4,5.4", 'd' to "3.4,2.8 2,2 0.3,3.2 0.3,5.2 1.6,6 3.2,5 3.5,0 3.5,3 3.6,6",
            'e' to "0.3,4 2.4,4 3.4,3 2,2 0.4,3 0.3,5 1.8,6 3.4,5.2", 'f' to "3,0.4 2,0 1.2,1.2 1.2,4 1.1,6|0,2.6 2.6,2.6",
            'g' to "3.4,2.6 1.8,2 0.3,3 0.4,4.8 1.8,5.4 3.2,4.4 3.5,2.4 3.4,6.4 2,8 0.4,7.4", 'h' to "0.3,0 0.3,3 0.3,6 0.5,3.6 2,2.2 3.2,3.4 3.3,6",
            'i' to "0.6,2.2 0.6,4 0.7,6|0.7,0.7 0.7,1", 'j' to "1.6,2.2 1.6,6 1,7.8 0,7.4|1.7,0.7 1.7,1", 'k' to "0.3,0 0.3,3 0.3,6|3,2.2 0.5,4.2 3.2,6",
            'l' to "0.6,0 0.6,3 0.7,6", 'm' to "0.2,2.2 0.3,6 0.5,3.2 1.6,2.2 2.4,3.4 2.4,6 2.6,3.2 3.8,2.2 4.6,3.4 4.7,6", 'n' to "0.2,2.2 0.3,6 0.5,3.4 2,2.2 3.2,3.4 3.3,6",
            'o' to "2,2 0.4,3 0.3,5 1.8,6 3.4,5 3.3,3 2,2", 'p' to "0.3,2.2 0.4,5 0.4,8 0.4,3.4 2,2.1 3.4,3.4 3,5.4 1.6,6 0.5,5.2",
            'q' to "3.3,2.6 1.8,2 0.3,3.2 0.4,5.2 1.8,5.9 3.2,4.8 3.4,2.4 3.4,8", 'r' to "0.3,2.2 0.4,6 0.5,3.6 1.6,2.3 2.8,2.5",
            's' to "3,2.6 1.6,2 0.4,2.8 1.6,3.9 3,4.9 1.6,6 0.2,5.4", 't' to "1.3,0.6 1.2,4.6 1.8,6 3,5.6|0,2.3 2.8,2.2", 'u' to "0.3,2.2 0.3,5 1.6,6 3,5 3.3,2.2 3.3,5 3.7,6",
            'v' to "0.2,2.2 1.6,6 3.2,2.2", 'w' to "0.2,2.2 1.2,6 2.4,3 3.6,6 4.8,2.2", 'x' to "0.3,2.2 3.2,6|3.2,2.2 0.2,6", 'y' to "0.3,2.2 0.6,4.6 2,5.2 3.2,2.4 3.2,6 2,8 0.4,7.6",
            'z' to "0.3,2.3 3.2,2.3 0.3,5.9 3.4,5.9", 'T' to "0,0.2 4,0.2|2,0.2 2,6", 'O' to "2.4,0 0.4,1.6 0.4,4.6 2.4,6 4.4,4.4 4.2,1.4 2.4,0",
        )
    }
}

/** A photo of a sheet that was written on, with the light falling off to one side as it does on a desk. */
class MadeUpSheet(val width: Int, val height: Int) {
    private val color = Array(3) { FloatArray(width * height) { 1f } }

    /** Printed lines from side to side. */
    fun ruled(from: Int, step: Int): MadeUpSheet = apply { for (y in from until height - 20 step step) line(floatArrayOf(0f, y.toFloat(), width.toFloat(), y.toFloat()), 2.4f, 0xB4C8E6) }

    fun line(points: FloatArray, thick: Float, rgb: Int, marker: Boolean = false): MadeUpSheet = apply {
        val cover = HashMap<Int, Float>()
        for (i in 0 until max(points.size - 2, 1) step 2) {
            val (x0, y0) = points[i] to points[i + 1]
            val (x1, y1) = if (points.size > 2) points[i + 2] to points[i + 3] else x0 to y0
            val long = hypot(x1 - x0, y1 - y0)
            for (y in max(0f, min(y0, y1) - thick).toInt()..min(height - 1f, max(y0, y1) + thick).toInt()) for (x in max(0f, min(x0, x1) - thick).toInt()..min(width - 1f, max(x0, x1) + thick).toInt()) {
                val t = if (long == 0f) 0f else (((x - x0) * (x1 - x0) + (y - y0) * (y1 - y0)) / (long * long)).coerceIn(0f, 1f)
                val on = (thick / 2 + 0.5f - hypot(x - x0 - t * (x1 - x0), y - y0 - t * (y1 - y0))).coerceIn(0f, 1f)
                if (on > 0) cover.merge(y * width + x, on, ::maxOf)
            }
        }
        for ((at, on) in cover) for (c in 0..2) {
            val ink = (rgb shr (16 - 8 * c) and 0xFF) / 255f
            color[c][at] *= 1 - on + on * if (marker) ink else min(1f, ink / color[c][at])
        }
    }

    fun write(words: List<InkedWord>, thick: Float, rgb: Int): MadeUpSheet = apply { for (w in words) for (t in w.tracks) line(t.points, thick, rgb) }

    fun photo(): Photo {
        val grain = Random(7)
        return Photo(width, height, IntArray(width * height) { at ->
            val light = 236 - 46f * (at % width) / width - 20f * (at / width) / height + grain.nextInt(-3, 4)
            (0..2).fold(0) { all, c -> all shl 8 or (color[c][at] * (light - c * 5)).toInt().coerceIn(0, 255) }
        })
    }
}
