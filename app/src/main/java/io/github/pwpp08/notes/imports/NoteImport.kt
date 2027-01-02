package io.github.pwpp08.notes.imports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StoredImage
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.ImportedPdf
import io.github.pwpp08.notes.pdf.PdfRefused
import io.github.pwpp08.notes.style.CoverColor
import io.github.pwpp08.notes.style.CoverDesign
import io.github.pwpp08.notes.style.CoverLayout
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.SHEET_WIDTH
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** The document made of a note from another app, and how many things on it had to stay behind. */
class BroughtIn(val doc: Doc, val leftOut: Int)

/** The apps whose own files can be read, with what their files are called in messages. */
internal enum class NoteApp(private val said: String) {
    Samsung(english("Samsung note")), Goodnotes(english("Goodnotes file")), Notability(english("Notability note")), OneNote(english("OneNote section"));
    val file get() = tr(said)
}

/** Turns a [file] of another [app] into a document with real ink. Throws [ImportProblem] when it cannot be read. */
internal suspend fun LibraryStore.importNote(context: Context, file: File, app: NoteApp, name: String, spaceId: String, folderId: String?): BroughtIn =
    withContext(Dispatchers.IO) {
        val work = File(context.cacheDir, "import-${newId()}").apply { mkdirs() }
        suspend fun add(note: OtherNote, open: (String) -> InputStream?) = NoteImport(context, this@importNote, open, work).add(note, name, spaceId, folderId)
        try {
            if (app == NoteApp.OneNote) readOneNote(file).let { add(it.note, it.open) } else ZipFile(file).use { zip ->
                val open = { inside: String -> zip.getEntry(inside)?.let(zip::getInputStream) }
                val note = when (app) {
                    NoteApp.Goodnotes -> readGoodnotes(zip)
                    NoteApp.Notability -> readNotability(zip) { pdf -> pdfSizes(File(work, "sizes.pdf").also { to -> open(pdf)?.use { i -> to.outputStream().use { i.copyTo(it) } } }) }
                    else -> readSamsung(file)
                }
                add(note, open)
            }
        } catch (e: IOException) {
            Log.w("Import", "Not imported", e)
            throw ImportProblem(tr("That {0} could not be read. It may be damaged, or the device may be full.", app.file), e)
        } catch (e: OutOfMemoryError) {
            Log.w("Import", "Too large", e)
            throw ImportProblem(tr("This {0} is too large to import.", app.file), e)
        } finally {
            work.deleteRecursively()
        }
    }

/** Nothing when it is not a PDF that Android can open. */
private fun pdfSizes(file: File): List<Pair<Float, Float>> = try {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { from ->
        PdfRenderer(from).use { pdf -> List(pdf.pageCount) { i -> pdf.openPage(i).use { it.width.toFloat() to it.height.toFloat() } } }
    }
} catch (e: IOException) {
    Log.w("Import", "The PDF inside has no sizes", e)
    emptyList()
} catch (e: SecurityException) {
    Log.w("Import", "The PDF inside is locked", e)
    emptyList()
}

private class NoteImport(private val context: Context, private val store: LibraryStore, private val open: (String) -> InputStream?, private val work: File) {
    private val images = ImageFiles(context)
    private val kept = ArrayList<StoredImage>()
    private var leftOut = 0
    private val now = System.currentTimeMillis()

    private val pages = ArrayList<Page>()
    private val strokes = ArrayList<StrokeRow>()
    private val items = ArrayList<PlacedItem>()

    suspend fun add(note: OtherNote, name: String, spaceId: String, folderId: String?): BroughtIn {
        leftOut = note.leftOut
        var pdf: ImportedPdf? = null
        try {
            // A document here can have the pages of one PDF. Those of a second one come in as pictures.
            val main = note.pages.flatMap { it.prints }.groupingBy { it.file }.eachCount().maxByOrNull { it.value }?.key
            pdf = main?.let { bring(it) }?.let {
                try {
                    store.pdfs.import(Uri.fromFile(it))
                } catch (e: PdfRefused) {
                    Log.w("Import", "The PDF inside was refused", e)
                    leftOut++
                    null
                }
            }
            val last = pdf?.pages?.lastIndex ?: -1
            val called = note.title.ifEmpty { name }.take(200).replace('\n', ' ')
            val doc = Doc(
                newId(), spaceId, folderId, called,
                if (pdf == null) DocType.Notebook else DocType.Pdf, createdAt = now, pdf = pdf?.file, cover = coverFor(called),
            )
            // Some apps keep an empty page at the end, ready to write on.
            for (page in note.pages.dropLastWhile { it.isEmpty }.ifEmpty { note.pages.take(1) }) {
                fun printed(p: OtherPrint) = pdf != null && p.file == main && p.page in 0..last
                val others = page.prints.filter { !printed(it) && it.file != main }
                for (sheet in page.sheets(::printed)) {
                    val scale = scaleOf(sheet)
                    val made = pageOf(doc, sheet, scale)
                    pages += made
                    for (o in others) if (o.at.top >= sheet.area.top && o.at.top < sheet.area.bottom) otherPdf(made, sheet, scale, o)
                    for (p in sheet.pictures) picture(made, sheet, scale, p)
                    for (t in sheet.texts) boxed(made, sheet, scale, t)
                    for (s in sheet.strokes) stroke(made, sheet, scale, s)
                }
            }
            note.body?.let { typed(doc, it) }
            if (pages.isEmpty()) pages += Page(newId(), doc.id, 0, now)
            store.addWhole(doc, pages, strokes, items)
            return BroughtIn(doc, leftOut)
        } catch (e: Throwable) {
            // Nothing points at these files, so nobody would ever delete them.
            for (image in kept) File(ImageFiles.folder(context), image.name).delete()
            pdf?.let { store.pdfs.delete(it.file) }
            throw e
        } finally {
            // Only needed to draw their pages.
            for (other in others.values) if (other != null) store.pdfs.delete(other.file)
        }
    }

