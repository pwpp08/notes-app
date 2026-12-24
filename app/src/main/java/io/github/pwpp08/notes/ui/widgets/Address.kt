package io.github.pwpp08.notes.ui.widgets

import java.net.URLEncoder

/** Turns what is typed in an address bar into a page: an address as it is, anything else as a search. */
object Address {
    const val BROWSER = "https://www.google.com/"
    const val YOUTUBE = "https://m.youtube.com/"

    private val domain = Regex("""[\w-]+(\.[\w-]+)*\.\p{L}{2,}(:\d+)?([/?#].*)?""")

    fun of(typed: String, youTube: Boolean): String {
        val text = typed.trim()
        if (text.startsWith("https://", true) || text.startsWith("http://", true)) return text
        if (domain.matches(text)) return "https://$text"
        val words = URLEncoder.encode(text, "UTF-8")
        return if (youTube) "${YOUTUBE}results?search_query=$words" else "${BROWSER}search?q=$words"
    }

    /** Short enough for the bar: the site, without the rest. */
    fun site(url: String) = url.substringAfter("://").substringBefore('/').removePrefix("www.").removePrefix("m.")
}
