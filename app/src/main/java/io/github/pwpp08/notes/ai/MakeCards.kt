package io.github.pwpp08.notes.ai

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.cards.CardText
import io.github.pwpp08.notes.cards.DeckPicker
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.cards.usualDeck
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** Turns an answer, and what was circled for it, into flashcards. A new deck is named after [doc]. */
@Composable
fun MakeCardsDialog(tutor: Tutor, doc: Doc, text: String, picture: ByteArray?, onClose: () -> Unit) = NotesDialog(tr("Make flashcards"), onClose) {
    val store = LocalCards.current
    val learning = LocalAutoCards.current.learning
    val title = doc.name
    var left by remember { mutableStateOf<List<MadeCard>>(emptyList()) }
    var made by remember { mutableStateOf<List<MadeCard>?>(null) }
    var problem by remember { mutableStateOf<TutorProblem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        problem = null
        try {
            made = tutor.makeCards(picture, text).ifEmpty { throw TutorProblem(tr("There was nothing here to make cards from.")) }
        } catch (e: TutorProblem) {
            problem = e
        }
    }
    val study by store.study.collectAsState()
    val cards = made
    val decks = study?.decks
    val failed = problem
    if (failed != null) {
        Txt(failed.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 6)
        WideButton(tr("Try again"), { attempt++ })
        return@NotesDialog
    }
    if (cards == null || decks == null) {
        Txt(tr("Writing cards\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
        return@NotesDialog
    }
    var deckId by remember { mutableStateOf(store.usualDeck(decks, title)) }
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (card in cards) Row(Modifier.fillMaxWidth().border(1.dp, colors.line, NotesShapes.control).padding(start = 14.dp, top = 2.dp, bottom = 12.dp)) {
            Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CardText(card.front, NotesType.bodyStrong)
                CardText(card.back, NotesType.body)
            }
            IconButton(R.drawable.ic_x, tr("Leave this card out"), {
                made = cards - card
                left = left + card
            }, tint = colors.ink3, iconSize = 18.dp)
        }
    }
    DeckPicker(decks, title, deckId) { deckId = it }
    WideButton(if (cards.size == 1) tr("Add 1 card") else tr("Add {0} cards", cards.size), {
        store.work {
            val deck = deckId ?: addDeck(title).id
            lastDeck = deck
            val added = addCards(deck, cards.map { NewCard(it.front, it.back) })
            learning.decided(doc.id, cards.zip(added.map { it.id }), left)
        }
        onClose()
    }, cards.isNotEmpty())
}
