package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.PdfPages
import io.github.pwpp08.notes.ui.theme.LightNotesColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** A place in a document: a page, and an area on it measured like its ink. */
class Goal(val docId: String, val pageId: String, val area: Bounds?) {
    companion object {
        /** Where a snapshot came from, or null for anything else. */
        fun of(item: PlacedItem): Goal? {
            val page = item.sourcePage ?: return null
            val area = item.sourceArea?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }
            return Goal(item.sourceDoc ?: return null, page, area?.let { (l, t, r, b) -> Bounds(l, t, r, b) })
        }
    }
}

/** A copied picture that knows where it came from. It becomes a file only when it is pasted. */
class Snapshot(
    private val png: ByteArray, val width: Float, val height: Float,
    private val sourceDoc: String? = null, private val sourcePage: String? = null, private val sourceArea: String? = null,
    private val sourceUrl: String? = null,
) {
    /** Saves the picture in [images] and puts it on the page with its middle at [x] and [y] in the document. */
    suspend fun paste(editor: PageEditor, images: File, x: Float, y: Float) {
        val file = "${newId()}.png"
        withContext(Dispatchers.IO) {
            images.mkdirs()
            File(images, file).writeBytes(png)
        }
        val leaf = editor.leafNear(y)
        val now = System.currentTimeMillis()
        editor.addItem(leaf) { pageId, z ->
            PlacedItem(
                newId(), pageId, z, ItemKind.Image, x - leaf.left - width / 2, y - leaf.top - height / 2, width, height,
                image = file, sourceDoc = sourceDoc, sourcePage = sourcePage, sourceArea = sourceArea, sourceUrl = sourceUrl, createdAt = now,
            )
        }
    }

    companion object {
        /** Sharp enough to zoom in on, and small enough for a page full of them. */
        private const val DETAIL = 3f
        private const val MOST = 2400f

        /**
         * Takes [area], in the measure of the document, off a page: PDF, pictures and ink. Always
         * dark on white, so it looks the same whichever theme it was taken in.
         */
        suspend fun take(docId: String, editor: PageEditor, leaf: Leaf, area: Bounds, endless: Boolean, pdf: PdfPages?): Snapshot {
            val wide = area.right - area.left
            val high = area.bottom - area.top
            val scale = minOf(DETAIL, MOST / maxOf(wide, high))
            val v = Viewport(scale, -area.left * scale, -area.top * scale)
            val marks = editor.marks.filter { it.row.pageId == leaf.page.id && it.bounds?.touches(area) == true }
                .map { Mark.of(it.row, Color.BLACK, it.left, it.top) }
            val print = leaf.page.pdfPage?.let { page -> pdf?.let { printOf(it, page, leaf, area, scale) } }

            val colors = LightNotesColors.run {
                PaperColors(
                    desk = desk.toArgb(), paper = Color.WHITE, line = grid.toArgb(), dot = dot.toArgb(), accent = blue.toArgb(),
                    handle = surface.toArgb(), label = surface.toArgb(), onLabel = ink3.toArgb(),
                )
            }
            val png = withContext(Dispatchers.Default) {
                val bitmap = Bitmap.createBitmap(
                    (wide * scale).roundToInt().coerceAtLeast(1), (high * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888,
                )
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                val painter = Painter(1f).also { it.pdf = print }
                if (endless) for (m in marks) painter.stroke(canvas, m, m.at, v)
                else painter.page(canvas, leaf, marks, v, colors)
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            }
            val source = listOf(area.left - leaf.left, area.top - leaf.top, area.right - leaf.left, area.bottom - leaf.top)
            return Snapshot(png, wide, high, docId, leaf.page.id, source.joinToString(",") { String.format(Locale.ROOT, "%.1f", it) })
        }

        private suspend fun printOf(pdf: PdfPages, page: Int, leaf: Leaf, area: Bounds, scale: Float): Backdrop? {
            val on = leaf.printed
            val part = Bounds(maxOf(on.left, area.left), maxOf(on.top, area.top), minOf(on.right, area.right), minOf(on.bottom, area.bottom))
            // Nothing but margin.
            if (part.right - part.left < 1 || part.bottom - part.top < 1) return null
            val shares = Bounds(
                (part.left - on.left) / leaf.width, (part.top - on.top) / leaf.height,
                (part.right - on.left) / leaf.width, (part.bottom - on.top) / leaf.height,
            )
            val bitmap = pdf.part(page, shares, ((part.right - part.left) * scale).roundToInt().coerceAtLeast(1))
            return object : Backdrop {
                override fun draw(canvas: Canvas, page: Int, on: Bounds, night: Boolean) {
                    val (w, h) = on.right - on.left to on.bottom - on.top
                    val target = RectF(on.left + shares.left * w, on.top + shares.top * h, on.left + shares.right * w, on.top + shares.bottom * h)
                    canvas.drawBitmap(bitmap, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
        }
    }
}
