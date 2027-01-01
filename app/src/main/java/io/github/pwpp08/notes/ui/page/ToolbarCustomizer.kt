package io.github.pwpp08.notes.ui.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.settings.OverrideSource
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.settings.ToolbarSlots
import io.github.pwpp08.notes.settings.ToolbarTool
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.roundToInt

/** Tablets have the strip of widgets at the edge instead of this button. */
private fun isOffered(tool: ToolbarTool) = tool != ToolbarTool.Widgets

private val ROW = 52.dp

/** The toolbar as it will look on top, and below it every tool, to be dragged into place. */
@Composable
fun ToolbarDialog(slots: ToolbarSlots, onChange: (ToolbarSlots) -> Unit, onClose: () -> Unit, above: (@Composable () -> Unit)? = null) {
    val covered = WindowInsets.safeDrawing
    val room = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height - covered.getTop(this) - covered.getBottom(this)).toDp() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 600.dp).fillMaxWidth().heightIn(max = (room - 32.dp).coerceIn(240.dp, 860.dp))
                .background(colors.surface, NotesShapes.panel)
                .border(1.dp, colors.line, NotesShapes.panel)
                .padding(start = 20.dp, end = 20.dp, top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(tr("Customize toolbar"), Modifier.weight(1f), NotesType.cardTitle)
                if (slots != ToolbarSlots.DEFAULT) Button(tr("Reset"), { onChange(ToolbarSlots.DEFAULT) })
                IconButton(R.drawable.ic_x, tr("Close"), onClose)
            }
            above?.invoke()
            var held by remember { mutableStateOf<ToolbarTool?>(null) }
            Preview(slots, held)
            Caption(tr("Drag tools to reorder or remove them."))
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(bottom = 20.dp)) {
                ToolList(slots, scroll, held, { held = it }, onChange)
            }
        }
    }
}

/** The same for an open document, which can have a toolbar of its own. */
@Composable
internal fun DocToolbarDialog(docId: String, folderChain: List<String>, library: Library, settings: Settings, onClose: () -> Unit) {
    val own = settings.toolbarForDoc(docId)
    val (inherited, source) = settings.resolveFolderToolbar(folderChain)
    ToolbarDialog(own ?: inherited, { next ->
        when {
            own != null -> settings.setToolbarForDoc(docId, next)
            source is OverrideSource.Folder -> settings.setToolbarForFolder(source.folderId, next)
            else -> settings.toolbarTools = next
        }
    }, onClose) {
        Choices(listOf(false, true), own != null, { here -> if (here != (own != null)) settings.setToolbarForDoc(docId, if (here) inherited else null) }) { here ->
            Txt(
                when {
                    here -> tr("Only here")
                    source is OverrideSource.Folder -> source.describe(library)
                    else -> tr("In all documents")
                },
            )
        }
    }
}

