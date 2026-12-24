package io.github.pwpp08.notes.ui.page

import android.content.Context
import android.graphics.Color
import io.github.pwpp08.notes.ai.webp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.pdf.Pdfs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pixels on the long side of a whole page. Handwriting stays readable and a picture stays small. */
internal const val PAGE_MOST = 1536f

/** The widest part of a canvas that still fits a picture with readable writing. */
private const val WIDEST = 2600f

/** Whole pages of a document that need not be open, for the tutor. On a canvas, the part written on last. */
suspend fun pagePictures(context: Context, pdfs: Pdfs, doc: Doc, contents: InkStore.Contents, pageIds: List<String>): List<ByteArray> {
    val editor = withContext(Dispatchers.Default) {
        PageEditor(contents.pages, contents.strokes, contents.items, Color.BLACK) { error("Only looked at") }
    }
    val pdf = doc.pdf?.let { pdfs.open(it) }
    try {
        val leaves = editor.leaves.filter { it.page.id in pageIds }
        return leaves.mapNotNull { leaf ->
            val area = if (doc.type.paged) leaf.bounds else editor.lastWritten() ?: return@mapNotNull null
            pictureOf(context, editor, doc.type, area, PAGE_MOST, pdf, listOf(leaf)).webp()
        }
    } finally {
        pdf?.close()
    }
}

/** Around the newest ink, as far back in time as fits in one picture. */
private fun PageEditor.lastWritten(): Bounds? {
    var area: Bounds? = null
    for (mark in marks.sortedByDescending { it.row.changedAt }) {
        val reach = mark.reach ?: continue
        val both = area?.plus(reach) ?: reach
        if (area != null && maxOf(both.right - both.left, both.bottom - both.top) > WIDEST) break
        area = both
    }
    return area?.grown(40f)
}
