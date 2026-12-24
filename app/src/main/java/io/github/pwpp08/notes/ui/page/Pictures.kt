package io.github.pwpp08.notes.ui.page

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.graphics.withRotation
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.PlacedItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.PI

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

    /** Not to be read again before this time, because the file is damaged or memory is full. */
    private val later = HashMap<String, Long>()

    /** Not on this tablet yet. Whoever wants one is told to ask again every few seconds. */
    private val late = HashSet<String>()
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
        if (name in late) waiting.getOrPut(name) { linkedSetOf() } += onReady
        else if ((best == null || best.sample != sample) && now >= (later[name] ?: 0)) {
            val asked = name in waiting
            waiting.getOrPut(name) { linkedSetOf() } += onReady
            if (!asked) scope.launch { load(name, wanted) }
        }
        return best?.bitmap
    }

    /** Waits a moment for a picture that was not read before. */
    suspend fun awaited(name: String, wanted: Float) {
        withTimeoutOrNull(3000) {
            suspendCancellableCoroutine { waiter ->
                if (get(name, wanted) { if (waiter.isActive) waiter.resume(Unit) } != null && waiter.isActive) waiter.resume(Unit)
            }
        }
    }

    private fun load(name: String, wanted: Float) {
        val path = File(folder, name).path
        if (!File(path).exists()) {
            synchronized(this) { late += name }
            main.postDelayed({
                val asking = synchronized(this) {
                    late -= name
                    waiting.remove(name).orEmpty()
                }
                for (tell in asking) tell(name)
            }, 3000)
            return
        }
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

/** Draws pictures placed on a page. [onReady] gives the name of one that can now be drawn, or drawn better. */
class ImagePainter(private val pictures: Pictures, private val onReady: (String) -> Unit) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val area = RectF()

    private fun read(item: PlacedItem, v: Viewport) = item.image?.let { pictures.get(it, item.wholeLength * v.scale, onReady) }

    /** All of a picture that lies at [whole] in pixels, on a canvas that is turned already. */
    fun drawWhole(canvas: Canvas, item: PlacedItem, whole: Bounds, v: Viewport, alpha: Int) {
        val bitmap = read(item, v) ?: return
        area.set(whole.left, whole.top, whole.right, whole.bottom)
        paint.color = alpha shl 24
        canvas.drawBitmap(bitmap, null, area, paint)
    }

    /** [box] is where the picture lies in the document before it is turned. */
    fun draw(canvas: Canvas, item: PlacedItem, box: Bounds, v: Viewport, colors: PaperColors) {
        val clip = canvas.clipBounds
        val seen = Bounds(clip.left.toFloat(), clip.top.toFloat(), clip.right.toFloat(), clip.bottom.toFloat())
        val s = v.toScreen(box)
        if (!s.turned(item.turn).touches(seen)) return
        area.set(s.left, s.top, s.right, s.bottom)
        canvas.withRotation(item.turn * 180 / PI.toFloat(), s.centerX, s.centerY) {
            val bitmap = read(item, v)
            if (bitmap != null) {
                paint.color = 0xFF shl 24
                // Cut on the canvas and not in the bitmap, whose pixels may be coarse.
                if (item.crop != null) {
                    clipRect(area)
                    v.toScreen(item.wholeOf(box)).let { area.set(it.left, it.top, it.right, it.bottom) }
                }
                drawBitmap(bitmap, null, area, paint)
            } else {
                paint.color = colors.line
                drawRect(area, paint)
            }
        }
    }
}
