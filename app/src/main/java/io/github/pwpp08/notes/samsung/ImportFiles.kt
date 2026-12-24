package io.github.pwpp08.notes.samsung

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.pdf.PdfRefused
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** What came of the files somebody picked. */
class ImportedFiles(val docs: List<Doc>, private val problems: List<String>, private val leftOut: Int) {
    /** Null when there is nothing to say. */
    fun summary(): String? {
        val behind = when (leftOut) {
            0 -> null
            1 -> "1 thing in it could not be brought along."
            else -> "$leftOut things could not be brought along."
        }
        val said = when {
            docs.size + problems.size == 1 -> listOf(problems.firstOrNull(), behind)
            problems.isEmpty() -> listOf("${docs.size} files imported.", behind)
            else -> listOf("${docs.size} of ${docs.size + problems.size} files imported.", problems.first(), behind)
        }
        return said.filterNotNull().joinToString(" ").ifEmpty { null }
    }
}

/** Takes in PDFs and Samsung notes, told apart by what is in them. One bad file does not hold up the others. */
suspend fun LibraryStore.importFiles(context: Context, from: List<Uri>, spaceId: String, folderId: String?): ImportedFiles {
    val docs = ArrayList<Doc>()
    val problems = ArrayList<String>()
    var leftOut = 0
    for (uri in from) try {
        if (isZip(context, uri)) {
            val note = importSamsung(context, uri, nameFrom(nameOf(context, uri)), spaceId, folderId)
            docs += note.doc
            leftOut += note.leftOut
        } else docs += addPdf(pdfs.import(uri), spaceId, folderId)
    } catch (e: SamsungProblem) {
        problems += e.message.orEmpty()
    } catch (e: PdfRefused) {
        problems += e.message.orEmpty()
    }
    return ImportedFiles(docs, problems, leftOut)
}

private suspend fun isZip(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { it.read() == 'P'.code && it.read() == 'K'.code } == true
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

private suspend fun nameOf(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val shown = if (uri.scheme != "content") null else {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }
    shown ?: uri.lastPathSegment.orEmpty()
}
