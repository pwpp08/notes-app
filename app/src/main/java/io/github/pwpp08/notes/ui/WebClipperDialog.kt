package io.github.pwpp08.notes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.byName
import io.github.pwpp08.notes.words.tr

/** Picker shown when a web URL is shared into Notely from a browser. */
@Composable
fun WebClipperDialog(
    url: String,
    initialTitle: String?,
    library: Library,
    openDocName: String?,
    onOpenAsWidget: () -> Unit,
    onSaveToFolder: (title: String, spaceId: String, folderId: String?, type: DocType) -> Unit,
    onClose: () -> Unit,
) {
    val spaces = library.spaces
    var title by remember(url, initialTitle) { mutableStateOf(initialTitle.orEmpty().ifBlank { url.removePrefix("https://").removePrefix("http://").take(48) }) }
    var spaceId by remember { mutableStateOf(spaces.firstOrNull()?.id.orEmpty()) }
    var folderId by remember(spaceId) { mutableStateOf<String?>(null) }
    var docType by remember { mutableStateOf(DocType.Notebook) }
    val folders = library.folders.filter { it.spaceId == spaceId }.sortedWith(compareBy(byName()) { it.name })

    NotesDialog(tr("Save web link"), onClose) {
        Txt(url, style = NotesType.caption, color = colors.ink3, maxLines = 2)
        if (openDocName != null) {
            WideButton(tr("Open as web widget"), {
                onOpenAsWidget()
                onClose()
            })
        }
        Field(tr("Title"), title, tr("Note title")) { title = it }
        if (spaces.size > 1) {
            Txt(tr("Space"), style = NotesType.caption, color = colors.ink3)
            Choices(spaces, spaces.find { it.id == spaceId } ?: spaces.first(), { spaceId = it.id }) {
                Txt(it.name, style = NotesType.caption)
            }
        }
        if (folders.isNotEmpty()) {
            Txt(tr("Folder"), style = NotesType.caption, color = colors.ink3)
            val options = listOf<String?>(null) + folders.map { it.id }
            Choices(options.take(4), folderId, { folderId = it }) { id ->
                Txt(folders.find { it.id == id }?.name ?: tr("Top level"), style = NotesType.caption)
            }
        }
        Txt(tr("Save as"), style = NotesType.caption, color = colors.ink3)
        Choices(listOf(DocType.Notebook, DocType.Canvas), docType, { docType = it }) {
            Txt(if (it == DocType.Canvas) tr("Canvas") else tr("Notebook"), style = NotesType.caption)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (openDocName != null) {
                Button(tr("Save link"), {
                    if (spaceId.isNotEmpty()) {
                        onSaveToFolder(title.trim().ifEmpty { url }, spaceId, folderId, docType)
                        onClose()
                    }
                })
            } else {
                WideButton(tr("Save link"), {
                    if (spaceId.isNotEmpty()) {
                        onSaveToFolder(title.trim().ifEmpty { url }, spaceId, folderId, docType)
                        onClose()
                    }
                })
            }
        }
    }
}
