package io.github.pwpp08.notes.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import org.json.JSONArray
import org.json.JSONObject

/** A factual discrepancy, flipped sign, or contradiction spotted between notes and source material. */
data class LogicFinding(
    val snippet: String,
    val issue: String,
    val suggestion: String,
)

/** Builds the lightweight prompt for the silent margin contradiction radar. */
fun logicCheckPrompt(noteText: String, sourceText: String?): String = buildString {
    append("Compare the student's note text against basic factual/mathematical consistency")
    if (!sourceText.isNullOrBlank()) append(" and the reference PDF text")
    append(". Flag ONLY clear factual errors, flipped signs, or direct contradictions. ")
    append("If everything looks consistent, return []. ")
    append("Otherwise return a JSON array of objects: [{\"snippet\":\"...\",\"issue\":\"...\",\"suggestion\":\"...\"}]. ")
    append("Return ONLY JSON with no surrounding prose.\n\n")
    if (!sourceText.isNullOrBlank()) {
        append("<reference>\n${sourceText.take(6_000)}\n</reference>\n\n")
    }
    append("<notes>\n${noteText.take(4_000)}\n</notes>")
}

/** Parses the JSON array returned by the contradiction radar, ignoring markdown fences or noise. */
fun parseLogicFindings(raw: String): List<LogicFinding> {
    val start = raw.indexOf('[')
    val end = raw.lastIndexOf(']')
    if (start < 0 || end <= start) return emptyList()
    return try {
        val arr = JSONArray(raw.substring(start, end + 1))
        buildList {
            for (i in 0 until arr.length()) {
                val obj: JSONObject = arr.optJSONObject(i) ?: continue
                val issue = obj.optString("issue").trim()
                if (issue.isEmpty()) continue
                add(
                    LogicFinding(
                        snippet = obj.optString("snippet").trim(),
                        issue = issue,
                        suggestion = obj.optString("suggestion").trim(),
                    ),
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

/** Subtle margin dot shown only when [findings] is non-empty. Tap to view contradictions. */
@Composable
fun LogicRadarDot(
    findings: List<LogicFinding>,
    modifier: Modifier = Modifier,
) {
    if (findings.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.clip(NotesShapes.button)
                .background(colors.surface)
                .border(1.dp, colors.line, NotesShapes.button)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(colors.orange, CircleShape))
            Txt(tr("{0} check", findings.size), style = NotesType.caption, color = colors.ink2)
        }
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier.clip(NotesShapes.control)
                    .background(colors.surface)
                    .border(1.dp, colors.line, NotesShapes.control)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Txt(tr("Possible contradictions"), style = NotesType.caption, color = colors.ink3)
                for (f in findings.take(4)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (f.snippet.isNotEmpty()) Txt("\u201C${f.snippet}\u201D", style = NotesType.caption, color = colors.ink2, maxLines = 2)
                        Txt(f.issue, style = NotesType.caption, color = colors.ink, maxLines = 3)
                        if (f.suggestion.isNotEmpty()) Txt(f.suggestion, style = NotesType.caption, color = colors.ink3, maxLines = 2)
                    }
                }
            }
        }
    }
}
