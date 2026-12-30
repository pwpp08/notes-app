package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.settings.OverrideSource
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.settings.ToolWheelSlots
import io.github.pwpp08.notes.settings.ToolbarSlots
import io.github.pwpp08.notes.settings.ToolbarTool
import io.github.pwpp08.notes.settings.WheelTool
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

fun ToolbarTool.icon(): Int = when (this) {
    ToolbarTool.Widgets -> R.drawable.ic_grid_2x2_plus
    ToolbarTool.Paper -> R.drawable.ic_sliders_horizontal
    ToolbarTool.Pen -> R.drawable.ic_pen_tool
    ToolbarTool.Highlighter -> R.drawable.ic_highlighter
    ToolbarTool.Eraser -> R.drawable.ic_eraser
    ToolbarTool.Lasso -> R.drawable.ic_lasso
    ToolbarTool.Snapshot -> R.drawable.ic_snapshot
    ToolbarTool.Image -> R.drawable.ic_image
    ToolbarTool.Undo -> R.drawable.ic_undo_2
    ToolbarTool.Redo -> R.drawable.ic_redo_2
    ToolbarTool.Ask -> R.drawable.ic_sparkles
    ToolbarTool.Record -> R.drawable.ic_mic
    ToolbarTool.Search -> R.drawable.ic_text_search
    ToolbarTool.ScanPaper -> R.drawable.ic_scan
    ToolbarTool.AttachPdf -> R.drawable.ic_paperclip
    ToolbarTool.AddNotebook -> R.drawable.ic_book_plus
    ToolbarTool.WriteTogether -> R.drawable.ic_users
    ToolbarTool.MoreTools -> R.drawable.ic_circle_plus
    ToolbarTool.SidePanel -> R.drawable.ic_panel_left
    ToolbarTool.DocMore -> R.drawable.ic_ellipsis
    ToolbarTool.Home -> R.drawable.ic_house
    ToolbarTool.Back -> R.drawable.ic_arrow_left
}

/** Human-readable description of where an effective toolbar or wheel layout came from. */
fun OverrideSource.describe(library: Library): String = when (this) {
    OverrideSource.App -> tr("As in Settings")
    OverrideSource.Doc -> tr("Only here")
    is OverrideSource.Folder -> library.folder(folderId)?.let { tr("From folder {0}", it.name) } ?: tr("From folder")
}

