package io.github.pwpp08.notes.pdf

import android.content.Context
import android.net.Uri
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.Extra
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.reading.PageWords
import io.github.pwpp08.notes.reading.Readings
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Formats a document's recognized handwriting and typed items as plain text or Markdown. */
fun formatNoteText(
    docName: String,
    paged: Boolean,
    pages: List<Page>,
    items: List<PlacedItem>,
    handwriting: List<PageWords>,
    markdown: Boolean,
): String {
    val ordered = pages.sortedWith(compareBy({ it.position }, { it.id }))
    val hwByPage = handwriting.associateBy { it.pageId }
    val itemsByPage = items.groupBy { it.pageId }
    val out = StringBuilder()

    if (markdown) {
        out.append("# ").append(docName.ifBlank { tr("Notes") }).append("\n\n")
    } else {
        out.append(docName.ifBlank { tr("Notes") }).append("\n\n")
    }

    for ((index, page) in ordered.withIndex()) {
        val hwLines = hwByPage[page.id]?.lines
            ?.sortedBy { line -> line.words.minOfOrNull { it.box.top } ?: 0f }
            ?.map { line -> line.words.joinToString(" ") { it.text }.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val pageItems = itemsByPage[page.id].orEmpty().sortedWith(compareBy({ it.y }, { it.x }))
        val itemBlocks = buildList {
            for (item in pageItems) {
                val data = item.data ?: continue
                when (val extra = Extra.of(data)) {
                    is Words -> extra.text.trim().takeIf { it.isNotEmpty() }?.let(::add)
                    else -> {
                        val table = Digital.of(data)
                        if (table != null) {
                            add(formatTable(table, markdown))
                        }
                    }
                }
            }
        }

        if (hwLines.isEmpty() && itemBlocks.isEmpty()) continue

        if (paged && ordered.size > 1) {
            if (markdown) {
                out.append("## ").append(tr("Page {0}", index + 1)).append("\n\n")
            } else {
                out.append("--- ").append(tr("Page {0}", index + 1)).append(" ---\n\n")
            }
        }

        if (hwLines.isNotEmpty()) {
            out.append(hwLines.joinToString("\n")).append("\n\n")
        }
        for (block in itemBlocks) {
            out.append(block).append("\n\n")
        }
    }

    return out.toString().trimEnd() + "\n"
}

private fun formatTable(table: Digital, markdown: Boolean): String {
    val lines = mutableListOf<String>()
    if (table.title.isNotBlank()) {
        lines += if (markdown) "### ${table.title.trim()}" else table.title.trim()
    }
    if (table.columns.isNotEmpty()) {
        if (markdown) {
            lines += "| " + table.columns.joinToString(" | ") + " |"
            lines += "| " + table.columns.joinToString(" | ") { "---" } + " |"
            for (row in table.rows) {
                lines += "| " + row.joinToString(" | ") + " |"
            }
        } else {
            lines += table.columns.joinToString("\t")
            for (row in table.rows) {
                lines += row.joinToString("\t")
            }
        }
    }
    return lines.joinToString("\n")
}

/** Writes a document locally as `.txt` or `.md` using recognized handwriting and typed items. */
suspend fun exportNoteText(
    context: Context,
    doc: Doc,
    ink: InkStore,
    readings: Readings?,
    markdown: Boolean,
    to: Uri,
) = withContext(Dispatchers.IO) {
    val contents = ink.open(doc.id)
    val hw = try {
        readings?.textOf(doc.id).orEmpty()
    } catch (_: Exception) {
        emptyList()
    }
    val text = formatNoteText(doc.name, doc.type.paged, contents.pages, contents.items, hw, markdown)
    val stream = context.contentResolver.openOutputStream(to, "wt")
        ?: throw IOException("Cannot write there")
    stream.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
}
