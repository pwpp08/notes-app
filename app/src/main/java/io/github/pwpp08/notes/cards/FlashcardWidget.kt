package io.github.pwpp08.notes.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** The review beside the notes. Remembers one deck, or goes through all of them. */
@Composable
fun FlashcardWidget(store: CardStore, deckId: String?, onDeck: (String?) -> Unit) {
    val study by store.study.collectAsState()
    val decks = study?.decks ?: return
    var choosing by rememberSaveable { mutableStateOf(false) }
    // The deck may have been deleted since.
    val deck = decks.find { it.id == deckId }?.id
    if (!choosing && decks.isNotEmpty()) {
        ReviewPane(store, deck, small = true) { choosing = true }
        return
    }
    Column(Modifier.fillMaxSize().background(colors.surface).verticalScroll(rememberScrollState()).padding(12.dp)) {
        if (decks.isEmpty()) {
            Txt(tr("No decks yet. Circle something with the lasso and pick Flashcard."), color = colors.ink3, maxLines = 4)
            return@Column
        }
        Txt(tr("Review"), Modifier.padding(start = 12.dp, bottom = 4.dp), NotesType.caption, colors.ink3)
        fun choose(id: String?) {
            onDeck(id)
            choosing = false
        }
        DeckLine(tr("All decks"), deck == null) { choose(null) }
        for (d in decks) DeckLine(d.name, d.id == deck, depthOf(d, decks)) { choose(d.id) }
    }
}
