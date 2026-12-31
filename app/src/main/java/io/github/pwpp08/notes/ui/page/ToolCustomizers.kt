package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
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
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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

/** Shared control strip for reordering or removing the currently selected tool on a visual preview. */
@Composable
private fun <T> SelectedToolBar(
    item: T,
    index: Int,
    lastIndex: Int,
    label: String,
    icon: Int,
    canRemove: Boolean,
    onMove: (T, Int) -> Unit,
    onRemove: (T) -> Unit,
) = Row(
    Modifier.fillMaxWidth()
        .clip(NotesShapes.button)
        .background(colors.panel)
        .border(1.dp, colors.line, NotesShapes.button)
        .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, tint = colors.ink, size = 16.dp)
    Txt(label, Modifier.weight(1f), NotesType.caption, colors.ink)
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .clickable(enabled = index > 0, role = Role.Button) { onMove(item, -1) }
            .semantics { contentDescription = tr("Move {0} earlier", label) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_chevron_left, tint = if (index > 0) colors.ink else colors.disabled, size = 16.dp)
    }
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .clickable(enabled = index < lastIndex, role = Role.Button) { onMove(item, 1) }
            .semantics { contentDescription = tr("Move {0} later", label) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_chevron_right, tint = if (index < lastIndex) colors.ink else colors.disabled, size = 16.dp)
    }
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .clickable(enabled = canRemove, role = Role.Button) { onRemove(item) }
            .semantics { contentDescription = tr("Remove") },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_x, tint = if (canRemove) colors.red else colors.disabled, size = 15.dp)
    }
}

/** Flow of tools not yet placed on the bar or wheel; tapping one appends it right away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> UnplacedTools(
    available: List<T>,
    label: (T) -> String,
    icon: (T) -> Int,
    onAdd: (T) -> Unit,
) {
    if (available.isEmpty()) return
    Txt(tr("Add"), style = NotesType.caption, color = colors.ink3)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (item in available) {
            Row(
                Modifier.heightIn(min = 38.dp)
                    .clip(NotesShapes.chip)
                    .background(colors.surface)
                    .border(1.dp, colors.line, NotesShapes.chip)
                    .clickable(role = Role.Button) { onAdd(item) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_plus, tint = colors.ink3, size = 12.dp)
                Icon(icon(item), tint = colors.ink2, size = 14.dp)
                Txt(label(item), style = NotesType.caption, color = colors.ink2)
            }
        }
    }
}

/**
 * Visual editor styled like the floating toolbar itself. Tap any button on the miniature bar to
 * select, reorder, or remove it; tap an unplaced tool below to add it straight onto the bar.
 */
@Composable
fun ToolbarSlotsEditor(
    slots: ToolbarSlots,
    onChange: (ToolbarSlots) -> Unit,
    onReset: (() -> Unit)? = null,
    resetLabel: String = tr("Reset to default"),
) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    // Tablets use the gesture-activated edge widget bar, so the Widgets button is hidden there.
    val shown = slots.slots.filter { it != ToolbarTool.Widgets }
    val unplaced = (ToolbarTool.entries - ToolbarTool.Widgets).filter { it !in slots.slots }
    var picked by remember(slots) { mutableStateOf<ToolbarTool?>(shown.firstOrNull()) }
    val active = picked?.takeIf { it in shown } ?: shown.firstOrNull()

    Txt(tr("Toolbar tools ({0}–{1})", ToolbarSlots.MIN, ToolbarSlots.MAX), style = NotesType.caption, color = colors.ink3)
    // Live miniature toolbar preview.
    Box(
        Modifier.fillMaxWidth()
            .clip(NotesShapes.card)
            .background(colors.desk)
            .border(1.dp, colors.line, NotesShapes.card)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.shadow(6.dp, NotesShapes.toolbar)
                .background(colors.glass, NotesShapes.toolbar)
                .border(1.dp, colors.line, NotesShapes.toolbar)
                .padding(5.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(R.drawable.ic_grip_vertical, tint = colors.ink3, size = 16.dp, modifier = Modifier.padding(horizontal = 2.dp))
            Row(
                Modifier.clip(NotesShapes.control).background(colors.surface).padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (tool in shown) {
                    val on = tool == active
                    Box(
                        Modifier.size(40.dp)
                            .clip(NotesShapes.control)
                            .background(if (on) colors.panel else colors.surface)
                            .border(if (on) 1.5.dp else 0.dp, if (on) colors.ink2 else colors.surface, NotesShapes.control)
                            .clickable(role = Role.RadioButton) { picked = tool }
                            .semantics {
                                contentDescription = tool.label
                                selected = on
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(tool.icon(), tint = if (on) colors.ink else colors.ink2, size = 18.dp)
                    }
                }
            }
        }
    }
    if (active != null) {
        val idx = shown.indexOf(active)
        val canRemove = active !in ToolbarSlots.REQUIRED && slots.slots.size > ToolbarSlots.MIN
        SelectedToolBar(
            item = active,
            index = idx,
            lastIndex = shown.lastIndex,
            label = active.label,
            icon = active.icon(),
            canRemove = canRemove,
            onMove = { tool, by ->
                onChange(slots.move(tool, by))
                picked = tool
            },
            onRemove = { tool ->
                val next = slots.toggle(tool)
                onChange(next)
                picked = next.slots.firstOrNull { it != ToolbarTool.Widgets }
            },
        )
    }
    UnplacedTools(
        available = unplaced,
        label = { it.label },
        icon = { it.icon() },
        onAdd = { tool ->
            onChange(slots.toggle(tool))
            picked = tool
        },
    )
    if (onReset != null) Row { Button(resetLabel, onReset) }
}

