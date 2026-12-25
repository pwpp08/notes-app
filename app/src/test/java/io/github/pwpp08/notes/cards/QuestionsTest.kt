package io.github.pwpp08.notes.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionsTest {
    private var ids = 0
    private val maker = QuestionMaker()
    private fun card(front: String, back: String, wrong: String? = null) = Card("c${ids++}", "d", front, back, createdAt = 0, wrong = wrong)

    private fun target(front: String, back: String) = targetOf(card(front, back))?.text

    @Test fun onlyTheMarkedPartOfABackIsAskedFor() {
        assertEquals("The occipital lobe", target("Which lobe handles vision?", "The occipital lobe."))
        assertEquals("occipital lobe", target("Which lobe handles vision?", "It is the **occipital lobe**, at the back"))
        assertEquals("aorta", target("The [...] leaves the left ventricle.", "The **aorta** leaves the left ventricle."))
        assertEquals("aorta", target("The ____ leaves the left ventricle.", "The aorta leaves the left ventricle."))
        assertEquals("aorta", target("The ____ leaves the left ventricle.", "aorta"))
        assertEquals("second", target("1. One?\n2. **Two?**\n3. Three?", "1. first\n2. second\n3. third"))
    }

    @Test fun aSignOrALoneUnitIsNeverAskedFor() {
        assertEquals("The dose is 5 mg", target("What is the dose?", "The dose is 5 **mg**"))
        assertEquals("Heart, lungs", target("What is in the chest?", "Heart**,** lungs"))
        assertNull(target("The dose is 5 [...].", "The dose is 5 **mg**."))
        assertNull(target("What is it?", "..."))
        assertNull("two gaps at once", target("[...] and [...]", "**Salt** and **pepper**"))
    }

    @Test fun answersKeepTheirLines() {
        val back = "First line,\nsecond line;\n\nand a third."
        assertEquals(back, target("Recite it", back))
        assertFalse(maker.fits(QuizMode.Typing, card("Recite it", back), emptyList()))
        val steps = card("The steps?", "1. Wash, then dry\n2. Cut: finely\n3. Cook (10 min)")
        assertEquals(listOf("Wash, then dry", "Cut: finely", "Cook (10 min)"), stepsOf(steps))
    }

    private fun judged(typed: String, target: String, slips: Int? = 2, vararg others: String) = judge(typed, target, slips, others.toList())

    @Test fun spellingIsForgivenOnlyWhenAllowed() {
        assertEquals(Judged.Right, judged("  Broca's   area. ", "Broca's area", null))
        for (typed in listOf("broca's area", "Brocas area", "Broca's arae")) assertEquals(typed, Judged.Wrong, judged(typed, "Broca's area", null))
        assertEquals(Judged.Right, judged("broca's AREA", "Broca's area"))
        assertEquals(Judged.Almost, judged("agykereg", "Agykéreg"))
        assertEquals(Judged.Almost, judged("mitocondrium", "mitochondrium"))
        assertEquals(Judged.Almost, judged("mitohcondrium", "mitochondrium", 1))
        assertEquals(Judged.Wrong, judged("mitocondrum", "mitochondrium", 1))
        assertEquals(Judged.Almost, judged("occipital lobe", "The occipital lobe"))
        assertEquals(Judged.Wrong, judged("frontal lobe", "The occipital lobe"))
        assertEquals(Judged.Wrong, judged("", "The occipital lobe"))
        assertEquals(Judged.Wrong, judged("?!", "The occipital lobe"))
    }

    @Test fun aSlipNeverTurnsIntoAnotherAnswer() {
        assertEquals(Judged.Wrong, judged("hypotension", "hypertension", 3))
        assertEquals(Judged.Wrong, judged("efferent", "afferent"))
        assertEquals(Judged.Wrong, judged("atypical", "typical"))
        assertEquals(Judged.Wrong, judged("lactose", "lactase"))
        assertEquals(Judged.Wrong, judged("1849", "1848", 3))
        assertEquals(Judged.Wrong, judged("15 mg", "5 mg", 3))
        assertEquals(Judged.Wrong, judged("not", "now", 3))
        assertEquals("another card's answer", Judged.Wrong, judged("ileum", "ilium", 2, "Ileum"))
        assertEquals("only accents apart", Judged.Wrong, judged("kor", "kór", 2, "kor"))
        assertEquals(Judged.Right, judged("3,5 mmol", "3.5 mmol"))
    }

    @Test fun listsComeInAnyOrderAndBracketsCanBeLeftOut() {
        assertEquals(Judged.Right, judged("liver, heart, lungs", "Heart, lungs and liver"))
        assertEquals(Judged.Wrong, judged("liver, heart", "Heart, lungs and liver"))
        assertEquals(Judged.Wrong, judged("liver, liver, heart", "Heart, lungs and liver"))
        assertEquals(Judged.Right, judged("ATP", "ATP (adenosine triphosphate)"))
        assertEquals(Judged.Right, judged("epinephrine", "Adrenaline / epinephrine"))
    }

    private val lobes = listOf(
        card("Which lobe handles vision?", "The occipital lobe"), card("Which lobe handles hearing?", "The temporal lobe"),
        card("Which lobe plans movement?", "The frontal lobe"), card("Which lobe handles touch?", "The parietal lobe"),
    )

    @Test fun wrongOptionsAreTheSameKindOfThing() {
        val others = listOf(
            card("When was the lobe first described?", "1861"), card("Who described the lobe of speech?", "Paul Broca"), card("Is the lobe paired?", "Yes"),
            card("What is a lobe made of?", "Neurons, glial cells, blood vessels and a lot of white matter that ties it all together"),
            card("How many lobes are there?", "4"),
        )
        for (card in lobes) {
            val q = maker.make(QuizMode.Choice, emptySet(), card, emptyList(), lobes + others, 1) as Question.Choice
            assertEquals(lobes.map { it.back }.toSet(), q.options.toSet())
            assertEquals(card.back, q.options[q.answer])
        }
        // Three good ones are needed; with two it is a flashcard.
        assertTrue(maker.make(QuizMode.Choice, emptySet(), lobes[0], emptyList(), lobes.take(3) + others, 1) is Question.Recall)
        for (card in others) assertTrue(card.back, maker.make(QuizMode.Choice, emptySet(), card, emptyList(), lobes + others, 1) is Question.Recall)
    }

    @Test fun numbersNeedTheSameUnit() {
        val doses = listOf("5 mg", "10 mg", "20 mg", "50 mg", "10 %", "5000 mg", "2 weeks").map { card("What is the dose of drug ${ids}?", it) }
        val q = maker.make(QuizMode.Choice, emptySet(), doses[0], emptyList(), doses, 1) as Question.Choice
        assertEquals(setOf("5 mg", "10 mg", "20 mg", "50 mg"), q.options.toSet())
    }

    @Test fun ownWrongOptionsComeFirstAndTheRightOneIsNeverAmongThem() {
        val card = card("Capital of Hungary?", "Budapest", "Bucharest\nbudapest\nDebrecen\nSzeged")
        val q = maker.make(QuizMode.Choice, emptySet(), card, emptyList(), listOf(card), 1) as Question.Choice
        assertEquals(setOf("Budapest", "Bucharest", "Debrecen", "Szeged"), q.options.toSet())
    }

    @Test fun aFrontThatSaysTheAnswerIsOnlyAFlashcard() {
        val card = card("Is the frontal lobe or the insula larger?", "The frontal lobe")
        for (mode in listOf(QuizMode.Choice, QuizMode.TrueFalse, QuizMode.Typing, QuizMode.Matching)) {
            assertTrue(mode.name, maker.make(mode, emptySet(), card, lobes, lobes + card, 1) is Question.Recall)
        }
    }

    @Test fun onlyWholeListsAreOrderedAndOnlyWholePairsMatched() {
        for (back in listOf("1. a\n2. b", "1. a\n3. b\n2. c", "1. a\n2. b\n3. a", "Steps:\n1. a\n2. b\n3. c", "- a\n- b\n- c", "a, b, c")) assertNull(back, stepsOf(card("?", back)))
        assertEquals(listOf("G1", "S", "G2", "M"), stepsOf(card("Cell cycle?", "G1 → S → G2 → M")))
        for (back in listOf("a - 1\nb - 2", "a - 1\nb\nc - 3", "a - 1\nb - 1\nc - 3", "a - \nb - 2\nc - 3", "a: 1: 2\nb: 2\nc: 3")) assertNull(back, pairsOf(card("?", back)))
        assertEquals(listOf("I" to "smell", "II" to "sight", "VIII" to "hearing"), pairsOf(card("Nerves?", "- I: smell\n- II: sight\n- VIII: hearing")))
        assertNull("a picture may hold the rest", stepsOf(card("?", "1. a\n2. b\n3. c").copy(backPicture = "p.png")))
        val q = maker.make(QuizMode.Ordering, emptySet(), card("Cycle?", "1. a\n2. b\n3. c"), emptyList(), emptyList(), 5) as Question.Order
        assertNotEquals(listOf(0, 1, 2), q.shown)
    }

    @Test fun cardsAreMatchedWithEachOtherWhenThereAreThree() {
        val q = maker.make(QuizMode.Matching, emptySet(), lobes[0], lobes.drop(1), lobes, 1) as Question.Match
        assertEquals(4, q.cards.size)
        q.cards.forEachIndexed { i, card -> assertEquals(card.back, q.right[q.answer[i]]) }
        assertTrue(maker.make(QuizMode.Matching, emptySet(), lobes[0], lobes.subList(1, 2), lobes, 1) is Question.Recall)
    }

    /** What the screen shows before an answer is in. */
    private fun seen(q: Question) = when (q) {
        is Question.Recall, is Question.Typed -> q.card.front
        is Question.Choice -> q.card.front
        is Question.TrueFalse -> q.card.front
        is Question.Order -> q.card.front
        is Question.Match -> if (q.cards.size > 1) q.left.joinToString("\n") else q.card.front
    }

    @Test fun aLargeMixedDeckGivesNothingAwayAndHasNoHoles() {
        val organs = listOf("szív", "máj", "vese", "tüdő", "lép", "gyomor", "epehólyag", "hasnyálmirigy", "agy", "bőr")
        val deck = List(330) { i ->
            val organ = organs[i % 10]
            when (i % 11) {
                0 -> card("Mi a(z) $organ $i. feladata?", "A(z) ${i}ES anyag lebontása és elszállítása")
                1 -> card("Hány gramm a(z) $organ a(z) $i. héten?", "${100 + i} g")
                2 -> card("Mikor írták le először a(z) $organ $i. betegségét?", "${1600 + i}")
                3 -> card("What are the steps of test $i?", "1. Wait $i minutes\n2. Measure\n3. Write it down")
                4 -> card("Which nerve does what in case $i?", "I - smell $i\nII - sight\nVIII - hearing")
                5 -> card("The [...] number $i is large.", "The **${organ}ke** number $i is large.")
                6 -> card("Igaz, hogy a(z) $organ páros szerv ($i)?", if (i % 2 == 0) "Igen" else "Nem")
                7 -> card("Explain case $i", "It begins slowly,\nthen speeds up;\n\nand ends in stage $i.")
                8 -> card("Which formula has number $i?", "\$x^{$i}\$")
                9 -> card("Which vessel feeds region $i?", "Arteria ${organ}ica ${('a' + i % 26)}${('a' + i / 26)}lis")
                else -> card("", "Picture").copy(frontPicture = "p.png")
            }
        }
        val kinds = HashMap<String, Int>()
        for (types in listOf(QuizMode.types.toSet() - QuizMode.TrueFalse, QuizMode.types.toSet())) deck.forEachIndexed { i, card ->
            val q = maker.make(QuizMode.Mixed, types, card, deck.drop(i + 1), deck, 42)
            assertEquals("the same again", q, maker.make(QuizMode.Mixed, types, card, deck.drop(i + 1), deck, 42))
            kinds.merge(q::class.simpleName!!, 1, Int::plus)
            val shown = plain(seen(q))
            when (q) {
                is Question.Recall -> Unit
                is Question.Typed -> assertFalse(card.front, holds(shown, plain(q.answer)))
                is Question.Choice -> {
                    assertEquals(4, q.options.map { plain(it) }.toSet().size)
                    assertTrue(q.options.all { it.isNotBlank() })
                    assertFalse(card.front, q.options.any { holds(shown, plain(it)) })
                }
                is Question.TrueFalse -> {
                    assertEquals(q.answer, q.claim == q.right)
                    assertFalse(holds(shown, plain(q.right)))
                }
                is Question.Order -> {
                    assertEquals(stepsOf(card), q.answer)
                    assertEquals(q.answer.indices.toList(), q.shown.sorted())
                }
                is Question.Match -> {
                    assertTrue(q.left.size >= 3)
                    assertEquals(q.left.size, q.right.map { plain(it) }.toSet().size)
                    assertTrue((q.left + q.right).all { it.isNotBlank() })
                    for (right in q.right) if (q.cards.size > 1) assertFalse(holds(shown, plain(right)))
                }
            }
        }
        assertEquals("all kinds came up: $kinds", 6, kinds.size)
    }
}
