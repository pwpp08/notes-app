package io.github.pwpp08.notes.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** A quiz or a practice test, at any size. */
@Composable
internal fun QuizPane(store: CardStore, study: Study, quiz: Quiz, onClose: () -> Unit, onAgain: (Quiz) -> Unit) {
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Card?>(null) }
    var deleting by remember { mutableStateOf<Card?>(null) }
    LaunchedEffect(quiz, study, settings.quizMode, settings.quizTypes) { quiz.follow(study) }

    Column(Modifier.fillMaxSize().background(colors.app), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_undo_2, tr("Undo last answer"), quiz::undo, tint = if (quiz.steps.isEmpty()) colors.disabled else colors.ink)
            // Keeps the count in the middle.
            Box(Modifier.size(48.dp))
            // While the answer is up, its card is still the one being looked at.
            val at = quiz.done - (quiz.outcome?.known?.size ?: 0) + 1
            Txt(
                if (quiz.finished) "" else tr("{0} of {1}", minOf(at, quiz.total), quiz.total),
                Modifier.weight(1f), NotesType.body.copy(textAlign = TextAlign.Center), colors.ink2,
            )
            IconButton(R.drawable.ic_sliders_horizontal, tr("Quiz settings"), { choosing = true })
            IconButton(R.drawable.ic_x, if (quiz.test) tr("Close test") else tr("Close quiz"), onClose)
        }
        Box(Modifier.widthIn(max = 696.dp).fillMaxWidth().padding(horizontal = 24.dp).height(3.dp).clip(CircleShape).background(colors.line)) {
            Box(Modifier.fillMaxWidth(if (quiz.total == 0) 1f else quiz.done / quiz.total.toFloat()).fillMaxHeight().background(colors.green))
        }
        quiz.pause?.let { Pause(quiz, it) { settings.quizPause = 0 } }
        val question = quiz.outcome?.question ?: quiz.question
        if (question == null) Results(store, study, quiz, onClose, onAgain)
        else if (question is Question.Recall) Column(
            Modifier.weight(1f).widthIn(max = 696.dp).fillMaxWidth().padding(if (LocalRoom.current.phone) 16.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            val card = question.card
            key(card.id, quiz.done) {
                Face(
                    card, quiz.opened, Modifier.weight(1f, fill = false).heightIn(max = 460.dp).fillMaxHeight(),
                    onFlip = { quiz.opened = !quiz.opened },
                    onEdit = { editing = card },
                    onPause = { scope.launch { store.changeCard(card.copy(paused = true)) } },
                    onDelete = { deleting = card },
                    onStar = { scope.launch { store.star(card, card.starredAt == null) } },
                )
            }
            if (!quiz.opened) Action(tr("Show answer")) { quiz.opened = true }
            else if (quiz.counts(card)) {
                val next = remember(card.id, study) { study.preview(card.id, System.currentTimeMillis()) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (grade in Grade.entries) GradeButton(grade, wait(next.getValue(grade)), Modifier.weight(1f).height(60.dp)) { quiz.recall(grade) }
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(tr("Didn't know"), Modifier.weight(1f), colors.pink) { quiz.recall(false) }
                Action(tr("Knew it"), Modifier.weight(1f), colors.green) { quiz.recall(true) }
            }
        } else Column(
            Modifier.weight(1f).widthIn(max = 696.dp).fillMaxWidth().padding(if (LocalRoom.current.phone) 16.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(quiz.scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Asked(question) { card -> scope.launch { store.star(card, card.starredAt == null) } }
                val outcome = quiz.outcome
                if (outcome != null) Outcome(outcome, study, quiz::wasRight) { editing = it }
                else when (question) {
                    is Question.Typed -> TypedInput(quiz)
                    is Question.Choice -> if (quiz.hidesOptions) Txt(tr("Think of the answer first, then look at the options."), Modifier.fillMaxWidth().padding(top = 12.dp), NotesType.body.copy(textAlign = TextAlign.Center), colors.ink3, 2)
                    else question.options.forEachIndexed { i, option -> Option(option, "${'A' + i}") { quiz.choose(i) } }
                    is Question.TrueFalse -> Unit
                    is Question.Order -> OrderInput(quiz, question)
                    is Question.Match -> MatchInput(quiz, question)
                    is Question.Recall -> Unit
                }
            }
            Actions(quiz, question)
        }
    }
    if (choosing) QuizSettingsDialog(settings) { choosing = false }
    editing?.let { card -> CardDialog(store, card.deckId, study.card(card.id) ?: card) { editing = null } }
    deleting?.let { card ->
        SureDialog(tr("Delete this card?"), tr("This cannot be undone. Your streak stays."), tr("Delete"), { deleting = null }) {
            deleting = null
            scope.launch { store.deleteCard(card) }
        }
    }
}

/** How it is going, in one line that is gone with the next answer. */
@Composable
private fun Pause(quiz: Quiz, done: Int, onNever: () -> Unit) = Row(
    Modifier.widthIn(max = 696.dp).fillMaxWidth().padding(start = 24.dp, end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
    verticalAlignment = Alignment.CenterVertically,
) {
    Txt(tr("{0} done, {1} right", done, quiz.known), Modifier.weight(1f), NotesType.caption, colors.ink3)
    Button(tr("Stop telling me"), onNever)
    IconButton(R.drawable.ic_x, tr("Close this line"), { quiz.read = done }, tint = colors.ink3, iconSize = 16.dp)
}

/** A button as wide as there is room, outside the question so that it is always in reach. */
@Composable
private fun Action(text: String, modifier: Modifier = Modifier, edge: Color = colors.line, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().height(56.dp).clip(NotesShapes.button).background(if (!primary) colors.surface else if (enabled) colors.action else colors.disabled)
        .border(1.dp, if (primary) Color.Transparent else edge, NotesShapes.button).clickable(enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Txt(text, color = if (!primary) colors.ink else if (enabled) colors.onAction else colors.onDisabled) }

@Composable
private fun Actions(quiz: Quiz, question: Question) {
    if (quiz.outcome != null) return Action(tr("Continue"), primary = true, onClick = quiz::next)
    if (question is Question.TrueFalse) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(tr("False"), Modifier.weight(1f)) { quiz.say(false) }
        Action(tr("True"), Modifier.weight(1f)) { quiz.say(true) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(if (quiz.test) tr("Skip") else tr("Don't know"), Modifier.weight(1f), onClick = quiz::giveUp)
        when (question) {
            is Question.Typed -> Action(tr("Check"), Modifier.weight(1f), enabled = quiz.typed.text.isNotBlank(), primary = true, onClick = quiz::type)
            is Question.Order -> Action(tr("Check"), Modifier.weight(1f), enabled = quiz.order.size == question.answer.size, primary = true, onClick = quiz::sort)
            is Question.Match -> Action(tr("Check"), Modifier.weight(1f), enabled = quiz.joined.size == question.left.size, primary = true, onClick = quiz::match)
            is Question.Choice -> if (quiz.hidesOptions) Action(tr("Show options"), Modifier.weight(1f), primary = true) { quiz.opened = true }
            else -> Unit
        }
    }
}

/** What is asked. Only the front of a card, never anything from its back but a statement to judge. */
@Composable
private fun Asked(question: Question, onStar: (Card) -> Unit) = Column(
    Modifier.fillMaxWidth().background(colors.surface, NotesShapes.panel).border(1.dp, colors.line, NotesShapes.panel).padding(bottom = 20.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp))
        Txt(
            when (question) {
                is Question.Recall -> tr("Question")
                is Question.Typed -> tr("Type the answer")
                is Question.Choice -> tr("Pick the answer")
                is Question.TrueFalse -> tr("True or false?")
                is Question.Order -> tr("Tap them in the right order")
                is Question.Match -> tr("Tap two that belong together")
            },
            Modifier.weight(1f), NotesType.caption.copy(textAlign = TextAlign.Center), colors.ink3,
        )
        // With several cards on the screen, nobody could tell which one gets the star.
        if (question.cards.size == 1) Star(question.card) { onStar(question.card) } else Box(Modifier.size(48.dp))
    }
    if (question.cards.size == 1) {
        if (question.card.front.isNotBlank()) CardText(question.card.front, NotesType.cardTitle.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 20.dp))
        question.card.frontPicture?.let { CardPicture(it, Modifier.padding(horizontal = 20.dp).heightIn(max = 260.dp)) }
    }
    if (question is Question.TrueFalse) {
        Box(Modifier.padding(horizontal = 20.dp)) { Line() }
        CardText(question.claim, NotesType.cardTitle.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 20.dp))
    }
}

