package io.github.pwpp08.notes.pdf

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.PDFTextStripperByArea
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Size of a page as it is shown, in points. */
data class PageSize(val width: Int, val height: Int)

/** A PDF that was copied into the app and can be read. */
class ImportedPdf(val file: String, val name: String, val pages: List<PageSize>) {
    /**
     * Page units per point. The most common page gets the long side of an ordinary sheet, so pens
     * feel the same on an A4 page, a slide and a scan that claims to be a meter wide.
     */
    val scale: Float = SHEET_HEIGHT / pages.groupingBy { maxOf(it.width, it.height) }.eachCount().maxBy { it.value }.key.coerceAtLeast(1)
}

/** Why a PDF was not taken in, in words for the person. */
class PdfRefused(message: String) : Exception(message)

/** The PDF files in the app. Each is kept as it came, under a name of its own; what is written on it is ink like any other. */
class Pdfs(private val context: Context, private val folder: File, private val scope: CoroutineScope) {
    private val pictures = File(context.cacheDir, "pdf-first-pages")
    /** A picture of the page each PDF was left at, to show before the PDF itself has drawn anything. */
    private val stills = File(context.cacheDir, "pdf-pages")
    private var lastText: Pair<String, PdfText>? = null

    fun file(name: String) = File(folder, name)

