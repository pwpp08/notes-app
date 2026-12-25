package io.github.pwpp08.notes.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.ai.webp
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.Readings
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.SHEET_WIDTH
import io.github.pwpp08.notes.ui.page.pictureOf
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A sheet that was photographed: the [photo], small enough to send, and the ink that was on it. */
class Sheet(val photo: Bitmap, val traced: TracedPage) {
    /** What it says, once somebody asked. */
    var texts: List<PaperLine>? = null
}

/** What becomes of a scan. [title] is the first thing written on it, when it was read. */
class Scan(val pages: List<TracedPage>, val title: String?)

/** Turns a photo into ink. Null when it cannot be opened. */
suspend fun sheetOf(context: Context, from: Uri): Sheet? = withContext(Dispatchers.Default) {
    val bitmap = try {
        // Upright, as the photo says, and no larger than it is traced.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { d, info, _ ->
            val by = minOf(1f, TRACED_SIDE.toFloat() / maxOf(info.size.width, info.size.height))
            d.setTargetSize((info.size.width * by).roundToInt().coerceAtLeast(1), (info.size.height * by).roundToInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (e: IOException) {
        Log.w("Scan", "A photo could not be read", e)
        return@withContext null
    } catch (e: SecurityException) {
        Log.w("Scan", "A photo may not be read", e)
        return@withContext null
    }
    // Nothing to see on a picture this small.
    if (minOf(bitmap.width, bitmap.height) < 50) return@withContext null
    val pixels = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
    val across = if (bitmap.width > bitmap.height) SHEET_HEIGHT else SHEET_WIDTH
    Sheet(bitmap, trace(Photo(bitmap.width, bitmap.height, pixels), across).inOrder())
}

/** Reads a sheet: online when [online], else on the device, which is worse at it. Throws [TutorProblem]. */
suspend fun Sheet.read(tutor: Tutor, readings: Readings?, language: Language, online: Boolean): List<PaperLine> = texts ?: run {
    if (online) withContext(Dispatchers.Default) { traced.inkOf(tutor.readPaper(photo.webp())) }
    else {
        val lines = traced.writing()
        val read = readings?.read(lines, language).orEmpty()
        if (lines.isNotEmpty() && read.isEmpty()) throw TutorProblem(tr("{0} is still being downloaded, about 20 MB. Try again in a minute, or sign in.", language.label))
        lines.zip(read).mapNotNull { (line, text) -> text?.let { PaperLine(it, line) } }
    }
}.also { texts = it }

/** The rows of a traced page, as if somebody had drawn it here. */
internal fun TracedPage.rows(pageId: String, now: Long): List<StrokeRow> = lines.mapIndexed { i, line ->
    val batch = MutableStrokeInputBatch()
    var time = 0f
    var last = -1L
    val p = line.points
    for (k in p.indices step 2) {
        if (k > 0) hypot(p[k] - p[k - 2], p[k + 1] - p[k - 1]).let { if (it == 0f) null else time += it * PACE } ?: continue
        val at = maxOf(last + 1, time.toLong())
        last = at
        // Of no known tool: this tells it apart from what the person wrote, when their handwriting is learned.
        val pressure = line.pressure?.get(k / 2)
        if (pressure == null) batch.add(InputToolType.UNKNOWN, p[k], p[k + 1], at)
        else batch.add(InputToolType.UNKNOWN, p[k], p[k + 1], at, pressure = pressure.coerceIn(0f, 1f))
    }
    StrokeRow(
        newId(), pageId, i + 1L, if (line.marker) StrokeKind.Highlighter else StrokeKind.Pen,
        line.color ?: StrokeRow.AUTO, line.width.coerceIn(0.8f, 80f), Affine(),
        ByteArrayOutputStream().also { batch.encode(it) }.toByteArray(), now,
    )
}

/** Milliseconds for each page unit, about as fast as people write. */
private const val PACE = 4f

private fun TracedPage.page(docId: String, position: Int, now: Long) =
    Page(newId(), docId, position, now, paper = paper, width = width, height = height)

/** How the page is going to look. */
suspend fun TracedPage.picture(context: Context, most: Float): Bitmap {
    val editor = withContext(Dispatchers.Default) {
        val page = page("scan", 0, 0)
        PageEditor(listOf(page), rows(page.id, 0), emptyList(), Color.BLACK) { error("Only looked at") }
    }
    return pictureOf(context, editor, DocType.Notebook, editor.leaves[0].bounds, most, null, editor.leaves)
}

/** Makes a notebook of a scan. */
suspend fun LibraryStore.addScan(scan: Scan, spaceId: String, folderId: String?): Doc {
    val now = System.currentTimeMillis()
    val name = scan.title?.replace('\n', ' ')?.trim()?.take(60)?.ifEmpty { null } ?: tr("Scanned notes")
    val doc = Doc(newId(), spaceId, folderId, name, DocType.Notebook, createdAt = now)
    val pages = scan.pages.mapIndexed { i, p -> p.page(doc.id, i, now) }
    val strokes = withContext(Dispatchers.Default) { scan.pages.zip(pages).flatMap { (traced, page) -> traced.rows(page.id, now) } }
    return addWhole(doc, pages, strokes, emptyList())
}

/** Puts a scan at the end of a notebook, which may be open. Returns the id of its first page. */
suspend fun InkStore.addScan(docId: String, scan: Scan): String {
    val now = System.currentTimeMillis()
    val after = read(docId).pages.maxOfOrNull { it.position } ?: -1
    val pages = scan.pages.mapIndexed { i, p -> p.page(docId, after + 1 + i, now) }
    val strokes = withContext(Dispatchers.Default) { scan.pages.zip(pages).flatMap { (traced, page) -> traced.rows(page.id, now) } }
    save(docId, InkChange(added = strokes, pagesAdded = pages))
    finishWriting()
    // The open page takes them in the way it does with those of another tablet.
    changedElsewhere()
    return pages[0].id
}
