package io.github.pwpp08.notes.ai

import io.github.pwpp08.notes.cards.Grade
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningTest {
    private var ids = 0
    private fun card(kind: CardKind, verdict: Verdict, words: Int = 5) =
        Suggestion("s${ids++}", "d", "front", List(words) { "word" }.joinToString(" "), kind, verdict, cardId = "c$ids", createdAt = 1)
    private fun ink(page: String, count: Int, at: Long) = List(count) { StrokeRow("k${ids++}", page, 0, StrokeKind.Pen, 0, 1f, Affine(), ByteArray(0), at + it) }

    @Test fun nothingIsSaidOnThinEvidence() {
        val few = List(5) { Asked("c", Action.Next, it.toLong()) }
        assertTrue(habitsFrom(few, List(5) { card(CardKind.Formula, Verdict.Dropped) }, emptyMap()).isEmpty())
        assertTrue("waiting cards say nothing", habitsFrom(emptyList(), List(50) { card(CardKind.Formula, Verdict.Waiting) }, emptyMap()).isEmpty())
    }

    @Test fun whatIsAskedMostAndWhatLeavesQuestionsIsNoticed() {
        val asked = List(8) { chat -> listOf(Asked("c$chat", Action.Next, 1), Asked("c$chat", null, 2)) }.flatten() + List(3) { Asked("x$it", Action.Check, 3) }
        assertEquals(listOf("action", "more:Next"), habitsFrom(asked, emptyList(), emptyMap()).map { it.id })
    }

    @Test fun theTasteInFlashcardsIsNoticed() {
        val cards = List(9) { card(CardKind.Formula, Verdict.Kept, 4) } + List(9) { card(CardKind.Definition, Verdict.Dropped, 20) }
        val said = habitsFrom(emptyList(), cards, emptyMap()).associate { it.id to it.text }
        assertEquals(setOf("kind:Formula", "kind:Definition", "length"), said.keys)
        assertTrue(said.getValue("length").contains("4 words"))
        val forgotten = cards.take(9).associate { it.cardId!! to listOf(Grade.Again, Grade.Good) }
        assertTrue(habitsFrom(emptyList(), cards, forgotten).any { it.id == "hard:Formula" })
    }

    @Test fun onlyPagesWithEnoughNewWritingGo() {
        val old = ink("a", 100, 0)
        assertEquals(emptyList<String>(), freshPages(old + ink("b", 30, 1000), since = 500))
        assertEquals(listOf("c", "b"), freshPages(old + ink("b", 30, 1000) + ink("c", 40, 2000) + ink("d", 5, 3000), since = 500))
        assertEquals(4, freshPages((1..9).flatMap { ink("p$it", 25, it * 100L) }, since = 0).size)
    }
}
