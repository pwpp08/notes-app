package io.github.pwpp08.notes.cards

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.Writer

/** Cards from a file, still to be looked at. [unanswered] are fronts without a back. */
class FoundCards(val name: String, val cards: List<NewCard>, val unanswered: List<String> = emptyList())

/** Reads a printed deck, or a table or text. Throws [IOException] when the file cannot be read. */
suspend fun findCards(context: Context, from: Uri): FoundCards = withContext(Dispatchers.IO) {
    val name = context.contentResolver.takeIf { from.scheme == "content" }?.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: from.lastPathSegment.orEmpty()
    val bytes = context.contentResolver.openInputStream(from)?.use { it.readBytes() } ?: throw IOException("Nothing to read")
    val cards = if (bytes.decodeToString(0, minOf(bytes.size, 1024)).contains("%PDF-")) {
        PDFBoxResourceLoader.init(context)
        PDDocument.load(bytes, "", null, null, MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)).use { pdf ->
            val reader = PrintReader()
            reader.writeText(pdf, NoWriter)
            val gizmo = cardsFromGizmo(reader.found)
            if (gizmo != null) {
                val title = pdf.documentInformation?.title.orEmpty().substringBeforeLast(" \u2014 Gizmo").trim()
                return@withContext FoundCards(title.ifEmpty { nameOf(name) }, gizmo.cards, gizmo.unanswered)
            }
            cardsFromPrint(reader.found, reader.width)
        }
    } else {
        val wide = bytes.size > 1 && (bytes[0].toInt() and 0xFF) + (bytes[1].toInt() and 0xFF) == 0xFF + 0xFE
        cardsFromText(String(bytes, if (wide) Charsets.UTF_16 else Charsets.UTF_8))
    }
    FoundCards(nameOf(name), cards)
}

private fun nameOf(file: String) = file.substringAfterLast('/').replace(Regex("\\.\\w{2,4}$"), "").trim().ifEmpty { tr("Imported cards") }

/** Notes where every piece of text stands. A wide gap in a line begins a new piece. */
private class PrintReader : PDFTextStripper() {
    val found = ArrayList<PrintedText>()
    var width = 1f
        private set

    // yScale is the size of the letters on the page; fontSizeInPt leaves out how far the page itself is scaled.
    override fun writeString(text: String, positions: List<TextPosition>) {
        var start = 0
        for (i in 1..positions.size) {
            val ends = i == positions.size || positions[i].run { x - positions[i - 1].run { x + width } > 1.5f * yScale || x < positions[i - 1].x }
            if (!ends) continue
            val part = positions.subList(start, i)
            start = i
            val words = StringBuilder()
            part.forEachIndexed { n, p ->
                // Some files leave out the spaces between words.
                if (n > 0 && p.x - part[n - 1].run { x + width } > 0.2f * p.yScale && !words.endsWith(" ")) words.append(' ')
                // Letters of a font's own, such as the raised colon in the time that Chrome prints, would show as boxes.
                words.append(p.unicode.orEmpty().filter { it !in '\uE000'..'\uF8FF' })
            }
            if (words.isBlank()) continue
            val first = part.first()
            width = first.pageWidth
            val high = first.yScale.coerceAtLeast(1f)
            val font = first.font?.name.orEmpty()
            found += PrintedText(currentPageNo, first.x, first.y - high, part.last().run { x + width }, high, Regex("bold|black|heavy", RegexOption.IGNORE_CASE).containsMatchIn(font), words.toString().trim())
        }
    }
}

private object NoWriter : Writer() {
    override fun write(chars: CharArray, from: Int, length: Int) = Unit
    override fun flush() = Unit
    override fun close() = Unit
}

