package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.graphics.ColorUtils
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalPainter
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** How high a strip of tape can be, in page units: for a line of small writing, of ordinary writing, and of a title. */
private val tapeHeights get() = listOf(20f to tr("Low"), 30f to tr("Medium"), 44f to tr("High"))

/** The most rows and columns that the grid offers. More can be added to a table later. */
private const val MOST_ROWS = 6
private const val MOST_COLUMNS = 6

/**
 * What is used less often than a pen, behind one button. While one of them is in hand the button
 * looks like it, and opens its choices.
 */
@Composable
internal fun MoreTools(
    tools: Tools,
    view: PageView,
    onImage: () -> Unit,
    onLayers: (() -> Unit)? = null,
    onReference: (() -> Unit)? = null,
) = Box {
    var open by remember { mutableStateOf(false) }
    var sizing by remember { mutableStateOf(false) }
    val editor = view.editor
    val icon = when (tools.tool) {
        Tool.Text -> R.drawable.ic_type
        Tool.Tape -> R.drawable.ic_bandage
        else -> R.drawable.ic_circle_plus
    }
    ToolButton(tr("More tools"), icon, tools.tool == Tool.Text || tools.tool == Tool.Tape) {
        sizing = false
        open = true
    }
    fun take(tool: Tool) {
        editor.deselect()
        tools.tool = tool
        open = false
    }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        ToolTray {
            if (sizing) {
                TableSize { rows, columns ->
                    view.placeTable(rows, columns)
                    tools.tool = Tool.Lasso
                    open = false
                }
                return@ToolTray
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Thing(tr("Text"), R.drawable.ic_type, tools.tool == Tool.Text, Modifier.weight(1f)) { take(Tool.Text) }
                Thing(tr("Sticky note"), R.drawable.ic_sticky_note, false, Modifier.weight(1f)) {
                    view.placeNote()
                    open = false
                }
                Thing(tr("Tape"), R.drawable.ic_bandage, tools.tool == Tool.Tape, Modifier.weight(1f)) { take(Tool.Tape) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Thing(tr("Table"), R.drawable.ic_table, false, Modifier.weight(1f)) { sizing = true }
                Thing(tr("Ruler"), R.drawable.ic_ruler, view.ruler != null, Modifier.weight(1f)) {
                    view.turnRuler()
                    open = false
                }
                Thing(tr("Calipers"), R.drawable.ic_calipers, view.calipers != null, Modifier.weight(1f)) {
                    view.turnCalipers()
                    open = false
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Thing(tr("Image"), R.drawable.ic_image, false, Modifier.weight(1f)) {
                    open = false
                    onImage()
                }
                if (onLayers != null) {
                    Thing(tr("Layers"), R.drawable.ic_square_stack, editor.layers.hasCustomLayers, Modifier.weight(1f)) {
                        open = false
                        onLayers()
                    }
                } else Box(Modifier.weight(1f))
                Thing(
                    if (tools.choices.zoomLocked) tr("Unlock zoom") else tr("Lock zoom"),
                    if (tools.choices.zoomLocked) R.drawable.ic_pin else R.drawable.ic_pin_off,
                    tools.choices.zoomLocked,
                    Modifier.weight(1f),
                ) {
                    tools.choices.zoomLocked = !tools.choices.zoomLocked
                    open = false
                }
            }
            if (onReference != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Thing(tr("References"), R.drawable.ic_book_open, false, Modifier.weight(1f)) {
                        open = false
                        onReference()
                    }
                    Box(Modifier.weight(1f))
                    Box(Modifier.weight(1f))
                }
            }
            if (tools.tool == Tool.Tape) {
                val choices = tools.choices
                Caption(tr("Color"))
                NoteColors(choices.tapeColor, Modifier.fillMaxWidth()) { choices.tapeColor = it }
                Caption(tr("Height"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((high, name) in tapeHeights) Pick(tr("{0} tape", name), choices.tapeHeight == high, Modifier.weight(1f), { choices.tapeHeight = high }) {
                        Box(Modifier.size(44.dp, (high * 0.7f).dp).background(choices.tapeColor.shown()))
                    }
                }
            }
        }
    }
}

@Composable
private fun Thing(name: String, icon: Int, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.height(68.dp).clip(NotesShapes.button).background(if (on) colors.panel else colors.surface)
        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { selected = on },
    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon)
    Txt(name, style = NotesType.caption)
}

/** As it is on the paper that is open. */
@Composable
internal fun NoteColor.shown() = Color(if (ColorUtils.calculateLuminance(colors.paper.toArgb()) < 0.5) dark else light)

@Composable
internal fun NoteColors(chosen: NoteColor?, modifier: Modifier = Modifier, onChoose: (NoteColor) -> Unit) = Row(modifier) {
    for (color in NoteColor.entries) Box(
        Modifier.size(48.dp).clip(NotesShapes.button).clickable(role = Role.RadioButton) { onChoose(color) }.semantics {
            contentDescription = tr("{0} paper", color.label)
            selected = color == chosen
        },
        contentAlignment = Alignment.Center,
    ) {
        if (color == chosen) Box(Modifier.size(36.dp).border(1.5.dp, colors.ink2, NotesShapes.button))
        Box(Modifier.size(28.dp).background(color.shown(), NotesShapes.button).border(1.dp, colors.line, NotesShapes.button))
    }
}

/** A grid of squares: the one that is tapped is the lower right corner of the table. */
@Composable
private fun TableSize(onChoose: (rows: Int, columns: Int) -> Unit) {
    Caption(tr("Rows and columns"))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        for (r in 1..MOST_ROWS) Row {
            for (c in 1..MOST_COLUMNS) Box(
                Modifier.size(44.dp).clickable(role = Role.Button) { onChoose(r, c) }.semantics { contentDescription = tr("{0} by {1}", r, c) },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(36.dp).background(colors.panel, NotesShapes.button).border(1.dp, colors.line, NotesShapes.button)) }
        }
    }
}

/** What one page unit of a sheet is here. On a canvas things are put down as large as they look at the zoom of a page. */
private val PageView.unit get() = if (type.paged) 1f else resources.displayMetrics.density / viewport.scale

/** Where something of this size goes: into the middle of what can be seen, and onto the paper. */
private fun PageView.room(width: Float, height: Float): Bounds {
    val (x, y) = middle
    val w = width * unit
    val h = height * unit
    if (!type.paged) return Bounds(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
    val paper = editor.leafNear(y).bounds
    val by = minOf(1f, 0.9f * (paper.right - paper.left) / w)
    val left = (x - w * by / 2).coerceIn(paper.left, paper.right - w * by)
    val top = (y - h * by / 2).coerceIn(paper.top, maxOf(paper.top, paper.bottom - h * by))
    return Bounds(left, top, left + w * by, top + h * by)
}

/** A sticky note to write on at once. */
fun PageView.placeNote(color: NoteColor = NoteColor.Yellow) = editor.put(Sticky(color), room(Sticky.SIDE, Sticky.SIDE))

/** An empty table, selected so that it can be moved to its place. */
fun PageView.placeTable(rows: Int, columns: Int) {
    val table = Digital.blank(rows, columns)
    val (wide, high) = DigitalPainter(context).sizeOf(table)
    val item = editor.addTable(table.json(), room(wide, high))
    editor.selectItem(item.id)
    drawForOlder(context, editor, item)
}
