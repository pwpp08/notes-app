package io.github.pwpp08.notes.cards

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.settings.QuizTypes
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.gutter
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val QuizMode.icon get() = when (this) {
    QuizMode.Flashcards -> R.drawable.ic_gallery_vertical_end
    QuizMode.Choice -> R.drawable.ic_list_todo
    QuizMode.TrueFalse -> R.drawable.ic_square_check
    QuizMode.Typing -> R.drawable.ic_pencil
    QuizMode.Ordering -> R.drawable.ic_chevrons_up_down
    QuizMode.Matching -> R.drawable.ic_arrow_left_right
    QuizMode.Mixed -> R.drawable.ic_sparkles
}

private val QuizMode.about get() = when (this) {
    QuizMode.Flashcards -> tr("Turn the card over and grade yourself")
    QuizMode.Choice -> tr("Pick one of four")
    QuizMode.TrueFalse -> tr("Is this the answer?")
    QuizMode.Typing -> tr("Write the answer yourself")
    QuizMode.Ordering -> tr("Put steps in their order")
    QuizMode.Matching -> tr("Find what belongs together")
    QuizMode.Mixed -> tr("A bit of everything that fits")
}

/** Begins a quiz with the settings as they are, or null when no card fits them. */
internal fun CardStore.quiz(study: Study, settings: Settings, deckId: String?, test: Boolean, without: Set<String> = emptySet()): Quiz? {
    val mode = settings.quizMode
    val scoped = study.inScope(deckId, settings.quizScope, time(), without).filter { !mode.picky || maker.fits(mode, it, study.cardsIn(it.deckId)) }
    // What is due comes in the order of a review. Otherwise the same first cards would come up every time.
    val cards = if (test || settings.quizScope != Scope.Due) scoped.shuffled() else scoped
    val chosen = if (test && settings.testLength > 0) cards.take(settings.testLength) else cards
    if (chosen.isEmpty()) return null
    return Quiz(this, settings, deckId, test, chosen, now = ::time, without = without).also { it.follow(study) }
}

/** Where studying begins: what to ask from, how, and then one button. */
@Composable
internal fun StudyScreen(store: CardStore, study: Study, deck: Deck?, onOpen: (String) -> Unit) {
    val settings = LocalSettings.current
    val now = remember(study) { System.currentTimeMillis() }
    val place = CardPlace.study(deck?.id)
    val top = if (deck == null) study.roots else listOf(deck)
    val decks = if (deck == null) study.decks.map { it.id } else study.subtree(deck.id)
    val without = store.leftOut[place].orEmpty()
    var test by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    val scoped = remember(study, deck?.id, settings.quizScope, without) { study.inScope(deck?.id, settings.quizScope, now, without) }
    val ids = remember(scoped) { scoped.map { it.id }.toSet() }
    /** How many cards can be asked in each way. Counting thousands takes a moment. */
    val fits by produceState<Map<QuizMode, Int>?>(null, scoped) {
        value = withContext(Dispatchers.Default) {
            QuizMode.entries.associateWith { mode -> scoped.count { store.maker.fits(mode, it, study.cardsIn(it.deckId)) } }
        }
    }
    val mode = settings.quizMode
    val usable = if (mode.picky) fits?.get(mode) ?: 0 else ids.size
    val going = CardPlace.quiz(deck?.id, test)
    fun begin() {
        store.quizzes[going] = store.quiz(study, settings, deck?.id, test, without) ?: return
        onOpen(going)
    }
    val phone = LocalRoom.current.phone

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(store.scrolls.getOrPut(place) { ScrollState(0) }).padding(horizontal = gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(top = if (phone) 16.dp else 30.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Txt(tr("Quiz"), Modifier.semantics { heading() }, NotesType.pageTitle)
                    Txt(deck?.let { study.path(it.id) } ?: tr("All decks"), color = colors.ink3)
                }
                Choices(listOf(false, true), test, { test = it }) { Txt(if (it) tr("Practice test") else tr("Quiz")) }
                Label(
                    if (test) tr("No answers until the end, then your score and what you missed. It never changes when cards come back.")
                    else tr("Shows the answer after each card. Cards that are due get their grade, others are only practice."),
                )
                if (decks.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Txt(tr("Decks to ask from"), Modifier.weight(1f).semantics { heading() }, NotesType.cardTitle)
                        Button(tr("All"), { store.leftOut.remove(place) })
                        Button(tr("None"), { store.leftOut[place] = decks.toSet() })
                    }
                    DeckChecks(study, top, without) { store.leftOut[place] = it }
                }
                Label(tr("Which cards"))
                Choices(Scope.entries, settings.quizScope, { settings.quizScope = it }) { scope ->
                    val count = remember(study, scope, without) { study.inScope(deck?.id, scope, now, without).size }
                    Txt("${scope.label} \u2022 $count")
                }
                if (ids.isEmpty()) Txt(
                    when {
                        without.containsAll(decks) -> tr("Pick at least one deck.")
                        settings.quizScope == Scope.Due -> tr("Nothing is due right now. Choose All to practise anyway.")
                        settings.quizScope == Scope.Starred -> tr("No card has a star yet. Tap the star beside a card to collect it here.")
                        else -> tr("There are no cards here yet.")
                    },
                    color = colors.ink3, maxLines = 3,
                )
                if (test) {
                    Label(tr("Questions"))
                    Choices(listOf(10, 20, 40, 0), settings.testLength, { settings.testLength = it }) { Txt(if (it == 0) tr("All") else "$it") }
                }
                Label(tr("How to ask"))
                ModeTiles(mode, fits, ids.size) { settings.quizMode = it }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button).clickable(role = Role.Button) { options = !options }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(tr("Quiz settings"), Modifier.weight(1f), NotesType.bodyStrong)
                    Icon(if (options) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down, tint = colors.ink3)
                }
                if (options) QuizSettings(settings)
            }
        }
        // Always in reach, however long the list of decks is.
        Line()
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = gutter, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Going(store.quizzes[going]) { onOpen(going) }
            if (test) WideButton(tr("Start test"), ::begin, usable > 0)
            else WideButton(if (usable == 0) tr("Start quiz") else tr("Start quiz with {0}", counted(usable, "card")), ::begin, usable > 0)
        }
    }
}

