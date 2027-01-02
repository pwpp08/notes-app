package io.github.pwpp08.notes.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.pwpp08.notes.ui.page.Backdrop
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.besidePaper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A picture of a page, or of the [part] of it given in shares from 0 to 1. */
class PagePicture(private val bitmap: Bitmap, private val part: Bounds = Bounds(0f, 0f, 1f, 1f)) : Backdrop {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val inverted by lazy { ColorMatrixColorFilter(PdfPages.NIGHT) }

    override fun draw(canvas: Canvas, page: Int, on: Bounds, night: Boolean) {
        val wide = on.right - on.left
        val high = on.bottom - on.top
        paint.colorFilter = if (night) inverted else null
        canvas.drawBitmap(
            bitmap, null, RectF(on.left + part.left * wide, on.top + part.top * high, on.left + part.right * wide, on.top + part.bottom * high), paint,
        )
    }
}

/**
 * An open PDF, drawn piece by piece in the background so that scrolling never waits for it.
 * Every page seen has a rough picture; the part on screen also gets sharp tiles, made for
 * exactly the zoom in use. Only what was seen last is kept, however long the PDF is.
 *
 * Everything here except the drawing itself belongs to the main thread.
 */
class PdfPages(private val pdf: PdfRenderer) : Backdrop {
    /** Android's renderer does one thing at a time. */
    private val lane = Dispatchers.IO.limitedParallelism(1)
    private val scope = MainScope()

    /** [zoom] is in hundred-thousandths of a pixel per point, and 0 for the rough picture. */
    private data class Piece(val page: Int, val zoom: Int = 0, val column: Int = 0, val row: Int = 0)

    private class Bitmaps(bytes: Int) : LruCache<Piece, Bitmap>(bytes) {
        override fun sizeOf(key: Piece, value: Bitmap) = value.allocationByteCount
    }

    private val rough = Bitmaps(48 shl 20)
    private val sharp = Bitmaps(72 shl 20)

    /** Called when a piece is ready to be drawn. */
    var onReady: () -> Unit = {}

    /** Goes up with every rough picture, for the thumbnails. */
    var version by mutableIntStateOf(0)
        private set

    val pageCount = pdf.pageCount

    /** Whether it was drawn, and everything that drawing asked for has arrived. For tests. */
    val idle get() = zoom != 0 && zoom == asked && wishes.isEmpty()

    /** Whether pieces are still waiting to be drawn. */
    val busy get() = wishes.isNotEmpty()

    /** The page that was last in the middle of a view, or -1. */
    var seen = -1
        private set

    /** Takes a picture of [page] that was drawn before, in place of the rough one. */
    fun stand(page: Int, picture: Bitmap) {
        if (page !in 0 until pageCount) return
        rough.put(Piece(page), picture)
        // Sharp pieces need the size of the page, which drawing a rough one would have told.
        scope.launch {
            try {
                withContext(lane) { page(page) }
                onReady()
            } catch (e: Exception) {
                Log.w("PdfPages", "Page $page cannot be opened", e)
            }
        }
    }

    /** The rough pictures alone, for thumbnails. */
    val small = object : Backdrop {
        override fun draw(canvas: Canvas, page: Int, on: Bounds, night: Boolean) {
            version // Drawn again when a picture arrives.
            drawRough(canvas, page, on, night)
        }
    }

