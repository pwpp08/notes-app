package io.github.pwpp08.notes.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class StudyTest {
    private val start = Instant.parse("2026-12-01T12:00:00Z").toEpochMilli()
    private val day = 86_400_000L
    private var ids = 0

    private fun study(cards: Int, newPerDay: Int = 20, reviews: List<Review> = emptyList(), change: (Card) -> Card = { it }) = Study.of(
        listOf(Deck("d", "Deck", newPerDay, 0)),
        List(cards) { change(Card("c$it", "d", "front $it", "back $it", createdAt = it.toLong())) },
        reviews, StudyDays(ZoneOffset.UTC),
    )

    private fun review(card: String, grade: Grade, at: Long) = Review("r${ids++}", card, grade, at)

    @Test fun aSessionEndsAndTheCardsComeBackLater() {
        var s = study(30, newPerDay = 5)
        assertEquals(Todo(0, 5), s.todo("d", start))
        var now = start
        val shown = mutableListOf<String>()
        while (true) {
            val card = s.next(null, now) ?: break
            shown += card.id
            now += 5_000
            s = s.plus(review(card.id, if (shown.size == 1) Grade.Again else Grade.Good, now))
            assertTrue(shown.size < 50)
        }
        assertEquals(setOf("c0", "c1", "c2", "c3", "c4"), shown.toSet())
        assertEquals(11, shown.size)
        assertEquals(Todo(0, 0), s.todo("d", now))
        assertEquals(5, s.todo("d", now + day).new)
        assertEquals(5, s.todo("d", now + 4 * day).due)
        assertTrue(shown.zipWithNext().all { (a, b) -> a != b })
    }

    @Test fun retentionCountsOnlyCardsThatCameBackAnotherDay() {
        val first = List(4) { review("c$it", Grade.Again, start) } + review("c0", Grade.Good, start + 60_000)
        assertNull(study(4, reviews = first).retention(start + day))
        val back = first + review("c0", Grade.Good, start + 2 * day) + review("c1", Grade.Hard, start + 2 * day) +
            review("c2", Grade.Again, start + 2 * day) + review("c2", Grade.Good, start + 2 * day + 60_000)
        assertEquals(66, study(4, reviews = back).retention(start + 2 * day))
        assertNull(study(4, reviews = back).retention(start + 40 * day))
    }

    @Test fun aForgottenCardWaitsItsMinuteWhileThereIsOtherWork() {
        val s = study(3).plus(review("c0", Grade.Again, start))
        assertNotEquals("c0", s.next("d", start + 1_000)!!.id)
        assertEquals("c0", s.next("d", start + 61_000)!!.id)
        // Alone, it comes straight back.
        assertEquals("c0", study(1).plus(review("c0", Grade.Again, start)).next("d", start + 1_000)!!.id)
    }

    @Test fun newCardsAreMixedInWithDueOnes() {
        val old = (0 until 8).map { review("c$it", Grade.Easy, start - 60 * day) }
        var s = study(12, newPerDay = 4, reviews = old)
        assertEquals(Todo(8, 4), s.todo("d", start))
        val kinds = List(12) {
            val card = s.next("d", start)!!
            val new = s.schedule(card.id) == null
            s = s.plus(review(card.id, Grade.Easy, start))
            new
        }
        assertEquals(4, kinds.count { it })
        assertTrue("$kinds", kinds.indexOf(true) < 4 && kinds.lastIndexOf(true) > 6)
        assertNull(s.next("d", start))
    }

    @Test fun pausedCardsStayOut() {
        val s = study(3) { if (it.id == "c1") it.copy(paused = true) else it }
        assertEquals(Todo(0, 2), s.todo(null, start))
        assertEquals(3, s.cardsIn("d").size)
    }

    @Test fun theStreakSurvivesUntilTheDayIsOver() {
        val s = study(1, reviews = listOf(-5, -3, -2, -1).map { review("c0", Grade.Good, start + it * day) })
        assertEquals(3, s.streak(start))
        assertEquals(4, s.plus(review("c0", Grade.Good, start)).streak(start))
        assertEquals(0, s.streak(start + day))
    }

    @Test fun takingAGradeBackRestoresEverything() {
        val before = study(2, reviews = listOf(review("c0", Grade.Good, start - 9 * day)))
        val review = review("c0", Grade.Again, start)
        val after = before.plus(review).minus(review)
        assertEquals(before.schedule("c0"), after.schedule("c0"))
        assertEquals(before.streak(start), after.streak(start))
        assertEquals(before.todo("d", start), after.todo("d", start))
        assertEquals(0, after.reviewsOn(after.today(start)))
    }

    @Test fun reviewsFromTwoTabletsAddUpInAnyOrder() {
        val a = review("c0", Grade.Good, start)
        val b = review("c0", Grade.Easy, start + 3 * day)
        assertEquals(study(1, reviews = listOf(a, b)).schedule("c0"), study(1, reviews = listOf(b, a)).schedule("c0"))
        assertEquals(study(1, reviews = listOf(a, b)).schedule("c0"), study(1).plus(b).plus(a).schedule("c0"))
    }

    @Test fun theStreakStaysWhenACardIsDeleted() {
        val s = study(1, reviews = listOf(review("gone", Grade.Good, start)))
        assertEquals(1, s.streak(start))
        assertEquals(Todo(0, 1), s.todo("d", start))
    }

    private fun tree(limit: Int = 20) = Study.of(
        listOf(Deck("a", "Biology", limit, 0), Deck("b", "Cells", 20, 0, parentId = "a"), Deck("c", "Nucleus", 20, 0, parentId = "b"), Deck("d", "Art", 20, 0)),
        listOf("a", "b", "c", "d").flatMap { deck -> List(3) { Card("$deck$it", deck, "front", "back", createdAt = it.toLong()) } },
        emptyList(), StudyDays(ZoneOffset.UTC),
    )

    @Test fun aDeckIsStudiedWithItsSubdecks() {
        val s = tree()
        assertEquals(listOf("d", "a", "b", "c"), s.decks.map { it.id })
        assertEquals(listOf("d", "a"), s.roots.map { it.id })
        assertEquals("Biology / Cells / Nucleus", s.path("c"))
        assertEquals(9, s.todo("a", start).new)
        assertEquals(6, s.todo("b", start).new)
        assertEquals(12, s.todo(null, start).new)
        assertEquals(6, s.inScope("a", Scope.All, start, without = setOf("b")).size)
        assertEquals(setOf("a0", "a1", "a2", "c0", "c1", "c2"), s.waiting("a", start, without = setOf("b")))
        assertTrue(s.covers("a", "c"))
        assertTrue(!s.covers("b", "a"))
    }

    @Test fun aDeckHoldsItsSubdecksToItsOwnNewCards() {
        val s = tree(limit = 4)
        assertEquals(4, s.todo("a", start).new)
        assertEquals(6, s.todo("b", start).new)
        // The subdeck that was picked is not crowded out by one that was left out.
        assertEquals(setOf("c0", "c1", "c2"), s.waiting("a", start, without = setOf("a", "b")))
        val met = s.plus(review("c0", Grade.Easy, start))
        assertEquals(3, met.todo("a", start).new)
    }

    @Test fun decksThatGoRoundInACircleStandByThemselves() {
        val s = Study.of(
            listOf(Deck("a", "A", createdAt = 0, parentId = "b"), Deck("b", "B", createdAt = 0, parentId = "a"), Deck("c", "C", createdAt = 0, parentId = "gone")),
            emptyList(), emptyList(), StudyDays(ZoneOffset.UTC),
        )
        assertEquals(listOf("a", "b", "c"), s.roots.map { it.id })
        assertEquals("C", s.path("c"))
    }

    @Test fun anImportedDeckNamedByItsWayBecomesASubdeck() {
        fun anki(path: String) = java.util.UUID.nameUUIDFromBytes("anki:$path".encodeToByteArray()).toString()
        val flat = listOf(
            Deck(anki("Medicine / Anatomy / Heart"), "Medicine / Anatomy / Heart", createdAt = 1),
            Deck(anki("Medicine / Anatomy"), "Medicine / Anatomy", createdAt = 1),
            Deck("mine", "Either / Or", createdAt = 1),
        )
        val changed = nested(flat, 2)
        val after = Study.of(flat.filter { old -> changed.none { it.id == old.id } } + changed, emptyList(), emptyList(), StudyDays(ZoneOffset.UTC))
        assertEquals("Medicine / Anatomy / Heart", after.path(anki("Medicine / Anatomy / Heart")))
        assertEquals(listOf("Either / Or", "Medicine"), after.roots.map { it.name })
        assertEquals("Anatomy", after.deck(anki("Medicine / Anatomy"))!!.name)
        assertEquals(emptyList<Deck>(), nested(after.decks, 3))
    }
}
