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

/** Cards of a deck printed by Gizmo, and the fronts of those that it printed without an answer. */
class GizmoPrint(val cards: List<NewCard>, val unanswered: List<String>)

/**
 * Gizmo prints a box for each card, with a small "Front" and "Back" above the two sides. The words
 * to type in follow the back once more, after an empty line. Cards of other kinds are one text
 * without labels: "term - meaning", or a question whose answer is not printed. Null when [all] is
 * no such print.
 */
fun cardsFromGizmo(all: List<PrintedText>): GizmoPrint? {
    val printed = rowsOf(all)
    fun List<PrintedText>.isWord() = size == 1 && this[0].text.let { it == "Front" || it == "Back" }
    val usual = printed.filter { !it.isWord() }.map { it[0].height }.sorted().run { getOrNull(size / 2) } ?: return null
    fun label(row: List<PrintedText>) = if (row.isWord() && row[0].height < 0.9f * usual) row[0].text else null
    if (printed.none { label(it) == "Front" } || printed.none { label(it) == "Back" }) return null
    // Above the cards of every page stands the name of the deck, a little smaller than they are.
    val rows = printed.withoutEdges().withoutEdges { label(it) == null && it[0].height < 0.97f * usual }
    val margin = rows.maxOf { it.last().right }

    val cards = ArrayList<NewCard>()
    val unanswered = ArrayList<String>()
    val front = ArrayList<List<PrintedText>>()
    val back = ArrayList<List<PrintedText>>()
    var side = front
    var labelled = false
    fun done() {
        val asked = paragraphs(front, margin).joinToString("\n\n")
        val answer = withoutTyped(paragraphs(back, margin)).joinToString("\n\n")
        val made = if (labelled) card(asked, answer) else asked.split(" - ", limit = 2).takeIf { it.size == 2 }?.let { (term, meaning) -> card(term, meaning) }
        if (made != null) cards += made else if (asked.isNotBlank()) unanswered += asked
        front.clear()
        back.clear()
        side = front
        labelled = false
    }
    for ((i, row) in rows.withIndex()) {
        val before = rows.getOrNull(i - 1)
        // Two empty lines within a card are 4.4 letters high, and the way to the next box is 4.6.
        val apart = before == null || before[0].page != row[0].page || row[0].top - before[0].top > 4.5f * usual
        when (label(row)) {
            "Front" -> {
                done()
                labelled = true
            }
            "Back" -> side = back
            else -> {
                if (apart) done()
                side += row
            }
        }
    }
    done()
    return GizmoPrint(cards, unanswered)
}

/** The text of [rows], cut at empty lines. Lines that only ended at the [margin] go on. */
private fun paragraphs(rows: List<List<PrintedText>>, margin: Float): List<String> {
    val found = ArrayList<StringBuilder>()
    rows.forEachIndexed { i, row ->
        val text = row.joinToString(" ") { it.text }
        val before = rows.getOrNull(i - 1)
        if (before == null || row[0].top - before[0].top > 2.4f * row[0].height) {
            found += StringBuilder(text)
            return@forEachIndexed
        }
        val first = row[0].run { (right - left) * this.text.substringBefore(' ').length / this.text.length }
        found.last().append(if (before.last().right + first + 0.2f * row[0].height > margin) ' ' else '\n').append(text)
    }
    return found.map { it.toString() }
}

/** Leaves out the last paragraph of a back when it only repeats words from before it. */
private fun withoutTyped(back: List<String>): List<String> {
    fun plain(text: String) = text.filter { it.isLetterOrDigit() }
    val before = plain(back.dropLast(1).joinToString(""))
    return if (back.size > 1 && back.last().lines().all { plain(it) in before }) back.dropLast(1) else back
}

/** Makes cards of a printed deck: with labels, in two columns, or below each other. [width] is that of the page. */
fun cardsFromPrint(all: List<PrintedText>, width: Float): List<NewCard> {
    val rows = rowsOf(withoutRepeats(all)).withoutEdges()
    if (rows.isEmpty()) return emptyList()
    val pieces = rows.flatten()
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

/** Pieces side by side make one row. */
private fun rowsOf(pieces: List<PrintedText>): List<List<PrintedText>> {
    val rows = ArrayList<MutableList<PrintedText>>()
    for (p in pieces.sortedWith(compareBy({ it.page }, { it.top }, { it.left }))) {
        val row = rows.lastOrNull()
        if (row != null && row[0].page == p.page && p.top - row[0].top < 0.5f * p.height) row += p else rows += mutableListOf(p)
    }
    for (row in rows) row.sortBy { it.left }
    return rows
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
private fun isEdge(row: List<PrintedText>) = row.joinToString(" ") { it.text }.trim().let { printDate.containsMatchIn(it) || printAddress.matches(it) }

private fun List<List<PrintedText>>.withoutEdges(isEdge: (List<PrintedText>) -> Boolean = ::isEdge): List<List<PrintedText>> =
    groupBy { it[0].page }.values.flatMap { page -> page.filterIndexed { i, row -> i != 0 && i != page.lastIndex || !isEdge(row) } }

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