@Composable
private fun TypedInput(quiz: Quiz) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(quiz.question) { focus.requestFocus() }
    BasicTextField(
        quiz.typed,
        Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = tr("Your answer") },
        textStyle = NotesType.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.blue),
        lineLimits = TextFieldLineLimits.SingleLine,
        // Suggestions of the keyboard would correct the spelling, or complete the answer.
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        onKeyboardAction = { if (quiz.typed.text.isNotBlank()) quiz.type() },
        decorator = { input ->
            Box(
                Modifier.height(56.dp).background(colors.surface, NotesShapes.button).border(1.dp, colors.ink3, NotesShapes.button).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (quiz.typed.text.isEmpty()) Txt(tr("Your answer"), color = colors.ink3)
                input()
            }
        },
    )
}

/** Something to tap, with a letter or number in front once it has one. */
@Composable
private fun Option(text: String, mark: String?, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 56.dp).clip(NotesShapes.button).background(if (on) colors.panel else colors.surface)
        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
        .clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 14.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Mark(mark)
    CardText(text, NotesType.body, Modifier.weight(1f))
}

@Composable
private fun Mark(text: String?) = Box(
    Modifier.size(24.dp).background(if (text == null) Color.Transparent else colors.key, CircleShape).border(1.dp, colors.line, CircleShape),
    contentAlignment = Alignment.Center,
) { if (text != null) Txt(text, style = NotesType.caption) }

