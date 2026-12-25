package io.github.pwpp08.notes.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ai.RichText
import io.github.pwpp08.notes.cards.Card
import io.github.pwpp08.notes.cards.Grade
import io.github.pwpp08.notes.cards.Review
import io.github.pwpp08.notes.cards.Schedule
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesType
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The time, which moves on by itself: a card can come due while the screen is open. */
@Composable
private fun minute(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun DecksScreen(notes: Notes, onReview: (String?) -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp)) {
    val study = notes.study.collectAsState().value ?: return@Column
    val now = minute()
    val all = study.todo(null, now).total
    Row(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt("Flashcards", Modifier.weight(1f), NotesType.greeting)
        if (all > 0) Button("Study all $all") { onReview(null) }
    }
    if (study.decks.isEmpty()) Txt("Decks you make on your tablet show up here.", color = colors.ink3)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (deck in study.decks) {
            val todo = study.todo(deck.id, now)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(NotesShapes.card).background(colors.surface).border(1.dp, colors.line, NotesShapes.card)
                    .clickable(todo.total > 0) { onReview(deck.id) }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon("gallery_vertical_end", colors.green, 24.dp)
                Column(Modifier.weight(1f)) {
                    Txt(deck.name, style = NotesType.strong)
                    Txt(study.cardsIn(deck.id).size.let { if (it == 1) "1 card" else "$it cards" }, style = NotesType.caption, color = colors.ink3)
                }
                Txt(if (todo.total == 0) "Done for today" else "${todo.due} due, ${todo.new} new", style = NotesType.caption, color = if (todo.total == 0) colors.ink3 else colors.ink)
            }
        }
        Box(Modifier.height(24.dp))
    }
}

/** One card after the other. Space shows the answer, 1 to 4 grade it. */
@Composable
fun ReviewScreen(notes: Notes, deckId: String?, keys: Keys, onBack: () -> Unit) {
    val study = notes.study.collectAsState().value ?: return
    val scope = rememberCoroutineScope()
    val pictures = remember(notes) { Pictures(notes.files, scope) }
    var card by remember { mutableStateOf<Card?>(null) }
    var open by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<Review?>(null) }
    var busy by remember { mutableStateOf(false) }
    val now = minute()
    // The card on screen stays until it is graded, whatever sync brings in.
    if (!busy && (card == null || study.card(card!!.id) == null)) card = study.next(deckId, System.currentTimeMillis())
    fun grade(grade: Grade) {
        val shown = card ?: return
        if (busy || !open) return
        busy = true
        scope.launch {
            val given = notes.grade(shown.id, grade)
            // The next card depends on this grade being counted.
            while (notes.study.value?.reviewsOf(shown.id)?.any { it.id == given.id } != true) delay(10)
            last = given
            open = false
            card = notes.study.value?.next(deckId, System.currentTimeMillis())
            busy = false
        }
    }
    fun undo() {
        val review = last ?: return
        last = null
        scope.launch {
            notes.takeBack(review)
            card = notes.study.value?.card(review.cardId)
            open = true
        }
    }
    val press by rememberUpdatedState<(KeyEvent) -> Boolean> { e ->
        if (e.type != KeyEventType.KeyDown) false else when (e.key) {
            Key.Spacebar, Key.Enter -> if (open) grade(Grade.Good) else open = card != null
            Key.One, Key.NumPad1 -> grade(Grade.Again)
            Key.Two, Key.NumPad2 -> grade(Grade.Hard)
            Key.Three, Key.NumPad3 -> grade(Grade.Good)
            Key.Four, Key.NumPad4 -> grade(Grade.Easy)
            else -> null
        } != null
    }
    DisposableEffect(Unit) {
        val mine: (KeyEvent) -> Boolean = { press(it) }
        keys.page = mine
        onDispose { if (keys.page === mine) keys.page = null }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton("arrow_left", "Back", onClick = onBack)
            Txt(deckId?.let(study::deck)?.name ?: "All decks", Modifier.weight(1f).padding(horizontal = 8.dp), NotesType.title)
            Txt("${study.todo(deckId, now).total} left", Modifier.padding(end = 12.dp), NotesType.caption, colors.ink3)
            IconButton("undo_2", "Undo last grade", enabled = last != null) { undo() }
        }
        val shown = card
        if (shown == null) {
            Txt("Done for today", Modifier.padding(top = 120.dp, bottom = 8.dp), NotesType.greeting)
            Txt("${study.reviewsOn(study.today(now))} reviews today", color = colors.ink2)
            return@Column
        }
        Column(
            Modifier.weight(1f, fill = false).widthIn(max = 720.dp).fillMaxWidth().clip(NotesShapes.card).background(colors.surface).border(1.dp, colors.line, NotesShapes.card)
                .clickable(!open) { open = true }.verticalScroll(rememberScrollState()).padding(28.dp).heightIn(min = 220.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Side(shown.front, shown.frontPicture, pictures)
            if (open) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                Side(shown.back, shown.backPicture, pictures)
            }
        }
        Box(Modifier.height(16.dp))
        if (!open) Button("Show answer", modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()) { open = true }
        else Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val waits = study.preview(shown.id, now)
            for ((i, g) in Grade.entries.withIndex()) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Button("${i + 1}  ${g.name}", !busy, primary = g == Grade.Good, modifier = Modifier.fillMaxWidth()) { grade(g) }
                Txt(wait(waits.getValue(g), now), Modifier.padding(top = 4.dp), NotesType.caption, colors.ink3)
            }
        }
        Box(Modifier.height(24.dp))
    }
}

private fun wait(next: Schedule, now: Long) = when (next.days) {
    0 -> "${maxOf(1, (next.due - now) / 60_000)} min"
    1 -> "1 day"
    in 2..60 -> "${next.days} days"
    else -> "${Math.round(next.days / 30.4)} months"
}

@Composable
private fun Side(text: String, picture: String?, pictures: Pictures) {
    if (text.isNotBlank()) RichText(text, Modifier.fillMaxWidth())
    picture?.let { pictures.image("card-pictures", it) }?.let { Image(it, null, Modifier.fillMaxWidth().heightIn(max = 420.dp)) }
}
