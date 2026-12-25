package io.github.pwpp08.notes.ai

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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.cards.CardText
import io.github.pwpp08.notes.cards.DeckPicker
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.cards.usualDeck
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** Flashcards made from notes, for whichever screen shows some. */
val LocalAutoCards = staticCompositionLocalOf<AutoCards> { error("No automatic flashcards") }

private fun counted(n: Int) = if (n == 1) tr("1 new flashcard") else tr("{0} new flashcards", n)

/** A line in a document's settings that says how flashcards from it are doing. */
@Composable
fun AutoCardsLine(doc: Doc, onOpen: () -> Unit) {
    val auto = LocalAutoCards.current
    val rows by auto.rows.collectAsState()
    val suggestions by auto.learning.suggestions.collectAsState()
    val on = rows.any { it.id == doc.id && it.wanted }
    val waiting = suggestions.count { it.docId == doc.id && it.verdict == Verdict.Waiting }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.control).clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_gallery_vertical_end, tint = colors.green, size = 18.dp)
        Txt(if (waiting > 0) counted(waiting) else tr("Automatic flashcards"), Modifier.weight(1f))
        Txt(if (waiting > 0) tr("Look") else if (on) tr("On") else tr("Off"), style = NotesType.caption, color = colors.ink3)
    }
}

/** The switch for a document, and the cards that wait for a decision. */
@Composable
fun AutoCardsDialog(doc: Doc, onClose: () -> Unit) = NotesDialog(tr("Flashcards from these notes"), onClose) {
    val auto = LocalAutoCards.current
    val store = LocalCards.current
    val scope = rememberCoroutineScope()
    val rows by auto.rows.collectAsState()
    val all by auto.learning.suggestions.collectAsState()
    val study by store.study.collectAsState()
    val waiting = all.filter { it.docId == doc.id && it.verdict == Verdict.Waiting }
    var making by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }

    Toggle(tr("Make flashcards automatically"), rows.any { it.id == doc.id && it.wanted }) { on -> scope.launch { auto.switch(doc.id, on) } }
    Txt(
        tr("Once you have written enough and stop for two minutes, the pages with new writing go to the tutor. At most once a day for each document and {0} times a month. You choose which cards to keep.", AutoCards.A_MONTH),
        style = NotesType.caption, color = colors.ink3, maxLines = 6,
    )
    val decks = study?.decks
    if (waiting.isNotEmpty() && decks != null) {
        var deckId by remember { mutableStateOf(store.usualDeck(decks, doc.name)) }
        // Whatever is decided goes on when the dialog closes. A new deck is made only once.
        fun keep(cards: List<Suggestion>) {
            scope.launch { deckId = auto.keep(cards, deckId, doc.name) }
        }
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (card in waiting) key(card.id) { Waiting(card, onKeep = { keep(listOf(it)) }, onDrop = { scope.launch { auto.learning.drop(listOf(card)) } }) }
        }
        DeckPicker(decks, doc.name, deckId) { deckId = it }
        WideButton(if (waiting.size == 1) tr("Keep 1 card") else tr("Keep {0} cards", waiting.size), { keep(waiting) })
    }
    said?.let { Txt(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink2, maxLines = 4) }
    if (making) Txt(tr("Reading your notes\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
    else if (waiting.isEmpty()) WideButton(tr("Make some now"), {
        making = true
        said = null
        scope.launch {
            try {
                if (auto.makeNow(doc.id) == 0) said = tr("There was nothing new to make cards from.")
            } catch (e: TutorProblem) {
                said = e.message
            } finally {
                making = false
            }
        }
    })
}

@Composable
private fun Waiting(card: Suggestion, onKeep: (Suggestion) -> Unit, onDrop: () -> Unit) = Column(
    Modifier.fillMaxWidth().border(1.dp, colors.line, NotesShapes.control).padding(start = 14.dp, end = 4.dp, top = 10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    var editing by remember { mutableStateOf(false) }
    var front by remember { mutableStateOf(card.front) }
    var back by remember { mutableStateOf(card.back) }
    if (editing) {
        Field(tr("Front#card"), front, tr("Question"), Modifier.padding(end = 10.dp)) { front = it }
        Field(tr("Back#card"), back, tr("Answer"), Modifier.padding(end = 10.dp)) { back = it }
    } else {
        CardText(front, NotesType.bodyStrong)
        CardText(back, NotesType.body)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        IconButton(R.drawable.ic_pencil, if (editing) tr("Done editing") else tr("Edit this card"), { editing = !editing }, tint = colors.ink3, iconSize = 18.dp)
        IconButton(R.drawable.ic_x, tr("Drop this card"), onDrop, tint = colors.ink3, iconSize = 18.dp)
        IconButton(R.drawable.ic_check, tr("Keep this card"), {
            if (front.isNotBlank() && back.isNotBlank()) onKeep(card.copy(front = front.trim(), back = back.trim()))
        }, tint = colors.green, iconSize = 18.dp)
    }
}

/** What the tutor noticed about how somebody studies, all of it theirs to change. */
@Composable
fun LearnedDialog(learning: Learning, onClose: () -> Unit) = NotesDialog(tr("What your tutor learned"), onClose) {
    val scope = rememberCoroutineScope()
    val learned by learning.learned.collectAsState()
    var editing by remember { mutableStateOf<Habit?>(null) }
    var text by remember { mutableStateOf("") }
    var erasing by remember { mutableStateOf(false) }

    Toggle(tr("Use this in answers and flashcards"), learned.on) { on -> scope.launch { learning.switch(on) } }
    Txt(
        tr("Worked out from what you ask, which flashcards you keep and which you forget. The tutor gets only the sentences below, with each question."),
        style = NotesType.caption, color = colors.ink3, maxLines = 5,
    )
    if (learned.habits.isEmpty()) Txt(tr("Nothing yet. It takes a few weeks of questions and flashcards."), color = colors.ink3, maxLines = 3)
    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
        for (habit in learned.habits) Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(habit.text, Modifier.weight(1f).padding(vertical = 8.dp), maxLines = 5)
            IconButton(R.drawable.ic_pencil, tr("Change: {0}", habit.text), {
                editing = habit
                text = habit.text
            }, tint = colors.ink3, iconSize = 18.dp)
            IconButton(R.drawable.ic_x, tr("Remove: {0}", habit.text), { scope.launch { learning.drop(habit) } }, tint = colors.ink3, iconSize = 18.dp)
        }
    }
    Field(if (editing == null) tr("Tell your tutor something") else tr("Change"), text, tr("I have an exam in May")) { text = it.take(200) }
    WideButton(tr("Save"), {
        val habit = editing
        val line = text.trim()
        scope.launch { if (habit == null) learning.add(line) else learning.change(habit, line) }
        editing = null
        text = ""
    }, text.isNotBlank())
    Button(tr("Erase everything"), { erasing = true }, icon = R.drawable.ic_trash_2)
    if (erasing) NotesDialog(tr("Erase everything?"), { erasing = false }) {
        Txt(tr("This forgets everything here, your own sentences too. Flashcards and conversations stay."), color = colors.ink2, maxLines = 4)
        WideButton(tr("Erase"), {
            erasing = false
            scope.launch { learning.erase() }
        })
    }
}
