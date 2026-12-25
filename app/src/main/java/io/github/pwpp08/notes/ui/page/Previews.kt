package io.github.pwpp08.notes.ui.page

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.res.ResourcesCompat
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.voice.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Small pictures of what is really in a document, for the cards on a phone and its side panel. */
class Previews(private val store: InkStore, private val tools: Tools, private val voice: Voice) {
    private data class Look(val doc: String, val colors: NotesColors, val width: Int, val height: Int)

    /** The last picture of each, shown until a newer one is there. */
    private val kept = object : LruCache<Look, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Look, value: Bitmap) = value.allocationByteCount
    }

    /** One at a time, so that a long folder does not read all its documents at once. */
    private val lane = Mutex()

    fun last(doc: Doc, colors: NotesColors, width: Int, height: Int): Bitmap? = kept[Look(doc.id, colors, width, height)]

    /** The top of the page that was open last, or everything on a canvas. */
    suspend fun make(context: Context, library: Library, pdfs: Pdfs, doc: Doc, colors: NotesColors, width: Int, height: Int): Bitmap = lane.withLock {
        val face = Faces(context, { library }, store, tools, colors, pdfs, voice).load(doc)
        val images = Pictures.of(context)
        val at = face.within(Bounds(0f, 0f, width.toFloat(), height.toFloat()))
        for (item in face.items) item.image?.let { images.awaited(it, maxOf(item.width, item.height) * at.scale) }
        withContext(Dispatchers.Default) {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                Painter(context.resources.displayMetrics.density, ImagePainter(images) {}, ResourcesCompat.getFont(context, R.font.space_grotesk)).cards.picture(Canvas(it), face, at)
            }
        }.also { kept.put(Look(doc.id, colors, width, height), it) }
    }
}

val LocalPreviews = staticCompositionLocalOf<Previews?> { null }

@Composable
fun DocPicture(doc: Doc, library: Library, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.background(colors.paper)) {
    val previews = LocalPreviews.current ?: return@BoxWithConstraints
    val context = LocalContext.current
    val pdfs = LocalPdfs.current
    val look = colors
    val density = LocalDensity.current
    val (width, height) = with(density) { maxWidth.toPx().roundToInt() to maxHeight.toPx().roundToInt() }
    if (width == 0 || height == 0) return@BoxWithConstraints
    // Or the state would go on showing another document until this one is read.
    val picture by key(doc.id) { produceState(previews.last(doc, look, width, height), doc, look, width, height) {
        value = previews.make(context, library, pdfs, doc, look, width, height)
    } }
    picture?.let { Image(it.asImageBitmap(), null) }
}