/** All of the toolbar at once, however much is on it. [held] is the tool under the finger. */
@Composable
private fun Preview(slots: ToolbarSlots, held: ToolbarTool?) = BoxWithConstraints(
    Modifier.fillMaxWidth().clip(NotesShapes.card).background(colors.desk).border(1.dp, colors.line, NotesShapes.card).padding(14.dp)
        .semantics(mergeDescendants = true) { contentDescription = tr("Preview") },
    contentAlignment = Alignment.Center,
) {
    val runs = ToolbarSlots(slots.slots.filter(::isOffered)).runs()
    val cell = ((maxWidth - 10.dp - 4.dp * (runs.size - 1)) / runs.sumOf { it.size }).coerceIn(16.dp, 44.dp)
    Row(Modifier.tray(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (run in runs) Row(Modifier.clip(NotesShapes.control).background(colors.surface)) {
            for (tool in run) Box(
                Modifier.size(cell, 44.dp).padding(1.dp).border(1.5.dp, if (tool == held) colors.ink2 else colors.surface, NotesShapes.button),
                contentAlignment = Alignment.Center,
            ) { Icon(tool.icon(), size = (cell * 0.6f).coerceIn(12.dp, 20.dp)) }
        }
    }
}

/**
 * The tools on the toolbar, a heading, and the ones that are not. A tool dragged over the heading
 * changes sides. Each row is put where it belongs by its number, so that the others can glide
 * away and the finger keeps the one it holds.
 */
@Composable
private fun ToolList(slots: ToolbarSlots, scroll: ScrollState, held: ToolbarTool?, onHold: (ToolbarTool?) -> Unit, onChange: (ToolbarSlots) -> Unit) {
    val row = with(LocalDensity.current) { ROW.toPx() }
    val on = slots.slots.filter(::isOffered)
    val off = ToolbarTool.entries.filter { isOffered(it) && it !in on }
    val now by rememberUpdatedState(slots)
    val change by rememberUpdatedState(onChange)
    var top by remember { mutableFloatStateOf(0f) }

    fun numberOf(tool: ToolbarTool) = on.indexOf(tool).let { if (it >= 0) it else on.size + 1 + off.indexOf(tool) }
    fun follow(tool: ToolbarTool) {
        val next = now.place(tool, (top / row).roundToInt().coerceAtLeast(0), ::isOffered)
        if (next != now) change(next)
    }

    // A list longer than the screen moves along when a tool is held at its end.
    LaunchedEffect(held) {
        val tool = held ?: return@LaunchedEffect
        while (true) {
            withFrameNanos {}
            val at = top - scroll.value
            val by = when {
                at < row / 2 -> -row / 8
                at > scroll.viewportSize - 1.5f * row -> row / 8
                else -> continue
            }
            val moved = scroll.scrollBy(by)
            if (moved != 0f) {
                top += moved
                follow(tool)
            }
        }
    }

    Box(Modifier.fillMaxWidth().height(ROW * (on.size + 1 + off.size)).semantics { isTraversalGroup = true }) {
        val heading by animateFloatAsState(on.size * row, spring(stiffness = 700f))
        Box(
            Modifier.offset { IntOffset(0, heading.roundToInt()) }.fillMaxWidth().height(ROW).semantics { traversalIndex = on.size.toFloat() }.padding(bottom = 6.dp),
            contentAlignment = Alignment.BottomStart,
        ) { Txt(tr("Not on the toolbar"), Modifier.semantics { heading() }, NotesType.caption, colors.ink3) }
        // Always in the same order, or a finger would lose the row it holds.
        for (tool in ToolbarTool.entries.filter(::isOffered)) key(tool) {
            val number = numberOf(tool)
            val placed = tool in on
            val lifted = held == tool
            val y by animateFloatAsState(if (lifted) top else number * row, if (lifted) snap() else spring(stiffness = 700f))
            val from by rememberUpdatedState(number * row)
            val start = {
                top = from
                onHold(tool)
            }
            val drag = { touch: PointerInputChange, by: Float ->
                touch.consume()
                top += by
                follow(tool)
            }
            ToolRow(
                tool, placed,
                Modifier.zIndex(if (lifted) 1f else 0f).offset { IntOffset(0, y.roundToInt()) }
                    .then(if (lifted) Modifier.shadow(6.dp, NotesShapes.control) else Modifier)
                    .background(if (lifted) colors.panel else colors.surface, NotesShapes.control)
                    .semantics {
                        traversalIndex = number.toFloat()
                        if (placed) customActions = listOfNotNull(
                            CustomAccessibilityAction(tr("Move {0} earlier", tool.label)) { change(now.place(tool, number - 1, ::isOffered)); true }.takeIf { number > 0 },
                            CustomAccessibilityAction(tr("Move {0} later", tool.label)) { change(now.place(tool, number + 1, ::isOffered)); true }.takeIf { number < on.lastIndex },
                        )
                    },
                // The handle answers at once. The name has to be held, so that the list can still be scrolled.
                Modifier.pointerInput(tool) { detectDragGesturesAfterLongPress({ start() }, { onHold(null) }, { onHold(null) }) { touch, by -> drag(touch, by.y) } },
                Modifier.pointerInput(tool) { detectDragGestures({ start() }, { onHold(null) }, { onHold(null) }) { touch, by -> drag(touch, by.y) } },
                onSwitch = { change(now.toggle(tool)) }.takeIf { tool !in ToolbarSlots.REQUIRED && (!placed || slots.slots.size > ToolbarSlots.MIN) },
            )
        }
    }
}

@Composable
private fun ToolRow(tool: ToolbarTool, on: Boolean, modifier: Modifier, name: Modifier, handle: Modifier, onSwitch: (() -> Unit)?) = Row(
    modifier.fillMaxWidth().height(ROW),
    verticalAlignment = Alignment.CenterVertically,
) {
    Row(name.weight(1f).height(ROW), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(tool.icon(), tint = if (on) colors.ink else colors.ink3) }
        Txt(tool.label, color = if (on) colors.ink else colors.ink2)
    }
    if (onSwitch != null) Box(
        Modifier.size(48.dp).clip(NotesShapes.control).clickable(role = Role.Button, onClick = onSwitch)
            .semantics { contentDescription = if (on) tr("Remove {0}", tool.label) else tr("Add {0}", tool.label) },
        contentAlignment = Alignment.Center,
    ) { Icon(if (on) R.drawable.ic_minus else R.drawable.ic_plus, tint = colors.ink3) }
    Box(handle.size(48.dp).semantics { contentDescription = tr("Drag {0}", tool.label) }, contentAlignment = Alignment.Center) {
        Icon(R.drawable.ic_grip_vertical, tint = colors.ink3)
    }
}