    private val plain = Paint(Paint.FILTER_BITMAP_FLAG)
    private val inverted = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(NIGHT) }
    private val target = RectF()

    private fun drawRough(canvas: Canvas, page: Int, on: Bounds, night: Boolean): Boolean {
        val picture = rough[Piece(page)]
        if (picture == null) {
            ask(Piece(page))
            return false
        }
        target.set(on.left, on.top, on.right, on.bottom)
        canvas.drawBitmap(picture, null, target, if (night) inverted else plain)
        return true
    }

    // The zoom the tiles are made for, and the one before, shown until the new ones are ready.
    private var zoom = 0
    private var zoomBefore = 0
    private var asked = 0
    private var settling: Job? = null

    override fun draw(canvas: Canvas, page: Int, on: Bounds, night: Boolean) {
        if (page !in 0 until pageCount) return
        if (asked == 0) android.util.Log.i("NotesTiming", "step draw page $page")
        if (drawRough(canvas, page, on, night) && asked == 0) android.util.Log.i("NotesTiming", "step drawn with picture $page")
        if (2 * on.top <= canvas.height && 2 * on.bottom >= canvas.height) seen = page
        val now = zoomOf(page, on.right - on.left)
        // Pages side by side differ by a rounding error, which must not count as zooming.
        if (abs(now - asked) > asked * SAME) {
            asked = now
            settling?.cancel()
            settling = scope.launch {
                delay(if (zoom == 0) 0 else 120)
                zoomBefore = zoom
                zoom = asked
                onReady()
            }
        }
        if (zoomBefore != 0 && zoomBefore != zoom) tiles(canvas, page, on, night, zoomBefore, make = false)
        if (zoom != 0) tiles(canvas, page, on, night, zoom, make = zoom == asked)
        // The neighbors, so that scrolling on finds something there.
        for (next in listOf(page + 1, page - 1)) if (next in 0 until pageCount && rough[Piece(next)] == null) ask(Piece(next), ahead = true)
    }

    private val sizes = arrayOfNulls<PageSize>(pageCount)

    private fun zoomOf(page: Int, pixels: Float) = sizes[page]?.let { (UNIT * pixels / it.width).roundToInt() } ?: asked

    private fun tiles(canvas: Canvas, page: Int, on: Bounds, night: Boolean, zoom: Int, make: Boolean) {
        val size = sizes[page] ?: return
        val whole = size.width * (zoom / UNIT)
        val high = size.height * (zoom / UNIT)
        // The rough picture is as good already.
        if (whole <= ROUGH) return
        val by = (on.right - on.left) / whole
        val step = TILE * by
        // Whole pixels, or every letter would be smoothed a second time.
        val exact = abs(by - 1) < 2 * SAME
        val left = if (exact) on.left.roundToInt().toFloat() else on.left
        val top = if (exact) on.top.roundToInt().toFloat() else on.top
        val columns = ceil(whole / TILE).toInt()
        val rows = ceil(high / TILE).toInt()
        val firstColumn = ((0 - left) / step).toInt().coerceIn(0, columns - 1)
        val lastColumn = ((canvas.width - left) / step).toInt().coerceIn(0, columns - 1)
        val firstRow = ((0 - top) / step).toInt().coerceIn(0, rows - 1)
        val lastRow = ((canvas.height - top) / step).toInt().coerceIn(0, rows - 1)
        if (left > canvas.width || top > canvas.height || left + whole * by < 0 || top + high * by < 0) return
        val paint = if (night) inverted else plain
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val piece = Piece(page, zoom, column, row)
            val tile = sharp[piece]
            if (tile == null) {
                if (make) ask(piece)
                continue
            }
            val x = left + column * step
            val y = top + row * step
            if (exact) canvas.drawBitmap(tile, x, y, paint) else {
                target.set(x, y, x + tile.width * by, y + tile.height * by)
                canvas.drawBitmap(tile, null, target, paint)
            }
        }
    }

    // Making the pieces: rough before sharp, and sharp ones are forgotten once out of sight

    private val wishes = LinkedHashMap<Piece, Long>()
    private var worker: Job? = null

    /** Rough pictures of pages that are not on the screen yet, which wait for all that is. */
    private val later = mutableSetOf<Piece>()

    private fun ask(piece: Piece, ahead: Boolean = false) {
        if (!ahead) later -= piece else if (piece !in wishes) later += piece
        wishes.remove(piece)
        wishes[piece] = SystemClock.uptimeMillis()
        if (wishes.size > 200) wishes.remove(wishes.keys.first())
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val next = nextWish() ?: break
                val group = together(next)
                val at = SystemClock.uptimeMillis()
                val made = withContext(lane) { if (group.size == 1) listOf(make(next)) else makeTogether(group) }
                Log.i("NotesTiming", "made page ${next.page} zoom ${next.zoom} x${group.size} in ${SystemClock.uptimeMillis() - at} ms")
                for ((piece, bitmap) in group.zip(made)) {
                    wishes.remove(piece)
                    later -= piece
                    if (piece.zoom == 0) {
                        rough.put(piece, bitmap)
                        version++
                    } else {
                        sharp.put(piece, bitmap)
                    }
                }
                onReady()
            }
        }
    }

    private fun nextWish(): Piece? {
        // Every piece that arrives leads to another drawing, which asks again for what is still missing.
        val latest = wishes.values.maxOrNull() ?: return null
        wishes.entries.removeAll { (piece, at) -> piece.zoom != 0 && latest - at > 500 }
        return wishes.keys.lastOrNull { it.zoom == 0 && it !in later } ?: wishes.keys.firstOrNull { it !in later } ?: wishes.keys.firstOrNull()
    }

    /**
     * The tiles wanted around [first], to be drawn in one go: Android goes through all that is on
     * a page for every drawing, however small the part, so one large one is far quicker than many.
     */
    private fun together(first: Piece): List<Piece> {
        if (first.zoom == 0) return listOf(first)
        val near = wishes.keys.filter {
            it.page == first.page && it.zoom == first.zoom && abs(it.column - first.column) < ACROSS && abs(it.row - first.row) < DOWN
        }
        val left = near.minOf { it.column }.coerceAtLeast(first.column - ACROSS / 2)
        val top = near.minOf { it.row }.coerceAtLeast(first.row - DOWN / 2)
        return near.filter { it.column in left until left + ACROSS && it.row in top until top + DOWN }
    }

    /** Draws the box around [group] once and cuts the tiles out of it. */
    private fun makeTogether(group: List<Piece>): List<Bitmap> = try {
        val page = page(group[0].page)
        val scale = group[0].zoom / UNIT
        val x = group.minOf { it.column } * TILE
        val y = group.minOf { it.row } * TILE
        val wide = ceil(page.width * scale).toInt()
        val high = ceil(page.height * scale).toInt()
        val all = render(
            page, scale, x.toFloat(), y.toFloat(),
            minOf((group.maxOf { it.column } + 1) * TILE, wide) - x, minOf((group.maxOf { it.row } + 1) * TILE, high) - y,
        )
        group.map {
            val left = it.column * TILE - x
            val top = it.row * TILE - y
            Bitmap.createBitmap(all, left, top, minOf(TILE, all.width - left).coerceAtLeast(1), minOf(TILE, all.height - top).coerceAtLeast(1))
                .also { tile -> tile.prepareToDraw() }
        }
    } catch (e: Exception) {
        group.map(::make)
    } catch (e: OutOfMemoryError) {
        group.map(::make)
    }

    private val bad = mutableSetOf<Int>()

    // Only in the lane
    private var open: Pair<Int, PdfRenderer.Page>? = null

    private fun page(index: Int): PdfRenderer.Page {
        open?.let { (at, page) ->
            if (at == index) return page
            open = null
            page.close()
        }
        val at = SystemClock.uptimeMillis()
        return pdf.openPage(index).also {
            Log.i("NotesTiming", "openPage $index ${SystemClock.uptimeMillis() - at} ms")
            open = index to it
            sizes[index] = PageSize(it.width.coerceAtLeast(1), it.height.coerceAtLeast(1))
        }
    }

    private fun make(piece: Piece): Bitmap = try {
        val page = page(piece.page)
        if (piece.zoom == 0) {
            val scale = ROUGH / maxOf(page.width, page.height)
            render(page, scale, 0f, 0f, (page.width * scale).roundToInt(), (page.height * scale).roundToInt())
        } else {
            val scale = piece.zoom / UNIT
            val x = piece.column * TILE
            val y = piece.row * TILE
            render(
                page, scale, x.toFloat(), y.toFloat(),
                minOf(TILE, ceil(page.width * scale).toInt() - x), minOf(TILE, ceil(page.height * scale).toInt() - y),
            )
        }.also { it.prepareToDraw() }
    } catch (e: Exception) {
        // A damaged page stays white; the others are still worth showing.
        if (bad.add(piece.page)) Log.w("PdfPages", "Page ${piece.page} cannot be drawn", e)
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun render(page: PdfRenderer.Page, scale: Float, x: Float, y: Float, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(maxOf(1, width), maxOf(1, height), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val place = Matrix().apply {
            setScale(scale, scale)
            postTranslate(-x, -y)
        }
        page.render(bitmap, null, place, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    /** A part of a page on its own, [area] in shares of the page from 0 to 1, for a snapshot [pixels] wide. */
    suspend fun part(index: Int, area: Bounds, pixels: Int): Bitmap = withContext(lane) {
        val page = page(index)
        val span = (area.right - area.left) * page.width
        if (span <= 0f || area.bottom <= area.top || page.height <= 0) {
            return@withContext Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        }
        val scale = pixels / span
        render(
            page, scale, area.left * page.width * scale, area.top * page.height * scale,
            pixels, ((area.bottom - area.top) * page.height * scale).roundToInt(),
        )
    }

    /**
     * Draws a page before it is looked at: roughly, and sharp from its top at the size it opens
     * with on a screen [screen] pixels wide, [dp] pixels to a dp.
     */
    fun warm(page: Int, screen: Float, dp: Float) {
        if (pageCount == 0) return
        val at = page.coerceIn(0, pageCount - 1)
        if (rough[Piece(at)] == null) ask(Piece(at))
        scope.launch {
            val size = withContext(lane) {
                page(at)
                sizes[at]
            } ?: return@launch
            // As PageView.opening sizes a page.
            val units = size.width * SHEET_HEIGHT / maxOf(size.width, size.height)
            val pixels = minOf(1.5f * dp * units, screen - besidePaper(screen, dp))
            // Someone has looked in the meantime and knows better, or the rough picture is as good.
            if (asked != 0 || pixels <= ROUGH) return@launch
            asked = (UNIT * pixels / size.width).roundToInt()
            zoom = asked
            val wide = ceil(size.width * (zoom / UNIT) / TILE).toInt()
            val high = minOf(ceil(size.height * (zoom / UNIT) / TILE).toInt(), DOWN)
            for (row in 0 until high) for (column in 0 until minOf(wide, ACROSS)) ask(Piece(at, zoom, column, row))
        }
    }

    /** Off the screen: nobody is to be told any more, and less is held on to. */
    fun rest() {
        onReady = {}
        rough.trimToSize(12 shl 20)
        sharp.trimToSize(32 shl 20)
    }

    fun close() {
        onReady = {}
        scope.cancel()
        // Last in the lane, after whatever is still being drawn.
        CoroutineScope(lane).launch {
            open?.second?.close()
            open = null
            pdf.close()
        }
    }

    companion object {
        private const val TILE = 512

        /** The most tiles drawn in one go, which is about a screenful. */
        private const val ACROSS = 6
        private const val DOWN = 4
        private const val ROUGH = 900f
        private const val UNIT = 100_000f

        /** Zooms this close, as a share, are one zoom: half a pixel across a page. */
        private const val SAME = 0.00025f

        /** A color matrix that turns light into dark but keeps red red and blue blue. */
        val NIGHT = floatArrayOf(
            0.574f, -1.430f, -0.144f, 0f, 255f,
            -0.426f, -0.430f, -0.144f, 0f, 255f,
            -0.426f, -1.430f, 0.856f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        )
    }
}