/** Reusable chip toggle + ordered list editor for either toolbar or toolwheel slots. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SlotsEditor(
    all: List<T>,
    chosen: List<T>,
    label: (T) -> String,
    icon: (T) -> Int,
    onToggle: (T) -> Unit,
    onMove: (T, Int) -> Unit,
    onReset: (() -> Unit)? = null,
    resetLabel: String = tr("Reset"),
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (item in all) {
            val on = item in chosen
            Row(
                Modifier.heightIn(min = 38.dp)
                    .clip(NotesShapes.chip)
                    .background(if (on) colors.panel else colors.surface)
                    .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.chip)
                    .clickable(role = Role.Checkbox) { onToggle(item) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon(item), tint = if (on) colors.ink else colors.ink3, size = 14.dp)
                Txt(label(item), style = NotesType.caption, color = if (on) colors.ink else colors.ink2)
            }
        }
    }
    Txt(tr("Order"), style = NotesType.caption, color = colors.ink3)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        chosen.forEachIndexed { index, item ->
            Row(
                Modifier.fillMaxWidth()
                    .clip(NotesShapes.button)
                    .background(colors.panel)
                    .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon(item), tint = colors.ink, size = 16.dp)
                Txt(label(item), Modifier.weight(1f), NotesType.caption, colors.ink)
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .clickable(enabled = index > 0, role = Role.Button) { onMove(item, -1) }
                        .semantics { contentDescription = tr("Move {0} earlier", label(item)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(R.drawable.ic_chevron_left, tint = if (index > 0) colors.ink2 else colors.disabled, size = 16.dp)
                }
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .clickable(enabled = index < chosen.lastIndex, role = Role.Button) { onMove(item, 1) }
                        .semantics { contentDescription = tr("Move {0} later", label(item)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(R.drawable.ic_chevron_right, tint = if (index < chosen.lastIndex) colors.ink2 else colors.disabled, size = 16.dp)
                }
            }
        }
    }
    if (onReset != null) Row {
        Button(resetLabel, onReset)
    }
}

@Composable
fun ToolbarSlotsEditor(
    slots: ToolbarSlots,
    onChange: (ToolbarSlots) -> Unit,
    onReset: (() -> Unit)? = null,
    resetLabel: String = tr("Reset to default"),
) {
    Txt(tr("Toolbar tools ({0}–{1})", ToolbarSlots.MIN, ToolbarSlots.MAX), style = NotesType.caption, color = colors.ink3)
    SlotsEditor(
        all = ToolbarTool.entries,
        chosen = slots.slots,
        label = { it.label },
        icon = { it.icon() },
        onToggle = { onChange(slots.toggle(it)) },
        onMove = { tool, by -> onChange(slots.move(tool, by)) },
        onReset = onReset,
        resetLabel = resetLabel,
    )
}

@Composable
fun WheelSlotsEditor(
    slots: ToolWheelSlots,
    onChange: (ToolWheelSlots) -> Unit,
    onReset: (() -> Unit)? = null,
    resetLabel: String = tr("Reset to default"),
) {
    Txt(tr("Wheel tools ({0}–{1})", ToolWheelSlots.MIN, ToolWheelSlots.MAX), style = NotesType.caption, color = colors.ink3)
    SlotsEditor(
        all = WheelTool.entries,
        chosen = slots.slots,
        label = { it.label },
        icon = { it.icon() },
        onToggle = { onChange(slots.toggle(it)) },
        onMove = { tool, by -> onChange(slots.move(tool, by)) },
        onReset = onReset,
        resetLabel = resetLabel,
    )
}

/** Dialog for overriding default toolbar and flick-up toolwheel settings on a folder. */
@Composable
fun FolderToolsDialog(
    folder: Folder,
    library: Library,
    settings: Settings,
    onClose: () -> Unit,
) {
    val parentChain = library.path(folder.parentId).asReversed().map { it.id }
    val (inheritedToolbar, inheritedToolbarSource) = settings.resolveFolderToolbar(parentChain)
    val customToolbar = settings.toolbarForFolder(folder.id)
    val (inheritedWheel, inheritedWheelSource) = settings.resolveFolderWheel(parentChain)
    val customWheel = settings.wheelForFolder(folder.id)

    NotesDialog(tr("Toolbar & wheel"), onClose, wide = 520.dp) {
        Txt(folder.name, style = NotesType.bodyStrong, color = colors.ink)
        Toggle(
            tr("Custom toolbar for this folder"),
            customToolbar != null,
            inheritedToolbarSource.describe(library),
        ) { on ->
            settings.setToolbarForFolder(folder.id, if (on) inheritedToolbar else null)
        }
        if (customToolbar != null) {
            ToolbarSlotsEditor(
                slots = customToolbar,
                onChange = { settings.setToolbarForFolder(folder.id, it) },
                onReset = { settings.setToolbarForFolder(folder.id, null) },
                resetLabel = tr("Use inherited"),
            )
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(colors.line).size(1.dp))
        Toggle(
            tr("Custom wheel for this folder"),
            customWheel != null,
            inheritedWheelSource.describe(library),
        ) { on ->
            settings.setWheelForFolder(folder.id, if (on) inheritedWheel else null)
        }
        if (customWheel != null) {
            WheelSlotsEditor(
                slots = customWheel,
                onChange = { settings.setWheelForFolder(folder.id, it) },
                onReset = { settings.setWheelForFolder(folder.id, null) },
                resetLabel = tr("Use inherited"),
            )
        }
    }
}

@Composable
internal fun OverrideRow(title: String, sourceText: String, icon: Int, onClick: () -> Unit) {
    Txt(title, style = NotesType.caption, color = colors.ink3)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = colors.ink2)
        Column(Modifier.weight(1f)) {
            Txt(title)
            Txt(sourceText, style = NotesType.caption, color = colors.ink3)
        }
        Icon(R.drawable.ic_arrow_right, tint = colors.ink3, size = 16.dp)
    }
}

@Composable
internal fun ToolbarOverridePage(
    docId: String,
    folderChain: List<String>,
    library: Library,
    settings: Settings,
    onBack: () -> Unit,
) {
    val own = settings.toolbarForDoc(docId)
    val (inherited, inheritedSource) = settings.resolveFolderToolbar(folderChain)
    val active = own ?: inherited
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(R.drawable.ic_arrow_left, tr("Back"), onBack)
        Txt(tr("Toolbar"), style = NotesType.bodyStrong)
    }
    Txt(
        if (own == null) inheritedSource.describe(library) else tr("Only here"),
        style = NotesType.caption,
        color = colors.ink3,
    )
    ToolbarSlotsEditor(
        slots = active,
        onChange = { settings.setToolbarForDoc(docId, it) },
        onReset = if (own != null) ({ settings.setToolbarForDoc(docId, null) }) else null,
        resetLabel = tr("Use inherited"),
    )
}

@Composable
internal fun WheelOverridePage(
    docId: String,
    folderChain: List<String>,
    library: Library,
    settings: Settings,
    onBack: () -> Unit,
) {
    val own = settings.wheelForDoc(docId)
    val (inherited, inheritedSource) = settings.resolveFolderWheel(folderChain)
    val active = own ?: inherited
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(R.drawable.ic_arrow_left, tr("Back"), onBack)
        Txt(tr("Tool wheel"), style = NotesType.bodyStrong)
    }
    Txt(
        if (own == null) inheritedSource.describe(library) else tr("Only here"),
        style = NotesType.caption,
        color = colors.ink3,
    )
    WheelSlotsEditor(
        slots = active,
        onChange = { settings.setWheelForDoc(docId, it) },
        onReset = if (own != null) ({ settings.setWheelForDoc(docId, null) }) else null,
        resetLabel = tr("Use inherited"),
    )
}
