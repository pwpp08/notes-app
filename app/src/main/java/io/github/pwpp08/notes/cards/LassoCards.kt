package io.github.pwpp08.notes.cards

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.Painter
import io.github.pwpp08.notes.ui.page.ToolButton
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** A card begun from circled ink. It waits, even on another page, until its answer is circled too. */
class LassoCard {
    val front = TextFieldState()
    val back = TextFieldState()
    var frontPicture by mutableStateOf<String?>(null)
    var backPicture by mutableStateOf<String?>(null)
    var asking by mutableStateOf(true)

    val hasFront get() = frontPicture != null || front.text.isNotBlank()
    val hasBack get() = backPicture != null || back.text.isNotBlank()
}

/** The circled ink on a clear background, dark enough for light paper. */
private suspend fun PageEditor.selectionPicture(): ByteArray? {
    val selection = selection ?: return null
    val picked = marks.filter { it.row.id in selection.ids }.map { Mark.of(it.row, Color.BLACK, it.left, it.top) }
    if (picked.isEmpty()) return null
    val box = selection.bounds.grown(8f)
    val width = box.right - box.left
    val height = box.bottom - box.top
    return withContext(Dispatchers.Default) {
        val scale = minOf(3f, 1600 / maxOf(width, height))
        val picture = createBitmap((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
        val canvas = Canvas(picture)
        val painter = Painter(scale)
        for (mark in picked) painter.stroke(canvas, mark, mark.at, Viewport(scale, -box.left * scale, -box.top * scale))
        ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}

/** The button in the menu of the lasso. The first tap makes the question, the second the answer. */
@Composable
fun FlashcardTool(editor: PageEditor) {
    val store = LocalCards.current
    ToolButton(tr("Flashcard"), R.drawable.ic_gallery_vertical_end, false) {
        store.work {
            val picture = editor.selectionPicture() ?: return@work
            val name = addPicture(picture, inkPictureName(newId()))
            editor.deselect()
            val card = lassoCard ?: LassoCard().also { lassoCard = it }
            val old = if (card.hasFront) card.backPicture.also { card.backPicture = name } else card.frontPicture.also { card.frontPicture = name }
            old?.let { dropPicture(it) }
            card.asking = true
        }
    }
}

/** The card being made, over the page. [title] names a new deck after the document. */
@Composable
fun BoxScope.LassoCardMaker(title: String) {
    val store = LocalCards.current
    val card = store.lassoCard ?: return
    val scope = rememberCoroutineScope()
    fun discard() {
        store.lassoCard = null
        store.work { listOfNotNull(card.frontPicture, card.backPicture).forEach { dropPicture(it) } }
    }
    if (!card.asking) {
        Row(
            Modifier.align(Alignment.BottomCenter).padding(24.dp).shadow(8.dp, NotesShapes.control)
                .background(colors.surface, NotesShapes.control).padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.ic_gallery_vertical_end, tint = colors.green)
            Txt(tr("Circle the answer, then tap Flashcard"), Modifier.clickable(role = Role.Button) { card.asking = true }.padding(vertical = 13.dp))
            IconButton(R.drawable.ic_x, tr("Discard flashcard"), ::discard)
        }
        return
    }
    val study by store.study.collectAsState()
    val decks = study?.decks ?: return
    var deckId by remember(card) { mutableStateOf(store.usualDeck(decks, title)) }
    NotesDialog(tr("New flashcard"), ::discard) {
        Side(tr("Front#card"), card.front, card.frontPicture, Modifier, null) {
            card.frontPicture?.let { name -> store.work { dropPicture(name) } }
            card.frontPicture = null
        }
        Side(tr("Back#card"), card.back, card.backPicture, Modifier, null) {
            card.backPicture?.let { name -> store.work { dropPicture(name) } }
            card.backPicture = null
        }
        DeckPicker(decks, title, deckId) { deckId = it }
        if (card.hasFront && !card.hasBack) {
            WideButton(tr("Circle the answer"), { card.asking = false })
            Txt(tr("Or type the answer above."), style = NotesType.caption, color = colors.ink3)
        } else {
            WideButton(tr("Add card"), {
                store.lassoCard = null
                scope.launch {
                    val deck = deckId ?: store.addDeck(title).id
                    store.lastDeck = deck
                    store.addCards(
                        deck,
                        listOf(NewCard(card.front.text.toString().trim(), card.back.text.toString().trim(), card.frontPicture, card.backPicture)),
                    )
                }
            }, card.hasFront && card.hasBack)
        }
    }
}

/** Where new cards go unless somebody says otherwise: the last deck used, or the one named after the document. */
internal fun CardStore.usualDeck(decks: List<Deck>, title: String) =
    lastDeck?.takeIf { id -> decks.any { it.id == id } } ?: decks.find { it.name == title }?.id

/** Chooses a deck, or null for a new one called [title]. */
@Composable
internal fun DeckPicker(decks: List<Deck>, title: String, deckId: String?, onPick: (String?) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Txt(tr("Deck"), style = NotesType.caption, color = colors.ink3)
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button).border(1.dp, colors.line, NotesShapes.button)
            .clickable(onClickLabel = tr("Choose a deck"), role = Role.Button) { choosing = !choosing }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val byId = decks.associateBy { it.id }
        // With the decks around it, so that two of the same name can be told apart.
        fun path(deck: Deck) = generateSequence(deck) { d -> d.parentId?.let(byId::get) }.take(decks.size).toList().asReversed()
        Txt(byId[deckId]?.let { d -> path(d).joinToString(" / ") { it.name } } ?: tr("New deck: {0}", title), Modifier.weight(1f))
        Icon(R.drawable.ic_chevron_down, tint = colors.ink3)
    }
    if (choosing) Column(Modifier.fillMaxWidth().heightIn(max = 192.dp).verticalScroll(rememberScrollState())) {
        for (deck in decks) DeckLine(deck.name, deck.id == deckId, depthOf(deck, decks)) {
            onPick(deck.id)
            choosing = false
        }
        if (decks.none { it.name == title }) DeckLine(tr("New deck: {0}", title), deckId == null) {
            onPick(null)
            choosing = false
        }
    }
}

/** How many decks are around this one. [decks] are in the order of [Study], which has no circles. */
internal fun depthOf(deck: Deck, decks: List<Deck>): Int {
    val byId = decks.associateBy { it.id }
    return generateSequence(deck) { d -> d.parentId?.let(byId::get) }.take(decks.size).count() - 1
}

@Composable
internal fun DeckLine(name: String, on: Boolean, depth: Int = 0, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button).background(if (on) colors.panel else colors.surface)
        .clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(start = 12.dp + STEP * depth, end = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(R.drawable.ic_square_stack, tint = colors.green)
    Txt(name, Modifier.weight(1f))
    if (on) Icon(R.drawable.ic_check, size = 16.dp)
}
