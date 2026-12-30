package io.github.pwpp08.notes.cards

import androidx.compose.ui.graphics.Color

/** Heat level (0f = solid mastery, 1f = repeatedly missed) for a flashcard source block. */
data class DecayHeat(
    val sourceId: String,
    val level: Float,
    val missedCount: Int,
)

/**
 * Computes memory decay heat from flashcard miss counts.
 * Uses a gentle capped scale so repeatedly failed cards surface clearly without visual noise.
 */
fun computeDecayHeat(
    cardsBySource: Map<String, List<Int>>,
    maxMissesForFullHeat: Int = 5,
): Map<String, DecayHeat> {
    if (maxMissesForFullHeat <= 0) return emptyMap()
    return cardsBySource.mapNotNull { (sourceId, misses) ->
        val total = misses.sumOf { it.coerceAtLeast(0) }
        if (total <= 0) return@mapNotNull null
        val level = (total.toFloat() / maxMissesForFullHeat.toFloat()).coerceIn(0.15f, 1f)
        sourceId to DecayHeat(sourceId = sourceId, level = level, missedCount = total)
    }.toMap()
}

/** Subtle muted orange tint scaled by [level] for underlining/tinting weak-area paragraphs. */
fun heatTintColor(level: Float, base: Color = Color(0xFFD97706)): Color {
    val alpha = (0.08f + 0.18f * level.coerceIn(0f, 1f))
    return base.copy(alpha = alpha)
}