/** Brings in a deck from Gizmo, which can only print it, or a list of cards from anywhere. */
@Composable
internal fun GizmoDialog(store: CardStore, onClose: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<FoundCards?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pasted = rememberTextFieldState()
    fun take(new: FoundCards) {
        if (new.cards.isEmpty() && new.unanswered.isEmpty()) problem = tr("No cards were found in there. Each one needs a front and a back.") else found = new
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from ->
        if (from != null) scope.launch {
            busy = true
            problem = null
            try {
                take(findCards(context, from))
            } catch (e: IOException) {
                Log.w("Gizmo", "Not read", e)
                problem = tr("That file could not be read.")
            } catch (e: SecurityException) {
                Log.w("Gizmo", "No access", e)
                problem = tr("That file could not be read.")
            } finally {
                busy = false
            }
        }
    }
    val cards = found
    if (cards != null) {
        CheckCardsDialog(store, cards, onClose, onDone)
        return
    }
    NotesDialog(tr("Import from Gizmo"), onClose) {
        Txt(tr("In Gizmo, open the deck in your browser, tap the three dots, then Print, then Save as PDF."), color = colors.ink2, maxLines = 4)
        WideButton(if (busy) tr("Reading\u2026") else tr("Choose PDF or CSV"), { open.launch(arrayOf("application/pdf", "text/*", "application/csv", "application/vnd.ms-excel")) }, !busy)
        Txt(tr("Or paste cards"), style = NotesType.caption, color = colors.ink3)
        BasicTextField(
            pasted,
            Modifier.fillMaxWidth().semantics { contentDescription = tr("Cards") },
            textStyle = NotesType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.blue),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
            decorator = { input ->
                Box(Modifier.border(1.dp, colors.line, NotesShapes.button).heightIn(min = 72.dp).padding(12.dp)) {
                    if (pasted.text.isEmpty()) Txt(tr("One per line: front, comma, back"), color = colors.ink3)
                    input()
                }
            },
        )
        problem?.let { Txt(it, style = NotesType.caption, color = colors.ink2, maxLines = 3) }
        if (pasted.text.isNotBlank()) WideButton(tr("Look at the cards"), {
            problem = null
            take(FoundCards(tr("Imported cards"), cardsFromText(pasted.text.toString())))
        })
    }
}

/** Shows what was found, to leave out what is wrong, and adds the rest to a deck. */
@Composable
internal fun CheckCardsDialog(store: CardStore, found: FoundCards, onClose: () -> Unit, onDone: (String) -> Unit) = NotesDialog(tr("Check the cards"), onClose) {
    val study by store.study.collectAsState()
    val decks = study?.decks ?: return@NotesDialog
    var cards by remember { mutableStateOf(found.cards) }
    var deckId by remember { mutableStateOf(decks.find { it.name == found.name }?.id) }
    LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (found.unanswered.isNotEmpty()) item {
            Txt(tr("{0} without an answer in the file: left out, and listed at the end.", counted(found.unanswered.size, "card")), color = colors.ink2, maxLines = 3)
        }
        itemsIndexed(cards) { i, card ->
            Row(Modifier.fillMaxWidth().border(1.dp, colors.line, NotesShapes.control).padding(start = 14.dp, top = 2.dp, bottom = 12.dp)) {
                Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CardText(card.front, NotesType.bodyStrong)
                    CardText(card.back, NotesType.body)
                }
                IconButton(R.drawable.ic_x, tr("Leave this card out"), { cards = cards.filterIndexed { n, _ -> n != i } }, tint = colors.ink3, iconSize = 18.dp)
            }
        }
        if (found.unanswered.isNotEmpty()) item { Txt(tr("Without an answer"), style = NotesType.caption, color = colors.ink3) }
        items(found.unanswered) { Txt(it, color = colors.ink3, maxLines = 6) }
    }
    DeckPicker(decks, found.name, deckId) { deckId = it }
    WideButton(tr("Add {0}", counted(cards.size, "card")), {
        store.work {
            val deck = deckId ?: addDeck(found.name).id
            onDone(addNew(deck, cards).summary())
        }
        onClose()
    }, cards.isNotEmpty())
}

/** Adds the cards that are not in the deck yet, so that a deck can be imported again when it has grown. */
internal suspend fun CardStore.addNew(deckId: String, cards: List<NewCard>): Imported {
    val study = read()
    val there = study.cardsIn(deckId).map { it.front to it.back }.toHashSet()
    val new = cards.filter { there.add(it.front to it.back) }
    if (new.isNotEmpty()) addCards(deckId, new)
    return Imported(listOfNotNull(study.deck(deckId)?.name), new.size, 0, 0, 0, 0)
}
