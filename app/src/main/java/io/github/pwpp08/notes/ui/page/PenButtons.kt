package io.github.pwpp08.notes.ui.page

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

private val PenButton.icon
    get() = when (this) {
        PenButton.Erase -> R.drawable.ic_eraser
        PenButton.Select -> R.drawable.ic_lasso
        PenButton.Highlight -> R.drawable.ic_highlighter
        PenButton.Pen1, PenButton.Pen2, PenButton.Pen3 -> R.drawable.ic_pen_tool
        PenButton.Snapshot -> R.drawable.ic_snapshot
        PenButton.Ask -> R.drawable.ic_sparkles
        PenButton.Move -> R.drawable.ic_move
        PenButton.Undo -> R.drawable.ic_undo_2
        PenButton.Flip -> R.drawable.ic_arrow_left_right
        PenButton.Write -> R.drawable.ic_ban
    }

/** Pens show the color they would write in, as on the toolbar. */
@Composable
private fun Picture(button: PenButton, tools: Tools) {
    val preset = button.pen?.let(tools.pens::getOrNull)
    Icon(button.icon, tint = preset?.color?.shown() ?: colors.ink)
}

/** All that the pen's button can do, as tiles. */
@Composable
private fun PenButtonTiles(options: List<PenButton>, chosen: PenButton, tools: Tools, columns: Int, onChoose: (PenButton) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in options.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in row) Choice(option.label, option == chosen, Modifier.weight(1f), { onChoose(option) }) { Picture(option, tools) }
            repeat(columns - row.size) { Box(Modifier.weight(1f)) }
        }
    }

/** One row with what is chosen. A tap opens the rest below it, and choosing closes them again. */
@Composable
fun PenButtonList(title: String, options: List<PenButton>, chosen: PenButton, tools: Tools, hint: String, onChoose: (PenButton) -> Unit) = Column {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
            .clickable(onClickLabel = if (open) tr("Close the list") else tr("Open the list"), role = Role.DropdownList) { open = !open }
            .semantics { stateDescription = if (open) tr("Open#state") else tr("Closed") },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(title, Modifier.weight(1f), maxLines = 2)
        Picture(chosen, tools)
        Txt(chosen.label, color = colors.ink2)
        Icon(if (open) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, tint = colors.ink3, size = 16.dp)
    }
    AnimatedVisibility(open) {
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PenButtonTiles(options, chosen, tools, if (LocalRoom.current.phone) 3 else 4) {
                onChoose(it)
                open = false
            }
            Txt(hint, style = NotesType.caption, color = colors.ink3, maxLines = 5)
        }
    }
}

/** What the button does in this document, and whether that is its own choice. Opens [PenButtonPage]. */
@Composable
internal fun PenButtonRow(own: PenButton?, tools: Tools, onOpen: () -> Unit) {
    Txt(tr("Button on the pen"), style = NotesType.caption, color = colors.ink3)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
            .clickable(onClickLabel = tr("Choose what the button does here"), role = Role.Button, onClick = onOpen).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val now = own ?: tools.choices.penButton
        Picture(now, tools)
        Column(Modifier.weight(1f)) {
            Txt(now.label)
            Txt(if (own == null) tr("As in Settings") else tr("Only here"), style = NotesType.caption, color = colors.ink3)
        }
        Icon(R.drawable.ic_arrow_right, tint = colors.ink3, size = 16.dp)
    }
}

/** Takes the place of the Paper tray's other choices, which leave no room for it. */
@Composable
internal fun PenButtonPage(own: PenButton?, tools: Tools, onChoose: (PenButton?) -> Unit, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(R.drawable.ic_arrow_left, tr("Back"), onBack)
        Txt(tr("Button on the pen"), style = NotesType.bodyStrong)
    }
    val where = if (tools.flip != null) tr("this notebook and its PDFs") else tr("this document only")
    Txt(tr("Hold it while the pen touches the page. This is for {0}.", where), style = NotesType.caption, color = colors.ink3, maxLines = 3)
    PenButtonTiles(PenButton.entries.filter { it != PenButton.Flip || tools.flip != null || own == it }, own ?: tools.choices.penButton, tools, 3, onChoose)
    if (own != null) WideButton(tr("Use Settings: {0}", tools.choices.penButton.label), { onChoose(null) })
}
