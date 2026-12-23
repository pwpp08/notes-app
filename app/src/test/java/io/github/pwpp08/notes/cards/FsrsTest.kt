package io.github.pwpp08.notes.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class FsrsTest {
    private val fsrs = Fsrs(StudyDays(ZoneOffset.UTC))
    private val start = Instant.parse("2026-12-01T12:00:00Z").toEpochMilli()
    private val day = 86_400_000L

    /** cards/fsrs.csv holds review histories worked out by py-fsrs, the reference version. */
    @Test fun agreesWithTheReferenceVersion() {
        val rows = javaClass.getResource("/cards/fsrs.csv")!!.readText().trim().lines().drop(1).map { it.split(',') }
        assertTrue(rows.size > 300)
        for ((card, all) in rows.groupBy { it[0] }) {
            var s: Schedule? = null
            for ((i, row) in all.withIndex()) {
                val before = s
                s = fsrs.after(card, before, Grade.entries[row[1].toInt() - 1], row[2].toLong())
                val at = "card $card review ${i + 1}"
                assertEquals(at, row[3], s.stage.name)
                assertEquals(at, row[4].toDouble(), s.stability, 1e-6 * s.stability)
                assertEquals(at, row[5].toDouble(), s.difficulty, 1e-6)
                val days = row[6].toInt()
                if (days == 0) assertEquals(at, row[7].toLong(), s.due - s.reviewedAt)
                else assertEquals(at, fsrs.spread(days, card, before?.reviews ?: 0), s.days)
            }
        }
    }

    @Test fun aWeekOfReviewsGivesSensibleDates() {
        var s = fsrs.after("c", null, Grade.Good, start)
        assertEquals(10 * 60_000L, s.due - start)
        s = fsrs.after("c", s, Grade.Good, s.due)
        val waits = mutableListOf(s.days)
        repeat(4) {
            s = fsrs.after("c", s, Grade.Good, s.due + 8 * 3_600_000)
            waits += s.days
        }
        assertEquals(waits.sorted(), waits)
        assertTrue("$waits", waits.first() in 2..3 && waits.last() > 60)

        val missed = fsrs.after("c", s, Grade.Again, s.due)
        assertEquals(Stage.Relearning, missed.stage)
        assertEquals(missed.reviewedAt + 10 * 60_000L, missed.due)
        assertTrue(fsrs.after("c", missed, Grade.Good, missed.due).days < waits.last() / 2)
    }

    @Test fun betterGradesNeverComeBackSooner() {
        for (c in 0 until 200) {
            var s: Schedule? = null
            var at = start
            repeat(6) {
                val dues = Grade.entries.map { g -> fsrs.after("card$c", s, g, at).due }
                assertEquals(dues.sorted(), dues)
                s = fsrs.after("card$c", s, Grade.entries[1 + (c + it) % 3], at)
                at = s!!.due
            }
        }
    }

    @Test fun theSpreadStaysCloseAndReachesEveryDay() {
        val seen = (0 until 4000).map { fsrs.spread(30, "card$it", 3) }.toSortedSet()
        assertEquals((26..34).toList(), seen.toList().filter { it in 26..34 })
        assertTrue("$seen", seen.first() >= 25 && seen.last() <= 35)
        assertEquals(2, fsrs.spread(2, "x", 0))
    }

    @Test fun theDayTurnsAtFourInTheMorning() {
        val days = StudyDays(ZoneId.of("Europe/Budapest"))
        fun at(text: String) = days.of(Instant.parse(text).toEpochMilli())
        assertEquals(at("2026-12-23T20:00:00Z"), at("2026-12-24T02:59:00Z"))
        assertEquals(at("2026-12-23T20:00:00Z") + 1, at("2026-12-24T03:00:00Z"))
        val today = at("2026-12-23T20:00:00Z")
        assertEquals(Instant.parse("2026-12-24T03:00:00Z").toEpochMilli(), days.start(today + 1))
    }
}
