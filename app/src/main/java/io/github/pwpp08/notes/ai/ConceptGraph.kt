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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.sqrt

/** A note represented by its document ID, title, plain text, and optional embedding vector. */
data class ConceptNode(
    val docId: String,
    val title: String,
    val text: String,
    val embedding: FloatArray? = null,
)

data class RelatedNote(val docId: String, val title: String, val score: Float)

/** Cosine similarity between two float vectors; returns 0f if dimensions differ or either is zero. */
fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    if (a.isEmpty() || a.size != b.size) return 0f
    var dot = 0.0
    var normA = 0.0
    var normB = 0.0
    for (i in a.indices) {
        val x = a[i].toDouble()
        val y = b[i].toDouble()
        dot += x * y
        normA += x * x
        normB += y * y
    }
    if (normA == 0.0 || normB == 0.0) return 0f
    return (dot / (sqrt(normA) * sqrt(normB))).toFloat()
}

private val STOP_WORDS = setOf(
    "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
    "had", "not", "but", "you", "your", "can", "will", "into", "over", "about", "what", "when",
)

private fun tokenize(text: String): Map<String, Int> = Regex("[\\p{L}\\p{N}]{3,}")
    .findAll(text.lowercase())
    .map { it.value }
    .filter { it !in STOP_WORDS }
    .groupingBy { it }
    .eachCount()

private fun tokenOverlapScore(a: Map<String, Int>, b: Map<String, Int>): Float {
    if (a.isEmpty() || b.isEmpty()) return 0f
    var dot = 0.0
    var normA = 0.0
    var normB = 0.0
    for ((k, v) in a) {
        normA += (v * v).toDouble()
        b[k]?.let { dot += (v * it).toDouble() }
    }
    for (v in b.values) normB += (v * v).toDouble()
    if (normA == 0.0 || normB == 0.0) return 0f
    return (dot / (sqrt(normA) * sqrt(normB))).toFloat()
}

/**
 * Finds the top related notes for [target]. Uses `nvidia/nemotron-3.5-embed-1b` embeddings
 * when both nodes have vectors, and falls back to offline token cosine similarity otherwise.
 */
fun findRelatedNotes(
    target: ConceptNode,
    candidates: List<ConceptNode>,
    limit: Int = 5,
    minScore: Float = 0.12f,
): List<RelatedNote> {
    val targetTokens = if (target.embedding == null) tokenize("${target.title} ${target.text}") else emptyMap()
    return candidates
        .asSequence()
        .filter { it.docId != target.docId }
        .map { other ->
            val score = if (target.embedding != null && other.embedding != null) {
                cosineSimilarity(target.embedding, other.embedding)
            } else {
                val base = if (targetTokens.isEmpty()) tokenize("${target.title} ${target.text}") else targetTokens
                tokenOverlapScore(base, tokenize("${other.title} ${other.text}"))
            }
            RelatedNote(other.docId, other.title, score)
        }
        .filter { it.score >= minScore }
        .sortedByDescending { it.score }
        .take(limit)
        .toList()
}

/** Builds a prompt synthesizing multi-topic exam problems from several notes. */
fun examSynthesisPrompt(notes: List<Pair<String, String>>): String = buildString {
    append("Synthesize 3 challenging multi-topic exam problems that combine concepts across these notes. ")
    append("Include concise worked answer outlines at the end.\n\n")
    for ((title, body) in notes.take(5)) {
        append("<note title=\"$title\">\n${body.take(3_000)}\n</note>\n\n")
    }
}

/** Dialog synthesizing multi-topic exam questions via the escalated high-reasoning Gemini model. */
@Composable
fun ExamSynthesizerDialog(
    tutor: Tutor,
    notes: List<Pair<String, String>>,
    onClose: () -> Unit,
) = NotesDialog(tr("Exam synthesizer"), onClose) {
    val ctx = LocalContext.current
    val quota = remember(ctx) { DailyQuota(ctx) }
    var result by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(notes) {
        if (notes.isEmpty()) {
            problem = tr("Select at least one note first.")
            return@LaunchedEffect
        }
        try {
            result = tutor.thinkDeeper(examSynthesisPrompt(notes), quota = quota)
        } catch (e: TutorProblem) {
            problem = e.message
        }
    }

    Txt(
        tr("{0} / {1} high-reasoning credits left today (resets midnight PT)", quota.remaining(), quota.limit),
        style = NotesType.caption,
        color = colors.ink3,
    )
    Column(
        Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val err = problem
        val ans = result
        when {
            err != null -> Txt(err, maxLines = 4)
            ans == null -> Txt(tr("Generating exam problems\u2026"), color = colors.ink3)
            else -> SelectionContainer { RichText(ans) }
        }
    }
    WideButton(tr("Done"), onClose)
}
