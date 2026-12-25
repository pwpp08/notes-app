package io.github.pwpp08.notes.desktop

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.jetbrains.skia.Image
import java.io.File

/** Pictures by name and pages of one PDF, read in the background. Asking for one that is not there yet gives null and shows it later. */
class Pictures(private val files: File, private val scope: CoroutineScope) {
    private val images = mutableStateMapOf<String, ImageBitmap?>()

    /** [folder] is one of the folders of sync, such as images. */
    fun image(folder: String, name: String): ImageBitmap? {
        val file = File(files, "$folder/$name")
        if (name in images) return images[name]
        // It may still be on its way, and is looked for again the next time something is drawn.
        if (!file.exists()) return null
        scope.launch(Dispatchers.IO) {
            val picture = runCatching { Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap() }.getOrNull()
            images[name] = picture
        }
        return null
    }

    /** One PDF. Close it with [close]. */
    inner class Pdf(name: String) {
        private val file = File(files, "pdfs/$name")
        private val turn = Mutex()
        private var open: PDDocument? = null
        private val pages = mutableStateMapOf<Int, ImageBitmap>()
        private val sharpness = HashMap<Int, Float>()
        private var recent = ArrayDeque<Int>()
        val missing get() = !file.exists()

        /** The page's picture, at first perhaps a coarse one. [width] is how many pixels it covers. */
        fun page(index: Int, width: Float): ImageBitmap? {
            val wanted = (width * 1.05f).coerceIn(300f, 3000f)
            if ((sharpness[index] ?: 0f) < wanted * 0.8f && !missing) {
                sharpness[index] = wanted
                scope.launch(Dispatchers.IO) {
                    turn.withLock {
                        val picture = runCatching {
                            val pdf = open ?: Loader.loadPDF(file).also { open = it }
                            val paper = pdf.getPage(index).run { if (rotation % 180 == 0) cropBox.width else cropBox.height }
                            PDFRenderer(pdf).renderImage(index, wanted / paper, ImageType.RGB).toComposeImageBitmap()
                        }.getOrNull() ?: return@withLock
                        pages[index] = picture
                        recent.remove(index)
                        recent.addLast(index)
                        // A page is several megabytes, and a textbook has hundreds.
                        if (recent.size > 12) recent.removeFirst().let {
                            pages.remove(it)
                            sharpness.remove(it)
                        }
                    }
                }
            }
            return pages[index]
        }

        fun close() {
            scope.launch(Dispatchers.IO) {
                turn.withLock {
                    open?.close()
                    open = null
                }
            }
        }
    }
}
