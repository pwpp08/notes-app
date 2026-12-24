package io.github.pwpp08.notes.cards

/**
 * Makes cards of a list from elsewhere: a table with commas, semicolons or tabs between front
 * and back, lines that say which side they are, or paragraphs.
 */
fun cardsFromText(text: String): List<NewCard> {
    val clean = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    val lines = clean.split('\n').map { it.trim() }
    labelled(lines)?.let { return it }
    val table = listOf('\t', ';', ',').firstNotNullOfOrNull { mark ->
        val rows = rows(clean, mark).filter { row -> row.any { it.isNotBlank() } }
        // Commas also stand in sentences, so nearly every row has to agree on them.
        val full = rows.count { it.size >= 2 && it[0].isNotBlank() && it[1].isNotBlank() }
        val even = mark == '\t' || rows.groupingBy { it.size }.eachCount().maxOfOrNull { it.value }?.let { it >= 0.9 * rows.size } == true
        rows.takeIf { full > 0 && full >= 0.8 * it.size && even }
    }
    if (table != null) return table.dropWhile { row -> row === table[0] && isHeading(row) }.mapNotNull { row -> row.getOrNull(1)?.let { card(row[0], it) } }
    val dashed = lines.filter { it.isNotEmpty() }.map { it.split(Regex(" [-\u2013\u2014] "), 2) }
    if (dashed.isNotEmpty() && dashed.all { it.size == 2 }) return dashed.mapNotNull { (front, back) -> card(front, back) }
    return paired(paragraphs(lines).map { block -> block to 1 })
}

/** A piece of a line in a PDF, in points from the top left of its page. */
class PrintedText(val page: Int, val left: Float, val top: Float, val right: Float, val height: Float, val bold: Boolean, val text: String)

/** Makes cards of a printed deck: with labels, in two columns, or below each other. [width] is that of the page. */
fun cardsFromPrint(all: List<PrintedText>, width: Float): List<NewCard> {
    var pieces = withoutRepeats(all).sortedWith(compareBy({ it.page }, { it.top }, { it.left }))
    if (pieces.isEmpty()) return emptyList()
    // Pieces side by side make one row.
    val rows = ArrayList<MutableList<PrintedText>>()
    for (p in pieces) {
        val row = rows.lastOrNull()
        if (row != null && row[0].page == p.page && p.top - row[0].top < 0.5f * p.height) row += p else rows += mutableListOf(p)
    }
    for (row in rows) row.sortBy { it.left }
    val ends = rows.groupBy { it[0].page }.values.flatMap { listOf(it.first(), it.last()) }
    rows.removeAll { row -> ends.any { it === row } && isEdge(row.joinToString(" ") { it.text }) }
    if (rows.isEmpty()) return emptyList()
    pieces = rows.flatten()
    labelled(rows.map { row -> row.joinToString(" ") { it.text } })?.let { return it }

    // Rows with a wide gap above them begin something new.
    val gaps = rows.zipWithNext { a, b -> if (a[0].page == b[0].page) (b[0].top - a[0].top) / a[0].height else null }
    // In a deck of short cards there may be no two lines that belong together.
    val usual = (gaps.filterNotNull().minOrNull() ?: 1.2f).coerceAtMost(1.4f)
    val blocks = arrayListOf(arrayListOf(rows[0]))
    for (i in 1 until rows.size) {
        val gap = gaps[i - 1]
        if (gap == null || gap > 1.35f * usual) blocks += arrayListOf(rows[i]) else blocks.last() += rows[i]
    }

    val column = pieces.filter { it.left > 0.3f * width }.groupingBy { Math.round(it.left / 6) }.eachCount().maxByOrNull { it.value }?.key?.times(6f)
    if (column != null) {
        fun right(p: PrintedText) = p.left > column - 12
        val sided = blocks.count { block -> block.first().let { row -> row.any(::right) && !right(row.first()) } }
        if (sided >= 2 && sided >= 0.6 * blocks.size) return blocks.mapNotNull { block ->
            val (back, front) = block.flatten().partition(::right)
            card(front.joinToString(" ") { it.text }, back.joinToString(" ") { it.text })
        }
    }
    return paired(blocks.map { block ->
        val lines = block.map { row -> row.joinToString(" ") { it.text } }
        val bold = block.takeWhile { row -> row.all { it.bold } }.size
        lines to if (bold in 1 until lines.size) bold else 1
    })
}