    private fun bring(name: String): File? {
        val from = open(name) ?: return null.also { leftOut++ }
        return File(work, newId()).also { to -> from.use { i -> to.outputStream().use { i.copyTo(it) } } }
    }

    /** Page units here for one of the other app's. Pages of a PDF get the size they have when it is imported by itself. */
    private fun scaleOf(sheet: OtherSheet): Float {
        val (w, h) = sheet.area.run { width.toFloat() to height.toFloat() }
        return if (sheet.print != null) SHEET_HEIGHT / maxOf(w, h) else (if (w > h) SHEET_HEIGHT else SHEET_WIDTH) / w
    }

    private fun pageOf(doc: Doc, sheet: OtherSheet, scale: Float): Page {
        val paper = when (sheet.paper) {
            OtherPaper.Lines -> Paper.Lines
            OtherPaper.Grid -> Paper.Grid
            OtherPaper.Dots -> Paper.Dots
            null -> Paper.Blank
        }
        val area = sheet.area
        // Notes beside the PDF go on the margins.
        val beside = if (sheet.print == null) 0.0 else sheet.strokes.maxOfOrNull { maxOf(area.left - it.x.min(), it.x.max() - area.right) } ?: 0.0
        return Page(
            newId(), doc.id, pages.size, now, paper = paper,
            width = area.width.toFloat() * scale, height = area.height.toFloat() * scale,
            margin = (beside.toFloat() * scale).takeIf { it > 4 }?.plus(12), pdfPage = sheet.print?.page,
        )
    }

    private fun stroke(page: Page, sheet: OtherSheet, scale: Float, s: OtherStroke) {
        val batch = MutableStrokeInputBatch()
        var (lastX, lastY) = Float.NaN to Float.NaN
        var lastTime = 0L
        for (i in s.x.indices) {
            val x = (s.x[i] - sheet.area.left.toFloat()) * scale
            val y = (s.y[i] - sheet.area.top.toFloat()) * scale
            // Ink takes no point twice and no time that goes back.
            val time = maxOf(lastTime, s.time[i] - s.time[0])
            if (x == lastX && y == lastY && time == lastTime) continue
            if (s.pressure == null) batch.add(InputToolType.STYLUS, x, y, time)
            else batch.add(InputToolType.STYLUS, x, y, time, pressure = s.pressure[i].coerceIn(0f, 1f))
            lastX = x
            lastY = y
            lastTime = time
        }
        val color = if (!s.marker && isPlainInk(s.color, sheet.dark)) StrokeRow.AUTO else s.color
        strokes += StrokeRow(
            newId(), page.id, strokes.size + 1L, if (s.marker) StrokeKind.Highlighter else StrokeKind.Pen, color, (s.size * scale).coerceIn(0.5f, 200f),
            Affine(), ByteArrayOutputStream().also { batch.encode(it) }.toByteArray(), now,
        )
    }

    private fun place(page: Page, sheet: OtherSheet, scale: Float, at: Box, turn: Float, image: StoredImage) {
        kept += image
        items += PlacedItem(
            newId(), page.id, items.size + 1L, ItemKind.Image,
            x = (at.left - sheet.area.left).toFloat() * scale, y = (at.top - sheet.area.top).toFloat() * scale,
            width = at.width.toFloat() * scale, height = at.height.toFloat() * scale,
            turn = Math.toRadians(turn.toDouble()).toFloat(), image = image.name, createdAt = now,
        )
    }

    private suspend fun picture(page: Page, sheet: OtherSheet, scale: Float, p: OtherPicture) {
        val file = bring(p.file) ?: return
        val image = if (p.crop == null) images.add(file) else cut(file, p.crop)
        if (image == null || p.at.width <= 0 || p.at.height <= 0) leftOut++ else place(page, sheet, scale, p.at, p.turn, image)
    }

