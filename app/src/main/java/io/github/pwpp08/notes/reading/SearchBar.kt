package io.github.pwpp08.notes.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.pdf.PdfText
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.inSentence
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Null where handwriting is not read, as in some tests. */
val LocalReadings = staticCompositionLocalOf<Readings?> { null }

/** Goes up whenever the text of a document has changed; of any document when [docId] is null. */
@Composable
fun Readings?.changes(docId: String? = null): Int {
    var count by remember(this, docId) { mutableIntStateOf(0) }
    LaunchedEffect(this, docId) { this@changes?.settled?.collect { if (docId == null || it == docId) count++ } }
    return count
}

/** Why handwriting in [language] cannot be found yet, or null when it can. */
@Composable
fun Readings?.hurdle(language: Language): String? {
    val all by (this ?: return null).languages.collectAsState()
    return when (all[language]) {
        Getting.Underway -> tr("Downloading {0}\u2026", language.label)
        Getting.Failed -> tr("{0} needs internet once", language.label)
        else -> null
    }
}

/** Finds words in handwriting and in the print of a PDF, and steps from one to the next. */
@Composable
fun PageSearchBar(doc: Doc, print: PdfText?, editor: PageEditor, view: PageView, modifier: Modifier, onClose: () -> Unit) {
    val readings = LocalReadings.current
    var words by rememberSaveable { mutableStateOf("") }
    var finds by remember { mutableStateOf<List<List<Bounds>>>(emptyList()) }
    var at by remember { mutableIntStateOf(-1) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        print?.start()
        // What is still to be read, or a language that could not be fetched before.
        readings?.look(doc.id)
        focus.requestFocus()
    }
    var sought by remember { mutableStateOf("") }
    val changes = readings.changes(doc.id)
    LaunchedEffect(words, print?.read, print?.state, editor.leaves, changes) {
        delay(200)
        val printed = if (print == null) emptyMap() else withContext(Dispatchers.Default) { print.search(words) }.groupBy { it.pdfPage }
        val written = readings?.search(words, doc.id).orEmpty().groupBy { it.pageId }
        // In the order of the document, whose pages may have been moved, copied or left out.
        finds = editor.leaves.flatMap { leaf ->
            val on = leaf.printed
            val inPrint = printed[leaf.page.pdfPage].orEmpty().map { find ->
                find.boxes.map {
                    Bounds(on.left + it.left * leaf.width, on.top + it.top * leaf.height, on.left + it.right * leaf.width, on.top + it.bottom * leaf.height)
                }
            }
            val inInk = written[leaf.page.id].orEmpty().map { find ->
                find.boxes.map { Bounds(it.left + leaf.left, it.top + leaf.top, it.right + leaf.left, it.bottom + leaf.top) }
            }
            // Print and ink each come in reading order; only a page with both has to be mixed.
            if (inPrint.isEmpty() || inInk.isEmpty()) inPrint + inInk else (inPrint + inInk).sortedBy { it[0].top }
        }
        if (words != sought || at !in finds.indices) {
            // Start from the page being read rather than from the front of the book.
            val top = view.viewport.toPageY(0f)
            at = if (finds.isEmpty()) -1 else finds.indexOfFirst { find -> find.any { it.top >= top } }.coerceAtLeast(0)
            if (at >= 0) sought = words
        }
    }
    LaunchedEffect(finds, at) {
        view.finds = finds
        view.currentFind = at
        finds.getOrNull(at)?.reduceOrNull(Bounds::plus)?.let {
            view.reveal(it)
            editor.uncover(it, kept = false)
        }
    }
    DisposableEffect(view) {
        onDispose { view.finds = emptyList() }
    }
    fun step(by: Int) {
        if (finds.isNotEmpty()) at = (at + by).mod(finds.size)
    }
    val hurdle = readings.hurdle(Language.of(doc.language) ?: Language.default)
    val hint = if (doc.type == DocType.Pdf) tr("Search in this PDF") else tr("Search in this {0}", doc.type.label.inSentence())
    Row(
        modifier.padding(horizontal = if (LocalRoom.current.phone) 8.dp else 0.dp).tray().width(480.dp).height(48.dp).clip(NotesShapes.control).background(colors.surface)
            .stopTaps(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_text_search, tint = colors.ink3, modifier = Modifier.padding(start = 12.dp, end = 10.dp))
        BasicTextField(
            value = words,
            onValueChange = { words = it },
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
            singleLine = true,
            textStyle = NotesType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.blue),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { step(1) }),
            decorationBox = { input ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (words.isEmpty()) Txt(hint, color = colors.ink3)
                    input()
                }
            },
        )
        val total = editor.leaves.count { it.page.pdfPage != null }
        Txt(
            when {
                print?.state == PdfText.State.Failed && finds.isEmpty() -> tr("Cannot be read")
                finds.isNotEmpty() -> tr("{0} of {1}", at + 1, finds.size)
                print?.state == PdfText.State.Reading -> tr("Reading {0} of {1}", print.read, total)
                hurdle != null -> hurdle
                words.isNotBlank() -> tr("Not found")
                else -> ""
            },
            Modifier.padding(horizontal = 8.dp), NotesType.caption, colors.ink3,
        )
        IconButton(R.drawable.ic_chevron_up, tr("Previous"), { step(-1) })
        IconButton(R.drawable.ic_chevron_down, tr("Next"), { step(1) })
        IconButton(R.drawable.ic_x, tr("Close search"), onClose)
    }
}
