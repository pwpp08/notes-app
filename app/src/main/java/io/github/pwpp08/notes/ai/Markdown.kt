package io.github.pwpp08.notes.ai

/** The Markdown that tutors write: paragraphs, lists, code, links and equations. No tables, which they are told not to use. */
sealed interface Block {
    data class Text(val words: List<Span>) : Block
    /** [mark] is a bullet, or a number with its dot. */
    data class Item(val depth: Int, val mark: String, val words: List<Span>) : Block
    data class Equation(val tex: String) : Block
    data class Code(val text: String) : Block
    data object Rule : Block
}

data class Span(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val math: Boolean = false,
    val link: String? = null,
)

private val listItem = Regex("""^(\s*)([-*+•]|\d{1,3}[.)])\s+(.*)$""")
private val heading = Regex("""^#{1,6}\s+(.*?)\s*#*$""")
private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")

/** [live] is for an answer still arriving: what looks unfinished at its end is held back or taken as opened. */
fun markdown(source: String, live: Boolean = false): List<Block> {
    val blocks = mutableListOf<Block>()
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isNotEmpty()) blocks += Block.Text(spans(paragraph.joinToString("\n"), live))
        paragraph.clear()
    }

    val lines = displayMathOnItsOwnLines(source).lines()
    var i = 0
    while (i < lines.size) {
        val line = lines[i++]
        val bare = line.trim()
        val item = listItem.matchEntire(line)
        val head = heading.matchEntire(bare)
        when {
            bare.isEmpty() -> flush()
            bare.startsWith("```") -> {
                flush()
                val code = mutableListOf<String>()
                while (i < lines.size && !lines[i].trim().startsWith("```")) code += lines[i++]
                i++
                if (code.isNotEmpty()) blocks += Block.Code(code.joinToString("\n"))
            }
            bare == "$$" -> {
                flush()
                val tex = mutableListOf<String>()
                while (i < lines.size && lines[i].trim() != "$$") tex += lines[i++]
                i++
                tex.joinToString("\n").trim().let { if (it.isNotEmpty()) blocks += Block.Equation(it) }
            }
            rule.matches(line) -> {
                flush()
                blocks += Block.Rule
            }
            head != null -> {
                flush()
                blocks += Block.Text(spans(head.groupValues[1], live).map { it.copy(bold = true) })
            }
            item != null -> {
                flush()
                val (indent, mark, words) = item.destructured
                val text = StringBuilder(words)
                // A line that goes on below its bullet belongs to it.
                while (i < lines.size && lines[i].startsWith("  ") && lines[i].isNotBlank() && !listItem.matches(lines[i]) && lines[i].trim() != "$$") {
                    text.append('\n').append(lines[i++].trim())
                }
                val shown = if (mark[0].isDigit()) mark.dropLast(1) + "." else "•"
                blocks += Block.Item(indent.replace("\t", "    ").length / 2, shown, spans(text.toString(), live))
            }
            else -> paragraph += bare
        }
    }
    flush()
    return blocks
}

/** Turns \[..\] and $$..$$, wherever they are, into blocks between lines that hold only $$. */
private fun displayMathOnItsOwnLines(source: String): String {
    val out = StringBuilder()
    var code = false
    val text = StringBuilder()
    fun flushText() {
        val s = text.toString().replace("\\[", "$$").replace("\\]", "$$")
        text.clear()
        var at = 0
        while (true) {
            val next = s.indexOf("$$", at)
            if (next < 0) break
            out.append(s, at, next).append("\n$$\n")
            at = next + 2
        }
        out.append(s, at, s.length)
    }
    for (line in source.replace("\r\n", "\n").lines()) {
        if (line.trim().startsWith("```")) {
            if (!code) flushText()
            code = !code
            out.append(line).append('\n')
        } else if (code) {
            out.append(line).append('\n')
        } else {
            text.append(line).append('\n')
        }
    }
    flushText()
    return out.toString()
}

private val link = Regex("""^\[([^\[\]]+)]\((https?://(?:[^\s()]|\([^\s()]*\))+)\)""")

internal fun spans(source: String, live: Boolean = false): List<Span> {
    val out = mutableListOf<Span>()
    val plain = StringBuilder()
    var bold = false
    var italic = false
    fun flush() {
        if (plain.isNotEmpty()) out += Span(plain.toString(), bold, italic)
        plain.clear()
    }

    var i = 0
    while (i < source.length) {
        val c = source[i]
        val rest = source.length - i
        fun at(s: String) = source.startsWith(s, i)
        when {
            at("\\(") -> {
                val end = source.indexOf("\\)", i + 2)
                if (end < 0) {
                    if (live) break
                    plain.append("\\(")
                    i += 2
                } else {
                    flush()
                    out += Span(source.substring(i + 2, end).trim(), math = true)
                    i = end + 2
                }
            }
            c == '\\' && rest > 1 && source[i + 1] in "\\`*_{}[]()#+-.!$" -> {
                plain.append(source[i + 1])
                i += 2
            }
            c == '$' -> {
                val end = mathEnd(source, i)
                if (end != null) {
                    flush()
                    out += Span(source.substring(i + 1, end), math = true)
                    i = end + 1
                } else if (live && opensMath(source, i)) {
                    break
                } else {
                    plain.append(c)
                    i++
                }
            }
            c == '`' -> {
                val end = source.indexOf('`', i + 1)
                if (end < 0) {
                    plain.append(c)
                    i++
                } else {
                    flush()
                    out += Span(source.substring(i + 1, end), code = true)
                    i = end + 1
                }
            }
            at("**") || at("__") -> {
                val sign = source.substring(i, i + 2)
                if (bold || live || source.indexOf(sign, i + 2) >= 0) {
                    flush()
                    bold = !bold
                } else plain.append(sign)
                i += 2
            }
            (c == '*' || c == '_') && (if (italic) closes(source, i) else opens(source, i)) -> {
                if (italic || live || source.indexOf(c, i + 1) >= 0) {
                    flush()
                    italic = !italic
                } else plain.append(c)
                i++
            }
            c == '[' -> {
                val found = link.find(source.substring(i))
                if (found == null) {
                    plain.append(c)
                    i++
                } else {
                    flush()
                    out += Span(found.groupValues[1].replace("**", ""), bold, italic, link = found.groupValues[2])
                    i += found.value.length
                }
            }
            else -> {
                plain.append(c)
                i++
            }
        }
    }
    flush()
    return out
}

private fun opens(s: String, i: Int) = i + 1 < s.length && !s[i + 1].isWhitespace() && (i == 0 || !s[i - 1].isLetterOrDigit())
private fun closes(s: String, i: Int) = i > 0 && !s[i - 1].isWhitespace() && (i + 1 == s.length || !s[i + 1].isLetterOrDigit())

private fun opensMath(s: String, i: Int) = i + 1 < s.length && !s[i + 1].isWhitespace() && !s[i + 1].isDigit()

/** Where the equation that starts at [start] ends. Null when the sign is only a sign, as in "$5 or $6". */
private fun mathEnd(s: String, start: Int): Int? {
    if (start + 1 >= s.length || s[start + 1].isWhitespace()) return null
    var i = start + 1
    while (i < s.length) {
        when {
            s[i] == '\\' -> i++
            s[i] == '\n' && i + 1 < s.length && s[i + 1] == '\n' -> return null
            s[i] == '$' -> return if (i > start + 1 && !s[i - 1].isWhitespace() && (i + 1 == s.length || !s[i + 1].isDigit())) i else null
        }
        i++
    }
    return null
}