@Composable
private fun OrderInput(quiz: Quiz, question: Question.Order) {
    for (step in question.shown) {
        val place = quiz.order.indexOf(step)
        Option(question.answer[step], if (place < 0) null else "${place + 1}", Modifier.semantics { stateDescription = if (place < 0) tr("No place yet") else tr("Place {0}", place + 1) }, place >= 0) {
            quiz.order = if (place < 0) quiz.order + step else quiz.order - step
        }
    }
}

@Composable
private fun MatchInput(quiz: Quiz, question: Question.Match) {
    // In the order they were joined, so that a pair keeps its number while others are made.
    val pairs = quiz.joined.entries.toList()
    for (i in question.left.indices) Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val pair = pairs.indexOfFirst { it.key == i }
        Option(question.left[i], if (pair < 0) null else "${pair + 1}", Modifier.weight(1f).fillMaxHeight(), quiz.held == i || pair >= 0) {
            if (pair >= 0) quiz.joined = quiz.joined - i
            quiz.held = if (quiz.held == i) null else i
        }
        val other = pairs.indexOfFirst { it.value == i }
        Option(question.right[i], if (other < 0) null else "${other + 1}", Modifier.weight(1f).fillMaxHeight(), other >= 0) {
            val held = quiz.held
            // Taking one that belongs to another pair parts that pair.
            val rest = quiz.joined.filterValues { it != i }
            quiz.joined = if (held == null) rest else rest + (held to i)
            quiz.held = null
        }
    }
}

