package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.digital.Preview
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import io.github.pwpp08.notes.ui.MenuItem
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
 * looks like it, and opens its choices. Also hosts document navigation when the top bar is hidden.
 */
@Composable
internal fun MoreTools(
    tools: Tools,
    view: PageView,
    onImage: () -> Unit,
    onLayers: (() -> Unit)? = null,
    onReference: (() -> Unit)? = null,
    onScanPaper: (() -> Unit)? = null,
    onAsk: (() -> Unit)? = null,
    onRecord: (() -> Unit)? = null,
    liveRecording: Boolean = false,
    onSearch: (() -> Unit)? = null,
    onAttach: (() -> Unit)? = null,
    onAddNotebook: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    sharingActive: Boolean = false,
    onBack: (() -> Unit)? = null,
    backLabel: String? = null,
    onHome: (() -> Unit)? = null,
    docMenuItems: List<MenuItem> = emptyList(),
    onRead: (() -> Unit)? = null,
    showDocHeader: Boolean = false,
    onToggleDocHeader: (() -> Unit)? = null,
    buttonSize: Dp = 48.dp,
    attaching: Attaching? = null,
) = Box {
    var open by remember { mutableStateOf(false) }
    var sizing by remember { mutableStateOf(false) }
    var docMore by remember { mutableStateOf(false) }
    var attach by remember { mutableStateOf(false) }
    val editor = view.editor
    val icon = when (tools.tool) {
        Tool.Text -> R.drawable.ic_type
        Tool.Tape -> R.drawable.ic_bandage
        else -> R.drawable.ic_circle_plus
    }
    ToolButton(tr("More tools"), icon, tools.tool == Tool.Text || tools.tool == Tool.Tape, size = buttonSize) {
        sizing = false
        docMore = false
        attach = false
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
            if (attach && attaching != null) {
                AttachList(attaching) { open = false }
                return@ToolTray
            }
            if (docMore) {
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(NotesShapes.button)
                        .clickable(role = Role.Button) { docMore = false }
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(R.drawable.ic_arrow_left, tint = colors.ink2, size = 18.dp)
                    Txt(tr("Back"), style = NotesType.bodyStrong)
                }
                for (item in docMenuItems) Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(NotesShapes.button)
                        .clickable(role = Role.Button) {
                            open = false
                            docMore = false
                            item.onClick()
                        }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(item.icon, tint = item.tint, size = 18.dp)
                    Txt(item.name)
                }
                return@ToolTray
            }
            if (onBack != null || onHome != null || onSearch != null || docMenuItems.isNotEmpty() || onToggleDocHeader != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onBack != null) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(NotesShapes.button)
                                .background(colors.panel)
                                .clickable(role = Role.Button) {
                                    open = false
                                    onBack()
                                }
                                .semantics { contentDescription = backLabel ?: tr("Back") },
                            contentAlignment = Alignment.Center,
                        ) { Icon(R.drawable.ic_arrow_left, tint = colors.ink, size = 18.dp) }
                    }
                    if (onHome != null) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(NotesShapes.button)
                                .background(colors.panel)
                                .clickable(role = Role.Button) {
                                    open = false
                                    onHome()
                                }
                                .semantics { contentDescription = tr("Home") },
                            contentAlignment = Alignment.Center,
                        ) { Icon(R.drawable.ic_house, tint = colors.ink, size = 18.dp) }
                    }
                    if (onSearch != null) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(NotesShapes.button)
                                .background(colors.panel)
                                .clickable(role = Role.Button) {
                                    open = false
                                    onSearch()
                                }
                                .semantics { contentDescription = tr("Search") },
                            contentAlignment = Alignment.Center,
                        ) { Icon(R.drawable.ic_text_search, tint = colors.ink, size = 18.dp) }
                    }
                    if (onToggleDocHeader != null) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(NotesShapes.button)
                                .background(if (showDocHeader) colors.selected else colors.panel)
                                .clickable(role = Role.Button) {
                                    open = false
                                    onToggleDocHeader()
                                }
                                .semantics { contentDescription = if (showDocHeader) tr("Hide header") else tr("Show header") },
                            contentAlignment = Alignment.Center,
                        ) { Icon(if (showDocHeader) R.drawable.ic_minimize_2 else R.drawable.ic_maximize_2, tint = colors.ink, size = 18.dp) }
                    }
                    if (docMenuItems.isNotEmpty()) {
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(NotesShapes.button)
                                .background(colors.panel)
                                .clickable(role = Role.Button) { docMore = true }
                                .semantics { contentDescription = tr("More") },
                            contentAlignment = Alignment.Center,
                        ) { Icon(R.drawable.ic_ellipsis, tint = colors.ink, size = 18.dp) }
                    }
                }
            }
            val tiles = buildList<Triple<String, Int, Pair<Boolean, () -> Unit>>> {
                if (onRead != null) add(Triple(tr("Reading mode"), R.drawable.ic_eye, false to { open = false; onRead() }))
                add(Triple(tr("Text"), R.drawable.ic_type, (tools.tool == Tool.Text) to { take(Tool.Text) }))
                add(Triple(tr("Sticky note"), R.drawable.ic_sticky_note, false to { view.placeNote(); open = false }))
                add(Triple(tr("Tape"), R.drawable.ic_bandage, (tools.tool == Tool.Tape) to { take(Tool.Tape) }))
                add(Triple(tr("Table"), R.drawable.ic_table, false to { sizing = true }))
                add(Triple(tr("Ruler"), R.drawable.ic_ruler, (view.ruler != null) to { view.turnRuler(); open = false }))
                add(Triple(tr("Calipers"), R.drawable.ic_calipers, (view.calipers != null) to { view.turnCalipers(); open = false }))
                add(Triple(tr("Image"), R.drawable.ic_image, false to { open = false; onImage() }))
                if (attaching != null) add(Triple(tr("Attach"), R.drawable.ic_paperclip, false to { attach = true }))
                if (onScanPaper != null) add(Triple(tr("Scan paper"), R.drawable.ic_scan, false to { open = false; onScanPaper() }))
                if (onLayers != null) add(Triple(tr("Layers"), R.drawable.ic_square_stack, editor.layers.hasCustomLayers to { open = false; onLayers() }))
                add(
                    Triple(
                        if (tools.choices.zoomLocked) tr("Unlock zoom") else tr("Lock zoom"),
                        if (tools.choices.zoomLocked) R.drawable.ic_pin else R.drawable.ic_pin_off,
                        tools.choices.zoomLocked to { tools.choices.zoomLocked = !tools.choices.zoomLocked; open = false },
                    ),
                )
                if (onReference != null) add(Triple(tr("References"), R.drawable.ic_book_open, false to { open = false; onReference() }))
                if (onAsk != null) add(Triple(tr("Ask tutor"), R.drawable.ic_sparkles, (tools.tool == Tool.Ask) to { open = false; onAsk() }))
                if (onRecord != null) add(Triple(tr("Record"), R.drawable.ic_mic, liveRecording to { open = false; onRecord() }))
                if (onAttach != null) add(Triple(tr("Attach a PDF"), R.drawable.ic_paperclip, false to { open = false; onAttach() }))
                if (onAddNotebook != null) add(Triple(tr("Add notebook"), R.drawable.ic_book_plus, false to { open = false; onAddNotebook() }))
                if (onShare != null) add(Triple(tr("Write together"), R.drawable.ic_users, sharingActive to { open = false; onShare() }))
            }
            for (row in tiles.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((name, res, state) in row) {
                        Thing(name, res, state.first, Modifier.weight(1f), state.second)
                    }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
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

/** A grid of squares to size the table with, a preview of it, and the button that puts it on the page. */
@Composable
internal fun TableSize(onChoose: (rows: Int, columns: Int) -> Unit) {
    var rows by rememberSaveable { mutableIntStateOf(3) }
    var columns by rememberSaveable { mutableIntStateOf(3) }
    Caption(tr("Rows and columns"))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        for (r in 1..MOST_ROWS) Row {
            for (c in 1..MOST_COLUMNS) Box(
                Modifier.size(44.dp).clickable(role = Role.Button) { rows = r; columns = c }.semantics {
                    contentDescription = tr("{0} by {1}", r, c)
                    selected = r == rows && c == columns
                },
                contentAlignment = Alignment.Center,
            ) {
                val inside = r <= rows && c <= columns
                Box(Modifier.size(36.dp).background(if (inside) colors.blue.copy(alpha = 0.25f) else colors.panel, NotesShapes.button).border(1.dp, if (inside) colors.blue else colors.line, NotesShapes.button))
            }
        }
    }
    Txt(tr("{0} by {1}", rows, columns), style = NotesType.caption, color = colors.ink3)
    Preview(remember(rows, columns) { Digital.blank(rows, columns) }, 140.dp)
    WideButton(tr("Add"), { onChoose(rows, columns) })
}

/** What one page unit of a sheet is here. On a canvas things are put down as large as they look at the zoom of a page. */
private val PageView.unit get() = if (type.paged) 1f else resources.displayMetrics.density / viewport.scale

/** Where something of this size goes: into the middle of what can be seen, and onto the paper. */
private fun PageView.room(width: Float, height: Float): Bounds {
    val (x, y) = middle
    val w = width * unit
    val h = height * unit
    if (!type.paged) return Bounds(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
    val paper = editor.leafNear(x, y).bounds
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
