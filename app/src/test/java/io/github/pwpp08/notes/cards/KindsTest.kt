package io.github.pwpp08.notes.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KindsTest {
    private fun card(front: String, back: String, wrong: String? = null) = Card("c", "d", front, back, createdAt = 0, wrong = wrong)

    @Test fun stepsAndPairsAreSavedSoThatTheQuizReadsThem() {
        val steps = backOf(QuizMode.Ordering, "Wash\n\n2) Cut\nCook")
        assertEquals("1. Wash\n2. Cut\n3. Cook", steps)
        assertEquals("Wash\nCut\nCook", typedBack(QuizMode.Ordering, steps))
        assertEquals(QuizMode.Ordering, kindOf(steps, null))
        val pairs = backOf(QuizMode.Matching, "Heart=pump\nLung = air\nKidney= filter")
        assertEquals("Heart = pump\nLung = air\nKidney = filter", pairs)
        assertEquals(QuizMode.Matching, kindOf(pairs, null))
    }

    @Test fun aCardSaysWhatItWasWrittenFor() {
        assertEquals(QuizMode.Choice, kindOf("Paris", "Rome\nBern\nOslo"))
        assertEquals(QuizMode.TrueFalse, kindOf("Paris", "Rome"))
        assertEquals(QuizMode.Flashcards, kindOf("Paris", null))
    }

    @Test fun aCardThatCannotBeAskedThatWaySaysWhy() {
        val front = "Capital of France?"
        assertNull(missingFor(QuizMode.Choice, card(front, "Paris", "Rome\nBern\nOslo")))
        assertNotNull(missingFor(QuizMode.Choice, card(front, "Paris", "Rome\nParis\nOslo")))
        assertNull(missingFor(QuizMode.TrueFalse, card(front, "Paris", "Rome")))
        assertNotNull(missingFor(QuizMode.TrueFalse, card(front, "Paris")))
        assertNull(missingFor(QuizMode.Typing, card(front, "Paris")))
        assertNotNull(missingFor(QuizMode.Ordering, card("Steps?", "1. a\n2. b")))
        assertNull(missingFor(QuizMode.Matching, card("Organs", "Heart = pump\nLung = air\nKidney = filter")))
        assertNull(missingFor(QuizMode.Flashcards, card(front, "yes")))
    }
}
