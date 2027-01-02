package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.cards.CardPicture
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** Pick other sticky notes on the same page to join with directional arrows. */
@Composable
fun ConnectStickyDialog(editor: PageEditor, fromId: String, onClose: () -> Unit) {
    val from = editor.items.find { it.id == fromId }
    val fromSticky = from?.extra as? Sticky
    if (from == null || fromSticky == null) {
        onClose()
        return
    }
    var links by remember(fromId) { mutableStateOf(fromSticky.linksTo.toSet()) }
    val others = editor.items.filter { it.pageId == from.pageId && it.id != fromId && it.extra is Sticky }

    fun labelFor(id: String, index: Int): String {
        val text = editor.items.firstOrNull { it.extra is Words && it.extra?.on == id }
            ?.let { (it.extra as? Words)?.text?.lines()?.firstOrNull { l -> l.isNotBlank() }?.trim() }
        val color = (editor.items.firstOrNull { it.id == id }?.extra as? Sticky)?.color?.label.orEmpty()
        return if (!text.isNullOrBlank()) "$color: ${text.take(28)}" else tr("Sticky note {0}", index + 1)
    }

    NotesDialog(tr("Connect sticky notes"), onClose) {
        if (others.isEmpty()) {
            Txt(tr("Add another sticky note on this page to connect them."), color = colors.ink3)
            return@NotesDialog
        }
        Txt(tr("Tap a sticky note to toggle an arrow connection."), style = NotesType.caption, color = colors.ink3)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            others.forEachIndexed { idx, target ->
                val connected = target.id in links
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clip(NotesShapes.button)
                        .background(if (connected) colors.panel else colors.surface)
                        .border(if (connected) 1.5.dp else 1.dp, if (connected) colors.ink2 else colors.line, NotesShapes.button)
                        .clickable(role = Role.Checkbox) {
                            editor.linkSticky(fromId, target.id)
                            links = if (connected) links - target.id else links + target.id
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .semantics { selected = connected },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Txt(labelFor(target.id, idx), Modifier.weight(1f), color = if (connected) colors.ink else colors.ink2)
                    if (connected) Icon(R.drawable.ic_check, tint = colors.ink, size = 18.dp)
                }
            }
        }
    }
}

/** Link a Tape item to a flashcard so tapping it prompts active recall before revealing. */
@Composable
fun LinkTapeCardDialog(editor: PageEditor, tapeId: String, onClose: () -> Unit) {
    val tape = editor.items.find { it.id == tapeId }?.extra as? Tape
    if (tape == null) {
        onClose()
        return
    }
    val study by LocalCards.current.study.collectAsState()
    val allCards = study?.let { s -> s.decks.flatMap { s.cardsIn(it.id) } }.orEmpty()
    var filter by remember { mutableStateOf("") }
    val shown = if (filter.isBlank()) allCards.take(40) else allCards.filter {
        it.front.contains(filter, ignoreCase = true) || it.back.contains(filter, ignoreCase = true)
    }.take(40)

    NotesDialog(tr("Link flashcard"), onClose) {
        if (allCards.isEmpty()) {
            Txt(tr("Create a flashcard first to link it to this tape."), color = colors.ink3)
            return@NotesDialog
        }
        Field(tr("Search cards"), filter, tr("Type to filter")) { filter = it }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (tape.cardId != null) {
                Button(tr("Remove linked card"), {
                    editor.linkTapeCard(tapeId, null)
                    onClose()
                })
            }
            for (card in shown) {
                val active = card.id == tape.cardId
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clip(NotesShapes.button)
                        .background(if (active) colors.panel else colors.surface)
                        .border(if (active) 1.5.dp else 1.dp, if (active) colors.ink2 else colors.line, NotesShapes.button)
                        .clickable(role = Role.RadioButton) {
                            editor.linkTapeCard(tapeId, card.id)
                            onClose()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .semantics { selected = active },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(card.front.ifBlank { tr("Flashcard") }, color = if (active) colors.ink else colors.ink2, maxLines = 2)
                        card.frontPicture?.let { CardPicture(it, Modifier.heightIn(max = 48.dp)) }
                        if (card.back.isNotBlank()) {
                            Txt(card.back, style = NotesType.caption, color = colors.ink3, maxLines = 1)
                        }
                    }
                    if (active) Icon(R.drawable.ic_check, tint = colors.ink, size = 18.dp)
                }
            }
        }
    }
}

/** Active-recall prompt shown when tapping a covered Tape linked to a flashcard. */
@Composable
fun RecallMaskDialog(cardId: String, onReveal: () -> Unit, onClose: () -> Unit) {
    val study by LocalCards.current.study.collectAsState()
    val card = study?.card(cardId)
    var answer by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }

    if (card == null) {
        NotesDialog(tr("Recall"), onClose) {
            Txt(tr("The linked flashcard is no longer available."), color = colors.ink3)
            WideButton(tr("Reveal"), {
                onReveal()
                onClose()
            })
        }
        return
    }

    NotesDialog(tr("Recall"), onClose) {
        if (card.front.isNotBlank()) Txt(card.front, style = NotesType.body, color = colors.ink)
        card.frontPicture?.let { CardPicture(it, Modifier.heightIn(max = 200.dp)) }
        Field(tr("Your answer"), answer, tr("Recall before revealing")) { answer = it }
        if (shown) {
            if (card.back.isNotBlank()) Txt(card.back, style = NotesType.body, color = colors.green)
            card.backPicture?.let { CardPicture(it, Modifier.heightIn(max = 200.dp)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!shown) {
                Button(tr("Show answer"), { shown = true })
            }
            WideButton(tr("Reveal"), {
                onReveal()
                onClose()
            })
        }
    }
}
