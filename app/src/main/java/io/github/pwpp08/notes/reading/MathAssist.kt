package io.github.pwpp08.notes.reading

import io.github.pwpp08.notes.ui.widgets.Formula

/** Parsed mathematical expression for Math Assist (arithmetic sum or graphable function). */
data class MathExpr(
    val raw: String,
    val latex: String,
    val answer: String?,
    val graphableFormula: String?,
)

private val functionRegex = Regex("^(?:[a-zA-Z]\\s*\\(\\s*x\\s*\\)|y)\\s*=\\s*(.+)$")

/** Converts plain recognized math text into clean LaTeX suitable for Copy LaTeX. */
fun toLatex(raw: String): String = raw.trim()
    .replace("\u2212", "-")
    .replace(Regex("\\s*[\u00D7*]\\s*"), " \\\\cdot ")
    .replace(Regex("\\s*\u00F7\\s*"), " \\\\div ")
    .replace(Regex("sqrt\\(([^)]+)\\)", RegexOption.IGNORE_CASE), "\\\\sqrt{$1}")
    .replace("<=", "\\le ")
    .replace(">=", "\\ge ")
    .replace(Regex("\\bpi\\b", RegexOption.IGNORE_CASE), "\\\\pi")

/** Detects either an evaluable arithmetic sum (`12 + 8 =`) or a graphable function (`f(x) = x^2 + 1`). */
fun parseMathLine(line: String): MathExpr? {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return null
    sumOf(trimmed)?.let { sum ->
        return MathExpr(sum.read, toLatex(sum.read), sum.answer, null)
    }
    val match = functionRegex.matchEntire(trimmed) ?: return null
    val rhs = match.groupValues[1].trim()
    if (rhs.isEmpty() || Formula.read(rhs) == null) return null
    return MathExpr(trimmed, toLatex(trimmed), null, rhs)
}
