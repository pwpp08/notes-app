package io.github.pwpp08.notes.reading

/**
 * The words of one language, read from a Hunspell dictionary: stems in the .dic file (without
 * its first line), and in the .aff file the endings and beginnings each of them can take. A list of finished words cannot do
 * for Hungarian, where "maradt", "maradtam" and "maradékot" all come from stems.
 *
 * It knows the part of Hunspell that a spelling underline needs, and errs towards accepting.
 * Case is not checked.
 */
class Dictionary(aff: Sequence<String>, dic: Sequence<String>) {
    /** One ending or beginning: take [strip] off a stem, put [add] on, where [fits] allows it. */
    private class Affix(val flag: Char, val strip: String, val add: String, val more: String, val fits: Regex?)

    private val words = HashMap<String, MutableList<String>>(1 shl 17)
    private val endings = HashMap<String, MutableList<Affix>>()
    private val beginnings = HashMap<String, MutableList<Affix>>()
    private var forbidden: Char? = null
    private var needsAffix: Char? = null
    private var compoundOnly: Char? = null
    private var compounds = emptyList<Char>()
    private var letters = ""

    init {
        // Thousands of rules share a few hundred conditions.
        val conditions = HashMap<String, Regex>()
        for (line in aff) {
            val part = line.split(SPACES).filter { it.isNotEmpty() }
            if (part.size < 2) continue
            when (part[0]) {
                "FORBIDDENWORD" -> forbidden = part[1][0]
                "NEEDAFFIX" -> needsAffix = part[1][0]
                "ONLYINCOMPOUND" -> compoundOnly = part[1][0]
                "COMPOUNDFLAG", "COMPOUNDBEGIN", "COMPOUNDEND" -> compounds = compounds + part[1][0]
                "TRY" -> letters = part[1].lowercase().filter { it.isLetter() }.toList().distinct().joinToString("")
                // The header of a group has four parts, each rule at least five.
                "SFX", "PFX" -> if (part.size >= 5) {
                    val end = part[0] == "SFX"
                    val strip = part[2].takeUnless { it == "0" }.orEmpty().lowercase()
                    val add = part[3].substringBefore('/').takeUnless { it == "0" }.orEmpty().lowercase()
                    val condition = part[4].takeUnless { it == "." }?.lowercase()
                    // A dash in a set of letters is the letter, not a range.
                    val fits = condition?.replace("-", "\\-")?.let { if (end) "$it$" else "^$it" }
                        ?.let { conditions.getOrPut(it) { Regex(it) } }
                    val affix = Affix(part[1][0], strip, add, part[3].substringAfter('/', ""), fits)
                    (if (end) endings else beginnings).getOrPut(add) { ArrayList(1) } += affix
                }
            }
        }
        for (line in dic) {
            val entry = line.substringBefore('\t').trim()
            if (entry.isEmpty()) continue
            val slash = entry.indexOf('/')
            val word = (if (slash < 0) entry else entry.substring(0, slash)).lowercase()
            words.getOrPut(word) { ArrayList(1) } += if (slash < 0) "" else entry.substring(slash + 1)
        }
    }

    /** Whether [word], in small letters, is spelled right. */
    fun has(word: String): Boolean {
        if (words[word]?.any { forbidden != null && forbidden!! in it } == true) return false
        return simple(word) || compound(word)
    }

    /** A stem, alone or with a beginning and up to two endings. */
    private fun simple(word: String): Boolean =
        stem(word) { needsAffix == null || needsAffix!! !in it } || ended(word, null) || begun(word)

    private inline fun stem(word: String, suits: (String) -> Boolean): Boolean = words[word].orEmpty().any {
        (forbidden == null || forbidden!! !in it) && (compoundOnly == null || compoundOnly!! !in it) && suits(it)
    }

    /** The stems [word] may come from by one of [table]'s affixes, each with the affix. */
    private inline fun undone(word: String, table: Map<String, List<Affix>>, end: Boolean, suits: (String, Affix) -> Boolean): Boolean {
        for (n in 0..word.length) {
            val rules = table[if (end) word.substring(word.length - n) else word.substring(0, n)] ?: continue
            for (rule in rules) {
                val base = if (end) word.substring(0, word.length - n) + rule.strip else rule.strip + word.substring(n)
                if (base.isEmpty() || rule.fits?.containsMatchIn(base) == false) continue
                if (suits(base, rule)) return true
            }
        }
        return false
    }

    /** [word] with its endings taken off. [beginning] is a flag the stem or the ending must allow. */
    private fun ended(word: String, beginning: Char?): Boolean = undone(word, endings, true) { base, last ->
        stem(base) { last.flag in it && (beginning == null || beginning in it || beginning in last.more) } ||
            undone(base, endings, true) { root, first ->
                last.flag in first.more && stem(root) { first.flag in it && (beginning == null || beginning in it || beginning in first.more) }
            }
    }

    private fun begun(word: String): Boolean = undone(word, beginnings, false) { base, rule ->
        stem(base) { rule.flag in it } || ended(base, rule.flag)
    }

    /** Two words written as one, as Hungarian does all the time. */
    private fun compound(word: String): Boolean {
        if (compounds.isEmpty()) return false
        return (PART..word.length - PART).any { at ->
            val second = word.substring(at)
            stem(word.substring(0, at)) { flags -> compounds.any { it in flags } } &&
                // A short second part with an ending on it would fit nearly any slip.
                (stem(second) { true } || second.length > PART && simple(second))
        }
    }

    /** Up to [most] words that are one slip away from [word]: an accent, a double letter, two letters swapped, one wrong, extra or missing. */
    fun near(word: String, most: Int = 3): List<String> {
        val found = LinkedHashSet<String>()
        fun offer(other: String) {
            if (found.size < most && other != word && simple(other)) found += other
        }
        for (i in word.indices) ACCENTS.forEach { group ->
            if (word[i] in group) for (c in group) offer(word.substring(0, i) + c + word.substring(i + 1))
        }
        // A letter doubled or left single is the commonest slip after an accent.
        for (i in 1 until word.length) if (word[i] == word[i - 1]) offer(word.removeRange(i, i + 1))
        for (i in word.indices) offer(word.substring(0, i) + word[i] + word.substring(i))
        for (i in 0 until word.length - 1) offer(word.substring(0, i) + word[i + 1] + word[i] + word.substring(i + 2))
        for (i in word.indices) for (c in letters) offer(word.substring(0, i) + c + word.substring(i + 1))
        for (i in word.indices) offer(word.removeRange(i, i + 1))
        for (i in 0..word.length) for (c in letters) offer(word.substring(0, i) + c + word.substring(i))
        return found.toList()
    }

    private companion object {
        val SPACES = Regex("\\s+")
        val ACCENTS = listOf("aá", "eé", "ií", "oóöő", "uúüű")

        /** The shortest part of a compound. Shorter ones would let most slips through. */
        const val PART = 3
    }
}
