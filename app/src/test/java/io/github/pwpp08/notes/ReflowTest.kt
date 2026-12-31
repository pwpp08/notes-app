package io.github.pwpp08.notes

import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Hold
import io.github.pwpp08.notes.ui.page.ReflowPlan
import io.github.pwpp08.notes.ui.page.ReflowStroke
import io.github.pwpp08.notes.ui.page.Selection
import io.github.pwpp08.notes.ui.page.SelectionBox
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.reflow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReflowTest {
    /**
     * Builds synthetic handwritten strokes for a line of words at [x], [y] (baseline at y + 14).
     * Letters with ascenders/descenders, 'i' dots, 't' crossbars and apostrophes get realistic boxes.
     */
    private fun writeLine(
        prefix: String,
        text: String,
        x: Float,
        y: Float,
        letterWide: Float = 10f,
        letterGap: Float = 2f,
        wordGap: Float = 16f,
    ): List<ReflowStroke> = buildList {
        var cx = x
        val base = y + 14f
        for ((i, ch) in text.withIndex()) {
            if (ch == ' ') {
                cx += wordGap - letterGap
                continue
            }
            when (ch) {
                'i' -> {
                    add(ReflowStroke("${prefix}_${i}_stem", Bounds(cx + 3f, base - 10f, cx + 5f, base)))
                    add(ReflowStroke("${prefix}_${i}_dot", Bounds(cx + 3f, base - 15f, cx + 5f, base - 13f)))
                    cx += 8f + letterGap
                }
                't' -> {
                    add(ReflowStroke("${prefix}_${i}_stem", Bounds(cx + 4f, base - 16f, cx + 6f, base)))
                    add(ReflowStroke("${prefix}_${i}_bar", Bounds(cx + 1f, base - 12f, cx + 9f, base - 10.5f)))
                    cx += letterWide + letterGap
                }
                '\'' -> {
                    add(ReflowStroke("${prefix}_${i}_apos", Bounds(cx + 1f, base - 15f, cx + 3f, base - 10f)))
                    cx += 4f + letterGap
                }
                'h', 'd', 'I' -> {
                    add(ReflowStroke("${prefix}_$i", Bounds(cx, base - 18f, cx + letterWide, base)))
                    cx += letterWide + letterGap
                }
                'p', 'y', 'g' -> {
                    add(ReflowStroke("${prefix}_$i", Bounds(cx, base - 10f, cx + letterWide, base + 6f)))
                    cx += letterWide + letterGap
                }
                else -> {
                    add(ReflowStroke("${prefix}_$i", Bounds(cx, base - 10f, cx + letterWide, base)))
                    cx += letterWide + letterGap
                }
            }
        }
    }

    private fun Bounds.isFinite(): Boolean =
        left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()

    @Test fun threeShortLinesWidenIntoOneLine() {
        val line1 = writeLine("l1", "I hope you're", 40f, 100f)
        val line2 = writeLine("l2", "having a great", 40f, 134f)
        val line3 = writeLine("l3", "day", 40f, 168f)
        val all = line1 + line2 + line3

        val plan = ReflowPlan.of(all)
        assertEquals(7, plan.words.size)

        val result = plan.layout(targetWidth = 900f)
        assertEquals(1, result.lines.size)
        assertEquals(7, result.lines[0].size)
        assertEquals(all.size, result.moves.size)
        assertNotNull(result.bounds)

        // Words stay strictly ordered left to right with positive gaps.
        val placedWords = result.lines[0]
        for (i in 1 until placedWords.size) {
            assertTrue(
                "Word $i should start after word ${i - 1}",
                placedWords[i].bounds.left > placedWords[i - 1].bounds.right,
            )
        }

        // First word starts at originLeft, last word is from line 3 ("day").
        assertEquals(plan.originLeft, placedWords.first().bounds.left, 0.01f)
        assertTrue(placedWords.last().ids.all { it.startsWith("l3_") })

        // Short word "a" sits on the baseline, not floating at the ascender top.
        val wordHope = placedWords[1]
        val wordA = placedWords[4]
        assertTrue(wordA.bounds.top > wordHope.bounds.top + 4f)

        // Resulting overall bounds equals the union of all moved strokes.
        val bounds = result.bounds!!
        val expectedBounds = all.map { s -> s.bounds.after(result.moves.getValue(s.id)) }.reduce(Bounds::plus)
        assertEquals(expectedBounds.left, bounds.left, 0.01f)
        assertEquals(expectedBounds.top, bounds.top, 0.01f)
        assertEquals(expectedBounds.right, bounds.right, 0.01f)
        assertEquals(expectedBounds.bottom, bounds.bottom, 0.01f)
    }

    @Test fun oneLongLineNarrowsIntoMultipleLines() {
        val strokes = writeLine("s", "alpha beta gamma delta epsilon", 50f, 200f)
        val plan = ReflowPlan.of(strokes)
        assertEquals(5, plan.words.size)

        val narrowWidth = 140f
        val result = plan.layout(narrowWidth)
        assertTrue("Expected at least 3 lines, got ${result.lines.size}", result.lines.size >= 3)
        assertEquals(strokes.size, result.moves.size)

        // Every line fits within narrowWidth and lines descend top to bottom without overlap.
        for ((idx, line) in result.lines.withIndex()) {
            val lineBox = line.map { it.bounds }.reduce(Bounds::plus)
            assertTrue(
                "Line $idx width ${lineBox.right - lineBox.left} exceeded $narrowWidth",
                lineBox.right - lineBox.left <= narrowWidth + 0.05f,
            )
            if (idx > 0) {
                val prevBox = result.lines[idx - 1].map { it.bounds }.reduce(Bounds::plus)
                assertTrue("Line $idx overlapped previous line", lineBox.top > prevBox.bottom)
            }
        }
    }

    @Test fun multiStrokeLettersStayGluedToTheirWord() {
        val strokes = writeLine("w", "little bit", 20f, 80f)
        val plan = ReflowPlan.of(strokes)
        assertEquals(2, plan.words.size)

        // Force "bit" onto a second line and check that its 'i' dot and 't' crossbar move identically.
        val result = plan.layout(targetWidth = plan.words[0].bounds.let { it.right - it.left } + 5f)
        assertEquals(2, result.lines.size)

        val bitIds = strokes.filter { it.id.startsWith("w_7") || it.id.startsWith("w_8") || it.id.startsWith("w_9") }.map { it.id }
        assertTrue(bitIds.any { it.endsWith("_dot") })
        assertTrue(bitIds.any { it.endsWith("_bar") })

        val bitMoves = bitIds.map { result.moves.getValue(it) }.distinct()
        assertEquals("All strokes in 'bit' (including i-dot and t-bar) must share one translation", 1, bitMoves.size)
        assertTrue("Second word should move down onto line 2", bitMoves.single().f > 10f)

        val littleIds = strokes.map { it.id }.filter { it !in bitIds }
        val littleMoves = littleIds.map { result.moves.getValue(it) }.distinct()
        assertEquals("All strokes in 'little' must share one translation", 1, littleMoves.size)
    }

    @Test fun emptySingleWordAndExtremeWidthsAreSafe() {
        // Empty input.
        val empty = reflow(emptyList(), targetWidth = 200f)
        assertTrue(empty.moves.isEmpty())
        assertNull(empty.bounds)
        assertTrue(empty.lines.isEmpty())

        // Single word narrower and wider than targetWidth.
        val single = writeLine("one", "hello", 30f, 60f)
        val singleWide = reflow(single, targetWidth = 400f)
        assertEquals(1, singleWide.lines.size)
        assertEquals(single.size, singleWide.moves.size)
        assertTrue(singleWide.bounds!!.isFinite())

        // Very narrow, zero, negative, and NaN widths: each word stays whole on its own line, no NaN.
        val multi = writeLine("m", "one two three", 10f, 10f)
        for (badWidth in listOf(1f, 0f, -50f, Float.NaN)) {
            val res = reflow(multi, targetWidth = badWidth)
            assertEquals(3, res.lines.size)
            assertEquals(multi.size, res.moves.size)
            assertNotNull(res.bounds)
            assertTrue(res.bounds!!.isFinite())
            for (move in res.moves.values) {
                assertTrue(move.c.isFinite() && move.f.isFinite())
            }
        }

        // Single zero-size dot stroke.
        val dot = listOf(ReflowStroke("dot", Bounds(15f, 25f, 15f, 25f)))
        val dotRes = reflow(dot, targetWidth = 100f)
        assertEquals(1, dotRes.lines.size)
        assertEquals(0f, dotRes.moves.getValue("dot").c, 0.001f)
        assertEquals(0f, dotRes.moves.getValue("dot").f, 0.001f)
    }

    @Test fun roundTripAtOriginalWidthKeepsWordsOnTheirLines() {
        val line1 = writeLine("a", "quick brown", 40f, 100f)
        val line2 = writeLine("b", "fox jumps", 40f, 134f)
        val line3 = writeLine("c", "over", 40f, 168f)
        val all = line1 + line2 + line3

        val plan = ReflowPlan.of(all)
        val original = plan.originalBounds!!
        val originalWidth = original.right - original.left

        val res = plan.layout(originalWidth)
        assertEquals(3, res.lines.size)
        assertEquals(listOf(2, 2, 1), res.lines.map { it.size })
        val resBounds = res.bounds!!
        assertEquals(original.left, resBounds.left, 0.05f)
        assertEquals(original.top, resBounds.top, 0.05f)

        // Reflowing a second time at the same width gives zero further movement.
        val movedStrokes = all.map { s -> ReflowStroke(s.id, s.bounds.after(res.moves.getValue(s.id))) }
        val second = reflow(movedStrokes, originalWidth)
        assertEquals(3, second.lines.size)
        for (move in second.moves.values) {
            assertEquals(0f, move.c, 0.05f)
            assertEquals(0f, move.f, 0.05f)
        }
    }

    @Test fun customOriginSupportsLeftHandleDrag() {
        val strokes = writeLine("d", "one two", 100f, 50f)
        val plan = ReflowPlan.of(strokes)
        val shifted = plan.layout(targetWidth = 300f, originLeft = 60f, originTop = 50f)
        assertEquals(1, shifted.lines.size)
        assertEquals(60f, shifted.bounds!!.left, 0.01f)
        assertEquals(-40f, shifted.moves.getValue(strokes.first().id).c, 0.01f)
    }

    @Test fun sideHandlesOnlyAppearForInkOnlySelections() {
        val frame = Bounds(100f, 100f, 300f, 200f)
        val v = Viewport(2f, 0f, 0f)
        // Screen box is (200..600, 200..400) grown by 8dp -> (192..608, 192..408), centerY = 300.
        val inkOnly = SelectionBox(Selection(setOf("s1"), frame, hasInk = true, onlyInk = true), v, 1f)
        assertEquals(2, inkOnly.sides.size)
        assertEquals(Hold.Side(left = true), inkOnly.holdAt(192f, 300f))
        assertEquals(Hold.Side(left = false), inkOnly.holdAt(608f, 300f))

        val mixed = SelectionBox(Selection(setOf("s1", "img1"), frame, hasInk = true, onlyInk = false), v, 1f)
        assertTrue(mixed.sides.isEmpty())
        assertEquals(Hold.Middle, mixed.holdAt(196f, 300f))
    }

    @Test fun floatingDotMovesWithItsWordWhenReflowing() {
        val strokes = writeLine("w", "first item", 40f, 100f)
        val plan = ReflowPlan.of(strokes)
        val result = plan.layout(targetWidth = 70f)
        assertEquals(2, result.lines.size)
        val stemMove = result.moves.getValue("w_6_stem")
        val dotMove = result.moves.getValue("w_6_dot")
        assertEquals(stemMove.c, dotMove.c, 0.001f)
        assertEquals(stemMove.f, dotMove.f, 0.001f)
    }
}
