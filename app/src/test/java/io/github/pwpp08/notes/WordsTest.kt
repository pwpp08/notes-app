package io.github.pwpp08.notes

import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.inSentence
import io.github.pwpp08.notes.words.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WordsTest {
    @After fun backToEnglish() {
        Words.speech = Speech.English
    }

    /** Every text in the code, as it stands in words.tsv. `counted` puts together its own, which are found where it is called. */
    private val texts: Set<String> = File("src/main/java").walk().filter { it.extension == "kt" && it.name != "Words.kt" }.flatMap { file ->
        val code = file.readText()
        SAID.findAll(code).map { said -> LITERAL.findAll(said.groupValues[1]).joinToString("") { plain(it.groupValues[1]) } } +
            COUNTED.findAll(code).flatMap { listOf("1 ${it.groupValues[1]}", "{0} ${it.groupValues[1]}s") }
    }.filter { '$' !in it }.toSet()

    private fun plain(literal: String) = literal.replace(Regex("""\\u([0-9a-fA-F]{4})""")) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace("\\n", "\n").replace("\\\"", "\"").replace("\\$", "$").replace("\\'", "'").replace("\\\\", "\\")

    @Test fun everyTextIsSaidInEveryLanguage() {
        val rows = Words.rows()
        assertTrue("the code was read", texts.size > 1000)
        assertEquals("without a line in words.tsv", emptySet<String>(), texts - rows.map { it[0] }.toSet())
        assertEquals("no longer said anywhere", emptySet<String>(), rows.map { it[0] }.toSet() - texts)
        assertEquals("there twice", emptyList<String>(), rows.groupBy { it[0] }.filter { it.value.size > 1 }.keys.toList())
        for (row in rows) {
            assertEquals("languages of ${row[0]}", Speech.entries.size, row.size)
            for (said in row) {
                assertTrue("empty for ${row[0]}", said.isNotBlank())
                assertEquals("what goes into $said", holes(row[0]), holes(said))
                // Some are put together with others.
                assertEquals("the space before $said", row[0].startsWith(' '), said.startsWith(' '))
                assertEquals("the space after $said", row[0].endsWith(' '), said.endsWith(' '))
            }
        }
    }

    /** They are made once, and would keep the language of that moment. */
    @Test fun noConstantKeepsATranslation() {
        val kept = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            Regex("""enum class (\w+)[^{]*\{([^;}]*)""").findAll(file.readText()).filter { Regex("""\btr\(""") in it.groupValues[2] }.map { it.groupValues[1] }
        }.toList()
        assertEquals(emptyList<String>(), kept)
    }

    private fun holes(text: String) = Regex("""\{\d\}""").findAll(text).map { it.value }.sorted().toList()

    @Test fun saysItInTheChosenLanguage() {
        assertEquals("Version 7", tr("Version {0}", 7))
        assertEquals("Back", tr("Back#card"))
        Words.speech = Speech.Hungarian
        assertEquals("Jegyzetek", tr("Notes"))
        assertEquals("7. verzió", tr("Version {0}", 7))
        assertEquals("Hátlap", tr("Back#card"))
        assertEquals("Vissza", tr("Back"))
        assertEquals("a name with {1} stays as it is", "{1} törlése", tr("Delete {0}", "{1}"))
        assertEquals("füzetek", tr("Notebooks").inSentence())
        Words.speech = Speech.German
        assertEquals("Notizbücher", tr("Notebooks").inSentence())
        assertEquals("without a line it stays English", "Never written down", tr("Never written down"))
    }

    private companion object {
        const val TEXT = """"(?:[^"\\]|\\.)*""""
        val SAID = Regex("""\b(?:tr|english)\(\s*($TEXT(?:\s*\+\s*$TEXT)*)""")
        val LITERAL = Regex(""""((?:[^"\\]|\\.)*)"""")
        val COUNTED = Regex("""counted\([^"\n]*?"([a-z ]+)"\)""")
    }
}
