package io.github.pwpp08.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Orientation
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType

@Composable
fun CreateDocumentDialog(
    library: Library,
    ask: Ask.NewDocument,
    onClose: () -> Unit,
    onCreate: (DocType, Orientation, String, spaceId: String, folderId: String?) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(ask.type) }
    var way by rememberSaveable { mutableStateOf(Orientation.Portrait) }
    var name by rememberSaveable { mutableStateOf("") }
    NotesDialog("Create ${type.label}", onClose) {
        Choices(DocType.entries - DocType.Pdf, type, { type = it }) {
            Icon(it.icon(), tint = it.tint())
            Gap(width = 10.dp)
            Txt(it.label)
        }
        Txt(if (type.paged) "Pages, one below the other" else "One endless sheet, without pages", style = NotesType.caption, color = colors.ink3)
        if (type.paged) Choices(Orientation.entries, way, { way = it }) {
            Sheet(it)
            Gap(width = 10.dp)
            Txt(it.label)
        }
        val suggested = library.untitled(type)
        Field("Name", name, suggested) { name = it }
        var spaceId by rememberSaveable { mutableStateOf(ask.spaceId) }
        var folderId by rememberSaveable { mutableStateOf(ask.folderId) }
        var choosing by rememberSaveable { mutableStateOf(false) }
        Txt("Save in", style = NotesType.caption, color = colors.ink3)
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
                .border(1.dp, colors.line, NotesShapes.button)
                .clickable(onClickLabel = "Choose where to save", role = Role.Button) { choosing = !choosing }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(library.where(spaceId, folderId), Modifier.weight(1f))
            Icon(R.drawable.ic_chevron_down, tint = colors.ink3)
        }
        if (choosing) PlaceList(library, spaceId, folderId) { space, folder ->
            spaceId = space
            folderId = folder
            choosing = false
        }
        WideButton("Create", { onCreate(type, if (type.paged) way else Orientation.Portrait, name.trim().ifEmpty { suggested }, spaceId, folderId) })
    }
}

/** A small sheet of paper, upright or on its side. */
@Composable
internal fun Sheet(way: Orientation) = Box(
    Modifier.size(if (way == Orientation.Portrait) DpSize(14.dp, 20.dp) else DpSize(20.dp, 14.dp))
        .border(1.5.dp, colors.ink2, RoundedCornerShape(2.dp)),
)

/** Every space and folder, indented to show what is inside what. */
@Composable
private fun PlaceList(
    library: Library,
    spaceId: String,
    folderId: String?,
    blocked: Set<String> = emptySet(),
    onChoose: (String, String?) -> Unit,
) = Column(Modifier.fillMaxWidth().heightIn(max = 288.dp).verticalScroll(rememberScrollState())) {
    @Composable
    fun Line(depth: Int, name: String, on: Boolean, onClick: () -> Unit, picture: @Composable () -> Unit) = Row(
        Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
            .background(if (on) colors.panel else colors.surface)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on }
            .padding(start = 12.dp + 20.dp * minOf(depth, 6), end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Txt(name, Modifier.weight(1f))
        if (on) Icon(R.drawable.ic_check, size = 16.dp)
    }

    @Composable
    fun Folders(space: Space, parent: String?, depth: Int) {
        for (f in library.foldersIn(space.id, parent)) {
            if (f.id in blocked) continue
            Line(depth, f.name, f.id == folderId, { onChoose(space.id, f.id) }) {
                Icon(R.drawable.ic_folder_filled, tint = f.color.color())
            }
            Folders(space, f.id, depth + 1)
        }
    }

    for (space in library.spaces) {
        Line(0, space.name, space.id == spaceId && folderId == null, { onChoose(space.id, null) }) { SpacePicture(space) }
        Folders(space, null, 1)
    }
}

/** Puts another document of the same space on [canvas], or a new notebook. */
@Composable
fun AddToCanvasDialog(library: Library, canvas: Doc, onClose: () -> Unit, onNew: () -> Unit, onChoose: (Doc) -> Unit) {
    @Composable
    fun Line(name: String, detail: String, onClick: () -> Unit, picture: @Composable () -> Unit) = Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(NotesShapes.button)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Column(Modifier.weight(1f)) {
            Txt(name)
            Txt(detail, style = NotesType.caption, color = colors.ink3)
        }
    }
    NotesDialog("Add to canvas", onClose) {
        Line("New notebook", "Saved beside this canvas", onNew) { Icon(R.drawable.ic_plus) }
        val docs = library.recents.filter { it.spaceId == canvas.spaceId && it.id != canvas.id }
        if (docs.isNotEmpty()) Txt("Already in this space", style = NotesType.caption, color = colors.ink3)
        Column(Modifier.fillMaxWidth().heightIn(max = 336.dp).verticalScroll(rememberScrollState())) {
            for (doc in docs) Line(doc.name, library.where(doc), { onChoose(doc) }) { Icon(doc.type.icon(), tint = doc.type.tint()) }
        }
    }
}

@Composable
fun MoveDialog(library: Library, item: Item, onClose: () -> Unit, onMove: (String, String?) -> Unit) {
    val from = when (item) {
        is Folder -> item.spaceId to item.parentId
        is Doc -> item.spaceId to item.folderId
        is Space -> return
    }
    var spaceId by rememberSaveable { mutableStateOf(from.first) }
    var folderId by rememberSaveable { mutableStateOf(from.second) }
    NotesDialog("Move \u201C${item.name}\u201D", onClose) {
        PlaceList(library, spaceId, folderId, library.blockedFor(item)) { space, folder ->
            spaceId = space
            folderId = folder
        }
        WideButton("Move here", { onMove(spaceId, folderId) }, spaceId to folderId != from)
    }
}

@Composable
fun DeleteForeverDialog(items: List<Item>, onClose: () -> Unit, onDelete: () -> Unit) {
    val what = if (items.size == 1) "\u201C${items.single().name}\u201D" else "${items.size} items"
    NotesDialog("Delete for good?", onClose) {
        Txt(
            "This deletes $what and everything inside. It cannot be undone.",
            color = colors.ink2, maxLines = 4,
        )
        WideButton("Delete", onDelete)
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
fun NameDialog(title: String, start: String, button: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    NotesDialog(title, onClose) {
        Field("Name", name, "Enter name") { name = it }
        WideButton(button, { onDone(name.trim()) }, name.isNotBlank())
    }
}

@Composable
fun YouDialog(
    library: Library,
    onClose: () -> Unit,
    onChange: (String, ThemeChoice) -> Unit,
    onAccount: () -> Unit,
    onBackup: (() -> Unit)? = null,
    version: String? = null,
    onUpdate: () -> Unit = {},
) =
    NotesDialog("Name and theme", onClose) {
        var name by rememberSaveable { mutableStateOf(library.userName) }
        Field("Your name", name, "Shown in the greeting") {
            name = it
            onChange(it, library.theme)
        }
        Txt("Theme", style = NotesType.caption, color = colors.ink3)
        Choices(ThemeChoice.entries, library.theme, { onChange(name, it) }) { Txt(it.label) }
        WideButton("Account", onAccount)
        if (onBackup != null) WideButton("Backup and sync", onBackup)
        if (version != null) {
            WideButton("Check for updates", onUpdate)
            Txt("Version $version", style = NotesType.caption, color = colors.ink3)
        }
    }

@Composable
fun NotYetDialog(ask: Ask.NotYet, onClose: () -> Unit) = NotesDialog(ask.title, onClose) {
    Txt(ask.text, Modifier.padding(bottom = 6.dp), color = colors.ink2, maxLines = 4)
    WideButton("OK", onClose)
}