/**
 * Visual editor styled like the curved flick-up tool wheel itself. Tap any icon on the arc to
 * select, move, or remove it; tap an unplaced tool below to add it onto the wheel.
 */
@Composable
fun WheelSlotsEditor(
    slots: ToolWheelSlots,
    onChange: (ToolWheelSlots) -> Unit,
    onReset: (() -> Unit)? = null,
    resetLabel: String = tr("Reset to default"),
) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val shown = slots.slots
    val unplaced = WheelTool.entries.filter { it !in shown }
    var picked by remember(slots) { mutableStateOf<WheelTool?>(shown.firstOrNull()) }
    val active = picked?.takeIf { it in shown } ?: shown.firstOrNull()

    Txt(tr("Wheel tools ({0}–{1})", ToolWheelSlots.MIN, ToolWheelSlots.MAX), style = NotesType.caption, color = colors.ink3)
    // Live miniature curved arc preview mirroring ToolWheelOverlay.
    Box(
        Modifier.fillMaxWidth()
            .height(212.dp)
            .clip(NotesShapes.card)
            .background(colors.desk)
            .border(1.dp, colors.line, NotesShapes.card),
    ) {
        val density = LocalDensity.current
        val radiusPx = with(density) { 80.dp.toPx() }
        val bandPx = with(density) { 44.dp.toPx() }
        val btnPx = with(density) { 38.dp.toPx() }
        val surface = colors.surface
        val line = colors.line
        val panel = colors.panel
        val ink2 = colors.ink2
        val ink = colors.ink

        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val wPx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { maxHeight.toPx() }
            val cx = (wPx * 0.56f).coerceIn(radiusPx + bandPx * 0.7f, (wPx - 48f).coerceAtLeast(radiusPx + bandPx * 0.7f))
            val cy = (hPx * 0.62f).coerceIn(radiusPx + bandPx * 0.7f, (hPx - 44f).coerceAtLeast(radiusPx + bandPx * 0.7f))
            val sweep = WHEEL_ARC_END_DEG - WHEEL_ARC_START_DEG

            Canvas(Modifier.fillMaxSize()) {
                val topLeft = Offset(cx - radiusPx, cy - radiusPx)
                val arcSize = Size(radiusPx * 2f, radiusPx * 2f)
                drawArc(line, WHEEL_ARC_START_DEG, sweep, false, topLeft, arcSize, style = Stroke(bandPx + 2f, cap = StrokeCap.Round))
                drawArc(surface, WHEEL_ARC_START_DEG, sweep, false, topLeft, arcSize, style = Stroke(bandPx, cap = StrokeCap.Round))
            }

            // Center dot representing the pen tip anchor.
            val dotPx = with(density) { 12.dp.toPx() }
            Box(
                Modifier.offset { IntOffset((cx - dotPx / 2f).roundToInt(), (cy - dotPx / 2f).roundToInt()) }
                    .size(12.dp)
                    .background(surface, CircleShape)
                    .border(1.5.dp, ink2, CircleShape),
            )

            shown.forEachIndexed { i, tool ->
                val rad = Math.toRadians(arcAngleDeg(i, shown.size).toDouble())
                val ix = cx + cos(rad).toFloat() * radiusPx - btnPx / 2f
                val iy = cy + sin(rad).toFloat() * radiusPx - btnPx / 2f
                val on = tool == active
                Box(
                    Modifier.offset { IntOffset(ix.roundToInt(), iy.roundToInt()) }
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (on) panel else surface)
                        .border(if (on) 1.5.dp else 0.dp, if (on) ink2 else surface, CircleShape)
                        .clickable(role = Role.RadioButton) { picked = tool }
                        .semantics {
                            contentDescription = tool.label
                            selected = on
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(tool.icon(), tint = if (on) ink else ink2, size = 17.dp)
                }
            }
        }
    }
    if (active != null) {
        val idx = shown.indexOf(active)
        SelectedToolBar(
            item = active,
            index = idx,
            lastIndex = shown.lastIndex,
            label = active.label,
            icon = active.icon(),
            canRemove = shown.size > ToolWheelSlots.MIN,
            onMove = { tool, by ->
                onChange(slots.move(tool, by))
                picked = tool
            },
            onRemove = { tool ->
                val next = slots.toggle(tool)
                onChange(next)
                picked = next.slots.firstOrNull()
            },
        )
    }
    UnplacedTools(
        available = unplaced,
        label = { it.label },
        icon = { it.icon() },
        onAdd = { tool ->
            onChange(slots.toggle(tool))
            picked = tool
        },
    )
    if (onReset != null) Row { Button(resetLabel, onReset) }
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
