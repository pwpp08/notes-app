package io.github.pwpp08.notes.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** Longest side of a kept picture, in pixels. */
const val LONGEST_IMAGE = 4096

/** The size to keep a picture at: as it is, or shrunk evenly until it fits. */
fun shrunk(width: Int, height: Int, longest: Int = LONGEST_IMAGE): Pair<Int, Int> {
    val by = minOf(1f, longest.toFloat() / maxOf(width, height))
    return maxOf(1, (width * by).roundToInt()) to maxOf(1, (height * by).roundToInt())
}

/** A picture that is ready to be placed: [name] is its file in filesDir/images. */
class StoredImage(val name: String, val width: Int, val height: Int)

/** Pictures placed on pages. Each is copied in once, upright, and its file is never rewritten. */
class ImageFiles(private val context: Context) {
    private val folder: File = folder(context)

    /** Null when the picture cannot be read. */
    suspend fun add(source: Uri): StoredImage? = add { ImageDecoder.createSource(context.contentResolver, source) }

    suspend fun add(source: File): StoredImage? = add { ImageDecoder.createSource(source) }

    /** Keeps every pixel as it is, for snapshots with text in them. */
    suspend fun add(bitmap: Bitmap): StoredImage = withContext(Dispatchers.IO) {
        val (w, h) = shrunk(bitmap.width, bitmap.height)
        write(if (w == bitmap.width && h == bitmap.height) bitmap else bitmap.scale(w, h), lossless = true)
    }

    private suspend fun add(source: () -> ImageDecoder.Source): StoredImage? = withContext(Dispatchers.IO) {
        try {
            var type = ""
            // Turns a photo upright by itself, and never holds more of it than is kept.
            val bitmap = ImageDecoder.decodeBitmap(source()) { d, info, _ ->
                type = info.mimeType
                val (w, h) = shrunk(info.size.width, info.size.height)
                d.setTargetSize(w, h)
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            write(bitmap, lossless = bitmap.hasAlpha() || type == "image/png").also { bitmap.recycle() }
        } catch (e: IOException) {
            Log.w("ImageFiles", "Picture could not be read", e)
            null
        } catch (e: SecurityException) {
            Log.w("ImageFiles", "Picture may not be read", e)
            null
        }
    }

    private fun write(bitmap: Bitmap, lossless: Boolean): StoredImage {
        folder.mkdirs()
        val file = File(folder, newId() + if (lossless) ".png" else ".jpg")
        val format = if (lossless) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val done = try {
            file.outputStream().use { bitmap.compress(format, 92, it) }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        if (!done) {
            file.delete()
            throw IOException("Picture could not be written")
        }
        return StoredImage(file.name, bitmap.width, bitmap.height)
    }

    companion object {
        fun folder(context: Context) = File(context.filesDir, "images")
    }
}
