package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.Scrap
import io.github.pwpp08.notes.reading.scribbledOut
import io.github.pwpp08.notes.ui.page.refinePoints
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Scribbles and handwriting as a hand makes them, made up: uneven, shaky, with tails, in words of
 * joined letters with long accents. A page has about 4 units to the millimetre.
 */
class ScribbleTest {
    /** A path through the corners, a point every unit or so, as a pen reports it. */
    private fun path(vararg corners: Pair<Float, Float>, shake: Float = 0f, seed: Int = 1): FloatArray {
        val random = Random(seed)
        val out = ArrayList<Float>()
        for ((a, b) in corners.toList().zipWithNext()) {
            val steps = max(2, (hypot(b.first - a.first, b.second - a.second) / 1.5f).toInt())
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                out += a.first + (b.first - a.first) * t + shake * (random.nextFloat() - 0.5f)
                out += a.second + (b.second - a.second) * t + shake * (random.nextFloat() - 0.5f)
            }
        }
        return out.toFloatArray()
    }

    private fun drawn(count: Int, at: (Float) -> Pair<Float, Float>) = FloatArray(2 * count) { i ->
        at((i / 2) / (count - 1f)).let { if (i % 2 == 0) it.first else it.second }
    }

    // Writing

    /** Joined arches, as in m, n and u: [arches] of them, each [wide] across. */
    private fun arches(x: Float, base: Float, arches: Int, wide: Float = 8f, tall: Float = 12f, slant: Float = 0.25f) =
        drawn(arches * 24) { t ->
            val a = t * arches * 2 * PI.toFloat()
            val up = (1 - cos(a)) / 2 * tall
            x + t * arches * wide - 0.18f * wide * sin(a) + slant * up to base - up
        }

    /** Joined loops, as in e and l. */
    private fun loops(x: Float, base: Float, count: Int, wide: Float = 9f, tall: Float = 14f) = drawn(count * 30) { t ->
        val a = t * count * 2 * PI.toFloat()
        x + t * count * wide + 0.55f * wide * sin(a) to base - (1 - cos(a)) / 2 * tall
    }

    /** A Hungarian word as Scraps: a joined body and its long accents, each a stroke of its own. */
    private fun word(x: Float, base: Float, letters: Int = 6, id: String = "w"): List<Scrap> =
        listOf(Scrap("$id-body", 0, arches(x, base, letters * 2, 6f))) +
            listOf(1, letters - 2).flatMapIndexed { n, at ->
                val left = x + 12f * at + 3
                listOf(Scrap("$id-accent$n", 0, path(left to base - 16, left + 4 to base - 21)))
            }

    private val word = word(100f, 200f)
    private val wordIds = word.map { it.id }.toSet()

    private fun short() = listOf(Scrap("o", 0, drawn(40) { t -> 106 + 6 * cos(t * 2 * PI.toFloat()) to 194 + 6 * sin(t * 2 * PI.toFloat()) }))

    private fun gone(stroke: FloatArray, ink: List<Scrap>) = scribbledOut(stroke, ink).map { it.id }.toSet()

    // Scribbles

    /** Up and down [passes] times on the way from [left] to [right]. */
    private fun hatch(left: Float, right: Float, top: Float, bottom: Float, passes: Int, shake: Float = 1.5f, seed: Int = 1): FloatArray {
        val random = Random(seed)
        return path(
            *Array(passes + 1) { i ->
                left + (right - left) * i / passes to (if (i % 2 == 0) bottom else top) + (bottom - top) * 0.25f * (random.nextFloat() - 0.5f)
            },
            shake = shake, seed = seed,
        )
    }

    /** From side to side [passes] times on the way down. */
    private fun zigzag(left: Float, right: Float, top: Float, bottom: Float, passes: Int, shake: Float = 1.5f, seed: Int = 1): FloatArray {
        val random = Random(seed)
        return path(
            *Array(passes + 1) { i ->
                (if (i % 2 == 0) left else right) + (right - left) * 0.15f * (random.nextFloat() - 0.5f) to top + (bottom - top) * i / passes
            },
            shake = shake, seed = seed,
        )
    }

    private fun coil(left: Float, right: Float, middle: Float, high: Float, turns: Int) = drawn(turns * 30) { t ->
        val a = t * turns * 2 * PI.toFloat()
        left + (right - left) * t + high * 0.7f * cos(a) to middle + high * sin(a)
    }

    private fun scribbles(): Map<String, Pair<FloatArray, List<Scrap>>> {
        val over = hatch(98f, 174f, 182f, 203f, 12)
        val out = linkedMapOf(
            "up and down across a word" to (over to word),
            "loosely across a word" to (hatch(98f, 174f, 180f, 204f, 7) to word),
            "side to side over a word" to (zigzag(96f, 176f, 181f, 203f, 7) to word),
            "in loops over a word" to (coil(104f, 168f, 192f, 11f, 7) to word),
            "with a tail coming in" to (path(40f to 230f, 98f to 201f) + over to word),
            "with a tail going out" to (over + path(174f to 190f, 250f to 150f) to word),
            "with tails and few passes" to (path(60f to 215f, 98f to 202f) + hatch(98f, 174f, 182f, 203f, 7) + path(174f to 190f, 215f to 170f) to word),
            "slanted" to (path(98f to 203f, 104f to 180f, 116f to 204f, 126f to 181f, 137f to 203f, 147f to 180f, 158f to 204f, 166f to 182f, 175f to 200f, shake = 1.5f) to word),
            "over most of a word" to (hatch(100f, 154f, 180f, 204f, 8) to word),
            "much larger than a letter" to (hatch(92f, 130f, 176f, 212f, 8) to short()),
            "four times to and fro" to (zigzag(96f, 176f, 186f, 199f, 4) to word),
            "a small letter, side to side" to (zigzag(96f, 116f, 188f, 201f, 5) to short()),
            "very shaky" to (hatch(98f, 174f, 182f, 203f, 10, shake = 4f, seed = 7) to word),
        )
        for (seed in 2..12) {
            out["up and down, try $seed"] = hatch(97f, 175f, 181f, 204f, 6 + seed % 6, seed = seed) to word
            out["side to side, try $seed"] = zigzag(96f, 176f, 182f, 202f, 5 + seed % 4, seed = seed) to word
        }
        return out
    }

    private fun writing(): Map<String, Pair<FloatArray, List<Scrap>>> {
        val ruled = listOf(Scrap("line", 0, path(60f to 195f, 400f to 195f)))
        val onBase = listOf(Scrap("line", 0, path(60f to 201f, 400f to 201f)))
        return linkedMapOf(
            "a word written through a ruled line" to (arches(100f, 200f, 12, 7f) to ruled),
            "a long word through a ruled line" to (arches(100f, 200f, 20, 6f) to ruled),
            "loops through a ruled line" to (loops(100f, 201f, 9) to ruled),
            "a word standing on a line" to (arches(100f, 201f, 12, 7f) to onBase),
            "a word written under another" to (loops(100f, 222f, 9, tall = 20f) to word),
            "a word beside another" to (arches(180f, 200f, 12, 7f) to word),
            "mm over an accent of the line below" to (arches(96f, 188f, 6, 10f, 14f) to listOf(Scrap("a", 0, path(112f to 184f, 116f to 179f)))),
            "a word over a comma" to (arches(100f, 200f, 12, 7f) to listOf(Scrap("comma", 0, path(140f to 196f, 138f to 201f)))),
            "a word made bolder" to (arches(100.4f, 200.3f, 12, 6f) to word),
            "loops over a short dash" to (loops(100f, 200f, 8) to listOf(Scrap("dash", 0, path(130f to 193f, 140f to 193f)))),
        )
    }

    @Test fun scribblesTakeWhatIsUnderThem() {
        val missed = scribbles().filter { (_, case) ->!gone(case.first, case.second).containsAll(case.second.map { it.id }) }.keys
        assertTrue("stayed as ink: $missed", missed.isEmpty())
    }

    @Test fun smoothedScribblesStillCount() {
        val missed = scribbles().filter { (_, case) ->
            val smooth = refinePoints((case.first.indices step 2).map { case.first[it] to case.first[it + 1] })
            !gone(smooth.flatMap { listOf(it.first, it.second) }.toFloatArray(), case.second).containsAll(case.second.map { it.id })
        }.keys
        assertTrue("stayed as ink: $missed", missed.isEmpty())
    }

    @Test fun writingStaysAndSoDoesWhatIsUnderIt() {
        val taken = writing().mapValues { (_, case) -> gone(case.first, case.second) }.filter { it.value.isNotEmpty() }
        assertTrue("taken for a scribble: $taken", taken.isEmpty())
    }
}
