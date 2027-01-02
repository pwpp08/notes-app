package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.solutionOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EquationsTest {
    private fun check(line: String, vararg lines: String) = assertEquals(line, lines.toList(), solutionOf(line)?.lines)

    @Test fun aStraightEquationIsSolvedStepByStep() {
        check("5x - 3 = 12", "5x = 15", "x = 3")
        check("5 X \u2013 3 = 12", "5x = 15", "x = 3")
        check("5x = 15", "x = 3")
        check("2x + 3 = 5x - 9", "3x = 12", "x = 4")
        check("2(x + 1) = 10", "2x + 2 = 10", "2x = 8", "x = 4")
        check("12 = 3a", "3a = 12", "a = 4")
        check("-x = 3", "x = \u22123")
        check("x/3 + 1 = 5", "x/3 = 4", "x = 12")
        check("x = 3 + 4", "x = 7")
    }

    @Test fun answersAreExactAndWrittenLikeTheEquation() {
        check("3x = 7", "x = 7/3")
        check("0,5x + 1 = 2", "0,5x = 1", "x = 2")
        check("2x = 2.5", "x = 1.25")
        check("2x - 1 = 2", "2x = 3", "x = 3/2")
    }

    @Test fun squaresAreTakenApart() {
        check("x\u00B2 - 5x + 6 = 0", "(x \u2212 3)(x \u2212 2) = 0", "x\u2081 = 2", "x\u2082 = 3")
        check("x^2 = 9", "x\u2081 = \u22123", "x\u2082 = 3")
        check("x^2 + 6x + 9 = 0", "(x + 3)\u00B2 = 0", "x = \u22123")
        check("x^2 = 5x", "x\u00B2 \u2212 5x = 0", "x(x \u2212 5) = 0", "x\u2081 = 0", "x\u2082 = 5")
        check("x^2 - 2x - 1 = 0", "x\u2081 = 1 \u2212 \u221A2", "x\u2082 = 1 + \u221A2")
        check("x^2 - x - 1 = 0", "x\u2081 = (1 \u2212 \u221A5)/2", "x\u2082 = (1 + \u221A5)/2")
        check("x^2 = 12", "x\u2081 = \u22122\u221A3", "x\u2082 = 2\u221A3")
        check("2x^2 - 3x + 1 = 0", "(x \u2212 1)(2x \u2212 1) = 0", "x\u2081 = 1/2", "x\u2082 = 1")
    }

    @Test fun aSquareWithNoRootSaysSo() {
        check("15x^2 + 3 - 4x = 0", "15x\u00B2 \u2212 4x + 3 = 0", "D = \u2212164 < 0", "x \u2208 \u2205")
        check("x^2 = -1", "x \u2208 \u2205")
    }

    @Test fun aPowerThatWasReadAsAFigureIsNotAProduct() = assertNull(solutionOf("15x2 + 11 - 4x = 0"))

    @Test fun theUnknownMayStandBelowTheLine() {
        check("6/x = 2", "6 = 2x", "2x = 6", "x = 3")
        assertNull("nothing can be divided by zero", solutionOf("x/x = 2"))
        assertNull(solutionOf("(x^2 - x)/(x - 1) = 1"))
    }

    @Test fun higherPowersOnlyWhenTheyComeOutEven() {
        check("x^3 = 8", "x\u00B3 \u2212 8 = 0", "x = 2")
        assertNull(solutionOf("x^3 = 5"))
    }

    @Test fun whatIsNotPlainlyAnEquationIsLeftAlone() {
        for (line in listOf(
            "x = 3", "3 = x", "x = 5/2", "x = -3", "5x - 3 =", "= 5", "5 + 3 = 8", "y = 2x + 1", "x = x", "x = x + 1", "5x - 3 = 1 2",
            "x2 = 9", "5x - 3 = 12 = 4", "x + 1.000 = 3", "T = 2 s", "hello = 5", "5x -", "", "=", "(x + 1 = 3", "x^x = 4", "0x = 4", "x = 1/0", "l + 2 = 5",
        )) assertNull(line, solutionOf(line))
    }
}
