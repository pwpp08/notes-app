package io.github.pwpp08.notes.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Builds the prompt grading a student's Feynman-style explanation from memory against their notes. */
fun feynmanPrompt(noteText: String, explanation: String): String = buildString {
    append("Grade the student's 60-second explanation from memory against the reference notes.\n")
    append("1. Give a brief comprehension score out of 10.\n")
    append("2. List what they explained clearly.\n")
    append("3. Highlight hand-waved steps, gaps, or misconceptions.\n")
    append("4. End with 2–3 concise flashcard Q/A ideas targeting ONLY their weak spots.\n\n")
    append("<notes>\n${noteText.take(8_000)}\n</notes>\n\n")
    append("<explanation>\n${explanation.take(4_000)}\n</explanation>")
}

/** 60-second Feynman voice/text interrogation dialog with optional weak-spot flashcard generation. */
@Composable
fun FeynmanDialog(
    tutor: Tutor,
    doc: Doc,
    noteText: String,
    initialExplanation: String = "",
    onClose: () -> Unit,
) = NotesDialog(tr("Feynman check"), onClose) {
    val scope = rememberCoroutineScope()
    var explanation by remember { mutableStateOf(initialExplanation) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var makingCards by remember { mutableStateOf(false) }

    if (makingCards && feedback != null) {
        MakeCardsDialog(tutor, doc, text = feedback) { makingCards = false }
    }

    Column(
        Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Txt(tr("Explain this note from memory in your own words."), style = NotesType.caption, color = colors.ink3)
        Box(
            Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(NotesShapes.control)
                .background(colors.panel)
                .border(1.dp, colors.line, NotesShapes.control)
                .padding(12.dp),
        ) {
            if (explanation.isEmpty()) {
                Txt(tr("Speak or type your explanation here\u2026"), style = NotesType.body, color = colors.ink3)
            }
            BasicTextField(
                value = explanation,
                onValueChange = { explanation = it },
                textStyle = NotesType.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        problem?.let { Txt(it, maxLines = 4) }
        feedback?.let { result ->
            SelectionContainer {
                Column(
                    Modifier.fillMaxWidth().clip(NotesShapes.control)
                        .background(colors.surface)
                        .border(1.dp, colors.line, NotesShapes.control)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Txt(tr("Feedback"), style = NotesType.caption, color = colors.ink3)
                    RichText(result)
                }
            }
        }
    }
    if (feedback != null) {
        WideButton(tr("Make flashcards for weak spots"), { makingCards = true })
    } else {
        WideButton(
            if (busy) tr("Checking\u2026") else tr("Grade explanation"),
            {
                busy = true
                problem = null
                scope.launch {
                    try {
                        feedback = tutor.askText(feynmanPrompt(noteText, explanation))
                    } catch (e: TutorProblem) {
                        problem = e.message
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = explanation.trim().length >= 8 && !busy,
        )
    }
}
