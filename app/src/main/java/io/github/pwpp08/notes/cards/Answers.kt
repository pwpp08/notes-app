package io.github.pwpp08.notes.cards

import java.text.Normalizer
import java.util.Locale

/** The very words a card asks for. Everything that checks an answer or offers others beside it goes by this, never by the whole back. */
data class Target(
    val text: String,
    /** False when the card marks a part of its back, which then has more to say. */
    val whole: Boolean,
)

private val gap = Regex("""\[[^\[\]\n]{1,60}]|_{2,}""")
private val stressed = Regex("""\*\*(\S(?:.*?\S)?)\*\*""")
private val item = Regex("""^(?:\d{1,2}|[a-zA-Z])[.)]\s+(.+)$""")
private val ends = charArrayOf('.', ',', ';', ':', '!', '?', '…', '"', '„', '“', '”', '\'', ' ', '\n', '\t')

/** Words that say nothing without the number in front of them. */
private val units = setOf(
    "%", "°", "°c", "°f", "g", "kg", "mg", "µg", "ug", "ng", "l", "dl", "ml", "m", "km", "cm", "mm", "nm", "s", "ms", "min", "h", "hz", "khz", "mhz",
    "v", "mv", "a", "ma", "w", "kw", "j", "kj", "kcal", "n", "pa", "kpa", "mmhg", "bar", "mol", "mmol", "k", "c", "m/s", "km/h", "mmol/l", "mg/dl", "g/l",
    "percent", "degrees", "grams", "meters", "metres", "litres", "liters", "seconds", "minutes", "hours", "days", "weeks", "months", "years",
    "perc", "óra", "nap", "hét", "hónap", "év", "éves", "méter", "gramm", "liter", "százalék", "fok", "másodperc", "db", "darab", "fő",
)

/** A side without the signs for bold and slanted, but with its lines as they were written. */
internal fun unmarked(text: String) = styled(text).text.trim()

private fun String.tidy() = trim { it in ends }

/** Null when the card has no words to check, or marks something that cannot be told apart from the rest. */
fun targetOf(card: Card): Target? {
    if (card.back.isBlank() || card.backPicture != null) return null
    val whole = Target(unmarked(card.back).let { if ('\n' in it) it else it.trimEnd('.', ',', ';', ':', ' ') }, true)
    if (whole.text.none { it.isLetterOrDigit() }) return null
    val bold = stressed.findAll(card.back).map { it.groupValues[1] }.toList()
    val front = unmarked(card.front)
    val gaps = gap.findAll(front).toList()
    if (gaps.isNotEmpty()) {
        val back = unmarked(card.back)
        val filled = gaps.singleOrNull()?.let {
            val before = front.substring(0, it.range.first)
            val after = front.substring(it.range.last + 1)
            if (back.length > before.length + after.length && back.startsWith(before) && back.endsWith(after)) back.substring(before.length, back.length - after.length) else null
        }
        // Only what fills the gap counts. The sentence around it can be read on the front.
        val part = filled ?: bold.singleOrNull() ?: return whole.takeIf { gaps.size == 1 && bold.isEmpty() }
        return part.tidy().takeIf { sound(it, back) }?.let { Target(it, false) }
    }
    val part = askedItem(card) ?: bold.singleOrNull() ?: return whole
    return part.tidy().takeIf { it != whole.text && sound(it, whole.text) }?.let { Target(it, false) } ?: whole
}

/** Of several numbered questions on the front, the answer to the only bold one. */
private fun askedItem(card: Card): String? {
    val asked = card.front.lines().map { it.trim() }.filter { item.matches(unmarked(it)) }
    val answers = unmarked(card.back).lines().mapNotNull { item.matchEntire(it.trim())?.groupValues?.get(1) }
    val at = asked.indices.singleOrNull { stressed.containsMatchIn(asked[it]) } ?: return null
    return if (asked.size > 1 && asked.size == answers.size) answers[at] else null
}

/** Neither a sign nor a unit that lost its number. */
private fun sound(part: String, whole: String) =
    part.any { it.isLetterOrDigit() } && (part.lowercase() !in units || whole.none { it.isDigit() })

private val marks = Regex("\\p{Mn}+")
private val notWord = Regex("[^\\p{L}\\p{N}+%°=<>/.\\-]+")

/** For comparing: no capitals, accents or punctuation, one space between words. */
internal fun plain(text: String, accents: Boolean = false): String {
    var s = text.lowercase(Locale.ROOT).replace('µ', 'μ').replace('−', '-').replace('–', ' ').replace('—', ' ')
    if (accents) s = Normalizer.normalize(s, Normalizer.Form.NFKC) else {
        s = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(marks, "")
            .replace("ß", "ss").replace('ø', 'o').replace('ł', 'l').replace('đ', 'd').replace("æ", "ae").replace("œ", "oe")
    }
    return s.replace(Regex("(?<=\\d),(?=\\d)"), ".").replace(notWord, " ")
        .replace(Regex("\\.(?!\\d)|(?<!\\d)\\."), " ")
        // A minus belongs to a number; any other dash only joins words.
        .replace(Regex("(?<=[\\p{L}\\p{N}])-|-(?!\\d)"), " ")
        .replace(Regex("\\s+"), " ").trim()
}

