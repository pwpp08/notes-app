package io.github.pwpp08.notes.reading

import io.github.pwpp08.notes.pdf.searchable

/** One word of a sentence that was copied, and what was read in its place. Null when it is missing. */
class Copied(val meant: String, val read: String?, val findable: Boolean) {
    /** Letter for letter, accents included. Capitals and punctuation are not counted. */
    val exact get() = read != null && bare(read) == bare(meant)
}

class Score(val words: List<Copied>) {
    val exact get() = words.count { it.exact }
    val findable get() = words.count { it.findable }

    /** Letters that took each other's place in the words that were read wrong. */
    val mixups get() = words.mapNotNull { word -> word.read?.let { mixup(plainWord(word.meant), plainWord(it)) } }
}

private fun bare(word: String) = word.filter { it.isLetterOrDigit() }.lowercase()
private fun plainWord(word: String) = searchable(bare(word))

/** Compares a sentence with what was read, the best [guesses] first. */
fun score(meant: String, guesses: List<String>): Score {
    val wanted = meant.split(' ').filter { bare(it).isNotEmpty() }
    val read = guesses.firstOrNull().orEmpty().split(' ').filter { bare(it).isNotEmpty() }
    val all = guesses.joinToString(" ") { searchable(it) }
    val beside = align(wanted.map(::plainWord), read.map(::plainWord))
    return Score(wanted.mapIndexed { i, word -> Copied(word, beside[i]?.let(read::get), searchable(word.filter { it.isLetterOrDigit() || it == '-' }) in all) })
}

/** For each of [a] the place in [b] of the word it was most likely read as. */
private fun align(a: List<String>, b: List<String>): List<Int?> {
    fun cost(x: String, y: String) = 2f * distance(x, y) / maxOf(x.length, y.length, 1)
    val best = Array(a.size + 1) { FloatArray(b.size + 1) }
    for (i in 0..a.size) for (j in 0..b.size) best[i][j] = when {
        i == 0 -> j.toFloat()
        j == 0 -> i.toFloat()
        else -> minOf(best[i - 1][j] + 1, best[i][j - 1] + 1, best[i - 1][j - 1] + cost(a[i - 1], b[j - 1]))
    }
    val beside = arrayOfNulls<Int>(a.size)
    var i = a.size
    var j = b.size
    while (i > 0 && j > 0) when (best[i][j]) {
        best[i - 1][j - 1] + cost(a[i - 1], b[j - 1]) -> beside[--i] = --j
        best[i - 1][j] + 1 -> i--
        else -> j--
    }
    return beside.toList()
}

/** How many letters have to change to make one word of the other. */
private fun distance(a: String, b: String): Int {
    var row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val next = IntArray(b.length + 1)
        next[0] = i
        for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        row = next
    }
    return row[b.length]
}

/** The one or two letters in which two words differ, such as "rn" that was read as "m". */
private fun mixup(meant: String, read: String): Mixup? {
    val start = meant.commonPrefixWith(read).length
    val end = meant.drop(start).commonSuffixWith(read.drop(start)).length
    val a = meant.substring(start, meant.length - end)
    val b = read.substring(start, read.length - end)
    return if (a.length in 1..2 && b.length in 1..2) Mixup(a, b) else null
}
