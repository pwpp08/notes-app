package io.github.pwpp08.notes.imports

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.PdfRefused
import io.github.pwpp08.notes.words.composed
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** What came of the files somebody picked. */
class ImportedFiles(val docs: List<Doc>, private val problems: List<String>, private val leftOut: Int) {
    /** Null when there is nothing to say. */
    fun summary(): String? {
        val behind = when (leftOut) {
            0 -> null
            1 -> tr("1 thing in it could not be brought along.")
            else -> tr("{0} things could not be brought along.", leftOut)
        }
        val said = when {
            docs.size + problems.size == 1 -> listOf(problems.firstOrNull(), behind)
            problems.isEmpty() -> listOf(tr("{0} files imported.", docs.size), behind)
            else -> listOf(tr("{0} of {1} files imported.", docs.size, docs.size + problems.size), problems.first(), behind)
        }
        return said.filterNotNull().joinToString(" ").ifEmpty { null }
    }
}

/**
 * Takes in PDFs and the notes of other apps, told apart by what is in them, not by their names. A
 * zip with several of them, which is how some apps export a folder, gives a document for each.
 * One bad file does not hold up the others.
 */
suspend fun LibraryStore.importFiles(
    context: Context, from: List<Uri>, spaceId: String, folderId: String?, onFile: (number: Int, of: Int) -> Unit = { _, _ -> },
): ImportedFiles {
    val docs = ArrayList<Doc>()
    val problems = ArrayList<String>()
    var leftOut = 0
    suspend fun take(uri: Uri, name: String, inside: Boolean) {
        try {
            val head = withContext(Dispatchers.IO) { headOf(context, uri) }
            if (head == null || (!isZip(head) && !isOneNote(head))) {
                refusal(head)?.let { throw ImportProblem(it) }
                docs += addPdf(pdfs.import(uri), spaceId, folderId)
                return
            }
            val work = File(context.cacheDir, "from-${newId()}")
            try {
                val file = withContext(Dispatchers.IO) { copied(context, uri, work) }
                val app = if (isOneNote(head)) NoteApp.OneNote else withContext(Dispatchers.IO) { appOf(file) }
                val packed = if (app == null && !inside) withContext(Dispatchers.IO) { unpacked(file, work) } else emptyList()
                when {
                    app != null -> importNote(context, file, app, nameFrom(name), spaceId, folderId).let {
                        docs += it.doc
                        leftOut += it.leftOut
                    }
                    packed.isEmpty() -> throw ImportProblem(tr("There are no notes in that file that Notely can read."))
                    else -> for ((called, one) in packed) take(Uri.fromFile(one), called, inside = true)
                }
            } finally {
                withContext(Dispatchers.IO + NonCancellable) { work.deleteRecursively() }
            }
        } catch (e: ImportProblem) {
            problems += told(name, e.message.orEmpty(), several = inside || from.size > 1)
        } catch (e: PdfRefused) {
            problems += told(name, e.message.orEmpty(), several = inside || from.size > 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Whatever a file trips a reader over, the ones after it still come in.
            Log.w("Import", "Not imported", e)
            problems += told(name, tr("That file could not be read. It may be damaged, or the device may be full."), several = inside || from.size > 1)
        }
    }
    from.forEachIndexed { i, uri ->
        onFile(i + 1, from.size)
        take(uri, nameOf(context, uri), inside = false)
    }
    return ImportedFiles(docs, problems, leftOut)
}

/** Among several files, a problem says which one it was. */
private fun told(name: String, problem: String, several: Boolean) = if (several) "\u201C${name.substringAfterLast('/')}\u201D: $problem" else problem

/** The first bytes of a file, or null when it cannot be opened. */
private fun headOf(context: Context, uri: Uri): ByteArray? = try {
    context.contentResolver.openInputStream(uri)?.use { from ->
        val head = ByteArray(16)
        var n = 0
        while (n < head.size) n += from.read(head, n, head.size - n).takeIf { it > 0 } ?: break
        head.copyOf(n)
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

private fun copied(context: Context, uri: Uri, work: File): File = try {
    work.mkdirs()
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Nothing to read")
    File(work, "file").also { to -> input.use { i -> to.outputStream().use { i.copyTo(it) } } }
} catch (e: IOException) {
    Log.w("Import", "Not copied", e)
    throw ImportProblem(tr("That file could not be read. It may be damaged, or the device may be full."), e)
} catch (e: SecurityException) {
    Log.w("Import", "No access", e)
    throw ImportProblem(tr("That file may not be read."), e)
}

internal suspend fun nameOf(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val shown = if (uri.scheme != "content") null else try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: RuntimeException) {
        // The app that shared it may refuse, or be gone. Reading it will say what is wrong.
        Log.w("Import", "No name", e)
        null
    }
    composed(shown ?: uri.lastPathSegment.orEmpty())
}