/** Leaves out what stands in the same place on most pages, such as a title. */
private fun withoutRepeats(all: List<PrintedText>): List<PrintedText> {
    val pages = all.map { it.page }.distinct().size
    fun sign(p: PrintedText) = Math.round(p.top / 4) to p.text.replace(Regex("\\d+"), "#")
    val repeated = all.groupBy(::sign).filterValues { same -> same.map { it.page }.distinct().size.let { it > 1 && it >= 0.6 * pages } }.keys
    return all.filter { sign(it) !in repeated }
}

private val printDate = Regex("^\\d{1,4}[./-]\\s?\\d{1,2}[./-]\\s?\\d{1,4}\\.?,? .*\\d{1,2}[:.]?\\d{2}")
private val printAddress = Regex("(?:(?:https?|file):?//\\S*|about:?blank)?\\s*(?:\\d+\\s*/\\s*\\d+)?")

/** Whether a line is what the browser prints on the edge of a page: date and title, or address and page number. Some lose their colons. */
private fun isEdge(line: String) = printDate.containsMatchIn(line) || printAddress.matches(line.trim())

private val frontLabel = Regex("^(?:q|question|front|term)\\s*\\d*\\s*[:.)]\\s*", RegexOption.IGNORE_CASE)
private val backLabel = Regex("^(?:a|answer|back|definition)\\s*\\d*\\s*[:.)]\\s*", RegexOption.IGNORE_CASE)

/** Lines such as "Q: ..." and "A: ...". Null when there are none. */
private fun labelled(lines: List<String>): List<NewCard>? {
    val fronts = lines.count { frontLabel.containsMatchIn(it) }
    val backs = lines.count { backLabel.containsMatchIn(it) }
    if (fronts == 0 || backs == 0 || minOf(fronts, backs) < 0.7 * maxOf(fronts, backs)) return null
    val cards = ArrayList<NewCard>()
    val front = StringBuilder()
    val back = StringBuilder()
    var side: StringBuilder? = null
    fun done() {
        card(front.toString(), back.toString())?.let { cards += it }
        front.clear()
        back.clear()
    }
    for (line in lines) {
        val label = frontLabel.find(line)?.also {
            done()
            side = front
        } ?: backLabel.find(line)?.also { side = back }
        side?.append(if (label == null) line else line.substring(label.value.length))?.append('\n')
    }
    done()
    return cards
}

private fun paragraphs(lines: List<String>) = buildList {
    var block = ArrayList<String>()
    for (line in lines + "") {
        if (line.isNotEmpty()) block += line
        else if (block.isNotEmpty()) {
            add(block)
            block = ArrayList()
        }
    }
}

/** Blocks that hold a front and a back, split after the given line; or else a front and a back in turn. */
private fun paired(blocks: List<Pair<List<String>, Int>>): List<NewCard> =
    if (blocks.count { it.first.size > 1 } >= 0.7 * blocks.size) {
        blocks.mapNotNull { (lines, front) -> card(lines.take(front).joinToString(" "), lines.drop(front).joinToString("\n")) }
    } else {
        blocks.chunked(2).mapNotNull { pair -> pair.getOrNull(1)?.let { card(pair[0].first.joinToString(" "), it.first.joinToString("\n")) } }
    }

private val gap = Regex("\\{\\{(?:c\\d+::)?(.+?)\\}\\}")

/** A side with {{words}} to fill in has its answer in it. Null when a side is empty. */
private fun card(front: String, back: String): NewCard? {
    val asked = front.trim()
    val gaps = gap.findAll(asked).map { it.groupValues[1].substringBefore("::") }.toList()
    val answer = (listOf(gaps.joinToString(", ")) + back.trim()).filter { it.isNotEmpty() }.distinct().joinToString("\n")
    return if (asked.isEmpty() || answer.isEmpty()) null else NewCard(asked.replace(gap, "____"), answer)
}

private fun isHeading(row: List<String>) =
    row.take(2).map { it.trim().lowercase() } in listOf(listOf("front", "back"), listOf("question", "answer"), listOf("term", "definition"))

/** The rows of a table in which quotes may hold the mark, line breaks, and quotes written twice. */
private fun rows(text: String, mark: Char): List<List<String>> {
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i++]
        when {
            quoted && c == '"' && text.getOrNull(i) == '"' -> {
                cell.append('"')
                i++
            }
            quoted && c == '"' -> quoted = false
            quoted -> cell.append(c)
            c == '"' && cell.isBlank() -> {
                cell.clear()
                quoted = true
            }
            c == mark -> {
                row += cell.toString()
                cell.clear()
            }
            c == '\n' -> {
                rows += row.also { it += cell.toString() }
                row = ArrayList()
                cell.clear()
            }
            else -> cell.append(c)
        }
    }
    return rows.also { it += row.also { last -> last += cell.toString() } }
}
