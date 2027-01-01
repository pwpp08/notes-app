package io.github.pwpp08.notes.ui.draw

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StoredImage
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Grain
import io.github.pwpp08.notes.ui.page.wholeOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** Pixels for each unit of a drawing in its picture, and the most on one side. */
private const val DETAIL = 2f
private const val MOST = 2400f

/**
 * [part] of a drawing as a picture on white. Drawn by the graphics chip, as on the screen: without
 * it the pencil and the crayon lose their grain.
 */
fun pictureOfDrawing(lines: List<PadLine>, part: RectF): Bitmap {
    val scale = minOf(DETAIL, MOST / maxOf(part.width(), part.height()))
    val width = (part.width() * scale).roundToInt().coerceAtLeast(1)
    val height = (part.height() * scale).roundToInt().coerceAtLeast(1)
    val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    val renderer = HardwareRenderer()
    val node = RenderNode("drawing")
    try {
        node.setPosition(0, 0, width, height)
        val canvas = node.beginRecording()
        canvas.drawColor(Color.WHITE)
        drawLines(canvas, CanvasStrokeRenderer.create(Grain), lines, Matrix().apply { setTranslate(-part.left, -part.top); postScale(scale, scale) })
        node.endRecording()
        renderer.setContentRoot(node)
        renderer.setSurface(reader.surface)
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val image = reader.acquireNextImage() ?: throw IOException("The drawing was not rendered")
        image.use {
            val buffer = it.hardwareBuffer ?: throw IOException("The drawing was not rendered")
            buffer.use { held ->
                return Bitmap.wrapHardwareBuffer(held, null)!!.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
    } finally {
        renderer.destroy()
        reader.close()
        node.discardDisplayList()
    }
}

/** Keeps [bitmap] with its drawing inside, as a new file: pictures are never rewritten. */
fun ImageFiles.Companion.addDrawing(context: Context, bitmap: Bitmap, data: DrawingData): StoredImage {
    val folder = folder(context).apply { mkdirs() }
    val png = ByteArrayOutputStream().also { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("The drawing could not be written") }
    val file = File(folder, newId() + DRAWING_SUFFIX)
    val half = File(folder, file.name + ".part")
    half.writeBytes(withDrawing(png.toByteArray(), data.bytes()))
    if (!half.renameTo(file)) {
        half.delete()
        throw IOException("The drawing could not be written")
    }
    return StoredImage(file.name, bitmap.width, bitmap.height)
}

/** The drawing inside a picture on the page, or null when it cannot be read. */
fun readDrawing(context: Context, image: String): DrawingData? = try {
    drawingIn(File(ImageFiles.folder(context), image).readBytes())?.let(DrawingData::of)
} catch (_: IOException) {
    null
}

/**
 * What is being drawn and is not yet on a page, written after every line so that nothing is lost
 * when the app ends. [key] says which document or picture it belongs to.
 */
class Draft(context: Context, key: String) {
    private val file = File(context.noBackupFilesDir, "drawing-$key")

    fun read(): DrawingData? = try {
        if (file.exists()) DrawingData.of(file.readBytes()) else null
    } catch (_: IOException) {
        null
    }

    fun write(data: DrawingData) {
        val half = File(file.path + ".part")
        try {
            half.writeBytes(data.bytes())
            if (!half.renameTo(file)) half.delete()
        } catch (e: IOException) {
            // A full tablet. The drawing is still on the screen.
            android.util.Log.w("Drawing", "The draft could not be written", e)
        }
    }

    fun drop() {
        file.delete()
    }
}

/**
 * [old], which showed the drawing [before], with the drawing as it is now. What was drawn stays
 * where it was on the page and as large, and the picture grows or shrinks around it.
 */
fun redrawn(old: PlacedItem, before: DrawingData, now: Drawn): PlacedItem {
    val whole = old.wholeOf(Bounds(old.x, old.y, old.x + old.width, old.y + old.height))
    val each = (whole.right - whole.left) / before.shownWide
    return old.copy(
        image = now.image.name, crop = null,
        x = whole.left + (now.data.left - before.left) * each, y = whole.top + (now.data.top - before.top) * each,
        width = now.data.shownWide * each, height = now.data.shownHigh * each,
    )
}
