package io.github.pwpp08.notes.cards

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.inSentence
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@Composable
fun SureDialog(title: String, text: String, button: String, onClose: () -> Unit, onDone: () -> Unit) = NotesDialog(title, onClose) {
    Txt(text, color = colors.ink2, maxLines = 5)
    WideButton(button, onDone)
}

@Composable
internal fun MessageDialog(title: String, text: String, button: String?, onClose: () -> Unit) = NotesDialog(title, onClose) {
    Txt(text, Modifier.padding(bottom = 6.dp), color = colors.ink2, maxLines = 8)
    if (button != null) WideButton(button, onClose)
}

@Composable
internal fun NewPerDayDialog(deck: Deck, onClose: () -> Unit, onDone: (Int) -> Unit) = NotesDialog(tr("New cards per day"), onClose) {
    Txt(
        tr("Every new card comes back several times in its first week, so 20 a day grows to about 150 reviews."),
        color = colors.ink2, maxLines = 4,
    )
    Choices(listOf(0, 5, 10, 20, 50), deck.newPerDay, onDone) { Txt("$it") }
}

/** Makes cards one after another, or changes [card]. */
@Composable
fun CardDialog(store: CardStore, deckId: String, card: Card?, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val front = rememberTextFieldState(card?.front ?: "")
    val was = remember { card?.let { kindOf(it.back, it.wrong) } }
    var kind by rememberSaveable { mutableStateOf(was ?: QuizMode.Flashcards) }
    val back = rememberTextFieldState(card?.let { typedBack(kind, it.back) } ?: "")
    val wrong = rememberTextFieldState(card?.wrong ?: "")
    var frontPicture by rememberSaveable { mutableStateOf(card?.frontPicture) }
    var backPicture by rememberSaveable { mutableStateOf(card?.backPicture) }
    var problem by remember { mutableStateOf<String?>(null) }
    var added by rememberSaveable { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf(false) }
    var forFront by rememberSaveable { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { from ->
        if (from != null) scope.launch {
            val name = store.addPhoto(context, from)
            problem = if (name == null) tr("That picture could not be opened.") else null
            if (name != null) if (forFront) frontPicture = name else backPicture = name
        }
    }
    /** The side being written with the pen, true for the front, and its strokes so far. */
    var writingFront by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var draft by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    fun write(front: Boolean) {
        keyboard?.hide()
        draft = null
        writingFront = front
    }
    writingFront?.let { onFront ->
        val title = if (onFront) tr("Front#card") else tr("Back#card")
        DisposableEffect(onFront) {
            fun close() {
                writingFront = null
                draft = null
            }
            store.writing = Writing(title, if (onFront) frontPicture else backPicture, draft, { draft = it }, { name ->
                val old = if (onFront) frontPicture.also { frontPicture = name } else backPicture.also { backPicture = name }
                old?.let { store.work { dropPicture(it) } }
                close()
            }, ::close)
            onDispose { store.writing = null }
        }
    }
    /** A picture that no saved card shows goes when the editor is closed without saving. */
    fun leave() {
        val unsaved = listOfNotNull(frontPicture, backPicture)
        store.work { unsaved.forEach { dropPicture(it) } }
        onClose()
    }
    fun choose(front: Boolean) {
        forFront = front
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // The dialog is a window of its own and would cover the paper, so it steps aside meanwhile.
    if (writingFront == null) NotesDialog(if (card == null) tr("Add cards") else tr("Edit card"), ::leave) {
        // Not for a card that is being written by hand: the keyboard would only be in the way.
        if (card == null) LaunchedEffect(Unit) { if (frontPicture == null && backPicture == null) focus.requestFocus() }
        KindPicker(QuizMode.types, kind, wrap = false) { picked ->
            // What was typed stays, written the way the new kind is typed.
            val typed = typedBack(picked, backOf(kind, back.text.toString()))
            kind = picked
            back.setTextAndPlaceCursorAtEnd(typed)
        }
        Side(tr("Front#card"), front, frontPicture, Modifier.focusRequester(focus), { choose(true) }, onWrite = { write(true) }) { frontPicture = null }
        Side(tr("Back#card"), back, backPicture, Modifier, { choose(false) }, backHint(kind), { write(false) }) { backPicture = null }
        if (kind == QuizMode.Choice) Side(tr("Wrong options"), wrong, null, Modifier, null, tr("Three of them, one on each line")) {}
        if (kind == QuizMode.TrueFalse) Side(tr("Wrong answer"), wrong, null, Modifier, null, tr("One that could be believed")) {}
        problem?.let { Txt(it, style = NotesType.caption, color = colors.ink2) }
        val filled = (front.text.isNotBlank() || frontPicture != null) && (back.text.isNotBlank() || backPicture != null)
        val draft = Card("", deckId, front.text.toString().trim(), backOf(kind, back.text.toString()), frontPicture, backPicture, createdAt = 0, wrong = wrong.text.toString())
        val missing = if (filled) missingFor(kind, draft) else null
        missing?.let { Txt(it, style = NotesType.caption, color = colors.ink2, maxLines = 3) }
        // A card that was saved before can always be saved again as the kind it was.
        val ready = filled && (missing == null || kind == was)
        WideButton(if (card == null) tr("Add card") else tr("Save"), {
            val f = front.text.toString().trim()
            val b = backOf(kind, back.text.toString())
            // Only these two kinds show the field. A card keeps what it had, whatever it is changed to.
            val w = if (kind == QuizMode.Choice || kind == QuizMode.TrueFalse) wrong.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { null } else card?.wrong
            if (card == null) {
                val new = NewCard(f, b, frontPicture, backPicture, w)
                scope.launch { store.addCards(deckId, listOf(new)) }
                // Back to typing only for somebody who typed this one.
                val typed = f.isNotEmpty()
                front.clearText()
                back.clearText()
                wrong.clearText()
                frontPicture = null
                backPicture = null
                added++
                if (typed) focus.requestFocus()
            } else {
                scope.launch {
                    store.changeCard(card.copy(front = f, back = b, frontPicture = frontPicture, backPicture = backPicture, wrong = w))
                    onClose()
                }
            }
        }, ready)
        if (card == null) {
            if (added > 0) Txt(tr("{0} added", counted(added, "card")), style = NotesType.caption, color = colors.ink3)
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(if (card.paused) tr("Resume") else tr("Pause"), {
                scope.launch {
                    store.changeCard(card.copy(paused = !card.paused))
                    onClose()
                }
            }, icon = if (card.paused) R.drawable.ic_play else R.drawable.ic_pause)
            Button(if (card.starredAt == null) tr("Star") else tr("Unstar"), {
                scope.launch {
                    store.star(card, card.starredAt == null)
                    onClose()
                }
            }, icon = R.drawable.ic_star)
            Button(tr("Delete"), { deleting = true }, icon = R.drawable.ic_trash_2)
        }
    }
    if (deleting && card != null) SureDialog(tr("Delete this card?"), tr("This cannot be undone. Your streak stays."), tr("Delete"), { deleting = false }) {
        scope.launch {
            store.deleteCard(card)
            onClose()
        }
    }
}

/** The text and picture of one side. */
@Composable
internal fun Side(
    name: String,
    text: TextFieldState,
    picture: String?,
    modifier: Modifier,
    onPick: (() -> Unit)?,
    hint: String = if (name == tr("Front#card")) tr("Question") else tr("Answer"),
    /** Opens the paper for this side, where that is offered. */
    onWrite: (() -> Unit)? = null,
    onDrop: () -> Unit,
) {
    Txt(name, style = NotesType.caption, color = colors.ink3)
    BasicTextField(
        text,
        modifier.fillMaxWidth().semantics { contentDescription = name },
        textStyle = NotesType.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.blue),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = if (picture == null) 2 else 1, maxHeightInLines = 6),
        decorator = { input ->
            Row(
                Modifier.border(1.dp, colors.line, NotesShapes.button).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).heightIn(min = if (picture == null) 72.dp else 48.dp).padding(vertical = 12.dp)) {
                    if (text.text.isEmpty()) Txt(hint, color = colors.ink3)
                    input()
                }
                if (onWrite != null && picture == null) {
                    IconButton(R.drawable.ic_pencil, tr("Write {0} by hand", name.inSentence()), onWrite, tint = colors.ink3)
                }
                if (onPick != null && picture == null) {
                    IconButton(R.drawable.ic_image_plus, tr("Add picture to {0}", name.inSentence()), onPick, tint = colors.ink3)
                }
            }
        },
    )
    if (picture != null) Row(verticalAlignment = Alignment.CenterVertically) {
        // Only what was written here can be written on again: a photo or circled ink holds no strokes.
        val folder = LocalCards.current.pictures
        val written by produceState(false, picture) {
            value = onWrite != null && withContext(Dispatchers.IO) { writtenIn(File(folder, picture)) != null }
        }
        CardPicture(picture, Modifier.weight(1f, fill = false).heightIn(max = 140.dp))
        if (written && onWrite != null) IconButton(R.drawable.ic_pencil, tr("Change handwriting on {0}", name.inSentence()), onWrite)
        IconButton(R.drawable.ic_x, tr("Remove picture from {0}", name.inSentence()), onDrop)
    }
}

/** Copies a photo into the app at a size fit for a card. Null when it cannot be read. */
internal suspend fun CardStore.addPhoto(context: Context, from: Uri): String? = withContext(Dispatchers.IO) {
    try {
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { d, info, _ ->
            val shrink = maxOf(info.size.width, info.size.height) / 1600f
            if (shrink > 1) d.setTargetSize((info.size.width / shrink).toInt().coerceAtLeast(1), (info.size.height / shrink).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val bytes = ByteArrayOutputStream().also {
            picture.compress(if (picture.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 88, it)
        }.toByteArray()
        addPicture(bytes, newId() + if (picture.hasAlpha()) ".png" else ".jpg")
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
