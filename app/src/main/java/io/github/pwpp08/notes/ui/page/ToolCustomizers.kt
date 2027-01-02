package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
    ToolbarTool.Attach -> R.drawable.ic_paperclip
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
    ToolbarTool.Colors -> R.drawable.ic_color_dots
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
        Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
            .clickable(enabled = index > 0, role = Role.Button) { onMove(item, -1) }
            .semantics { contentDescription = tr("Move {0} earlier", label) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_chevron_left, tint = if (index > 0) colors.ink else colors.disabled, size = 16.dp)
    }
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
            .clickable(enabled = index < lastIndex, role = Role.Button) { onMove(item, 1) }
            .semantics { contentDescription = tr("Move {0} later", label) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_chevron_right, tint = if (index < lastIndex) colors.ink else colors.disabled, size = 16.dp)
    }
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
            .clickable(enabled = canRemove, role = Role.Button) { onRemove(item) }
            .semantics { contentDescription = tr("Remove") },
        contentAlignment = Alignment.Center,
    ) {
        Icon(R.drawable.ic_x, tint = if (canRemove) colors.red else colors.disabled, size = 15.dp)
    }
}

/** Flow of tools not yet placed on the bar or wheel, with an Add / Replace toggle for the selected slot. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> UnplacedTools(
    available: List<T>,
    selectedLabel: String?,
    canReplace: Boolean,
    replaceMode: Boolean,
    onReplaceMode: (Boolean) -> Unit,
    canAdd: Boolean,
    label: (T) -> String,
    icon: (T) -> Int,
    onPick: (T, Boolean) -> Unit,
) {
    if (available.isEmpty()) return
    val replacing = replaceMode && canReplace
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(
            if (replacing && selectedLabel != null) tr("Replace {0}", selectedLabel) else tr("Add"),
            Modifier.weight(1f),
            style = NotesType.caption,
            color = colors.ink3,
        )
        if (canReplace) {
            Row(
                Modifier.clip(NotesShapes.chip)
                    .background(colors.panel)
                    .border(1.dp, colors.line, NotesShapes.chip)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(false to tr("Add"), true to tr("Replace")).forEach { (isReplace, text) ->
                    val on = replaceMode == isReplace
                    Box(
                        Modifier.clip(NotesShapes.chip)
                            .background(if (on) colors.surface else colors.panel)
                            .clickable(role = Role.RadioButton) { onReplaceMode(isReplace) }
                            .semantics { selected = on }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Txt(text, style = NotesType.caption, color = if (on) colors.ink else colors.ink3)
                    }
                }
            }
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (item in available) {
            val enabled = replacing || canAdd
            Row(
                Modifier.heightIn(min = 38.dp)
                    .clip(NotesShapes.chip)
                    .background(colors.surface)
                    .border(1.dp, colors.line, NotesShapes.chip)
                    .clickable(enabled = enabled, role = Role.Button) { onPick(item, replacing) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (replacing) R.drawable.ic_arrow_left_right else R.drawable.ic_plus,
                    tint = if (enabled) colors.ink3 else colors.disabled,
                    size = 12.dp,
                )
                Icon(icon(item), tint = if (enabled) colors.ink2 else colors.disabled, size = 14.dp)
                Txt(label(item), style = NotesType.caption, color = if (enabled) colors.ink2 else colors.disabled)
            }
        }
    }
}

/**
 * Visual editor styled like the curved, rounded-rectangle expanding tool wheel.
 * The preview dynamically expands to fit all icons with zero clipping. Drag icons around the arc
 * to reorder them, or toggle Replace/Add below to swap or append tools.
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
    var picked by remember { mutableStateOf<WheelTool?>(shown.firstOrNull()) }
    var replaceMode by remember { mutableStateOf(false) }
    var draggingTool by remember { mutableStateOf<WheelTool?>(null) }
    var dragPos by remember { mutableStateOf<Offset?>(null) }
    val active = picked?.takeIf { it in shown } ?: shown.firstOrNull()
    val currentSlots by rememberUpdatedState(slots)
    val currentOnChange by rememberUpdatedState(onChange)

    val density = LocalDensity.current
    val baseRadiusDp = 78f
    val slotArcDp = 50f
    val bandDp = 56f
    val padDp = 24f
    val rawRadiusDp = wheelRadiusFor(shown.size, baseRadiusDp, slotArcDp)
    val (arcStartDeg, arcEndDeg) = wheelArcRange(shown.size, rawRadiusDp, slotArcDp)
    val capPadDeg = if (rawRadiusDp > 1f) Math.toDegrees(((bandDp * 0.56f) / rawRadiusDp).toDouble()).toFloat() else 0f

    // Measure the exact padded arc bounding box so no icon or ribbon end is ever clipped.
    var minX = 0f
    var maxX = 0f
    var minY = 0f
    var maxY = 0f
    val sweepStart = arcStartDeg - capPadDeg
    val sweepEnd = arcEndDeg + capPadDeg
    for (s in 0..40) {
        val deg = sweepStart + (sweepEnd - sweepStart) * s / 40f
        val rad = Math.toRadians(deg.toDouble())
        val x = cos(rad).toFloat() * rawRadiusDp
        val y = sin(rad).toFloat() * rawRadiusDp
        minX = minOf(minX, x)
        maxX = maxOf(maxX, x)
        minY = minOf(minY, y)
        maxY = maxOf(maxY, y)
    }
    val rawBoxW = (maxX - minX) + bandDp + padDp * 2f
    val rawBoxH = (maxY - minY) + bandDp + padDp * 2f

    Txt(tr("Wheel tools ({0}–{1})", ToolWheelSlots.MIN, ToolWheelSlots.MAX), style = NotesType.caption, color = colors.ink3)
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .height(rawBoxH.coerceIn(212f, 360f).dp)
            .clip(NotesShapes.card)
            .background(colors.desk)
            .border(1.dp, colors.line, NotesShapes.card),
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val rawBoxWPx = with(density) { rawBoxW.dp.toPx() }
        val rawBoxHPx = with(density) { rawBoxH.dp.toPx() }
        val fitScale = minOf(wPx / rawBoxWPx, hPx / rawBoxHPx, 1f).coerceAtLeast(0.55f)

        val radiusPx = with(density) { (rawRadiusDp * fitScale).dp.toPx() }
        val bandPx = with(density) { (bandDp * fitScale).dp.toPx() }
        val btnDp = (38f * fitScale).coerceAtLeast(26f).dp
        val btnPx = with(density) { btnDp.toPx() }
        val cornerPx = with(density) { (12f * fitScale).dp.toPx() }

        val minXPx = with(density) { (minX * fitScale).dp.toPx() }
        val maxXPx = with(density) { (maxX * fitScale).dp.toPx() }
        val minYPx = with(density) { (minY * fitScale).dp.toPx() }
        val maxYPx = with(density) { (maxY * fitScale).dp.toPx() }
        val cx = wPx / 2f - (minXPx + maxXPx) / 2f
        val cy = hPx / 2f - (minYPx + maxYPx) / 2f
        val currentCx by rememberUpdatedState(cx)
        val currentCy by rememberUpdatedState(cy)
        val currentStart by rememberUpdatedState(arcStartDeg)
        val currentEnd by rememberUpdatedState(arcEndDeg)

        val surface = colors.surface
        val line = colors.line
        val panel = colors.panel
        val ink2 = colors.ink2
        val ink = colors.ink

        Canvas(Modifier.fillMaxSize()) {
            drawRoundedArcRibbon(
                center = Offset(cx, cy),
                radius = radiusPx,
                startDeg = arcStartDeg,
                endDeg = arcEndDeg,
                bandWidth = bandPx,
                fillColor = surface,
                borderColor = line,
                cornerRadius = cornerPx,
            )
        }

        // Rounded-rectangle pen-tip anchor mark.
        val dotSize = 14.dp
        val dotPx = with(density) { dotSize.toPx() }
        Box(
            Modifier.offset { IntOffset((cx - dotPx / 2f).roundToInt(), (cy - dotPx / 2f).roundToInt()) }
                .size(dotSize)
                .background(surface, RoundedCornerShape(4.dp))
                .border(1.5.dp, ink2, RoundedCornerShape(4.dp)),
        )

        shown.forEachIndexed { i, tool ->
            val rad = Math.toRadians(arcAngleDeg(i, shown.size, arcStartDeg, arcEndDeg).toDouble())
            val baseIx = cx + cos(rad).toFloat() * radiusPx - btnPx / 2f
            val baseIy = cy + sin(rad).toFloat() * radiusPx - btnPx / 2f
            val isDragged = draggingTool == tool
            val ix = if (isDragged && dragPos != null) dragPos!!.x - btnPx / 2f else baseIx
            val iy = if (isDragged && dragPos != null) dragPos!!.y - btnPx / 2f else baseIy
            val on = tool == active
            Box(
                Modifier.zIndex(if (isDragged) 1f else 0f)
                    .offset { IntOffset(ix.roundToInt(), iy.roundToInt()) }
                    .graphicsLayer {
                        if (isDragged) {
                            scaleX = 1.16f
                            scaleY = 1.16f
                        }
                    }
                    .size(btnDp)
                    .shadow(if (isDragged) 6.dp else 0.dp, WheelButtonShape)
                    .clip(WheelButtonShape)
                    .background(if (on || isDragged) panel else surface)
                    .border(if (on || isDragged) 1.5.dp else 0.dp, if (on || isDragged) ink2 else surface, WheelButtonShape)
                    .pointerInput(tool) {
                        var pointer = Offset.Zero
                        detectDragGestures(
                            onDragStart = { start ->
                                picked = tool
                                draggingTool = tool
                                val idx = currentSlots.slots.indexOf(tool).coerceAtLeast(0)
                                val startRad = Math.toRadians(arcAngleDeg(idx, currentSlots.slots.size, currentStart, currentEnd).toDouble())
                                val bx = currentCx + cos(startRad).toFloat() * radiusPx - btnPx / 2f
                                val by = currentCy + sin(startRad).toFloat() * radiusPx - btnPx / 2f
                                pointer = Offset(bx + start.x, by + start.y)
                                dragPos = pointer
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                pointer += amount
                                dragPos = pointer
                                val target = slotIndexAtAngle(
                                    currentCx, currentCy, pointer.x, pointer.y,
                                    currentSlots.slots.size, currentStart, currentEnd,
                                )
                                val from = currentSlots.slots.indexOf(tool)
                                if (from >= 0 && from != target) {
                                    currentOnChange(currentSlots.moveTo(tool, target))
                                }
                            },
                            onDragEnd = {
                                draggingTool = null
                                dragPos = null
                            },
                            onDragCancel = {
                                draggingTool = null
                                dragPos = null
                            },
                        )
                    }
                    .clickable(role = Role.RadioButton) { picked = tool }
                    .semantics {
                        contentDescription = tool.label
                        selected = on
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(tool.icon(), tint = if (on || isDragged) ink else ink2, size = (17f * fitScale).coerceAtLeast(13f).dp)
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
        selectedLabel = active?.label,
        canReplace = active != null,
        replaceMode = replaceMode,
        onReplaceMode = { replaceMode = it },
        canAdd = shown.size < ToolWheelSlots.MAX,
        label = { it.label },
        icon = { it.icon() },
        onPick = { tool, replacing ->
            if (replacing && active != null) {
                onChange(slots.replace(active, tool))
                picked = tool
            } else {
                onChange(slots.toggle(tool))
                picked = tool
            }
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

    var arranging by remember { mutableStateOf(false) }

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
            Row { Button(tr("Customize toolbar"), { arranging = true }) }
            if (arranging) ToolbarDialog(customToolbar, { settings.setToolbarForFolder(folder.id, it) }, { arranging = false })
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
