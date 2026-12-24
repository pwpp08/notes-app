package io.github.pwpp08.notes.pdf

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageTree
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.pwpp08.notes.ui.page.Bounds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.Writer
import java.text.Normalizer
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** Text as it is compared: no capitals, no accents, ligatures taken apart. */
fun searchable(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()

/**
 * The words of one page and where each letter is. [boxes] has left, top, right and bottom for
 * every letter of [text], in shares of the page from 0 to [WHOLE]. A letter without a place, such
 * as the space at the end of a line, has an empty box.
 */
class PageText(val text: String, private val boxes: ShortArray) {
    init {
        require(boxes.size == 4 * text.length)
    }

    /** Where [words] stands on the page, one list of boxes per find and one box per line. */
    fun find(words: String): List<List<Bounds>> = buildList {
        if (words.isEmpty()) return@buildList
        var at = text.indexOf(words)
        while (at >= 0) {
            add(lines(at, at + words.length))
            at = text.indexOf(words, at + words.length)
        }
    }

    private fun lines(from: Int, to: Int): List<Bounds> {
        val lines = mutableListOf<Bounds>()
        for (i in from until to) {
            val (left, top, right, bottom) = List(4) { boxes[4 * i + it] / WHOLE }
            if (right <= left) continue
            val box = Bounds(left, top, right, bottom)
            val line = lines.lastOrNull()
            // The same line when their middles are at each other's height and it goes on to the right.
            if (line != null && box.centerY in line.top..line.bottom && left >= line.left) lines[lines.lastIndex] = line + box
            else lines += box
        }
        return lines
    }

    fun write(out: DataOutputStream) {
        out.writeInt(text.length)
        for (c in text) out.writeChar(c.code)
        for (b in boxes) out.writeShort(b.toInt())
    }

    companion object {
        const val WHOLE = 32_000f

        fun read(from: DataInputStream): PageText {
            val length = from.readInt()
            return PageText(String(CharArray(length) { from.readChar() }), ShortArray(4 * length) { from.readShort() })
        }
    }
}

/** Puts a page's text together letter by letter. */
class PageTextMaker {
    private val text = StringBuilder()
    private var boxes = ShortArray(4096)

    /** [letter] may turn into several, such as a ligature, which then share the place. */
    fun add(letter: String, left: Float, top: Float, right: Float, bottom: Float) {
        for (c in searchable(letter)) {
            if (c.isWhitespace()) gap() else put(c, left, top, right, bottom)
        }
    }

    /** A space or the end of a line; several in a row count as one. */
    fun gap() {
        if (text.isNotEmpty() && text.last() != ' ') put(' ', 0f, 0f, 0f, 0f)
    }

    private fun put(c: Char, left: Float, top: Float, right: Float, bottom: Float) {
        val at = 4 * text.length
        if (at + 4 > boxes.size) boxes = boxes.copyOf(2 * boxes.size)
        boxes[at] = share(left)
        boxes[at + 1] = share(top)
        boxes[at + 2] = share(right)
        boxes[at + 3] = share(bottom)
        text.append(c)
    }

    private fun share(of: Float) = (of.coerceIn(0f, 1f) * PageText.WHOLE).toInt().toShort()

    fun done() = PageText(text.toString(), boxes.copyOf(4 * text.length))
}

/** What was typed, on one page of the PDF. */
class PdfFind(val pdfPage: Int, val boxes: List<Bounds>)

/**
 * All words of a PDF. Read once in the background, page by page, and kept in [kept], which can be
 * made again at any time. Search works on the pages read so far.
 */
class PdfText(private val context: Context, private val file: File, private val kept: File, private val scope: CoroutineScope) {
    /** How many pages have been read; goes up while reading. */
    var read by mutableIntStateOf(0)
        private set
    var state by mutableStateOf(State.New)
        private set

    enum class State { New, Reading, Done, Failed }

    @Volatile private var pages: List<PageText> = emptyList()

    /** Starts reading unless that was done before. */
    fun start() {
        if (state == State.Reading || state == State.Done) return
        state = State.Reading
        scope.launch(Dispatchers.Main) {
            val arrived = Channel<PageText>(Channel.UNLIMITED)
            launch(Dispatchers.IO) {
                try {
                    if (!load(arrived)) {
                        val all = mutableListOf<PageText>()
                        extract { page ->
                            all += page
                            arrived.trySend(page)
                        }
                        keep(all)
                    }
                    arrived.close()
                } catch (e: Exception) {
                    arrived.close(e)
                } catch (e: OutOfMemoryError) {
                    arrived.close(e)
                }
            }
            val list = ArrayList<PageText>()
            try {
                for (page in arrived) {
                    list += page
                    // Whoever searches now keeps the list they started with.
                    if (list.size % 20 == 0) publish(list)
                }
                publish(list)
                state = State.Done
            } catch (e: Exception) {
                Log.w("PdfText", "The words could not be read", e)
                publish(list)
                state = State.Failed
            } catch (e: OutOfMemoryError) {
                Log.w("PdfText", "Too large to read the words", e)
                publish(list)
                state = State.Failed
            }
        }
    }

    private fun publish(list: List<PageText>) {
        pages = ArrayList(list)
        read = list.size
    }

    /** Everywhere [words] stands, in the PDF's own order. Stops at [most], which nobody would step through. */
    fun search(words: String, most: Int = 2000): List<PdfFind> {
        val wanted = searchable(words).split(' ', '\n', '\t').filter { it.isNotEmpty() }.joinToString(" ")
        if (wanted.isEmpty()) return emptyList()
        return pages.asSequence().withIndex()
            .flatMap { (i, page) -> page.find(wanted).asSequence().map { PdfFind(i, it) } }
            .take(most).toList()
    }

    private fun load(to: Channel<PageText>): Boolean {
        if (!kept.exists()) return false
        return try {
            DataInputStream(InflaterInputStream(kept.inputStream()).buffered()).use { from ->
                if (from.readInt() != FORMAT) return false
                val pages = List(from.readInt()) { PageText.read(from) }
                for (page in pages) to.trySend(page)
            }
            true
        } catch (e: IOException) {
            Log.w("PdfText", "Reading the words again", e)
            false
        }
    }

    private fun keep(pages: List<PageText>) {
        kept.parentFile?.mkdirs()
        val aside = File(kept.path + ".part")
        DataOutputStream(DeflaterOutputStream(aside.outputStream()).buffered()).use { out ->
            out.writeInt(FORMAT)
            out.writeInt(pages.size)
            for (page in pages) page.write(out)
        }
        aside.renameTo(kept)
    }

    private fun extract(onPage: (PageText) -> Unit) {
        PDFBoxResourceLoader.init(context)
        // Large PDFs are worked on from a file rather than from memory.
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)).use { pdf ->
            Reader(onPage).writeText(pdf, NoWriter)
        }
    }

    private class Reader(private val onPage: (PageText) -> Unit) : PDFTextStripper() {
        private var maker = PageTextMaker()

        init {
            // The pages are counted here, so the parent's own count stays at 0.
            startPage = 0
        }

        /** The parent leaves out empty pages, which would shift all later ones. */
        override fun processPages(pages: PDPageTree) {
            for ((i, page) in pages.withIndex()) {
                maker = PageTextMaker()
                try {
                    if (page.hasContents()) processPage(page)
                } catch (e: Exception) {
                    // One damaged page is no reason to do without the others.
                    Log.w("PdfText", "Page $i skipped", e)
                }
                onPage(maker.done())
            }
        }

        override fun writeString(text: String, positions: List<TextPosition>) {
            for (p in positions) {
                val upright = p.rotation % 180 == 0
                val wide = if (upright) p.pageWidth else p.pageHeight
                val tall = if (upright) p.pageHeight else p.pageWidth
                val high = p.height.coerceAtLeast(p.fontSizeInPt * 0.6f)
                maker.add(p.unicode ?: continue, p.x / wide, (p.y - 1.15f * high) / tall, (p.x + p.width) / wide, (p.y + 0.3f * high) / tall)
            }
        }

        override fun writeWordSeparator() = maker.gap()
        override fun writeLineSeparator() = maker.gap()
    }

    private object NoWriter : Writer() {
        override fun write(chars: CharArray, from: Int, length: Int) = Unit
        override fun flush() = Unit
        override fun close() = Unit
    }

    private companion object {
        const val FORMAT = 1
    }
}
