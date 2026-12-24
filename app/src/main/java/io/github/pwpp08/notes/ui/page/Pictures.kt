package io.github.pwpp08.notes.ui.page

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.graphics.withMatrix
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** How many times smaller to read a picture of [long] pixels so that at least [wanted] are left. */
fun sampleFor(long: Int, wanted: Float): Int {
    var sample = 1
    while (long / (sample * 2) >= maxOf(1f, wanted)) sample *= 2
    return sample
}

/**
 * Pictures in memory, as large as they are shown and never more than [budget] bytes together.
 * Files are read in the background; until then there is a coarser one or nothing.
 * Safe to use from any thread.
 */
class Pictures(private val folder: File, private val budget: Long) {
    private class Held(val name: String, val sample: Int, val bitmap: Bitmap, var used: Long) {
        val bytes = bitmap.allocationByteCount.toLong()
    }

    private val held = ArrayList<Held>()
    private val longSides = HashMap<String, Int>()
    private val waiting = HashMap<String, MutableSet<(String) -> Unit>>()

    /** Not to be read again before this time, because the file is missing or memory is full. */
    private val later = HashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
    private val main = Handler(Looper.getMainLooper())

    /**
     * The best there is now of a picture whose long side is shown [wanted] pixels long. When a
     * better one arrives, [onReady] is called on the main thread with the picture's name.
     */
    @Synchronized
    fun get(name: String, wanted: Float, onReady: (String) -> Unit): Bitmap? {
        val now = SystemClock.uptimeMillis()
        val sample = longSides[name]?.let { sampleFor(it, wanted) }
        val mine = held.filter { it.name == name }
        val best = mine.find { it.sample == sample } ?: mine.minByOrNull { it.sample }
        best?.used = now
        if ((best == null || best.sample != sample) && now >= (later[name] ?: 0)) {
            val asked = name in waiting
            waiting.getOrPut(name) { linkedSetOf() } += onReady
            if (!asked) scope.launch { load(name, wanted) }
        }
        return best?.bitmap
    }

    private fun load(name: String, wanted: Float) {
        val path = File(folder, name).path
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }
        val long = maxOf(size.outWidth, size.outHeight)
        val asked = if (long > 0) sampleFor(long, wanted) else 1
        val sample = if (long > 0) affordable(name, size.outWidth, size.outHeight, asked) else 1
        val bitmap = if (long <= 0 || has(name, sample)) null else try {
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: OutOfMemoryError) {
            null
        }
        val ready = synchronized(this) {
            if (long > 0) longSides[name] = long
            if (bitmap != null) keep(Held(name, sample, bitmap, SystemClock.uptimeMillis()))
            if (bitmap == null || sample != asked) later[name] = SystemClock.uptimeMillis() + 3000
            waiting.remove(name).orEmpty()
        }
        if (bitmap != null) main.post { for (tell in ready) tell(name) }
    }

    @Synchronized private fun has(name: String, sample: Int) = held.any { it.name == name && it.sample == sample }

    /** Whether it was on the screen just now. Such pictures are not thrown out, or they would push each other out forever. */
    private fun Held.isSeen(now: Long) = now - used < 2000

    /** Coarser than asked when the pictures being shown leave too little room. */
    @Synchronized
    private fun affordable(name: String, width: Int, height: Int, asked: Int): Int {
        val now = SystemClock.uptimeMillis()
        val room = budget - held.filter { it.name != name && it.isSeen(now) }.sumOf { it.bytes }
        var sample = asked
        while (maxOf(width, height) / sample > 256 && 4L * (width / sample) * (height / sample) > room) sample *= 2
        return sample
    }

    private fun keep(new: Held) {
        held += new
        while (held.sumOf { it.bytes } > budget) {
            val now = SystemClock.uptimeMillis()
            // Dropped, not recycled: the screen may still be drawing it.
            held -= held.filter { it !== new && (it.name == new.name || !it.isSeen(now)) }.minByOrNull { it.used } ?: return
        }
    }

    companion object {
        private var shared: Pictures? = null

        /** One for the whole app, so that pages and thumbnails share what is read. */
        @Synchronized
        fun of(context: Context): Pictures = shared ?: run {
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
            Pictures(ImageFiles.folder(context.applicationContext), (memory.totalMem / 32).coerceIn(48L shl 20, 192L shl 20))
        }.also { shared = it }
    }
}

/** Draws what is placed on a page. [onReady] says that a picture can now be drawn, or drawn better. */
class ItemPainter(private val pictures: Pictures, private val onReady: (String) -> Unit) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val area = RectF()

    // Not "matrix": inside withMatrix that would mean the canvas's own.
    private val toScreen = Matrix()

    /** [box] is where the item lies in the document before it is turned; [change] is a drag under way. */
    fun draw(canvas: Canvas, item: PlacedItem, box: Bounds, v: Viewport, colors: PaperColors, change: Affine = Affine()) {
        val at = turning(box, item.turn).then(change)
        val clip = canvas.clipBounds
        val seen = Bounds(clip.left.toFloat(), clip.top.toFloat(), clip.right.toFloat(), clip.bottom.toFloat())
        if (!v.toScreen(box.after(at)).touches(seen)) return
        toScreen.setValues(floatArrayOf(at.a, at.b, at.c, at.d, at.e, at.f, 0f, 0f, 1f))
        toScreen.postScale(v.scale, v.scale)
        toScreen.postTranslate(v.x, v.y)
        area.set(box.left, box.top, box.right, box.bottom)
        canvas.withMatrix(toScreen) {
            when (item.kind) {
                ItemKind.Image -> image(this, item, v, colors)
                ItemKind.Document -> card(this, colors)
            }
        }
    }

    private fun image(canvas: Canvas, item: PlacedItem, v: Viewport, colors: PaperColors) {
        val bitmap = item.image?.let { pictures.get(it, maxOf(item.width, item.height) * v.scale, onReady) }
        paint.style = Paint.Style.FILL
        if (bitmap != null) {
            paint.color = 0xFF shl 24
            canvas.drawBitmap(bitmap, null, area, paint)
        } else {
            paint.color = colors.line
            canvas.drawRect(area, paint)
        }
    }

    /** Stands in for a document until those are drawn here. */
    private fun card(canvas: Canvas, colors: PaperColors) {
        paint.style = Paint.Style.FILL
        paint.color = colors.handle
        canvas.drawRoundRect(area, 12f, 12f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = colors.dot
        canvas.drawRoundRect(area, 12f, 12f, paint)
    }
}
