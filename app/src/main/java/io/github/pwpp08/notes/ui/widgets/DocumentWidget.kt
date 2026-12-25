package io.github.pwpp08.notes.ui.widgets

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.DocWidgets
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.data.awaitHere
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** A file beside the notes, to read and not to write on. */
@Composable
fun DocumentWidget(widgets: DocWidgets, row: WidgetRow) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen: Uri? ->
        if (chosen != null) scope.launch {
            problem = try {
                val (name, source) = withContext(Dispatchers.IO) {
                    val name = context.contentResolver.query(chosen, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    name to (context.contentResolver.openInputStream(chosen) ?: throw IOException("Nothing to read"))
                }
                source.use { widgets.open(row.id, name, it) }
                null
            } catch (_: IOException) {
                tr("That file could not be opened.")
            } catch (_: SecurityException) {
                tr("That file could not be opened.")
            }
        }
    }
    val pick = { choose.launch(arrayOf("application/pdf", "image/*")) }
    val file = row.file
    var late by remember { mutableStateOf(false) }
    // Null while it is being opened.
    val sheets by produceState<Result<Sheets>?>(null, file) {
        value = null
        late = false
        if (file != null) {
            val here = File(widgets.files, file)
            late = !withContext(Dispatchers.IO) { here.exists() }
            here.awaitHere()
            late = false
            value = withContext(Dispatchers.IO) { runCatching { Sheets.open(here) } }
        }
    }
    val open = sheets?.getOrNull()
    DisposableEffect(open) { onDispose { open?.close() } }
    when {
        file == null -> Notice(tr("Choose a PDF or picture to read beside your notes."), problem, tr("Choose a file"), pick)
        late -> Notice(tr("This file is not on this device yet."), problem, tr("Choose another file"), pick)
        sheets?.isFailure == true -> Notice(tr("This file cannot be shown. It may be locked or damaged."), problem, tr("Choose another file"), pick)
        open != null -> Pages(open, row.page ?: 0) { page -> widgets.change(row.id) { it.copy(page = page) } }
    }
}

@Composable
private fun Notice(text: String, problem: String?, button: String, onClick: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Txt(problem ?: text, color = colors.ink3, maxLines = 4)
    Button(button, onClick, icon = R.drawable.ic_file_text)
}

@Composable
private fun Pages(sheets: Sheets, start: Int, onPage: (Int) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().background(colors.panel)) {
    var zoom by remember(sheets) { mutableFloatStateOf(1f) }
    val list = rememberLazyListState(start.coerceIn(sheets.sizes.indices))
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex }.collectLatest {
            delay(500)
            onPage(it)
        }
    }
    val density = LocalDensity.current.density
    // Drawn sharply for the size it is shown at, but only once the fingers rest.
    val whole = maxWidth
    val target = (whole.value * zoom * density).toInt()
    val sharp by produceState(target, target) {
        delay(150)
        value = target
    }
    Box(
        Modifier.fillMaxSize().pointerInput(sheets) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) {
                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }.horizontalScroll(rememberScrollState()),
    ) {
        LazyColumn(
            Modifier.width(whole * zoom).fillMaxHeight(), list,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(sheets.sizes.size, key = { it }) { page ->
                val picture by produceState<ImageBitmap?>(null, sheets, sharp) { value = sheets.draw(page, sharp) ?: value }
                val (w, h) = sheets.sizes[page]
                Box(Modifier.fillMaxSize().aspectRatio(w.toFloat() / h).background(ComposeColor.White)) {
                    picture?.let { Image(it, tr("Page {0}", page + 1), Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                }
            }
        }
    }
    Txt(
        "${list.firstVisibleItemIndex + 1} / ${sheets.sizes.size}",
        Modifier.align(Alignment.BottomStart).padding(8.dp).background(colors.surface, NotesShapes.key).padding(horizontal = 8.dp, vertical = 2.dp),
        NotesType.caption, colors.ink3,
    )
}

/** An open PDF, or a picture as if it were one page. Android draws one PDF page at a time. */
private class Sheets(val sizes: List<Pair<Int, Int>>, private val pdf: PdfRenderer?, private val picture: File?) {
    private val lock = Mutex()
    private var closed = false

    suspend fun draw(page: Int, width: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed) return@withLock null
            val (w, h) = sizes[page]
            if (pdf == null) {
                var sample = 1
                while (w / (sample * 2) >= width) sample *= 2
                return@withLock BitmapFactory.decodeFile(picture!!.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }
            // Never more than about 16 million points, which are 64 MB.
            val shown = minOf(width.toDouble(), kotlin.math.sqrt(16e6 * w / h)).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(shown, (shown.toLong() * h / w).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            pdf.openPage(page).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
            bitmap.asImageBitmap()
        }
    }

    /** Waits for the page that is being drawn, and so outlives the widget for a moment. */
    fun close() {
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                closed = true
                pdf?.close()
            }
        }
    }

    companion object {
        fun open(file: File): Sheets {
            val picture = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, picture)
            if (picture.outWidth > 0) return Sheets(listOf(picture.outWidth to picture.outHeight), null, file)
            val source = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdf = try {
                PdfRenderer(source)
            } catch (e: Exception) {
                source.close()
                throw e
            }
            require(pdf.pageCount > 0)
            return Sheets(List(pdf.pageCount) { n -> pdf.openPage(n).use { it.width to it.height } }, pdf, null)
        }
    }
}