internal fun holds(text: String, part: String) = part.isNotEmpty() && " $text ".contains(" $part ")

enum class Judged { Right, Almost, Wrong }

/**
 * Judges what was typed. With no [slips] allowed it has to be written as on the card, capitals and
 * accents included. Otherwise those are forgiven, and up to [slips] wrong letters too, fewer in short words.
 * [others] are answers of other cards: typing one of those is a mix-up and never a slip.
 */
fun judge(typed: String, target: String, slips: Int?, others: Collection<String> = emptyList()): Judged {
    val exact = { s: String -> Normalizer.normalize(s, Normalizer.Form.NFC).replace(Regex("\\s+"), " ").tidy() }
    val said = exact(typed)
    if (said.isEmpty()) return Judged.Wrong
    val forms = forms(target)
    if (forms.any { exact(it) == said }) return Judged.Right
    if (slips == null) return Judged.Wrong
    val spelled = plain(said, accents = true)
    if (forms.any { plain(it, accents = true) == spelled }) return Judged.Right
    if (others.any { other -> plain(other, accents = true) == spelled }) return Judged.Wrong
    val loose = bare(plain(said))
    if (loose.isEmpty()) return Judged.Wrong
    if (forms.any { bare(plain(it)) == loose }) return Judged.Almost
    if (others.any { bare(plain(it)) == loose }) return Judged.Wrong
    val parts = parts(target)
    if (parts.size > 1) {
        val left = parts(said).toMutableList()
        if (left.size == parts.size && parts.all { part ->
                left.indexOfFirst { near(bare(plain(it)), bare(plain(part)), slips) }.let { at -> if (at >= 0) left.removeAt(at) else null } != null
            }) return if (parts.map { plain(it, true) }.toSet() == parts(said).map { plain(it, true) }.toSet()) Judged.Right else Judged.Almost
    }
    return if (forms.any { near(loose, bare(plain(it)), slips) }) Judged.Almost else Judged.Wrong
}

/** The ways to write an answer: with and without what is in brackets, and each side of a slash with spaces around it. */
private fun forms(target: String): List<String> = buildList {
    add(target)
    target.replace(Regex("\\s*\\([^()]*\\)"), "").trim().let { if (it.isNotEmpty()) add(it) }
    if (" / " in target) addAll(target.split(" / ").filter { it.isNotBlank() })
}.distinct()

/** The things in "a, b and c", which can come in any order. */
private fun parts(text: String): List<String> =
    if (!Regex(";|,(?!\\d)").containsMatchIn(text)) listOf(text)
    else text.split(Regex(";|,(?!\\d)|\\s(?:and|és|und)\\s")).map { it.trim() }.filter { it.isNotEmpty() }

/** Without the article in front, in English and Hungarian. */
private fun bare(plain: String) = plain.replace(Regex("^(?:the|an|az|a) (?=.)"), "")

/** Beginnings and endings that turn a word into another one, though only a letter or two differ. */
private val beginnings = listOf(
    "hypo" to "hyper", "hipo" to "hiper", "intra" to "inter", "ab" to "ad", "af" to "ef", "endo" to "exo", "micro" to "macro", "mikro" to "makro", "ante" to "anti",
)
private val endings = listOf("ose" to "ase", "ite" to "ate", "ide" to "ite", "ide" to "ate", "oz" to "az", "it" to "at", "id" to "it", "id" to "at")

private fun opposed(a: String, b: String) =
    beginnings.any { (p, q) -> a.startsWith(p) && b.startsWith(q) || a.startsWith(q) && b.startsWith(p) } ||
        endings.any { (p, q) -> a.endsWith(p) && b.endsWith(q) || a.endsWith(q) && b.endsWith(p) } ||
        // Typical and atypical, stable and unstable.
        listOf("a", "an", "in", "un", "non").any { a == it + b || b == it + a }

private fun near(said: String, meant: String, slips: Int): Boolean {
    if (said == meant) return true
    if (slips <= 0) return false
    val a = said.split(' ')
    val b = meant.split(' ')
    // A space too many or too few.
    if (a.size != b.size) return said.none { it.isDigit() } && meant.none { it.isDigit() } && said.replace(" ", "") == meant.replace(" ", "")
    var left = slips
    for ((x, y) in a.zip(b)) {
        if (x == y) continue
        if (x.any { it.isDigit() } || y.any { it.isDigit() } || opposed(x, y)) return false
        val off = distance(x, y)
        if (off > minOf(left, minOf(x.length, y.length) / 4)) return false
        left -= off
    }
    return true
}

/** Letters to add, drop, change or swap with their neighbor to get from one word to the other. */
internal fun distance(a: String, b: String): Int {
    val d = Array(a.length + 1) { i -> IntArray(b.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
    for (i in 1..a.length) for (j in 1..b.length) {
        d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
    }
    return d[a.length][b.length]
}
