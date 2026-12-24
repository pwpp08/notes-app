package io.github.pwpp08.notes.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.awaitHere
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val LocalPdfs = staticCompositionLocalOf<Pdfs> { error("No PDF folder") }

/** The PDF a document is written on: open, on its way, or none. */
class PdfOf(val pages: PdfPages?, val missing: Boolean)

@Composable
fun pdfOf(doc: Doc): PdfOf {
    val pdfs = LocalPdfs.current
    val name = doc.pdf ?: return PdfOf(null, missing = false)
    val state by produceState(PdfOf(null, missing = false), name) {
        var open = pdfs.open(name)
        while (open == null) {
            value = PdfOf(null, missing = true)
            delay(2_000)
            open = pdfs.open(name)
        }
        value = PdfOf(open, missing = false)
        awaitDispose { open.close() }
    }
    return state
}

/** The first page on a card, or plain paper until it is there. */
@Composable
fun FirstPage(name: String?, modifier: Modifier = Modifier) {
    val pdfs = LocalPdfs.current
    val picture by produceState<Bitmap?>(null, name) {
        value = name?.let {
            pdfs.picture(it) ?: run {
                pdfs.file(it).awaitHere()
                pdfs.picture(it)
            }
        }
    }
    val night = colors.paper.luminance() < 0.5f
    Box(modifier.background(colors.paper)) {
        picture?.let {
            Image(
                it.asImageBitmap(), null, Modifier.fillMaxWidth(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth,
                colorFilter = if (night) nightColors else null,
            )
        }
    }
}

private val nightColors = ColorFilter.colorMatrix(ColorMatrix(PdfPages.NIGHT))

/** Finds words in the PDF and steps from one to the next. */
@Composable
fun PdfSearchBar(text: PdfText, editor: PageEditor, view: PageView, modifier: Modifier, onClose: () -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    var finds by remember { mutableStateOf<List<List<Bounds>>>(emptyList()) }
    var at by remember { mutableIntStateOf(-1) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        text.start()
        focus.requestFocus()
    }
    var sought by remember { mutableStateOf("") }
    LaunchedEffect(words, text.read, text.state, editor.leaves) {
        delay(200)
        val byPage = withContext(Dispatchers.Default) { text.search(words) }.groupBy { it.pdfPage }
        // In the order of the document, whose pages may have been moved, copied or left out.
        finds = editor.leaves.flatMap { leaf ->
            byPage[leaf.page.pdfPage].orEmpty().map { find ->
                val on = leaf.printed
                find.boxes.map {
                    Bounds(on.left + it.left * leaf.width, on.top + it.top * leaf.height, on.left + it.right * leaf.width, on.top + it.bottom * leaf.height)
                }
            }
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
        finds.getOrNull(at)?.reduceOrNull(Bounds::plus)?.let { view.reveal(it) }
    }
    DisposableEffect(view) {
        onDispose { view.finds = emptyList() }
    }
    fun step(by: Int) {
        if (finds.isNotEmpty()) at = (at + by).mod(finds.size)
    }
    Row(
        modifier.tray().width(440.dp).height(48.dp).clip(NotesShapes.control).background(colors.surface)
            .stopTaps(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_text_search, tint = colors.ink3, modifier = Modifier.padding(start = 12.dp, end = 10.dp))
        BasicTextField(
            value = words,
            onValueChange = { words = it },
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Search in this PDF" },
            singleLine = true,
            textStyle = NotesType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.blue),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { step(1) }),
            decorationBox = { input ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (words.isEmpty()) Txt("Search in this PDF", color = colors.ink3)
                    input()
                }
            },
        )
        val total = editor.leaves.count { it.page.pdfPage != null }
        Txt(
            when {
                text.state == PdfText.State.Failed && finds.isEmpty() -> "Cannot be read"
                finds.isNotEmpty() -> "${at + 1} of ${finds.size}"
                text.state == PdfText.State.Reading -> "Reading ${text.read} of $total"
                words.isNotBlank() -> "Not found"
                else -> ""
            },
            Modifier.padding(horizontal = 8.dp), NotesType.caption, colors.ink3,
        )
        IconButton(R.drawable.ic_chevron_up, "Previous", { step(-1) })
        IconButton(R.drawable.ic_chevron_down, "Next", { step(1) })
        IconButton(R.drawable.ic_x, "Close search", onClose)
    }
}

/** Extra paper on both sides, in page units. */
enum class Margin(val label: String, val width: Float) { None("None", 0f), Narrow("Narrow", 140f), Wide("Wide", 300f) }

@Composable
fun ExportDialog(doc: Doc, onClose: () -> Unit, onExport: (margins: Boolean) -> Unit) = NotesDialog("Export as PDF", onClose) {
    var margins by rememberSaveable { mutableStateOf(true) }
    Txt("Your writing becomes part of the pages, so every PDF reader shows it.", color = colors.ink2, maxLines = 3)
    if (doc.type == DocType.Pdf) {
        Txt("Margins", style = NotesType.caption, color = colors.ink3)
        Choices(listOf(true, false), margins, { margins = it }) { Txt(if (it) "With margins" else "Without margins") }
        if (!margins) Txt("What is written in the margins is left out.", style = NotesType.caption, color = colors.ink3, maxLines = 2)
    }
    WideButton("Choose where to save", { onExport(margins) })
}
