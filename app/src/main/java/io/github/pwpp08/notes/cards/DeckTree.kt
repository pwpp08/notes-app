package io.github.pwpp08.notes.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** How far to the right a deck inside others begins. */
internal val STEP = 24.dp

/** Square, so that a tick is not taken for a choice of only one. */
private val BOX = RoundedCornerShape(6.dp)

/** The decks of [top] and inside them, each with how deep it is. Those inside a folded one are left out. */
private fun shown(study: Study, top: List<Deck>, folded: Map<String, Boolean>): List<Pair<Deck, Int>> {
    fun under(deck: Deck, depth: Int): List<Pair<Deck, Int>> =
        listOf(deck to depth) + if (folded[deck.id] == true) emptyList() else study.childrenOf(deck.id).flatMap { under(it, depth + 1) }
    return top.flatMap { under(it, 0) }
}

/** The arrow that folds a deck's subdecks away, or the room it would take. */
@Composable
private fun Fold(store: CardStore, study: Study, deck: Deck, any: Boolean) {
    if (study.childrenOf(deck.id).isNotEmpty()) {
        val folded = store.folded[deck.id] == true
        IconButton(
            if (folded) R.drawable.ic_chevron_right else R.drawable.ic_chevron_down,
            if (folded) tr("Show the subdecks of {0}", deck.name) else tr("Hide the subdecks of {0}", deck.name),
            { store.folded[deck.id] = !folded }, tint = colors.ink3,
        )
    } else if (any) Box(Modifier.size(48.dp))
}

/** Decks as a list, subdecks under their deck, each with what waits in it and a button that starts on it. */
@Composable
internal fun DeckTree(store: CardStore, study: Study, top: List<Deck>, now: Long, onOpen: (String) -> Unit) = Column(
    Modifier.fillMaxWidth().background(colors.surface, NotesShapes.card).border(1.dp, colors.line, NotesShapes.card).padding(vertical = 4.dp),
) {
    val rows = shown(study, top, store.folded)
    val nested = top.any { study.childrenOf(it.id).isNotEmpty() }
    for ((i, row) in rows.withIndex()) {
        val (deck, depth) = row
        if (i > 0) Line()
        val left = remember(study, deck.id, now) { study.todo(deck.id, now) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) { onOpen(CardPlace.deck(deck.id)) }
                .padding(start = (if (nested) 4.dp else 16.dp) + STEP * depth, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(if (LocalRoom.current.phone) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Fold(store, study, deck, nested)
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Txt(deck.name, style = NotesType.bodyStrong)
                Txt(
                    if (left.total > 0) tr("{0} to study \u2022 {1} new", left.total, left.new) else counted(study.cardsUnder(deck.id).size, "card"),
                    style = NotesType.caption, color = colors.ink3,
                )
            }
            if (left.total > 0) {
                Txt("${left.total}", style = NotesType.bodyStrong, color = colors.green)
                IconButton(R.drawable.ic_play, tr("Review {0}", deck.name), { onOpen(CardPlace.review(deck.id)) })
            } else Icon(R.drawable.ic_chevron_right, tint = colors.ink3)
        }
    }
}

/**
 * Which decks a quiz asks from. Ticking a deck ticks its subdecks with it; each can then be
 * changed by itself. What is kept is what was left out, so that a deck made later is in.
 */
@Composable
internal fun DeckChecks(study: Study, top: List<Deck>, without: Set<String>, onChange: (Set<String>) -> Unit) = Column(
    Modifier.fillMaxWidth().background(colors.surface, NotesShapes.card).border(1.dp, colors.line, NotesShapes.card).padding(vertical = 4.dp),
) {
    for ((deck, depth) in shown(study, top, emptyMap())) {
        val all = study.subtree(deck.id)
        val out = all.count { it in without }
        val state = when (out) {
            0 -> ToggleableState.On
            all.size -> ToggleableState.Off
            else -> ToggleableState.Indeterminate
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .triStateToggleable(state, role = Role.Checkbox) { onChange(if (out == 0) without + all else without - all.toSet()) }
                .padding(start = 16.dp + STEP * depth, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(22.dp).clip(BOX)
                    .background(if (state == ToggleableState.Off) colors.surface else colors.action)
                    .border(1.5.dp, if (state == ToggleableState.Off) colors.ink3 else colors.action, BOX),
                contentAlignment = Alignment.Center,
            ) {
                if (state != ToggleableState.Off) Icon(if (state == ToggleableState.On) R.drawable.ic_check else R.drawable.ic_minus, tint = colors.onAction, size = 14.dp)
            }
            Txt(deck.name, Modifier.weight(1f))
            Txt("${study.cardsUnder(deck.id).size}", style = NotesType.caption, color = colors.ink3)
        }
    }
}

/** Where a deck or a card is to go. [none] names the choice of no deck at all, when there is one. */
@Composable
internal fun MoveDialog(title: String, decks: List<Deck>, study: Study, now: String?, none: String?, onClose: () -> Unit, onPick: (String?) -> Unit) =
    NotesDialog(title, onClose) {
        Column {
            if (none != null) DeckLine(none, now == null) { onPick(null) }
            for (deck in decks) DeckLine(deck.name, deck.id == now, study.chain(deck.id).size - 1) { onPick(deck.id) }
        }
    }
