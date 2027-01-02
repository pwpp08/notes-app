package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.Clump
import io.github.pwpp08.notes.reading.InkSpellcheck
import io.github.pwpp08.notes.reading.ReadLine
import io.github.pwpp08.notes.reading.stillThere
import io.github.pwpp08.notes.ui.page.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class SpellingTest {
    @Before fun load() = InkSpellcheck.load { File("src/main/assets/$it").inputStream() }

    private fun wrong(words: String, language: String) =
        words.split(' ').filter { InkSpellcheck.suggest(it, language = language).isNotEmpty() }

    @Test fun inflectedHungarianWordsAreNotUnderlined() {
        val words = "maradt maradtam maradék maradékot almákat könyveiben iskolában házunkban kiszámoljuk megoldása " +
            "egyenletnek gyökei valós különböző feladatban számítsuk ennyi darab tegnap vásároltunk háromszög " +
            "területe hosszabb legnagyobb osztható törtrészét sebessége másodpercenként Budapesten"
        assertEquals(emptyList<String>(), wrong(words, "hu"))
    }

    @Test fun ordinaryEnglishWordsAreNotUnderlined() {
        val words = "remaining solved equations photosynthesis mitochondria studied children's worked happiest " +
            "unhelpful rewriting quickly London"
        assertEquals(emptyList<String>(), wrong(words, "en"))
    }

    @Test fun slipsAreStillUnderlined() {
        assertTrue("maradt" in InkSpellcheck.suggest("maradtt", language = "hu"))
        assertTrue("könyv" in InkSpellcheck.suggest("konyv", language = "hu"))
        assertTrue("because" in InkSpellcheck.suggest("becuase", language = "en"))
    }

    @Test fun numbersAreNotMistakes() {
        assertTrue(InkSpellcheck.suggest("2026").isEmpty())
        assertTrue(InkSpellcheck.suggest("26maradd", language = "hu").isEmpty())
        val clumps = listOf(Clump(Bounds(0f, 0f, 60f, 30f), listOf("a", "b")))
        val read = ReadLine(listOf("zozg", "2026"), clumps)
        assertTrue(InkSpellcheck.mayBeNumber(read.words.single(), read))
        val word = ReadLine(listOf("zozg", "zozo"), clumps)
        assertFalse(InkSpellcheck.mayBeNumber(word.words.single(), word))
    }

    @Test fun erasedOrMovedInkLosesItsLine() {
        val word = Bounds(0f, 0f, 100f, 30f)
        val left = Bounds(-4f, -4f, 52f, 34f)
        val right = Bounds(48f, -4f, 104f, 34f)
        assertTrue(stillThere(word, listOf(left, right)))
        assertFalse("one stroke erased", stillThere(word, listOf(left, null)))
        assertFalse("moved", stillThere(word, listOf(Bounds(-4f, 196f, 52f, 234f), Bounds(48f, 196f, 104f, 234f))))
    }
}
