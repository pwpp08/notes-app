package io.github.pwpp08.notes.cards

/** One side of an Anki card, in our own terms. */
data class AnkiSide(val text: String, val pictures: List<String>, val sounds: Int = 0)

/** Turns Anki's templates and HTML into Markdown with LaTeX between dollar signs, and back. */
object AnkiText {
    private val tag = Regex("""\{\{([^{}]*)\}\}""")
    private val answerLine = Regex("""<hr[^>]*id\s*=\s*["']?answer["']?[^>]*>""", RegexOption.IGNORE_CASE)

    /** The two sides of the card that template [ord] makes from a note. Null when its front is empty. */
    fun sides(front: String, back: String, fields: Map<String, String>, ord: Int, cloze: Boolean): Pair<AnkiSide, AnkiSide>? {
        val shown = plain(fill(front, fields, Look(ord + 1, cloze, back = false)))
        if (shown.text.isBlank() && shown.pictures.isEmpty()) return null
        val whole = fill(back, fields, Look(ord + 1, cloze, back = true))
        // Below the answer line, or everything except the repeated question.
        val answer = plain(answerLine.find(whole)?.let { whole.substring(it.range.last + 1) } ?: whole)
        return shown to answer
    }

    private class Look(val number: Int, val cloze: Boolean, val back: Boolean)

    private fun fill(template: String, fields: Map<String, String>, look: Look): String {
        val out = StringBuilder()
        // For each open {{#Field}} or {{^Field}}: is what follows shown?
        val open = ArrayDeque<Boolean>()
        var at = 0
        fun put(text: String) {
            if (open.all { it }) out.append(text)
        }
        for (m in tag.findAll(template)) {
            put(template.substring(at, m.range.first))
            at = m.range.last + 1
            val name = m.groupValues[1].trim()
            when (name.firstOrNull()) {
                '#', '^' -> open.addLast(holds(name.drop(1).trim(), fields, look) == (name[0] == '#'))
                '/' -> open.removeLastOrNull()
                '!' -> Unit
                else -> put(value(name, fields, look))
            }
        }
        put(template.substring(at))
        return out.toString()
    }

    private fun holds(name: String, fields: Map<String, String>, look: Look): Boolean {
        val number = Regex("c(\\d+)").matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
        if (look.cloze && number != null) return number == look.number
        val value = fields[name].orEmpty()
        return value.contains("<img", ignoreCase = true) || value.replace(Regex("<[^>]*>|&nbsp;"), "").isNotBlank()
    }

    private fun value(name: String, fields: Map<String, String>, look: Look): String {
        val filters = name.split(':').map { it.trim() }
        val field = fields[filters.last()] ?: return ""
        return filters.dropLast(1).foldRight(field) { filter, text ->
            when {
                filter == "cloze" || filter == "cloze-only" -> cloze(text, look)
                // A box to type in, or something to tap: neither may give the answer away.
                filter == "type" || filter == "hint" -> if (look.back) text else ""
                filter.startsWith("tts") -> ""
                else -> text
            }
        }
    }

    /** Hides {{c1::...}} on the front and stresses it on the back. Deletions can be nested. */
    private fun cloze(text: String, look: Look): String {
        val start = Regex("""\{\{c([\d,]+)::""")
        var found = false

        fun read(from: Int, inside: Boolean): Pair<String, Int> {
            val out = StringBuilder()
            var i = from
            while (i < text.length) {
                if (inside && text.startsWith("}}", i)) return out.toString() to i + 2
                val m = start.matchAt(text, i)
                if (m == null) {
                    out.append(text[i++])
                    continue
                }
                val (content, end) = read(m.range.last + 1, true)
                val answer = content.substringBefore("::")
                val hint = content.substringAfter("::", "")
                val mine = look.number.toString() in m.groupValues[1].split(',')
                found = found || mine
                out.append(
                    when {
                        !mine -> answer
                        look.back -> "<b>$answer</b>"
                        else -> "[${hint.ifEmpty { "..." }}]"
                    },
                )
                i = end
            }
            return out.toString() to i
        }
        val shown = read(0, false).first
        return if (found) shown else ""
    }

    private val image = Regex("""<img[^>]*?\ssrc\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))[^>]*>""", RegexOption.IGNORE_CASE)
    private val sound = Regex("""\[(?:sound:[^\]]*|anki:play:[^\]]*)]""")