/** Whether it was right, and what is. Comes only once an answer is in. */
@Composable
private fun Outcome(step: Step, study: Study, onRight: () -> Unit, onEdit: (Card) -> Unit) {
    val right = step.right
    Column(
        Modifier.fillMaxWidth().background(colors.surface, NotesShapes.panel).border(1.dp, if (right) colors.green else colors.pink, NotesShapes.panel)
            .padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (right) R.drawable.ic_check else R.drawable.ic_x, tint = if (right) colors.green else colors.pink)
            Txt(if (step.almost && right) tr("Right, but look at the spelling") else if (right) tr("Right") else tr("Not right"), Modifier.weight(1f), NotesType.bodyStrong)
            if (step.question.cards.size == 1) Button(tr("Edit card"), { onEdit(step.question.card) })
        }
        if (step.said != null && (!right || step.almost)) Said(tr("Your answer"), step.said)
        Answer(step.question, study)
        // Another word for the same thing is for the person to judge.
        if (!right && step.said != null && step.question is Question.Typed) Row { Button(tr("I was right"), onRight, icon = R.drawable.ic_check) }
    }
}

@Composable
private fun Said(label: String, text: String) = Column {
    Txt(label, style = NotesType.caption, color = colors.ink3)
    CardText(text, NotesType.body)
}

/** The right answer, and the whole back where a question was only about a part of it. */
@Composable
private fun Answer(question: Question, study: Study) {
    if (question is Question.Match) {
        Said(tr("Answer"), question.left.indices.joinToString("\n") { "${question.left[it]} \u2192 ${question.right[question.answer[it]]}" })
        return
    }
    val card = study.card(question.card.id) ?: question.card
    val part = when (question) {
        is Question.Typed -> question.answer
        is Question.Choice -> question.options[question.answer]
        is Question.TrueFalse -> question.right
        else -> null
    }
    val whole = part == null || plain(part, accents = true) == plain(unmarked(card.back), accents = true)
    if (!whole) Said(tr("Answer"), part)
    if (card.back.isNotBlank()) Said(if (whole) tr("Answer") else tr("On the card"), card.back)
    card.backPicture?.let { CardPicture(it, Modifier.heightIn(max = 260.dp)) }
}

@Composable
private fun Results(store: CardStore, study: Study, quiz: Quiz, onClose: () -> Unit, onAgain: (Quiz) -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    val settings = LocalSettings.current
    val missed = quiz.steps.filter { !it.right }
    Column(Modifier.widthIn(max = 648.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(R.drawable.ic_graduation_cap, size = 36.dp, tint = colors.green)
        Txt(tr("{0} of {1} right", quiz.known, quiz.done), Modifier.semantics { heading() }, NotesType.greeting)
        val streak = study.streak(System.currentTimeMillis())
        Txt(
            listOfNotNull(
                if (quiz.done > 0) "${quiz.known * 100 / quiz.done}%." else tr("No cards were left."),
                if (!quiz.test && streak > 0) tr("Your streak is {0}.", counted(streak, "day")) else null,
            ).joinToString(" "),
            color = colors.ink3,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (missed.isNotEmpty()) Button(tr("Repeat what I missed"), {
                val cards = missed.flatMap { step -> step.known.filterValues { !it }.keys }.mapNotNull(study::card).filter { !it.paused }
                if (cards.isNotEmpty()) onAgain(Quiz(store, settings, quiz.deckId, quiz.test, cards, now = store::time, without = quiz.without).also { it.follow(study) })
            }, icon = R.drawable.ic_rotate_ccw, primary = true)
            Button(tr("Done"), onClose, primary = missed.isEmpty())
        }
        if (missed.isNotEmpty()) Txt(tr("To look at again"), Modifier.padding(top = 12.dp).fillMaxWidth().semantics { heading() }, NotesType.cardTitle)
        for (step in missed) Column(
            Modifier.fillMaxWidth().background(colors.surface, NotesShapes.card).border(1.dp, colors.line, NotesShapes.card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (step.question.cards.size == 1) {
                if (step.question.card.front.isNotBlank()) CardText(step.question.card.front, NotesType.bodyStrong)
                step.question.card.frontPicture?.let { CardPicture(it, Modifier.heightIn(max = 160.dp)) }
            }
            if (step.said != null) Said(tr("Your answer"), step.said)
            Answer(step.question, study)
        }
    }
}
