package io.github.pwpp08.notes.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import org.json.JSONObject

/** Builds a prompt asking for a self-contained HTML/JS interactive formula slider widget. */
fun whatIfPrompt(formula: String): String = buildString {
    append("Build a single self-contained HTML document with interactive sliders for every parameter in this equation/formula: ")
    append(formula)
    append(". Include a crisp live-updating SVG or Canvas mini-graph, clear numeric readouts for each slider, a reset button, and zero external dependencies. ")
    append("Use a clean white background, dark charcoal ink strokes, and subtle gray borders. ")
    append("Return ONLY the complete <!doctype html>...</html> document with no surrounding prose.")
}

/** Interactive "What-If" formula slider dialog rendered in a sandboxed WebView. */
@Composable
fun WhatIfDialog(
    tutor: Tutor,
    formula: String,
    onClose: () -> Unit,
) = NotesDialog(tr("What-if sliders"), onClose) {
    var html by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(formula, attempt) {
        html = null
        problem = null
        try {
            html = extractCodeBlock(tutor.askText(whatIfPrompt(formula)), VisualKind.Diagram2D)
        } catch (e: TutorProblem) {
            problem = e.message
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(formula, style = NotesType.caption, color = colors.ink3, maxLines = 2)
        Box(
            Modifier.fillMaxWidth().height(320.dp).clip(NotesShapes.control)
                .background(colors.panel)
                .border(1.dp, colors.line, NotesShapes.control),
            contentAlignment = Alignment.Center,
        ) {
            val ready = html
            val err = problem
            when {
                err != null -> Txt(err, maxLines = 4)
                ready == null -> Txt(tr("Building interactive graph\u2026"), color = colors.ink3)
                else -> SandboxedVisualWebView(ready, allowThreeJsCdn = false, modifier = Modifier.fillMaxSize())
            }
        }
        WideButton(if (problem != null) tr("Try again") else tr("Regenerate"), { attempt++ })
    }
}
