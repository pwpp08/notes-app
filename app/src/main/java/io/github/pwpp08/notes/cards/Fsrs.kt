package io.github.pwpp08.notes.cards

import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round

enum class Grade(private val said: String) {
    Again(english("Again#grade")), Hard(english("Hard#grade")), Good(english("Good#grade")), Easy(english("Easy#grade"));
    val label get() = tr(said)
}

enum class Stage { Learning, Review, Relearning }

/** What is known about a card after its last review. */
data class Schedule(
    val stage: Stage,
    /** How far along the short steps of today the card is. Only while learning or relearning. */
    val step: Int,
    /** Days until the chance of remembering drops to 90%. */
    val stability: Double,
    /** From 1, easy, to 10. */
    val difficulty: Double,
    val reviewedAt: Long,
    val reviews: Int,
    /** Whole days until the next review, or 0 while the card stays in today's round. */
    val days: Int,
    val due: Long,
)

/**
 * FSRS-6, the open spaced-repetition method that Anki uses too, with its published default
 * weights: https://github.com/open-spaced-repetition. It aims for 90% remembered.
 *
 * The same reviews always give the same dates, on every tablet: even the small spread that
 * keeps cards made together from staying together is worked out from the card itself.
 */
class Fsrs(private val days: StudyDays) {
    fun after(cardId: String, before: Schedule?, grade: Grade, at: Long): Schedule {
        val stability: Double
        val difficulty: Double
        if (before == null) {
            stability = W[grade.ordinal]
            difficulty = firstDifficulty(grade).coerceIn(1.0, 10.0)
        } else {
            val passed = (days.of(at) - days.of(before.reviewedAt)).coerceAtLeast(0)
            stability = when {
                passed < 1 -> sameDay(before.stability, grade)
                grade == Grade.Again -> forgotten(before, recall(before, passed))
                else -> remembered(before, recall(before, passed), grade)
            }.coerceAtLeast(0.001)
            difficulty = nextDifficulty(before.difficulty, grade)
        }

        val stage = before?.stage ?: Stage.Learning
        val step = before?.step ?: 0
        val steps = if (stage == Stage.Learning) LEARNING else RELEARNING
        fun soon(stage: Stage, step: Int, wait: Long) =
            Schedule(stage, step, stability, difficulty, at, (before?.reviews ?: 0) + 1, 0, at + wait)

        return when {
            stage == Stage.Review && grade == Grade.Again -> soon(Stage.Relearning, 0, RELEARNING[0])
            stage == Stage.Review || grade == Grade.Easy || (grade == Grade.Good && step == steps.lastIndex) -> {
                val wait = spread(interval(stability), cardId, before?.reviews ?: 0)
                Schedule(
                    Stage.Review, 0, stability, difficulty, at, (before?.reviews ?: 0) + 1,
                    wait, days.start(days.of(at) + wait),
                )
            }
            grade == Grade.Again -> soon(stage, 0, steps[0])
            grade == Grade.Good -> soon(stage, step + 1, steps[step + 1])
            step > 0 -> soon(stage, step, steps[step])
            steps.size == 1 -> soon(stage, 0, steps[0] * 3 / 2)
            else -> soon(stage, 0, (steps[0] + steps[1]) / 2)
        }
    }

    fun replay(cardId: String, reviews: List<Review>): Schedule? =
        reviews.fold(null as Schedule?) { before, r -> after(cardId, before, r.grade, r.reviewedAt) }

    private fun recall(s: Schedule, passed: Long) = (1 + FACTOR * passed / s.stability).pow(DECAY)

    private fun firstDifficulty(grade: Grade) = W[4] - exp(W[5] * grade.ordinal) + 1

    private fun nextDifficulty(d: Double, grade: Grade): Double {
        val moved = d - W[6] * (grade.ordinal - 2) * (10 - d) / 9
        return (W[7] * firstDifficulty(Grade.Easy) + (1 - W[7]) * moved).coerceIn(1.0, 10.0)
    }

    private fun sameDay(s: Double, grade: Grade): Double {
        val growth = exp(W[17] * (grade.ordinal - 2 + W[18])) * s.pow(-W[19])
        return s * if (grade == Grade.Again) growth else growth.coerceAtLeast(1.0)
    }

    private fun forgotten(s: Schedule, recall: Double) = minOf(
        W[11] * s.difficulty.pow(-W[12]) * ((s.stability + 1).pow(W[13]) - 1) * exp((1 - recall) * W[14]),
        s.stability / exp(W[17] * W[18]),
    )

    private fun remembered(s: Schedule, recall: Double, grade: Grade): Double {
        val bend = when (grade) {
            Grade.Hard -> W[15]
            Grade.Easy -> W[16]
            else -> 1.0
        }
        return s.stability * (1 + exp(W[8]) * (11 - s.difficulty) * s.stability.pow(-W[9]) * (exp((1 - recall) * W[10]) - 1) * bend)
    }

    /** At a goal of 90% remembered, the interval is the stability itself. */
    private fun interval(stability: Double) = round(stability).coerceIn(1.0, LONGEST.toDouble()).toInt()

    internal fun spread(interval: Int, cardId: String, reviews: Int): Int {
        if (interval < 3) return interval
        val reach = 1 + .15 * (minOf(interval, 7) - 2.5) +
            .1 * (minOf(interval, 20) - 7).coerceAtLeast(0) + .05 * (interval - 20).coerceAtLeast(0)
        val most = round(interval + reach).toInt().coerceAtMost(LONGEST)
        val least = round(interval - reach).toInt().coerceIn(2, most)
        return least + floor(chance(cardId, reviews) * (most - least + 1)).toInt()
    }

    /** From 0 up to 1, evenly spread over cards, and always the same for the same card and review. */
    private fun chance(cardId: String, reviews: Int): Double {
        var x = cardId.hashCode() * 31L + reviews + -0x61c8864680b583ebL
        x = (x xor (x ushr 30)) * -0x40a7b892e31b1a47L
        x = (x xor (x ushr 27)) * -0x6b2fb644ecceee15L
        return ((x xor (x ushr 31)) ushr 11) / (1L shl 53).toDouble()
    }

    private companion object {
        val W = doubleArrayOf(
            0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194, 0.001, 1.8722, 0.1666, 0.796,
            1.4835, 0.0614, 0.2629, 1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542,
        )
        val DECAY = -W[20]
        val FACTOR = 0.9.pow(1 / DECAY) - 1
        const val MINUTE = 60_000L
        val LEARNING = longArrayOf(MINUTE, 10 * MINUTE)
        val RELEARNING = longArrayOf(10 * MINUTE)
        const val LONGEST = 36_500
    }
}