    private suspend fun cut(file: File, crop: Box): StoredImage? {
        val whole = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
        } catch (e: IOException) {
            Log.w("Import", "A picture could not be read", e)
            return null
        }
        val left = crop.left.toInt().coerceIn(0, whole.width - 1)
        val top = crop.top.toInt().coerceIn(0, whole.height - 1)
        val part = Bitmap.createBitmap(whole, left, top, crop.width.toInt().coerceIn(1, whole.width - left), crop.height.toInt().coerceIn(1, whole.height - top))
        return images.add(part)
    }

    private val others = HashMap<String, ImportedPdf?>()

    /** Draws a page of a second PDF as a picture. */
    private suspend fun otherPdf(page: Page, sheet: OtherSheet, scale: Float, print: OtherPrint) {
        val pdf = others.getOrPut(print.file) {
            try {
                bring(print.file)?.let { store.pdfs.import(Uri.fromFile(it)) }
            } catch (e: PdfRefused) {
                Log.w("Import", "A PDF inside was refused", e)
                null
            }
        }
        val drawn = pdf?.let { store.pdfs.page(it.file, print.page) }
        if (drawn == null) leftOut++ else place(page, sheet, scale, print.at, 0f, images.add(drawn))
    }

    // Pages have no typed text of their own yet, so it becomes a picture under the ink.

    private fun layout(text: String, size: Float, width: Float) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).run {
        textSize = size * SHARP
        color = 0xFF252525.toInt()
        StaticLayout.Builder.obtain(text, 0, text.length, this, (width * SHARP).toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.15f).setIncludePad(false).build()
    }

    /** The lines from [first] up to [end] on white, so that they can be read in the dark theme too. */
    private fun drawn(layout: StaticLayout, first: Int, end: Int): Bitmap {
        val top = layout.getLineTop(first)
        val bitmap = createBitmap(layout.width, (layout.getLineTop(end) - top).coerceAtLeast(1))
        bitmap.eraseColor(Color.WHITE)
        Canvas(bitmap).withTranslation(0f, -top.toFloat()) { layout.draw(this) }
        return bitmap
    }

    private suspend fun boxed(page: Page, sheet: OtherSheet, scale: Float, t: OtherText) {
        if (t.at.width < 1) return
        val size = (t.size ?: TEXT_OF_WIDTH) * SHEET_WIDTH
        val layout = layout(t.text, size, t.at.width.toFloat() * scale)
        val end = fitting(layout, 0, MOST_PIXELS)
        if (end < layout.lineCount) leftOut++
        val high = layout.getLineTop(end) / SHARP / scale
        place(page, sheet, scale, t.at.copy(bottom = t.at.top + high), t.turn, images.add(drawn(layout, 0, end)))
    }

    /** The line after the last one that fits into [room] pixels. Always at least one line. */
    private fun fitting(layout: StaticLayout, first: Int, room: Int): Int {
        var end = first + 1
        while (end < layout.lineCount && layout.getLineTop(end + 1) - layout.getLineTop(first) <= room) end++
        return end
    }

    /** Text typed straight onto the note, which runs from page to page. */
    private suspend fun typed(doc: Doc, body: OtherText) {
        val size = (body.size ?: TEXT_OF_WIDTH) * SHEET_WIDTH
        val edge = 0.045f * SHEET_WIDTH
        // It would cover the pages of a PDF.
        val plain = pages.filter { it.pdfPage == null }
        val layout = layout(body.text.trimEnd(), size, SHEET_WIDTH - 2 * edge)
        var line = 0
        var index = 0
        while (line < layout.lineCount) {
            // Text on a note without an end can need more room than its ink did.
            val page = plain.getOrNull(index) ?: Page(newId(), doc.id, pages.size, now, paper = Paper.Blank).also { pages += it }
            var y = edge
            val bottom = (page.height ?: SHEET_HEIGHT) - edge
            do {
                val end = fitting(layout, line, minOf(((bottom - y) * SHARP).toInt(), MOST_PIXELS))
                val picture = images.add(drawn(layout, line, end)).also { kept += it }
                val high = (layout.getLineTop(end) - layout.getLineTop(line)) / SHARP
                items += PlacedItem(
                    newId(), page.id, items.size + 1L, ItemKind.Image, edge, y, SHEET_WIDTH - 2 * edge, high,
                    image = picture.name, createdAt = now,
                )
                y += high
                line = end
            } while (line < layout.lineCount && bottom - y > 2 * size)
            index++
        }
    }

    private companion object {
        /** Pixels for each page unit in a picture of text. */
        const val SHARP = 2.5f

        /** Pictures are kept at 4096 pixels at most. */
        const val MOST_PIXELS = 4000
    }
}

/** How large text is that nobody chose a size for, on a page as wide as 1. */
internal const val TEXT_OF_WIDTH = 0.034f

/**
 * The cover an imported note is given, as the files of other apps do not hold theirs. The color
 * goes by the name, so that a batch is not all alike and the same note gets the same one again.
 */
private fun coverFor(name: String) = CoverDesign(CoverColor.entries[name.hashCode().mod(CoverColor.entries.size)], CoverLayout.Band).encode()
