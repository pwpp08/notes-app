package io.github.pwpp08.notes.reading

import io.github.pwpp08.notes.ui.page.Bounds
import kotlin.math.max
import kotlin.math.min

// Writes an answer the way its question was written. Every sign is taken from the person's own ink
// where they wrote it before, and drawn as plainly as a pen would where they never did.

/** What an id of a stroke starts with when the app wrote it, followed by what it answers. */
private const val ANSWER = "ans~"

fun shortId(id: String) = id.takeLast(12)

/** The id of a stroke of an answer to the strokes [sources]. It says so itself, so nothing else has to be stored. */
fun answerId(sources: Collection<String>, own: String) = ANSWER + sources.joinToString(".", transform = ::shortId) + "~" + own

/** What the stroke with this id answers, as [shortId]s. Empty for ink that somebody wrote. */
fun sourcesOf(id: String) = if (id.startsWith(ANSWER)) id.removePrefix(ANSWER).substringBefore('~').split('.') else emptyList()

/** One sign, measured in heights of a digit: x from its left edge, y from the line it stands on, upwards negative. */
class Sign(val strokes: List<List<Pair<Float, Float>>>) {
    val wide = strokes.maxOf { s -> s.maxOf { it.first } }
}

/** The strokes of a line from left to right, one group for each sign. Only what overlaps sideways is one sign. */
fun signBoxes(scraps: List<Scrap>): List<List<Scrap>> {
    val out = ArrayList<ArrayList<Scrap>>()
    var left = 0f
    var right = 0f
    for (s in scraps.sortedBy { it.box.left }) {
        // Its middle lies within the sign, or much of it does. A digit that only touches the next one is not.
        val shared = min(right, s.box.right) - s.box.left
        if (out.isNotEmpty() && !raisedBeside(s.box, out.last().map { it.box }.reduce(Bounds::plus)) && ((s.box.left + s.box.right) / 2 < right || shared > 0.3f * min(right - left, s.box.right - s.box.left))) {
            out.last() += s
            right = max(right, s.box.right)
        } else {
            out += arrayListOf(s)
            left = s.box.left
            right = s.box.right
        }
    }
    return out
}

/** Whether [box] stands to the upper right of [of], as a power does, and is no flat bar such as the top of a 5. */
private fun raisedBeside(box: Bounds, of: Bounds): Boolean {
    val tall = of.bottom - of.top
    return box.top < of.top - 0.1f * tall && box.bottom < of.top + 0.65f * tall && box.bottom - box.top > 0.3f * tall && (box.left + box.right) / 2 > (of.left + of.right) / 2
}

/** A stretch of a line that is read by itself: a power, or what stands between powers. */
class Stretched(val scraps: List<Scrap>, val raised: Boolean)

/**
 * Cuts a line at its powers. The reader of handwriting takes a small raised 2 for part of the line
 * or leaves it out, but where it stands says plainly what it is.
 */
fun atPowers(scraps: List<Scrap>): List<Stretched> {
    val boxes = signBoxes(scraps).map { group -> group to group.map { it.box }.reduce(Bounds::plus) }
    if (boxes.isEmpty()) return emptyList()
    val full = boxes.map { it.second.bottom - it.second.top }.sorted().let { it[it.size * 3 / 4] }
    val out = ArrayList<Stretched>()
    var under: Bounds? = null
    for ((group, box) in boxes) {
        val base = under
        // Lower than a figure of the line, or it is a bracket or a figure that only stands high.
        val raised = base != null && box.bottom - box.top < 0.85f * full && raisedBeside(box, base)
        if (!raised) under = box
        val last = out.lastOrNull()
        if (last != null && last.raised == raised) out[out.lastIndex] = Stretched(last.scraps + group, raised) else out += Stretched(group, raised)
    }
    return out
}

/** The figure of a power, from what the reader made of it. */
fun powerOf(guess: String) = when (guess.trim()) {
    "2", "\u00B2", "z", "Z" -> "2"
    "3", "\u00B3" -> "3"
    "4" -> "4"
    else -> null
}

/**
 * Whether [text] can be all of what [scraps] say. A reading with fewer signs than the ink has left
 * one out, such as a minus, and would be answered wrongly. Signs that touch make the ink have fewer.
 */
