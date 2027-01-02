package io.github.pwpp08.notes.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.awaitHere
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay

val LocalPdfs = staticCompositionLocalOf<Pdfs> { error("No PDF folder") }

/** The PDF a document is written on: open, on its way, or none. */
class PdfOf(val pages: PdfPages?, val missing: Boolean)

@Composable
fun pdfOf(doc: Doc): PdfOf {
    val pdfs = LocalPdfs.current
    val name = doc.pdf ?: return PdfOf(null, missing = false)
    val lease = remember(pdfs, name) { Lease(pdfs, name) }
    LaunchedEffect(lease) { lease.open() }
    return PdfOf(lease.pages, lease.missing)
}

/**
 * One view's hold on an open PDF. A PDF that is kept open is there in the very frame that asks, so
 * that the view never stands empty and the screen is not made twice.
 */
private class Lease(private val pdfs: Pdfs, private val name: String) : RememberObserver {
    var pages by mutableStateOf(pdfs.take(name))
        private set
    var missing by mutableStateOf(false)
        private set

    /** Opens it if none was kept, waiting for a file that is still on its way. */
    suspend fun open() {
        while (pages == null) {
            pdfs.awaitWarm(name)
            pages = pdfs.take(name) ?: pdfs.open(name)
            missing = pages == null
            if (missing) delay(2_000)
        }
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = giveBack()
    override fun onAbandoned() = giveBack()

    private fun giveBack() {
        pages?.let { pdfs.keep(name, it) }
        pages = null
    }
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

/** Extra paper on both sides, in page units. */
enum class Margin(private val said: String, val width: Float) { None(english("None"), 0f), Narrow(english("Narrow"), 140f), Wide(english("Wide"), 300f); val label get() = tr(said) }

/** What was asked for in the [ExportDialog]. Without a [page] or [pages] it is all of them. */
data class ExportWish(
    val doc: String,
    val format: Format,
    val margins: Boolean,
    val page: String?,
    val pages: List<String>? = null,
) : java.io.Serializable

/** [page] is the one on the screen, when there are others too. A phone can make pictures as well. */
@Composable
fun ExportDialog(doc: Doc, page: String?, ink: InkStore, onClose: () -> Unit, onExport: (ExportWish) -> Unit) = NotesDialog(tr("Export"), onClose) {
    var margins by rememberSaveable { mutableStateOf(true) }
    var format by rememberSaveable { mutableStateOf(Format.PDF) }
    var one by rememberSaveable { mutableStateOf(true) }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    val pageList by produceState(emptyList<Page>(), doc.id) {
        value = if (doc.type.paged) ink.open(doc.id).pages.sortedWith(compareBy({ it.position }, { it.id })) else emptyList()
    }
    var selected by remember(pageList, page) {
        mutableStateOf(
            when {
                page != null && pageList.any { it.id == page } -> setOf(page)
                pageList.isNotEmpty() -> setOf(pageList.first().id)
                else -> emptySet()
            },
        )
    }
    Choices(Format.entries, format, { format = it }) { Txt(it.name) }
    val picture = format == Format.PNG || format == Format.JPEG
    val text = format == Format.TXT || format == Format.MD
    Txt(
        when {
            format == Format.TXT -> tr("Saves typed text and recognized handwriting as a plain text file.")
            format == Format.MD -> tr("Saves typed text, tables, and recognized handwriting as Markdown.")
            !doc.type.paged -> tr("Everything on the canvas goes on one page.")
            picture -> tr("Each page becomes a picture with your writing on it.")
            else -> tr("Your writing becomes part of the pages, so every PDF reader shows it.")
        },
        color = colors.ink2, maxLines = 3,
    )
    if (picture && page != null) Choices(listOf(true, false), one, { one = it }) { Txt(if (it) tr("This page") else tr("All pages")) }
    val pickPdfPages = !picture && !text && doc.type.paged && pageList.size > 1
    if (pickPdfPages) {
        Txt(tr("Pages"), style = NotesType.caption, color = colors.ink3)
        Choices(listOf(false, true), selectedOnly, { selectedOnly = it }) { Txt(if (it) tr("Selected pages") else tr("All pages")) }
        if (selectedOnly) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt(tr("{0} of {1} pages selected", selected.size, pageList.size), style = NotesType.caption, color = colors.ink2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(
                        tr("All"),
                        Modifier.clip(NotesShapes.button).clickable(role = Role.Button) { selected = pageList.map { it.id }.toSet() }.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = NotesType.caption,
                        color = colors.ink2,
                    )
                    Txt(
                        tr("Clear"),
                        Modifier.clip(NotesShapes.button).clickable(role = Role.Button) { selected = emptySet() }.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = NotesType.caption,
                        color = colors.ink3,
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val perRow = 6
                for (row in pageList.withIndex().chunked(perRow)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((i, p) in row) {
                            val on = p.id in selected
                            Box(
                                Modifier.weight(1f).heightIn(min = 44.dp)
                                    .clip(NotesShapes.button)
                                    .background(if (on) colors.panel else colors.surface)
                                    .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
                                    .clickable(role = Role.Checkbox) {
                                        selected = if (on) selected - p.id else selected + p.id
                                    }
                                    .semantics { semanticsSelected = on },
                                contentAlignment = Alignment.Center,
                            ) {
                                Txt((i + 1).toString(), color = if (on) colors.ink else colors.ink2)
                            }
                        }
                        repeat(perRow - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    if (doc.type == DocType.Pdf && !text) {
        Txt(tr("Margins"), style = NotesType.caption, color = colors.ink3)
        Choices(listOf(true, false), margins, { margins = it }) { Txt(if (it) tr("With margins") else tr("Without margins")) }
        if (!margins) Txt(tr("What is written in the margins is left out."), style = NotesType.caption, color = colors.ink3, maxLines = 2)
    }
    val canExport = !(pickPdfPages && selectedOnly && selected.isEmpty())
    WideButton(
        tr("Choose where to save"),
        {
            val chosenPages = if (pickPdfPages && selectedOnly) pageList.filter { it.id in selected }.map { it.id } else null
            onExport(ExportWish(doc.id, format, margins, page.takeIf { picture && one }, chosenPages))
        },
        enabled = canExport,
    )
}
