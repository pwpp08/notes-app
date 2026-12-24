package io.github.pwpp08.notes.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardListsTest {
    private fun pairs(text: String) = cardsFromText(text).map { it.front to it.back }
    private val two = listOf("Heart" to "Pumps blood", "Lung" to "Takes in air")

    @Test fun readsTables() {
        assertEquals(two, pairs("Front,Back\r\nHeart,Pumps blood\r\nLung,Takes in air\r\n"))
        assertEquals(two, pairs("Heart\tPumps blood\nLung\tTakes in air"))
        assertEquals(two, pairs("\uFEFFHeart;Pumps blood\nLung;Takes in air"))
        assertEquals(listOf("a \"b\", c" to "d\ne"), pairs("\"a \"\"b\"\", c\",\"d\ne\""))
    }

    @Test fun readsLabelsAndParagraphs() {
        assertEquals(two, pairs("Q: Heart\nA: Pumps blood\n\nQ: Lung\nA: Takes in air"))
        assertEquals(two, pairs("Question 1: Heart\nAnswer: Pumps blood\nQuestion 2: Lung\nAnswer: Takes in air"))
        assertEquals(two, pairs("Heart\nPumps blood\n\nLung\nTakes in air"))
        assertEquals(two, pairs("Heart\n\nPumps blood\n\nLung\n\nTakes in air"))
        assertEquals(two, pairs("Heart - Pumps blood\nLung - Takes in air"))
    }

    @Test fun commasInSentencesAreNoTable() {
        assertEquals(listOf("Name three, please" to "One, two, three"), pairs("Name three, please\nOne, two, three"))
    }

    @Test fun aGapBecomesAQuestion() {
        assertEquals(listOf("The ____ pumps ____" to "heart, blood"), pairs("Q: The {{heart}} pumps {{c1::blood}}\nA: "))
    }

    @Test fun nothingIsNoCard() {
        assertTrue(cardsFromText("").isEmpty())
        assertTrue(cardsFromText("Just one line").isEmpty())
        assertTrue(cardsFromPrint(emptyList(), 600f).isEmpty())
    }

    private fun at(page: Int, left: Float, top: Float, text: String, bold: Boolean = false) = PrintedText(page, left, top, left + 5 * text.length, 10f, bold, text)

    @Test fun readsTwoColumnsAndLeavesTheEdgesOut() {
        val print = (1..2).flatMap { page ->
            listOf(at(page, 20f, 10f, "24/12/2026, 11:30"), at(page, 300f, 10f, "Anatomy"), at(page, 20f, 820f, "https://gizmo.ai/x"), at(page, 560f, 820f, "$page/2"))
        } + listOf(
            at(1, 40f, 100f, "Heart"), at(1, 320f, 100f, "Pumps"), at(1, 320f, 112f, "blood"),
            at(1, 40f, 150f, "Lung"), at(1, 320f, 150f, "Takes in air"),
            at(2, 40f, 100f, "Liver"), at(2, 320f, 100f, "Cleans blood"),
        )
        assertEquals(two + ("Liver" to "Cleans blood"), cardsFromPrint(print, 595f).map { it.front to it.back })
    }

    /** PdfBox loses the colon of the time that Chrome prints. */
    @Test fun aSinglePageLosesItsEdgesToo() {
        val print = listOf(
            at(1, 20f, 10f, "12/24/26,"), at(1, 80f, 10f, "1218 PM"), at(1, 320f, 10f, "Anatomy"), at(1, 40f, 100f, "Heart"), at(1, 320f, 100f, "Pumps blood"),
            at(1, 40f, 150f, "Lung"), at(1, 320f, 150f, "Takes in air"), at(1, 40f, 200f, "Half"), at(1, 320f, 200f, "1/2"), at(1, 20f, 820f, "about:blank"), at(1, 560f, 820f, "1/1"),
        )
        assertEquals(two + ("Half" to "1/2"), cardsFromPrint(print, 595f).map { it.front to it.back })
    }

    @Test fun readsFrontsAboveBacks() {
        val print = listOf(
            at(1, 40f, 100f, "Heart", bold = true), at(1, 40f, 114f, "Pumps blood"),
            at(1, 40f, 160f, "Lung", bold = true), at(1, 40f, 174f, "Takes in air"),
        )
        assertEquals(two, cardsFromPrint(print, 595f).map { it.front to it.back })
    }

    /** Sizes and distances are those of a deck that Gizmo printed. */
    @Test fun readsWhatGizmoPrints() {
        fun line(page: Int, y: Float, text: String, right: Float = 200f) = PrintedText(page, 49.5f, y - 12.75f, right, 12.75f, false, text)
        fun label(page: Int, y: Float, text: String) = PrintedText(page, 49.5f, y - 9.7f, 72f, 9.7f, false, text)
        fun name(page: Int) = PrintedText(page, 536f, 41f, 578f, 11.9f, false, "Organs")
        val print = cardsFromGizmo(
            listOf(
                name(1), label(1, 96f, "Front"), line(1, 117f, "Heart"), label(1, 149f, "Back"),
                line(1, 169.5f, "- pumps blood"), line(1, 188.25f, "- beats"), line(1, 225.75f, "blood"), line(1, 244.5f, "beats"),
                line(1, 304f, "hollow muscle - heart"),
                label(1, 360f, "Front"), line(1, 381f, "A question that is longer than", 551f), line(1, 399.75f, "one line"), label(1, 432f, "Back"),
                line(1, 452f, "Yes"), line(1, 489.5f, "but not always"),
                name(2), line(2, 99.75f, "Which organ cleans the blood?"), label(2, 158f, "Front"), line(2, 179f, "Front"), label(2, 211f, "Back"), line(2, 231f, "False"),
            ),
        )!!
        assertEquals(
            listOf("Heart" to "- pumps blood\n- beats", "hollow muscle" to "heart", "A question that is longer than one line" to "Yes\n\nbut not always", "Front" to "False"),
            print.cards.map { it.front to it.back },
        )
        assertEquals(listOf("Which organ cleans the blood?"), print.unanswered)
        assertNull(cardsFromGizmo(listOf(line(1, 117f, "Heart"))))
    }
}