    fun plain(html: String): AnkiSide {
        val pictures = image.findAll(html).map { m -> entities(m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()) }.toList()
        val sounds = sound.findAll(html).count()
        fun String.swap(pattern: String, with: String) = replace(Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), with)
        val text = html
            .swap("<(style|script)[^>]*>.*?</\\1>|<!--.*?-->", "")
            .replace(sound, "")
            .replace(Regex("\\s*[\\r\\n]+\\s*"), " ")
            .swap("\\\\\\(\\s*(.*?)\\s*\\\\\\)|\\[\\$](.*?)\\[/\\$]", "\\$$1$2\\$")
            .swap("\\\\\\[\\s*(.*?)\\s*\\\\]|\\[\\$\\$](.*?)\\[/\\$\\$]", "\\$\\$$1$2\\$\\$")
            .swap("\\[latex](.*?)\\[/latex]", "$1")
            .swap("<(b|strong)(\\s[^>]*)?>(\\s*)(.*?)(\\s*)</\\1>", "$3**$4**$5")
            .swap("<(i|em)(\\s[^>]*)?>(\\s*)(.*?)(\\s*)</\\1>", "$3*$4*$5")
            .replace("****", "")
            .swap("<li(\\s[^>]*)?>", "\n- ")
            .swap("</t[dh]>\\s*(?=<t[dh])", " | ")
            .swap("</(div|p|li|tr|h[1-6]|ul|ol)>\\s*(?=</?(div|p|tr|h[1-6]|ul|ol)[\\s>])", "")
            .swap("<br\\s*/?>|<hr[^>]*>|</?(div|p|ul|ol|table|tr|h[1-6]|blockquote|pre|section)(\\s[^>]*)?>", "\n")
            .replace(Regex("<[a-zA-Z/][^>]*>"), "")
        val tidy = entities(text).replace('\u00A0', ' ').replace(Regex("[ \\t]+"), " ")
            .lines().joinToString("\n") { it.trim() }.replace(Regex("\n{3,}"), "\n\n").trim()
        return AnkiSide(tidy, pictures.filter { it.isNotBlank() }, sounds)
    }

    private val names = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "hellip" to "…", "ndash" to "–",
        "mdash" to "—", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "bull" to "•", "middot" to "·",
        "times" to "×", "divide" to "÷", "plusmn" to "±", "minus" to "−", "deg" to "°", "micro" to "µ", "frac12" to "½",
        "larr" to "←", "rarr" to "→", "uarr" to "↑", "darr" to "↓", "harr" to "↔", "rArr" to "⇒", "hArr" to "⇔",
        "le" to "≤", "ge" to "≥", "ne" to "≠", "asymp" to "≈", "equiv" to "≡", "infin" to "∞", "radic" to "√", "sum" to "∑",
        "int" to "∫", "part" to "∂", "isin" to "∈", "cap" to "∩", "cup" to "∪", "euro" to "€", "pound" to "£", "sect" to "§",
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "theta" to "θ", "lambda" to "λ",
        "mu" to "μ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "phi" to "φ", "omega" to "ω", "Delta" to "Δ",
        "Sigma" to "Σ", "Omega" to "Ω", "zwnj" to "", "zwj" to "", "shy" to "", "ensp" to " ", "emsp" to " ", "thinsp" to " ",
        "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú", "ouml" to "ö", "uuml" to "ü",
        "auml" to "ä", "szlig" to "ß", "ntilde" to "ñ", "ccedil" to "ç", "agrave" to "à", "egrave" to "è", "ecirc" to "ê",
        "Aacute" to "Á", "Eacute" to "É", "Iacute" to "Í", "Oacute" to "Ó", "Uacute" to "Ú", "Ouml" to "Ö", "Uuml" to "Ü", "Auml" to "Ä",
    )

    private fun entities(text: String) = Regex("&(#[xX]?[0-9a-fA-F]+|[a-zA-Z0-9]+);").replace(text) { m ->
        val name = m.groupValues[1]
        val code = when {
            name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)
            name.startsWith("#") -> name.drop(1).toIntOrNull()
            else -> return@replace names[name] ?: m.value
        }
        if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
    }

    /** A side as Anki keeps it. */
    fun html(text: String, picture: String?): String {
        val body = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace(Regex("""\$\$(.+?)\$\$""", RegexOption.DOT_MATCHES_ALL)) { "\\[${it.groupValues[1]}\\]" }
            .replace(Regex("""\$([^$\n]+?)\$""")) { "\\(${it.groupValues[1]}\\)" }
            .replace(Regex("""\*\*(\S(?:.*?\S)?)\*\*""")) { "<b>${it.groupValues[1]}</b>" }
            .replace(Regex("""(?<![*\w])\*([^\s*](?:[^*\n]*[^\s*])?)\*(?![*\w])""")) { "<i>${it.groupValues[1]}</i>" }
            .replace("\n", "<br>")
        val image = picture?.let { "<img src=\"$it\">" } ?: return body
        return if (body.isEmpty()) image else "$body<br>$image"
    }
}
