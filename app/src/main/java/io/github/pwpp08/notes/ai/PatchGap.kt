package io.github.pwpp08.notes.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import org.json.JSONObject

/** A single timestamped transcript segment in milliseconds. */
data class TranscriptLine(val startMs: Long, val endMs: Long, val text: String)

/** Returns the transcript text within [windowMs] around [anchorMs] (defaults to ±30s = 60s window). */
fun sliceTranscriptWindow(
    lines: List<TranscriptLine>,
    anchorMs: Long,
    windowMs: Long = 30_000L,
): String {
    val from = anchorMs - windowMs
    val to = anchorMs + windowMs
    return lines
        .filter { it.endMs >= from && it.startMs <= to }
        .joinToString(" ") { it.text.trim() }
        .trim()
}

/** Builds the prompt asking the tutor to fill in what was missed for a sparse bullet. */
fun patchGapPrompt(bullet: String, transcriptWindow: String): String = buildString {
    append("The student took a brief note while recording a lecture. ")
    append("Using the 60-second transcript excerpt below, fill in the missing explanation concisely in 2–4 plain sentences or bullet points. ")
    append("Do not invent facts absent from the transcript.\n\n")
    append("Sparse note: $bullet\n\n")
    append("<transcript>\n${transcriptWindow.take(6_000)}\n</transcript>")
}

/** Shows the filled-in explanation from the surrounding lecture recording. */
@Composable
fun PatchGapDialog(
    tutor: Tutor,
    bullet: String,
    transcriptWindow: String,
    onClose: () -> Unit,
) = NotesDialog(tr("Patch gap"), onClose) {
    var filled by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(bullet, transcriptWindow) {
        if (transcriptWindow.isBlank()) {
            problem = tr("No transcript lines found around this timestamp.")
            return@LaunchedEffect
        }
        try {
            filled = tutor.askText(patchGapPrompt(bullet, transcriptWindow))
        } catch (e: TutorProblem) {
            problem = e.message
        }
    }
    Column(
        Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Txt(bullet, style = NotesType.caption, color = colors.ink3, maxLines = 2)
        val err = problem
        val ans = filled
        when {
            err != null -> Txt(err, maxLines = 4)
            ans == null -> Txt(tr("Filling in from recording\u2026"), color = colors.ink3)
            else -> SelectionContainer { RichText(ans) }
        }
    }
    WideButton(tr("Done"), onClose)
}
