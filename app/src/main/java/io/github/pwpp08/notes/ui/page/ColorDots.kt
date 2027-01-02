package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.words.tr

/**
 * Three colors on the toolbar, for the pen or the highlighter, whichever is in hand. One tap
 * recolors it; with another tool in hand it also goes back to writing. A tap on the dot in use,
 * or holding any, chooses what that dot holds.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ColorDots(tools: Tools, onPick: (Tool) -> Unit) = Along {
    val kind = tools.dotted
    val pen = kind == StrokeKind.Pen
    val writing = if (pen) Tool.Pen else Tool.Highlighter
    val choices = tools.choices
    val held = if (pen) choices.quickPenColors else choices.quickHighlighterColors
    val current = tools.current(kind)
    var changing by remember { mutableStateOf<Int?>(null) }
    held.colors.forEachIndexed { i, color ->
        val on = tools.tool == writing && current.color == color
        // Narrower along the toolbar than a button, so that three of them do not push the rest out of sight.
        val cell = if (LocalEdge.current.upright) Modifier.size(48.dp, 34.dp) else Modifier.size(34.dp, 48.dp)
        Box(
            cell.clip(NotesShapes.button)
                .combinedClickable(role = Role.RadioButton, onLongClickLabel = tr("Change"), onLongClick = { changing = i }) {
                    if (on) changing = i else {
                        if (tools.tool != writing) onPick(writing)
                        tools.change(kind, current.copy(color = color))
                    }
                }
                .semantics {
                    contentDescription = tr("Color dot {0}: {1}", i + 1, nameOf(color))
                    selected = on
                },
            contentAlignment = Alignment.Center,
        ) {
            if (on) Box(Modifier.size(30.dp).border(1.5.dp, colors.ink2, CircleShape))
            Box(Modifier.size(22.dp).background(color.shown(), CircleShape))
            if (changing == i) DotChoice(kind, color, tools, onClose = { changing = null }) { picked ->
                val next = held.with(i, picked)
                if (pen) choices.quickPenColors = next else choices.quickHighlighterColors = next
                if (tools.tool != writing) onPick(writing)
                tools.change(kind, tools.current(kind).copy(color = picked))
                changing = null
            }
        }
    }
}

/** The colors a dot can hold: the fixed ones and one's own, which are added in the pen's menu. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DotChoice(kind: StrokeKind, now: Int, tools: Tools, onClose: () -> Unit, onChoose: (Int) -> Unit) =
    Popup(towardsPage(), onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        ToolTray {
            Caption(tr("Color of this dot"))
            FlowRow {
                val all = (if (kind == StrokeKind.Pen) penColors else highlighterColors) + tools.palette(kind).colors
                for (color in all.distinct()) ColorDot(color, color == now, Modifier.width(38.dp)) { onChoose(color) }
            }
        }
    }
