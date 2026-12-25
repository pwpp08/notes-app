package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.pdf.searchable
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.icon
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.ui.tint
import kotlinx.coroutines.launch

/**
 * What was typed as an address that a link may open, or null. Only pages of the web: notes also
 * come from backups and other tablets, and an address of another kind could start something in an app.
 */
fun webAddress(typed: String): String? {
    val text = typed.trim()
    if (text.isEmpty() || text.any(Char::isWhitespace)) return null
    val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(?!\\d)").find(text)?.groupValues?.get(1)?.lowercase()
    val whole = when (scheme) {
        "http", "https" -> scheme + text.substring(scheme.length)
        null -> "https://$text"
        else -> return null
    }
    val host = whole.substringAfter("://", "").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@').substringBefore(':')
    return whole.takeIf { '.' in host && !host.startsWith('.') && !host.endsWith('.') }
}

/** Where a link leads, in the words of a menu. */
internal fun PlacedItem.leadsTo(library: Library, doc: Doc, editor: PageEditor): String = when {
    sourceUrl != null -> sourceUrl.substringAfter("://").trimEnd('/')
    sourceDoc == doc.id -> editor.leaves.find { it.page.id == sourcePage }?.let { "Page ${it.index + 1}" } ?: "A page that is gone"
    else -> sourceDoc?.let(library::doc)?.name ?: "A document that is gone"
}

private enum class Way(val label: String) { Page("Page"), Document("Document"), Web("Website") }

/** Asks where a word leads to. [over] is where it stands, in the measure of the document; [old] is a link that is changed. */
@Composable
internal fun LinkDialog(over: Bounds, old: PlacedItem?, editor: PageEditor, view: PageView, doc: Doc, library: Library, store: InkStore, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val paged = editor.leaves.size > 1
    var way by remember {
        mutableStateOf(
            when {
                old?.sourceUrl != null -> Way.Web
                old != null && old.sourceDoc != doc.id || !paged -> Way.Document
                else -> Way.Page
            },
        )
    }
    fun lead(change: PlacedItem.() -> PlacedItem) {
        onClose()
        if (old != null) {
            editor.changeItem(old.copy(sourceDoc = null, sourcePage = null, sourceArea = null, sourceUrl = null).change())
            return
        }
        scope.launch {
            // Versions that do not know links would hide the word under a gray box without a picture.
            val clear = ImageFiles(view.context).add(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            editor.put(Link(editor.noteAt(over.centerX, over.centerY)?.id), over) { copy(image = clear.name).change() }
            editor.deselect()
        }
    }
    NotesDialog(if (old == null) "Link" else "Change link", onClose) {
        Choices(if (paged) Way.entries else Way.entries - Way.Page, way, { way = it }) { Txt(it.label) }
        when (way) {
            Way.Page -> {
                var number by remember { mutableStateOf("") }
                val leaf = number.trim().toIntOrNull()?.let { editor.leaves.getOrNull(it - 1) }
                Field("Page number", number, "1 to ${editor.leaves.size}") { number = it.take(5) }
                val marked = editor.leaves.filter { it.page.bookmark != null }
                if (marked.isNotEmpty()) Txt("Bookmarks", style = NotesType.caption, color = colors.ink3)
                Listed(marked, { it.page.bookmarkName ?: "Page ${it.index + 1}" }, { "Page ${it.index + 1}" }, { Icon(R.drawable.ic_bookmark, tint = Color(it.page.bookmark!!)) }) { to ->
                    lead { copy(sourceDoc = doc.id, sourcePage = to.page.id) }
                }
                WideButton("Link to this page", { leaf?.let { to -> lead { copy(sourceDoc = doc.id, sourcePage = to.page.id) } } }, enabled = leaf != null)
            }
            Way.Document -> {
                var words by remember { mutableStateOf("") }
                Field("Document", words, "Search") { words = it }
                val docs = library.recents.filter { it.id != doc.id && searchable(words.trim()) in searchable(it.name) }.take(40)
                if (docs.isEmpty()) Txt("Nothing was found.", color = colors.ink3)
                Listed(docs, { it.name }, { library.where(it) }, { Icon(it.type.icon(), tint = it.type.tint()) }) { to ->
                    // A goal is always a page, so this is the first one.
                    scope.launch { store.glance(to.id, null).pages.firstOrNull()?.let { page -> lead { copy(sourceDoc = to.id, sourcePage = page.id) } } }
                }
            }
            Way.Web -> {
                var typed by remember { mutableStateOf(old?.sourceUrl.orEmpty()) }
                val address = webAddress(typed)
                Field("Address", typed, "example.com") { typed = it }
                WideButton("Link to this website", { address?.let { to -> lead { copy(sourceUrl = to) } } }, enabled = address != null)
            }
        }
    }
}

@Composable
private fun <T> Listed(all: List<T>, name: (T) -> String, detail: (T) -> String, picture: @Composable (T) -> Unit, onChoose: (T) -> Unit) =
    Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
        for (one in all) Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(NotesShapes.button).clickable(role = Role.Button) { onChoose(one) }.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            picture(one)
            Column(Modifier.weight(1f)) {
                Txt(name(one))
                Txt(detail(one), style = NotesType.caption, color = colors.ink3)
            }
        }
    }
