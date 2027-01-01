package io.github.pwpp08.notes.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/*
 * A card can be written for one quiz mode. Nothing says so on the card: the mode follows from
 * what is on it, as the quiz reads it, so sync, backups and older versions need to know nothing.
 */

/** The modes to ask the tutor for. Plain flashcards need none. */
internal val QuizMode.asked get() = when (this) {
    QuizMode.Flashcards -> emptyList()
    QuizMode.Mixed -> QuizMode.types
    else -> listOf(this)
}

/** What a card was written for. A card for typing looks like any flashcard. */
internal fun kindOf(back: String, wrong: String?): QuizMode {
    val card = Card("", "", "", back, createdAt = 0)
    val others = wrong.orEmpty().lines().count { it.isNotBlank() }
    return when {
        stepsOf(card) != null -> QuizMode.Ordering
        pairsOf(card) != null -> QuizMode.Matching
        others >= QuestionMaker.OPTIONS - 1 -> QuizMode.Choice
        others > 0 -> QuizMode.TrueFalse
        else -> QuizMode.Flashcards
    }
}

private val numberInFront = Regex("""^\d{1,2}[.)]\s+""")

/** The back as it is saved. Steps get their numbers and pairs room around the sign, so that the quiz reads them. */
internal fun backOf(kind: QuizMode, typed: String): String {
    val lines = typed.lines().map { it.trim() }.filter { it.isNotEmpty() }
    return when {
        kind == QuizMode.Ordering && lines.size > 1 -> lines.mapIndexed { i, line -> "${i + 1}. ${line.replace(numberInFront, "")}" }.joinToString("\n")
        kind == QuizMode.Matching -> lines.joinToString("\n") { line -> if (" = " !in line && line.count { it == '=' } == 1) line.replace(Regex("\\s*=\\s*"), " = ") else line }
        else -> typed.trim()
    }
}

/** A saved back as it is typed: steps without the numbers, which are put back on saving. */
internal fun typedBack(kind: QuizMode, back: String) =
    if (kind == QuizMode.Ordering) back.lines().joinToString("\n") { it.trim().replace(numberInFront, "") } else back

internal fun backHint(kind: QuizMode) = when (kind) {
    QuizMode.Typing -> tr("A few words to type")
    QuizMode.Ordering -> tr("3 to 8 steps, one on each line")
    QuizMode.Matching -> tr("One pair on each line, like Heart = pump")
    else -> tr("Answer")
}

/** What [card] still lacks to be asked as [kind], or null when it lacks nothing. Goes by the same rules as the quiz. */
internal fun missingFor(kind: QuizMode, card: Card): String? {
    if (kind == QuizMode.Flashcards || QuestionMaker().fits(kind, card, emptyList())) return null
    return when (kind) {
        QuizMode.Choice -> tr("Needs a short answer and 3 wrong options that differ from it.")
        QuizMode.TrueFalse -> tr("Needs a short answer and a wrong one that differs from it.")
        QuizMode.Typing -> tr("The answer has to be one short line that the front does not say.")
        QuizMode.Ordering -> tr("Needs 3 to 8 different steps.")
        QuizMode.Matching -> tr("Needs 3 to 6 different pairs, like Heart = pump.")
        else -> null
    }
}

/** The kinds to choose from. [wrap] shows them all at once under a heading, otherwise they are one low row that scrolls. */
@Composable
internal fun KindPicker(kinds: List<QuizMode>, on: QuizMode, wrap: Boolean, onPick: (QuizMode) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Without the heading where the keyboard leaves little room: the chips say what they are.
        if (wrap) Txt(tr("Kind of card"), style = NotesType.caption, color = colors.ink3)
        val chips: @Composable () -> Unit = {
            for (kind in kinds) Row(
                Modifier.height(40.dp).clip(NotesShapes.button).background(if (kind == on) colors.panel else colors.surface)
                    .border(if (kind == on) 1.5.dp else 1.dp, if (kind == on) colors.ink2 else colors.line, NotesShapes.button)
                    .clickable(role = Role.RadioButton) { onPick(kind) }.semantics(mergeDescendants = true) { selected = kind == on }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(kind.icon, tint = colors.green, size = 16.dp)
                Txt(kind.label, style = NotesType.caption)
            }
        }
        if (wrap) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { chips() }
        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
