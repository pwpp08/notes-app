package io.github.pwpp08.notes

import io.github.pwpp08.notes.ai.ConceptNode
import io.github.pwpp08.notes.ai.DailyQuota
import io.github.pwpp08.notes.ai.TranscriptLine
import io.github.pwpp08.notes.ai.cosineSimilarity
import io.github.pwpp08.notes.ai.examSynthesisPrompt
import io.github.pwpp08.notes.ai.feynmanPrompt
import io.github.pwpp08.notes.ai.findRelatedNotes
import io.github.pwpp08.notes.ai.logicCheckPrompt
import io.github.pwpp08.notes.ai.parseLogicFindings
import io.github.pwpp08.notes.ai.patchGapPrompt
import io.github.pwpp08.notes.ai.sliceTranscriptWindow
import io.github.pwpp08.notes.ai.whatIfPrompt
import io.github.pwpp08.notes.cards.computeDecayHeat
import io.github.pwpp08.notes.cards.heatTintColor
import io.github.pwpp08.notes.pdf.PdfAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SpecPhase2Test {
    @Test
    fun pacificDayKeyResetsAtMidnightPT() {
        // 2026-06-15T06:59:59Z is 2026-06-14T23:59:59 PDT (-07:00)
        val before = Instant.parse("2026-06-15T06:59:59Z").toEpochMilli()
        val after = Instant.parse("2026-06-15T07:00:00Z").toEpochMilli()
        assertEquals("2026-06-14", DailyQuota.pacificDayKey(before))
        assertEquals("2026-06-15", DailyQuota.pacificDayKey(after))
    }

    @Test
    fun parseLogicFindingsReadsJsonAndIgnoresFences() {
        val raw = """
            ```json
            [{"snippet":"F = -ma","issue":"Sign flipped","suggestion":"Use F = ma"}]
            ```
        """.trimIndent()
        val found = parseLogicFindings(raw)
        assertEquals(1, found.size)
        assertEquals("F = -ma", found[0].snippet)
        assertEquals("Sign flipped", found[0].issue)
        assertEquals("Use F = ma", found[0].suggestion)
        assertTrue(logicCheckPrompt("note", "ref").contains("<reference>"))
    }

    @Test
    fun sliceTranscriptWindowReturnsSurroundingMinute() {
        val lines = listOf(
            TranscriptLine(0, 10_000, "intro"),
            TranscriptLine(25_000, 45_000, "key definition"),
            TranscriptLine(50_000, 75_000, "example"),
            TranscriptLine(120_000, 140_000, "unrelated"),
        )
        val sliced = sliceTranscriptWindow(lines, anchorMs = 60_000, windowMs = 30_000)
        assertEquals("key definition example", sliced)
        assertTrue(patchGapPrompt("entropy", sliced).contains("entropy"))
    }

    @Test
    fun feynmanAndWhatIfPromptsIncludeInput() {
        assertTrue(feynmanPrompt("mitosis phases", "cells divide").contains("mitosis phases"))
        assertTrue(whatIfPrompt("y = a*x^2 + b").contains("y = a*x^2 + b"))
    }

    @Test
    fun cosineAndRelatedNotesUseEmbeddingsAndFallback() {
        assertEquals(1f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(2f, 0f)), 0.001f)
        assertEquals(0f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 0.001f)

        val nodes = listOf(
            ConceptNode("a", "Cellular respiration", "ATP glycolysis mitochondria oxygen"),
            ConceptNode("b", "Krebs cycle", "mitochondria ATP electron transport oxygen"),
            ConceptNode("c", "Roman history", "senate empire legion roads"),
        )
        val related = findRelatedNotes(nodes[0], nodes, limit = 2)
        assertEquals(1, related.size)
        assertEquals("b", related[0].docId)
        assertTrue(examSynthesisPrompt(listOf("ATP" to "energy")).contains("ATP"))
    }

    @Test
    fun pdfAnchorRoundTripsThroughJson() {
        val anchor = PdfAnchor("item-1", "pdf-9", pageIndex = 4, left = 10f, top = 20f, right = 110f, bottom = 80f)
        val decoded = PdfAnchor.fromJson(anchor.toJson())
        assertEquals(anchor, decoded)
    }

    @Test
    fun decayHeatScalesAndCapsProperly() {
        val heat = computeDecayHeat(mapOf("ok" to listOf(0, 0), "warn" to listOf(1, 2), "high" to listOf(4, 5)))
        assertTrue("ok" !in heat)
        assertEquals(0.6f, heat["warn"]!!.level, 0.01f)
        assertEquals(1f, heat["high"]!!.level, 0.01f)
        assertTrue(heatTintColor(heat["high"]!!.level).alpha > heatTintColor(heat["warn"]!!.level).alpha)
    }
}
