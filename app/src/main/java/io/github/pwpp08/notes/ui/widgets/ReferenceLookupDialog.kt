package io.github.pwpp08.notes.ui.widgets

import java.net.URLEncoder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

/** Trusted open medical and textbook reference sources for quick lookup beside notes. */
enum class ReferenceSource(private val said: String, val baseUrl: String) {
    PubMed(english("PubMed"), "https://pubmed.ncbi.nlm.nih.gov/?term="),
    WHO(english("WHO"), "https://www.who.int/home/search?query="),
    MedlinePlus(english("MedlinePlus"), "https://vsearch.nlm.nih.gov/vivisimo/cgi-bin/query-meta?v%3Aproject=medlineplus&query="),
    Wikipedia(english("Wikipedia"), "https://en.wikipedia.org/w/index.php?search=");

    val label get() = tr(said)

    fun searchUrl(query: String): String = baseUrl + URLEncoder.encode(query.trim(), "UTF-8")
}

/**
 * Medical and textbook reference lookup dialog. Opens trusted open sources inside a web widget
 * on the current document (needs a network connection, like other web widgets).
 */
@Composable
fun ReferenceLookupDialog(
    initialQuery: String = "",
    onOpenUrl: (String) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf(initialQuery) }
    var source by remember { mutableStateOf(ReferenceSource.PubMed) }

    NotesDialog(tr("Reference lookup"), onClose) {
        Txt(
            tr("Search open medical and textbook sources. Opens as a web widget beside your notes."),
            style = NotesType.caption,
            color = colors.ink3,
        )
        Choices(ReferenceSource.entries, source, { source = it }) {
            Txt(it.label, style = NotesType.caption)
        }
        Field(tr("Search term"), query, tr("e.g. atrial fibrillation guidelines")) { query = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WideButton(
                tr("Search"),
                {
                    if (query.isNotBlank()) {
                        onOpenUrl(source.searchUrl(query))
                        onClose()
                    }
                },
                enabled = query.isNotBlank(),
            )
        }
    }
}
