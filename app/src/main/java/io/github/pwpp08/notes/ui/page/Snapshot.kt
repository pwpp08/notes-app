package io.github.pwpp08.notes.ui.page

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withSave
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.PagePicture
import io.github.pwpp08.notes.pdf.PdfPages
import io.github.pwpp08.notes.ui.theme.LightNotesColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** Pixels per page unit, sharp enough to zoom in on, and the most on one side. */
private const val DETAIL = 3f
private const val MOST = 2400f

/**
 * Copies [area], in the measure of the document, off a page as a picture that knows where it came
 * from: PDF, pictures and ink. Always dark on white, so it looks the same whichever theme it was
 * taken in.
 */
suspend fun snapshot(view: PageView, leaf: Leaf, area: Bounds, docId: String, pdf: PdfPages?): Copied {
    val stored = ImageFiles(view.context).add(pictureOf(view, area, leaves = listOf(leaf), pdf = pdf))
    val source = area.run { listOf(left - leaf.left, top - leaf.top, right - leaf.left, bottom - leaf.top) }
    val item = PlacedItem(
        newId(), leaf.page.id, 0, ItemKind.Image, area.left, area.top, area.right - area.left, area.bottom - area.top, image = stored.name,
        sourceDoc = docId, sourcePage = leaf.page.id, sourceArea = source.joinToString(","), createdAt = System.currentTimeMillis(),
    )
    return Copied(items = listOf(item))
}

/**
 * What there is in [area] on [leaves], dark on white, no more than [most] pixels on a side. With
 * [within], only what is inside that ring, and the rest of the picture is empty.
 */
suspend fun pictureOf(
    view: PageView, area: Bounds, most: Float = MOST, pdf: PdfPages? = view.pdf,
    leaves: List<Leaf> = view.editor.leaves.filter { !view.type.paged || it.bounds.touches(area) },
    within: Loop? = null,
): Bitmap = pictureOf(view.context, view.editor, view.type, area, most, pdf, leaves, within)

/** The same for a document that is not on the screen. */
suspend fun pictureOf(context: Context, editor: PageEditor, type: DocType, area: Bounds, most: Float, pdf: PdfPages?, leaves: List<Leaf>, within: Loop? = null): Bitmap {
    val wide = area.right - area.left
    val high = area.bottom - area.top
    val scale = minOf(DETAIL, most / maxOf(wide, high))
    val v = Viewport(scale, -area.left * scale, -area.top * scale)
    val ids = leaves.mapTo(HashSet()) { it.page.id }
    val marks = editor.marksIn(area).filter { it.row.pageId in ids }.map { Mark.of(it.row, editor.inkFor(it.row.pageId, Color.BLACK), it.left, it.top) }
    val items = editor.itemsIn(area).filter { it.pageId in ids }
    val faces = editor.faces
    val pictures = Pictures.of(context)
    for (i in items) if (i.extra == null) i.image?.let { pictures.awaited(it, i.wholeLength * scale) }
    val prints = leaves.map { leaf -> leaf.page.pdfPage?.let { page -> pdf?.let { printOf(it, page, leaf, area, scale) } } }
    return withContext(Dispatchers.Default) {
        val bitmap = Bitmap.createBitmap((wide * scale).roundToInt().coerceAtLeast(1), (high * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val painter = Painter(1f, ImagePainter(pictures) {}, ResourcesCompat.getFont(context, R.font.space_grotesk))
        val colors = paperOf(LightNotesColors, type)
        fun draw(items: List<PlacedItem>, marks: List<Mark>, printed: Boolean) {
            for ((leaf, print) in leaves zip prints) {
                // The tutor, flashcards and exports get what is under the tape.
                if (type.paged) painter.page(canvas, leaf, items, marks, v, colors, faces, print.takeIf { printed }, covers = false)
                else painter.endlessly(canvas, leaf, items, marks, v, colors, faces, covers = false)
            }
        }
        if (within == null) draw(items, marks, printed = true) else {
            // A sloppy ring cuts through letters, so what it holds is whole. Of all else only the part inside shows.
            val held = items.filter { !editor.isAway(it) && within.holds(editor.boundsOf(it).spread(it.turn)) }
            val ids = held.mapTo(HashSet()) { it.id }
            val there = items.mapTo(HashSet()) { it.id }
            // Ink on a note that is not drawn here would count as ink of the page, also when the note is folded over it.
            val ink = marks.filter { m -> m.row.onItem.let { on -> if (on != null && on in there) on in ids else within.holds(m.path) } }
            draw(held, ink, printed = false)
            canvas.withSave {
                clipPath(within.outline(v))
                drawColor(Color.WHITE)
                draw(items, marks, printed = true)
            }
        }
        bitmap
    }
}

/** Filled also where the end of the ring crosses its beginning. */
private fun Loop.outline(v: Viewport) = Path().apply {
    for (i in points.indices step 2) {
        val x = points[i] * v.scale + v.x
        val y = points[i + 1] * v.scale + v.y
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** The color of what lies at a point of the document, as it is on white paper. */
suspend fun colorAt(view: PageView, x: Float, y: Float): Int {
    val picture = pictureOf(view, Bounds(x - 1.5f, y - 1.5f, x + 1.5f, y + 1.5f))
    return picture.getPixel(picture.width / 2, picture.height / 2) or (0xFF shl 24)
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
    return PagePicture(pdf.part(page, shares, ((part.right - part.left) * scale).roundToInt().coerceAtLeast(1)), shares)
}
