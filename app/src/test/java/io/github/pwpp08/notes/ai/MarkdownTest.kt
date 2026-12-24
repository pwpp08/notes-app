package io.github.pwpp08.notes.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTest {
    private fun text(vararg spans: Span) = Block.Text(spans.toList())

    @Test fun equationsAreFoundInlineAndOnTheirOwn() {
        assertEquals(
            listOf(text(Span("Since "), Span("a>0", math = true), Span(", we get:")), Block.Equation("x=\\frac{1}{2}"), text(Span("Done."))),
            markdown("Since \$a>0\$, we get:\n$$\nx=\\frac{1}{2}\n$$\nDone."),
        )
        assertEquals(listOf(text(Span("So")), Block.Equation("x=1"), text(Span("holds"))), markdown("So \\[x=1\\] holds"))
        assertEquals(listOf(text(Span("x_1", math = true), Span(" too"))), markdown("\\(x_1\\) too"))
    }

    @Test fun moneyIsNotAnEquation() {
        assertEquals(listOf(text(Span("It costs \$5 or \$6."))), markdown("It costs \$5 or \$6."))
    }

    @Test fun underscoresAndStarsInsideEquationsStay() {
        assertEquals(listOf(Span("a_1*b_1", math = true), Span(" and "), Span("c", bold = true)), spans("\$a_1*b_1\$ and **c**"))
        assertEquals(listOf(Span("snake_case_name")), spans("snake_case_name"))
    }

    @Test fun listsKeepTheirDepthAndNumbers() {
        assertEquals(
            listOf(
                Block.Item(0, "1.", listOf(Span("First\nstill first"))),
                Block.Item(1, "\u2022", listOf(Span("inside"))),
                Block.Item(0, "2.", listOf(Span("Second"))),
            ),
            markdown("1. First\n   still first\n   - inside\n2. Second".replace("   - ", "  - ")),
        )
    }

    @Test fun codeIsLeftAlone() {
        assertEquals(listOf(Block.Code("a = \"$$\"\n# b")), markdown("```python\na = \"$$\"\n# b\n```"))
    }

    @Test fun onlyWebLinksCount() {
        assertEquals(listOf(Span("a", link = "https://x.org/b_(c)")), spans("[a](https://x.org/b_(c))"))
        assertEquals(listOf(Span("[a](javascript:b)")), spans("[a](javascript:b)"))
    }

    @Test fun anAnswerOnItsWayNeverShowsHalfAnEquation() {
        val whole = "Take \$x^2\$ and **add** it:\n\n$$\nx^2+1\n$$\n\n- one \$y\$"
        for (n in 0..whole.length) {
            for (block in markdown(whole.take(n), live = true)) {
                val words = when (block) {
                    is Block.Text -> block.words
                    is Block.Item -> block.words
                    else -> emptyList()
                }
                for (span in words.filter { !it.math }) assertEquals("after $n: $span", false, "x^" in span.text || "**" in span.text || span.text.endsWith("\$x"))
            }
        }
    }
}
