package io.github.pwpp08.notes

import io.github.pwpp08.notes.words.byName
import io.github.pwpp08.notes.words.composed
import io.github.pwpp08.notes.words.textOf
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset
import java.util.Locale

class NamesTest {
    @Test fun accentedNamesStandAmongTheirLetters() {
        val names = listOf("Zene", "Ének", "Állattan", "biológia", "Élettan", "Dráma")
        val sorted = listOf("Állattan", "biológia", "Dráma", "Élettan", "Ének", "Zene")
        for (tag in listOf("hu", "en")) assertEquals(sorted, names.sortedWith(byName(Locale.forLanguageTag(tag))))
    }

    @Test fun anAccentThatCameApartIsPutBack() {
        assertEquals("Jegyzet űő é", composed("Jegyzet u\u030Bo\u030B e\u0301"))
    }

    @Test fun textInUtf8AndUtf16IsReadAsItIs() {
        val text = "árvíztűrő;tükörfúrógép"
        assertEquals(text, textOf(text.toByteArray(), listOf("hu")))
        assertEquals(text, textOf(text.toByteArray(Charsets.UTF_16), listOf("en")))
    }

    @Test fun aTableFromHungarianExcelKeepsItsAccents() {
        val text = "árvíztűrő;ŐZ"
        assertEquals(text, textOf(text.toByteArray(Charset.forName("windows-1250")), listOf("en", "hu")))
    }

    @Test fun anOldFileElsewhereIsReadAsWestern() {
        val text = "façade;señor"
        assertEquals(text, textOf(text.toByteArray(Charset.forName("windows-1252")), listOf("en")))
    }
}