    /** Copies the file in and reads its page sizes. Throws [PdfRefused] when it cannot be used. */
    suspend fun import(source: Uri): ImportedPdf = withContext(Dispatchers.IO) {
        folder.mkdirs()
        val file = file("${newId()}.pdf")
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw IOException("No content")
            var at = android.os.SystemClock.uptimeMillis()
            input.use { from -> file.outputStream().use { from.copyTo(it) } }
            Log.i("NotesTiming", "import copy ${file.length() shr 10} KB ${android.os.SystemClock.uptimeMillis() - at} ms")
            at = android.os.SystemClock.uptimeMillis()
            val sizes = openRenderer(file).use { pdf ->
                List(pdf.pageCount) { i -> pdf.openPage(i).use { PageSize(it.width, it.height) } }
            }
            Log.i("NotesTiming", "import sizes ${sizes.size} pages ${android.os.SystemClock.uptimeMillis() - at} ms")
            if (sizes.isEmpty()) throw PdfRefused(tr("That PDF has no pages."))
            val taken = ImportedPdf(file.name, nameOf(source), sizes)
            // Got ready while the person finds it in the list, so that it opens at once.
            scope.launch(Dispatchers.Main) { warm(file.name, 0) }
            taken
        } catch (e: Exception) {
            file.delete()
            when (e) {
                is PdfRefused -> throw e
                is SecurityException -> throw PdfRefused(tr("That PDF is locked with a password. Save a copy without one first."))
                is IOException, is IllegalStateException, is IllegalArgumentException -> {
                    Log.w("Pdfs", "Not imported", e)
                    throw PdfRefused(tr("That file could not be opened as a PDF."))
                }
                else -> throw e
            }
        }
    }

    private fun nameOf(source: Uri): String {
        val shown = if (source.scheme != "content") null else {
            context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }
        return (shown ?: source.lastPathSegment ?: "").substringAfterLast('/').replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "").trim().ifEmpty { "PDF" }
    }

    /**
     * The PDFs that were open last and are not on the screen, with their pictures, so that coming
     * back to one draws nothing anew. Only one view at a time has each. Main thread only.
     */
    private val idle = ArrayList<Pair<String, PdfPages>>()

    /** One that is kept open, or null. Whoever takes it gives it back with [keep]. */
    fun take(name: String): PdfPages? = idle.indexOfLast { it.first == name }.takeIf { it >= 0 }?.let { idle.removeAt(it).second }

    /** Takes back what is off the screen, with fewer of its pictures. */
    fun keep(name: String, pages: PdfPages) {
        if (!file(name).exists()) return pages.close()
        pages.rest()
        if (pages.seen >= 0) scope.launch { still(name, pages, pages.seen) }
        idle += name to pages
        while (idle.size > KEPT) idle.removeAt(0).second.close()
    }

    /** PDFs that [warm] is opening right now. Main thread only. */
    private val warming = HashMap<String, Job>()

    /** Waits for one that is being opened ahead, so that it is not opened and drawn twice. */
    suspend fun awaitWarm(name: String) {
        warming[name]?.join()
    }

    /** Opens a PDF before it is asked for and draws [page] of it, to be there at once. */
    suspend fun warm(name: String, page: Int) {
        if (name in warming || idle.any { it.first == name }) return
        val opening = Job()
        warming[name] = opening
        val pages = try {
            open(name)?.also {
                val screen = context.resources.displayMetrics
                it.warm(page, screen.widthPixels.toFloat(), screen.density)
                // Kept while it is still drawing, so that a view which asks now gets this one.
                keep(name, it)
            }
        } finally {
            warming -= name
            opening.complete()
        } ?: return
        still(name, pages, page.coerceIn(0, pages.pageCount - 1))
    }

    private fun stillsOf(name: String) = stills.listFiles { _, it -> it.startsWith("$name.") }.orEmpty()

    /** Writes the picture of [page] for the next time, unless it is there already. */
    private suspend fun still(name: String, pages: PdfPages, page: Int) {
        val kept = File(stills, "$name.$page")
        if (kept.exists()) return
        // Only once what is to be seen now has been drawn: Android draws one thing at a time.
        var waits = 0
        do delay(300) while (pages.busy && ++waits < 30)
        write(name, pages, page, kept)
    }

    private suspend fun write(name: String, pages: PdfPages, page: Int, kept: File) = withContext(Dispatchers.IO) {
        try {
            val picture = pages.part(page, Bounds(0f, 0f, 1f, 1f), STILL)
            stills.mkdirs()
            val aside = File(stills, "${newId()}.part")
            aside.outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }
            stillsOf(name).forEach { it.delete() }
            aside.renameTo(kept)
        } catch (e: Exception) {
            // It was closed meanwhile, or the tablet is full. The next time draws it as before.
            Log.w("Pdfs", "No picture kept of page $page", e)
        } catch (e: OutOfMemoryError) {
            Log.w("Pdfs", "No picture kept of page $page", e)
        }
    }

    /** Closes all that are kept off the screen. */
    private fun forget() {
        idle.forEach { it.second.close() }
        idle.clear()
    }

    init {
        context.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                // Out of sight, or Android is short of memory. All of it can be drawn again.
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) forget()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = forget()
        })
    }

    /** Null while the file is not on this tablet, for example because it is still being synced. */
    suspend fun open(name: String): PdfPages? = withContext(Dispatchers.IO) {
        Log.i("NotesTiming", "step renderer asked")
        file(name).takeIf { it.exists() }?.let {
            try {
                val at = android.os.SystemClock.uptimeMillis()
                PdfPages(openRenderer(it)).also { pages ->
                    stillsOf(name).firstOrNull()?.let { still ->
                        val page = still.name.substringAfterLast('.').toIntOrNull()
                        BitmapFactory.decodeFile(still.path)?.let { if (page != null) pages.stand(page, it) }
                    }
                    Log.i("NotesTiming", "renderer open ${android.os.SystemClock.uptimeMillis() - at} ms")
                }
            } catch (e: IOException) {
                Log.w("Pdfs", "Not readable (yet)", e)
                null
            }
        }
    }

    /** The words of a PDF. Reading them goes on when the document is closed, so it is done once. */
    fun text(name: String): PdfText = lastText?.takeIf { it.first == name }?.second
        ?: PdfText(context, file(name), File(context.cacheDir, "pdf-text/$name"), scope).also { lastText = name to it }

    /** The print on some pages as it reads, capitals and all, or null when there is none or it cannot be had. */
    suspend fun print(name: String, pages: IntRange): String? = withContext(Dispatchers.IO) {
        val file = file(name).takeIf { it.exists() } ?: return@withContext null
        try {
            PDFBoxResourceLoader.init(context)
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)).use { pdf ->
                pages.filter { it in 0 until pdf.numberOfPages }.mapNotNull { page ->
                    // Counted from 1 here.
                    val words = PDFTextStripper().apply { startPage = page + 1; endPage = page + 1 }.getText(pdf).trim()
                    if (words.isEmpty()) null else "Page ${page + 1}:\n$words"
                }.joinToString("\n\n").ifEmpty { null }
            }
        } catch (e: Exception) {
            Log.w("Pdfs", "The print could not be read", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w("Pdfs", "Too large to read the print", e)
            null
        }
    }

    /** The print in a part of a page, [area] in shares of it from 0 to 1, line by line. Null when there is none or it cannot be had. */
    suspend fun print(name: String, page: Int, area: Bounds): String? = withContext(Dispatchers.IO) {
        val file = file(name).takeIf { it.exists() } ?: return@withContext null
        try {
            PDFBoxResourceLoader.init(context)
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)).use { pdf ->
                if (page !in 0 until pdf.numberOfPages) return@withContext null
                val sheet = pdf.getPage(page)
                val box = sheet.cropBox
                val (wide, high) = if (sheet.rotation % 180 == 0) box.width to box.height else box.height to box.width
                PDFTextStripperByArea().run {
                    sortByPosition = true
                    addRegion("piece", RectF(area.left * wide, area.top * high, area.right * wide, area.bottom * high))
                    extractRegions(sheet)
                    getTextForRegion("piece").trim().ifEmpty { null }
                }
            }
        } catch (e: Exception) {
            Log.w("Pdfs", "The print could not be read", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w("Pdfs", "Too large to read the print", e)
            null
        }
    }

    /** The first page, small, for the cards on Home. */
    suspend fun picture(name: String): Bitmap? = withContext(Dispatchers.IO) {
        val kept = File(pictures, "$name.png")
        BitmapFactory.decodeFile(kept.path)?.let { return@withContext it }
        val file = file(name).takeIf { it.exists() } ?: return@withContext null
        try {
            val picture = render(file, 0, 560)
            pictures.mkdirs()
            // Written aside first, so a half-written picture is never read.
            val aside = File(pictures, "${newId()}.part")
            aside.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            aside.renameTo(kept)
            picture
        } catch (e: IOException) {
            Log.w("Pdfs", "No picture", e)
            null
        }
    }

    /** Kept in memory, because a card is drawn anew after every change to its document. */
    private val pages = LruCache<String, Bitmap>(3)

    /** One page, sharp enough to fill the screen. Null when it cannot be read. */
    suspend fun page(name: String, index: Int): Bitmap? = withContext(Dispatchers.IO) {
        pages["$name/$index"] ?: file(name).takeIf { it.exists() }?.let { file ->
            try {
                render(file, index, 1400).also { pages.put("$name/$index", it) }
            } catch (e: Exception) {
                Log.w("Pdfs", "No picture of page $index", e)
                null
            }
        }
    }

    private fun render(file: File, index: Int, width: Int): Bitmap = openRenderer(file).use { pdf ->
        pdf.openPage(index).use { page ->
            Bitmap.createBitmap(width, (width * page.height / page.width.coerceAtLeast(1)).coerceIn(1, 3 * width), Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    /** Writes a document as a PDF to [to]. Throws [PdfRefused] when that fails. */
    suspend fun export(doc: Doc, contents: InkStore.Contents, margins: Boolean, to: Uri) = withContext(Dispatchers.IO) {
        val source = doc.pdf?.let(::file)
        if (source?.exists() == false) throw PdfRefused(tr("This PDF is still on its way to this device."))
        // Finished here first, so that a failure never leaves half a file where it was to go.
        val done = File(context.cacheDir, "${newId()}.pdf")
        try {
            done.outputStream().buffered().use { PdfExport(context, File(folder.parentFile, "images")).write(contents, source, margins, Paper.Grid, it) }
            val out = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("Cannot write there")
            out.use { done.inputStream().use { from -> from.copyTo(it) } }
            Unit
        } catch (e: Exception) {
            Log.w("Pdfs", "Not exported", e)
            throw PdfRefused(tr("\u201C{0}\u201D could not be exported.", doc.name))
        } catch (e: OutOfMemoryError) {
            Log.w("Pdfs", "Not exported", e)
            throw PdfRefused(tr("\u201C{0}\u201D is too large to export on this device.", doc.name))
        } finally {
            done.delete()
        }
    }

    suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        file(name).delete()
        File(pictures, "$name.png").delete()
        stillsOf(name).forEach { it.delete() }
        File(context.cacheDir, "pdf-text/$name").delete()
        Unit
    }

    companion object {
        /** How many PDFs stay open off the screen: the tabs of a notebook, as a rule. */
        const val KEPT = 4

        /** How wide the picture of a page is that is kept for the next time. */
        private const val STILL = 1400
    }

    private fun openRenderer(file: File): PdfRenderer {
        val open = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            return PdfRenderer(open)
        } catch (e: Exception) {
            open.close()
            throw e
        }
    }
}
