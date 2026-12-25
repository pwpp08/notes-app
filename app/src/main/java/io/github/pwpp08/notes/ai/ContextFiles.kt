package io.github.pwpp08.notes.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.tr
import org.w3c.dom.Element
import org.xml.sax.SAXException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

private const val WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
private const val SLIDES = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
private const val MAX_FILE = 20_000_000L

/** What the file picker offers. Text covers Markdown, code and CSV. */
val contextTypes = arrayOf("application/pdf", "image/png", "image/jpeg", "image/webp", "text/*", WORD, SLIDES)

/** Copies a chosen file into [folder]. Word and PowerPoint become plain text, which is all Gemini can read of them. */
fun copyIn(context: Context, from: Uri, folder: File, ownerId: String, now: Long): ContextFile {
    val name = context.contentResolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: from.lastPathSegment?.substringAfterLast('/') ?: tr("File")
    // Some apps hand over a file without saying what it is.
    val given = context.contentResolver.getType(from)?.takeIf { it != "application/octet-stream" }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()).orEmpty()
    val id = newId()
    val file = File(folder, id)
    folder.mkdirs()
    try {
        val input = context.contentResolver.openInputStream(from) ?: throw IOException("Nothing to read")
        input.use { source -> file.outputStream().use { to -> Limited(source).copyTo(to) } }
        val type = when {
            given == WORD || given == SLIDES -> {
                val text = officeText(file)
                if (text.isBlank()) throw TutorProblem(tr("There is no text in \u201C{0}\u201D to read.", name))
                file.writeText(text)
                "text/plain"
            }
            given.startsWith("text/") -> "text/plain"
            given in contextTypes -> given
            else -> throw TutorProblem(tr("The tutor can read PDFs, pictures, text, Word and PowerPoint."))
        }
        if (file.length() == 0L) throw TutorProblem(tr("\u201C{0}\u201D is empty.", name))
        return ContextFile(id, ownerId, name.take(200), type, file.length(), createdAt = now)
    } catch (e: Exception) {
        file.delete()
        throw when (e) {
            is TutorProblem -> e
            is IOException, is SecurityException, is SAXException -> TutorProblem(tr("\u201C{0}\u201D could not be read.", name), cause = e)
            else -> e
        }
    }
}

private class Limited(source: InputStream) : FilterInputStream(source) {
    private var left = MAX_FILE
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
        left -= maxOf(it, 0)
        if (left < 0) throw TutorProblem(tr("That file is larger than 20 MB."))
    }
}

private val slideName = Regex("ppt/slides/slide(\\d+)\\.xml")
private const val MAX_PART = 30_000_000L

/** The words in a Word or PowerPoint file, a line for each paragraph. */
internal fun officeText(file: File): String = ZipFile(file).use { zip ->
    fun paragraphs(name: String): List<String> {
        val entry = zip.getEntry(name) ?: return emptyList()
        if (entry.size > MAX_PART) throw ZipException("$name is too large")
        val xml = zip.getInputStream(entry).use { DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(it) }
        val all = xml.getElementsByTagNameNS("*", "p")
        return (0 until all.length).map { i ->
            val words = (all.item(i) as Element).getElementsByTagNameNS("*", "t")
            (0 until words.length).joinToString("") { words.item(it).textContent }
        }.filter { it.isNotBlank() }
    }

    val slides = zip.entries().asSequence().mapNotNull { slideName.matchEntire(it.name) }
        .map { it.groupValues[1].toInt() }.sorted().toList()
    if (slides.isEmpty()) paragraphs("word/document.xml").joinToString("\n")
    else slides.joinToString("\n\n") { n -> (listOf("Slide $n") + paragraphs("ppt/slides/slide$n.xml")).joinToString("\n") }
}
