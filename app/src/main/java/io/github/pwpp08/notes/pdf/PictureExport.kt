package io.github.pwpp08.notes.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Faces
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.pictureOf
import io.github.pwpp08.notes.ui.page.turned
import io.github.pwpp08.notes.ui.theme.LightNotesColors
import io.github.pwpp08.notes.voice.Voice
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import kotlin.math.roundToInt

/** What a document can be exported as. */
enum class Format(val mime: String, val ending: String) {
    PDF("application/pdf", "pdf"),
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg"),
    TXT("text/plain", "txt"),
    MD("text/markdown", "md"),
}

/** Pixels on the long side of an exported picture. */
private const val EXPORT_MOST = 4096f

/** Turns pages into picture files, and a canvas, which has no pages, into one picture or a PDF of it. */
class PictureExport(private val context: Context, private val library: Library, private val ink: InkStore, private val tools: Tools, private val pdfs: Pdfs, private val voice: Voice) {
    /** Writes one page, or all there is on a canvas, to the file at [to]. */
    suspend fun one(doc: Doc, page: String?, format: Format, margins: Boolean, to: Uri) = write(doc, page, format, margins) { _, _ -> to }

    /** Writes a file for every page into [folder]. */
    suspend fun all(doc: Doc, format: Format, margins: Boolean, folder: Uri) {
        val into = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        write(doc, null, format, margins) { i, count ->
            val number = "${i + 1}".padStart("$count".length, '0')
            DocumentsContract.createDocument(context.contentResolver, into, format.mime, "${fileName(doc.name)} $number.${format.ending}")
                ?: throw IOException("Cannot make a file there")
        }
    }

    private suspend fun write(doc: Doc, only: String?, format: Format, margins: Boolean, file: (Int, Int) -> Uri) = withContext(Dispatchers.Default) {
        var pdf: PdfPages? = null
        try {
            val contents = ink.open(doc.id)
            val editor = PageEditor(contents.pages, contents.strokes, contents.items, Color.BLACK) { error("Only looked at") }
            val faces = Faces(context, { library }, ink, tools, LightNotesColors, pdfs, voice)
            withContext(Dispatchers.Main) { editor.refresh(contents.items.mapNotNull { it.shown }.distinct().associateWith { faces.load(it) }) }
            pdf = doc.pdf?.let { pdfs.open(it) ?: throw PdfRefused(tr("This PDF is still on its way to this device.")) }
            val leaves = editor.leaves.filter { only == null || it.page.id == only }.ifEmpty { editor.leaves.take(1) }
            for ((i, leaf) in leaves.withIndex()) {
                val area = if (!doc.type.paged) editor.everything() else if (margins) leaf.bounds else leaf.printed
                val picture = pictureOf(context, editor, doc.type, area, EXPORT_MOST, pdf, listOf(leaf))
                val to = file(i, leaves.size)
                withContext(Dispatchers.IO) {
                    (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("Cannot write there")).use { picture.save(format, it) }
                }
                picture.recycle()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PdfRefused) {
            throw e
        } catch (e: Exception) {
            Log.w("PictureExport", "Not exported", e)
            throw PdfRefused(tr("\u201C{0}\u201D could not be exported.", doc.name))
        } catch (e: OutOfMemoryError) {
            Log.w("PictureExport", "Not exported", e)
            throw PdfRefused(tr("\u201C{0}\u201D is too large to export on this device.", doc.name))
        } finally {
            pdf?.close()
        }
    }

    private fun Bitmap.save(format: Format, to: OutputStream) {
        when (format) {
            Format.PNG -> check(compress(Bitmap.CompressFormat.PNG, 100, to))
            Format.JPEG -> check(compress(Bitmap.CompressFormat.JPEG, 92, to))
            Format.PDF -> {
                // The long side comes out as on A4.
                val share = 842f / maxOf(width, height)
                val size = Rect(0, 0, (width * share).roundToInt().coerceAtLeast(1), (height * share).roundToInt().coerceAtLeast(1))
                val pdf = PdfDocument()
                try {
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(size.width(), size.height(), 1).create())
                    page.canvas.drawBitmap(this, null, size, null)
                    pdf.finishPage(page)
                    pdf.writeTo(to)
                } finally {
                    pdf.close()
                }
            }
            Format.TXT, Format.MD -> error("Text formats are exported with exportNoteText")
        }
    }
}

/** All that is on a canvas and a little around it. */
private fun PageEditor.everything(): Bounds =
    (marks.mapNotNull { it.reach } + items.map { boundsOf(it).turned(it.turn) }).reduceOrNull(Bounds::plus)?.grown(40f) ?: Bounds(0f, 0f, 800f, 600f)

/** A document's name without what file names cannot have. */
internal fun fileName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { tr("Notes") }