@Composable
private fun Label(text: String) = Txt(text, style = NotesType.caption, color = colors.ink3, maxLines = 4)

/** The way back into one that was left. */
@Composable
private fun Going(quiz: Quiz?, onOpen: () -> Unit) {
    if (quiz != null && !quiz.finished) Button(tr("Continue at {0} of {1}", minOf(quiz.done + 1, quiz.total), quiz.total), onOpen, icon = R.drawable.ic_play)
}

@Composable
private fun ModeTiles(mode: QuizMode, fits: Map<QuizMode, Int>?, all: Int, onMode: (QuizMode) -> Unit) {
    // Mixed comes first, as the one to begin with.
    val modes = listOf(QuizMode.Mixed) + QuizMode.types
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in modes.chunked(if (LocalRoom.current.phone) 1 else 2)) Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (each in row) {
                val on = each == mode
                val count = fits?.get(each)
                Row(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 64.dp).clip(NotesShapes.control).background(if (on) colors.panel else colors.surface)
                        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.control)
                        .clickable(role = Role.RadioButton) { onMode(each) }.semantics { selected = on }.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(each.icon, tint = if (each.picky && count == 0) colors.disabled else colors.green)
                    Column(Modifier.weight(1f)) {
                        Txt(each.label, style = NotesType.bodyStrong)
                        Txt(
                            when {
                                count == null || all == 0 || count == all -> each.about
                                each == QuizMode.Ordering && count == 0 -> tr("Needs a back that is a numbered list")
                                each == QuizMode.Matching && count == 0 -> tr("Needs three short cards, or a back of pairs")
                                each.picky -> tr("{0} of {1} cards fit", count, all)
                                else -> tr("{0} of {1}, the rest as flashcards", count, all)
                            },
                            style = NotesType.caption, color = colors.ink3, maxLines = 2,
                        )
                    }
                }
            }
            if (row.size == 1 && !LocalRoom.current.phone) Box(Modifier.weight(1f))
        }
    }
}

/** The choices about how a quiz asks and checks, on the screen before it and in the dialog during it. */
@Composable
internal fun QuizSettings(settings: Settings) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Toggle(tr("Hide options until I ask"), settings.hideOptions, tr("Think of the answer first. Practice tests always show them.")) { settings.hideOptions = it }
    Toggle(tr("Allow spelling mistakes"), settings.allowSpellingMistakes, tr("Off, capitals and accents have to be right too")) { settings.allowSpellingMistakes = it }
    if (settings.allowSpellingMistakes) {
        Label(tr("Wrong letters allowed in an answer. Short words are allowed fewer, numbers none."))
        Choices(listOf(1, 2, 3), settings.spellingSlips, { settings.spellingSlips = it }) { Txt("$it") }
    }
    Label(tr("Say how it is going, in a line at the top"))
    Choices(listOf(0, 5, 10, 20), settings.quizPause, { settings.quizPause = it }) { Txt(if (it == 0) tr("Never") else tr("Every {0}", it)) }
    if (settings.quizMode == QuizMode.Mixed) {
        Label(tr("In a mixed quiz"))
        val types = settings.quizTypes.all
        for (type in QuizMode.types) Toggle(type.label, type in types, if (type == QuizMode.TrueFalse) tr("A true statement shows the answer, so this trains recall least") else null) { on ->
            val next = if (on) types + type else types - type
            // One has to stay.
            if (next.isNotEmpty()) settings.quizTypes = QuizTypes(next)
        }
    }
}

/** The same during a quiz, where changing the way of asking keeps the place in the list. */
@Composable
internal fun QuizSettingsDialog(settings: Settings, onClose: () -> Unit) = NotesDialog(tr("Quiz settings"), onClose) {
    Label(tr("How to ask, from this card on"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (two in (listOf(QuizMode.Mixed) + QuizMode.types).chunked(2)) {
            // A single one beside an empty place would look like a wide button.
            Choices(two, settings.quizMode, { settings.quizMode = it }) { Txt(it.label) }
        }
    }
    QuizSettings(settings)
}