fun saysAll(text: String, scraps: List<Scrap>) = text.count { !it.isWhitespace() && it != '^' } >= signBoxes(scraps).size

/** Where the signs of a line stand and how high its digits are. */
class Writing(val base: Float, val height: Float)

private fun plain(c: Char) = when (c) {
    'D' -> c
    '\u2212', '\u2013' -> '-'
    ',' -> ','
    else -> c.lowercaseChar()
}

/** The signs of [text], written in [scraps], and their measure. Signs are empty when ink and text do not match up. */
fun learnFrom(text: String, scraps: List<Scrap>): Pair<Writing, Map<Char, Sign>> {
    val boxes = signBoxes(scraps).map { group -> group to group.map { it.box }.reduce(Bounds::plus) }
    val chars = text.filterNot(Char::isWhitespace)
    val matched = chars.length == boxes.size
    val tall = boxes.filterIndexed { i, _ -> matched && chars[i].isDigit() }.map { it.second }
        .ifEmpty { boxes.map { it.second }.sortedByDescending { it.bottom - it.top }.take(max(1, boxes.size / 2)) }
    fun middle(of: List<Float>) = of.sorted()[of.size / 2]
    val writing = Writing(middle(tall.map { it.bottom }), middle(tall.map { it.bottom - it.top }).coerceAtLeast(8f))
    if (!matched) return writing to emptyMap()
    val signs = boxes.mapIndexed { i, (group, box) ->
        plain(chars[i]) to Sign(
            group.sortedBy { it.z }.map { s -> List(s.points.size / 2) { (s.points[2 * it] - box.left) / writing.height to (s.points[2 * it + 1] - writing.base) / writing.height } },
        )
    }.toMap()
    return writing to signs
}

private fun sign(vararg strokes: String) = Sign(strokes.map { s -> s.split(' ').map { p -> p.split(',').let { (x, y) -> x.toFloat() to -y.toFloat() } } })

/** For what was never seen: single lines, as one writes them quickly. y is up from the line. */
private val DRAWN = mapOf(
    '0' to sign(".3,1 .1,.85 0,.5 .08,.15 .28,0 .48,.12 .56,.5 .5,.85 .3,1"),
    '1' to sign("0,.7 .28,1 .24,0"),
    '2' to sign(".04,.76 .18,.97 .4,.98 .52,.8 .46,.6 .02,.02 .56,.03"),
    '3' to sign(".05,.9 .28,1 .48,.88 .46,.65 .2,.52 .46,.42 .52,.2 .34,.02 .02,.08"),
    '4' to sign(".4,1 0,.32 .58,.34", ".42,.62 .4,0"),
    '5' to sign(".5,1 .1,.98 .05,.56 .28,.66 .48,.54 .52,.28 .36,.04 .02,.06"),
    '6' to sign(".46,.98 .22,.76 .06,.42 .06,.16 .24,0 .44,.08 .5,.3 .36,.48 .1,.38"),
    '7' to sign(".02,.94 .54,1 .2,0"),
    '8' to sign(".3,.52 .1,.68 .12,.9 .3,1 .48,.9 .48,.7 .3,.52 .06,.34 .08,.1 .3,0 .5,.1 .52,.34 .3,.52"),
    '9' to sign(".5,.72 .34,.52 .12,.54 .06,.76 .22,.98 .44,.96 .5,.72 .44,.3 .34,0"),
    'D' to sign(".06,1 .04,0", ".04,1 .36,.94 .56,.7 .56,.34 .38,.08 .04,0"),
    '<' to sign(".46,.76 0,.48 .46,.2"),
    '\u2208' to sign(".46,.72 .18,.68 .04,.46 .18,.24 .46,.2", ".04,.46 .4,.46"),
    '\u2205' to sign(".3,.86 .1,.74 .04,.48 .12,.22 .3,.12 .48,.22 .56,.48 .5,.74 .3,.86", "0,0 .6,.98"),
    'x' to sign("0,.66 .5,0", ".5,.66 0,0"),
    '=' to sign("0,.62 .56,.64", "0,.34 .56,.36"),
    '-' to sign("0,.47 .46,.49"),
    '+' to sign("0,.47 .56,.49", ".29,.76 .27,.2"),
    '.' to sign("0,.04 .05,.06"),
    ',' to sign(".09,.08 0,-.2"),
    '/' to sign(".44,1.05 0,-.1"),
    '(' to sign(".24,1.1 .06,.82 0,.46 .06,.12 .22,-.14"),
    ')' to sign("0,1.1 .18,.82 .24,.46 .18,.12 .02,-.14"),
    '\u221A' to sign("0,.42 .1,.48 .24,0 .46,1.08 .7,1.08"),
    '\u00B1' to sign("0,.6 .52,.62", ".27,.86 .25,.36", "0,.08 .52,.1"),
)

