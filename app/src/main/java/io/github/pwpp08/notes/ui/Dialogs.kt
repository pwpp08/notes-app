package io.github.pwpp08.notes.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.theme.NotesType

@Composable
fun CreateDocumentDialog(
    library: Library,
    ask: Ask.NewDocument,
    onClose: () -> Unit,
    onCreate: (DocType, String, spaceId: String, folderId: String?) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(ask.type) }
    var name by rememberSaveable { mutableStateOf("") }
    NotesDialog("Create ${type.label}", onClose) {
        Choices(DocType.entries, type, { type = it }) {
            Icon(it.icon(), tint = it.tint())
            Gap(width = 10.dp)
            Txt(it.label)
        }
        val suggested = library.untitled(type)
        Field("Name", name, suggested) { name = it }
        val where = listOfNotNull(library.space(ask.spaceId)?.name) + library.path(ask.folderId).map { it.name }
        Txt("Saves in ${where.joinToString(" / ")}", style = NotesType.caption, color = colors.ink3, maxLines = 2)
        WideButton("Create", { onCreate(type, name.trim().ifEmpty { suggested }, ask.spaceId, ask.folderId) })
    }
}

@Composable
fun CreateFolderDialog(onClose: () -> Unit, onCreate: (String, FolderColor) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf(FolderColor.Blue) }
    NotesDialog("Create Folder", onClose) {
        Field("Name", name, "Enter name") { name = it }
        Txt("Color", style = NotesType.caption, color = colors.ink3)
        Choices(FolderColor.entries, color, { color = it }) {
            Icon(R.drawable.ic_folder_filled, tint = it.color())
            Gap(width = 8.dp)
            Txt(it.name)
        }
        WideButton("Create", { onCreate(name.trim(), color) }, name.isNotBlank())
    }
}

@Composable
fun CreateSpaceDialog(onClose: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    NotesDialog("Create Space", onClose) {
        Field("Name", name, "Enter name") { name = it }
        WideButton("Create", { onCreate(name.trim()) }, name.isNotBlank())
    }
}

@Composable
fun YouDialog(library: Library, onClose: () -> Unit, onChange: (String, ThemeChoice) -> Unit) =
    NotesDialog("Name and theme", onClose) {
        var name by rememberSaveable { mutableStateOf(library.userName) }
        Field("Your name", name, "Shown in the greeting") {
            name = it
            onChange(it, library.theme)
        }
        Txt("Theme", style = NotesType.caption, color = colors.ink3)
        Choices(ThemeChoice.entries, library.theme, { onChange(name, it) }) { Txt(it.label) }
    }

@Composable
fun NotYetDialog(ask: Ask.NotYet, onClose: () -> Unit) = NotesDialog(ask.title, onClose) {
    Txt(ask.text, Modifier.padding(bottom = 6.dp), color = colors.ink2, maxLines = 4)
    WideButton("OK", onClose)
}
