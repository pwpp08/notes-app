package io.github.pwpp08.notes.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.awaitHere
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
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

/** Extra paper on both sides, in page units. */
enum class Margin(private val said: String, val width: Float) { None(english("None"), 0f), Narrow(english("Narrow"), 140f), Wide(english("Wide"), 300f); val label get() = tr(said) }

/** What was asked for in the [ExportDialog]. Without a [page] it is all of them. */
data class ExportWish(val doc: String, val format: Format, val margins: Boolean, val page: String?) : java.io.Serializable

/** [page] is the one on the screen, when there are others too. A phone can make pictures as well. */
@Composable
fun ExportDialog(doc: Doc, page: String?, onClose: () -> Unit, onExport: (ExportWish) -> Unit) = NotesDialog(if (LocalRoom.current.phone) tr("Export") else tr("Export as PDF"), onClose) {
    var margins by rememberSaveable { mutableStateOf(true) }
    var format by rememberSaveable { mutableStateOf(Format.PDF) }
    var one by rememberSaveable { mutableStateOf(true) }
    if (LocalRoom.current.phone) Choices(Format.entries, format, { format = it }) { Txt(it.name) }
    val picture = format != Format.PDF
    Txt(
        when {
            !doc.type.paged -> tr("Everything on the canvas goes on one page.")
            picture -> tr("Each page becomes a picture with your writing on it.")
            else -> tr("Your writing becomes part of the pages, so every PDF reader shows it.")
        },
        color = colors.ink2, maxLines = 3,
    )
    if (picture && page != null) Choices(listOf(true, false), one, { one = it }) { Txt(if (it) tr("This page") else tr("All pages")) }
    if (doc.type == DocType.Pdf) {
        Txt(tr("Margins"), style = NotesType.caption, color = colors.ink3)
        Choices(listOf(true, false), margins, { margins = it }) { Txt(if (it) tr("With margins") else tr("Without margins")) }
        if (!margins) Txt(tr("What is written in the margins is left out."), style = NotesType.caption, color = colors.ink3, maxLines = 2)
    }
    WideButton(tr("Choose where to save"), { onExport(ExportWish(doc.id, format, margins, page.takeIf { picture && one })) })
}