/** Small digits above and below the line, and what they are written with. */
private val SMALL = mapOf('\u00B2' to ('2' to -0.55f), '\u00B3' to ('3' to -0.55f), '\u2081' to ('1' to 0.22f), '\u2082' to ('2' to 0.22f), '\u2083' to ('3' to 0.22f))

/** How far [text] comes before its first equals sign, in heights of a digit, to set equals signs under each other. */
fun beforeEquals(text: String, signs: (Char) -> Sign?): Float = if ('=' !in text) 0f else layOut(text.substringBefore('='), signs)?.second ?: 0f

/**
 * The strokes that write [text] from x = 0 on a line at y = 0, in heights of a digit, and where the
 * next sign would go. Null when a sign is not known.
 */
fun layOut(text: String, signs: (Char) -> Sign?): Pair<List<List<Pair<Float, Float>>>, Float>? {
    val out = ArrayList<List<Pair<Float, Float>>>()
    var x = 0f
    for (c in text) {
        if (c == ' ') {
            x += 0.28f
            continue
        }
        val small = SMALL[c]
        val key = plain(small?.first ?: c)
        val sign = signs(key) ?: DRAWN[key] ?: return null
        val size = if (small == null) 1f else 0.55f
        val down = small?.second ?: 0f
        for (s in sign.strokes) out += s.map { (a, b) -> x + a * size to b * size + down }
        x += sign.wide * size + 0.18f
    }
    return out to x
}

/** The signs this person has written in calculations so far, kept on this tablet in the form of their own typeface. */
class MathHand(private val own: TypefaceStore, private val drawn: () -> PersonalTypeface) {
    /** Only from a line whose answer was kept, so that a misread sign is not learned. The newest way of writing wins. */
    fun learn(signs: Map<Char, Sign>) {
        for ((c, sign) in signs) {
            // A dot is too small to be told from a speck that was read as one.
            if (c in ".,") continue
            own.saveGlyph(c.toString(), sign.strokes.map { s -> GlyphStroke(s.map { (x, y) -> x * UNIT to PersonalTypeface.BASELINE_Y + y * UNIT }) })
        }
    }

    private val noted = java.util.concurrent.ConcurrentHashMap<Char, Sign>()

    /** Takes digits and signs from numbers found in their notes, for those that no calculation has shown yet. */
    fun study(words: List<Pair<String, List<Scrap>>>) {
        for ((text, scraps) in words) {
            if (text.none { it.isDigit() } || !text.all { it.isDigit() || it in "+-=()" }) continue
            for ((c, sign) in learnFrom(text, scraps).second) noted.putIfAbsent(c, sign)
        }
    }

    /** As they drew it in the typeface studio, wrote it in a calculation, or else in their notes. */
    fun sign(c: Char): Sign? {
        val glyph = drawn().glyphs[c.toString()] ?: own.typeface.value.glyphs[c.toString()] ?: return noted[c]
        val left = glyph.strokes.minOf { s -> s.points.minOf { it.first } }
        return Sign(glyph.strokes.map { s -> s.points.map { (x, y) -> (x - left) / UNIT to (y - PersonalTypeface.BASELINE_Y) / UNIT } })
    }

    private companion object {
        /** The height of a digit in the square of a glyph, from the line up to where capitals end. */
        const val UNIT = PersonalTypeface.BASELINE_Y - PersonalTypeface.CAP_HEIGHT_Y
    }
}
