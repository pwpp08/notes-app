package io.github.pwpp08.notes.cards

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

class AnkiTest {
    @get:Rule val files = TemporaryFolder()
    private val driver = BundledSQLiteDriver()

    /** Both files were saved by Anki 26.11 itself, one in today's layout and one for older versions. */
    private fun fixture(name: String) = files.newFile(name).apply {
        writeBytes(AnkiTest::class.java.getResource("/cards/$name")!!.readBytes())
    }

    private fun reads(name: String) = AnkiFile.open(fixture(name), files.root).use { anki ->
        val cards = anki.cards(driver)
        assertEquals(7, cards.size)
        fun card(front: String) = cards.single { it.front.text == front }

        val glia = card("What do **glial cells** do?")
        assertEquals("They support neurons.\nThey outnumber them.", glia.back.text)
        assertEquals("Medicine", glia.deck)

        val heart = card("heart")
        assertEquals("szív", heart.back.text)
        assertEquals("Medicine::Anatomy", heart.deck)
        assertEquals(listOf("heart 1.png"), heart.front.pictures)
        assertNotNull(anki.media("heart 1.png"))
        assertNull(anki.media("missing.png"))
        assertEquals("heart", card("szív").back.text)

        assertEquals("The **femur** is longer than the humerus.", card("The [bone] is longer than the humerus.").back.text)
        assertEquals("The femur is longer than the **humerus**.", card("The femur is longer than the [...].").back.text)
        assertEquals("\$\$\\frac{x^3}{3} + C\$\$", card("Area under \$x^2\$?").back.text)

        val paused = card("paused")
        assertTrue(paused.paused)
        assertEquals("yes", paused.back.text)
        assertEquals(1, paused.back.sounds)
        assertEquals(listOf(Grade.Again, Grade.Good, Grade.Good, Grade.Easy), cards.flatMap { it.reviews }.map { it.grade }.sorted())
    }

    @Test fun readsTodaysAnkiFiles() = reads("modern.apkg")

    @Test fun readsOlderAnkiFiles() = reads("legacy.apkg")

    @Test fun turnsDownOtherFiles() {
        val text = files.newFile("notes.txt").apply { writeText("hello") }
        assertThrows(AnkiProblem::class.java) { AnkiFile.open(text, files.root) }
        val zip = files.newFile("other.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(java.util.zip.ZipEntry("readme"))
            it.closeEntry()
        }
        assertThrows(AnkiProblem::class.java) { AnkiFile.open(zip, files.root) }
        val damaged = files.newFile("damaged.apkg")
        java.util.zip.ZipOutputStream(damaged.outputStream()).use {
            it.putNextEntry(java.util.zip.ZipEntry("collection.anki21b"))
            it.closeEntry()
            it.putNextEntry(java.util.zip.ZipEntry("media"))
            // Field 1 (length-delimited) containing an inner entry with no field 1 name.
            it.write(com.github.luben.zstd.Zstd.compress(byteArrayOf(0x0A, 0x02, 0x10, 0x01)))
            it.closeEntry()
        }
        assertThrows(AnkiProblem::class.java) { AnkiFile.open(damaged, files.root) }
    }

    @Test fun whatIsExportedReadsBackTheSame() {
        val now = Instant.parse("2026-12-23T18:00:00Z").toEpochMilli()
        val day = 86_400_000L
        val pictures = files.newFolder("pictures")
        File(pictures, "p.png").writeBytes(byteArrayOf(1, 2, 3))
        val cards = listOf(
            Card("one", "d", "Is 2 < 3 & **true**?", "*Yes*,\n\$a_1 < b\$", createdAt = 1),
            Card("two", "d", "", "A picture", frontPicture = "p.png", createdAt = 2),
            Card("three", "d", "New", "card", paused = true, createdAt = 3),
        )
        val reviews = listOf(
            Review("a", "one", Grade.Good, now - 9 * day), Review("b", "one", Grade.Good, now - 9 * day + 600_000),
            Review("c", "one", Grade.Hard, now - 6 * day), Review("d", "two", Grade.Again, now - 60_000),
            Review("e", "one", Grade.Good, now - 60_000),
        )
        val days = StudyDays(ZoneOffset.UTC)
        val deck = Deck("d", "Medicine / Heart", createdAt = 0)
        val file = File(files.root, "ours.apkg")
        AnkiFile.write(file, files.root, driver, Study.of(listOf(deck), cards, reviews, days), deck, pictures, days, now)

        AnkiFile.open(file, files.root).use { anki ->
            val read = anki.cards(driver).associateBy { it.guid }
            assertEquals(cards.map { it.id }.toSet(), read.keys)
            for (c in cards) {
                val r = read.getValue(c.id)
                assertEquals(c.front, r.front.text)
                assertEquals(c.back, r.back.text)
                assertEquals(listOfNotNull(c.frontPicture), r.front.pictures)
                assertEquals(c.paused, r.paused)
                assertEquals("Medicine::Heart", r.deck)
                assertEquals(reviews.filter { it.cardId == c.id }.map { it.grade }, r.reviews.map { it.grade })
            }
            assertArrayEquals(byteArrayOf(1, 2, 3), anki.media("p.png"))
        }
    }

    private fun sides(front: String, back: String, vararg fields: Pair<String, String>, ord: Int = 0, cloze: Boolean = false) =
        AnkiText.sides(front, back, fields.toMap(), ord, cloze)

    @Test fun templatesAreFollowed() {
        val (front, back) = sides("{{Q}}{{#Hint}} ({{Hint}}){{/Hint}}{{^Hint}} no hint{{/Hint}}", "{{FrontSide}}<hr id=answer>{{A}}", "Q" to "Why?", "Hint" to "", "A" to "So.")!!
        assertEquals("Why? no hint", front.text)
        assertEquals("So.", back.text)
        // The answer to type and the hint to tap stay hidden on the front.
        val typed = sides("{{Q}} {{type:A}} {{hint:A}}", "{{FrontSide}} {{type:A}}", "Q" to "2+2", "A" to "4")!!
        assertEquals("2+2" to "4", typed.first.text to typed.second.text)
        assertNull(sides("{{#Extra}}{{Extra}}{{/Extra}}", "x", "Extra" to "<br>"))
        val nested = sides("{{cloze:T}}", "{{cloze:T}}", "T" to "{{c1::a {{c2::b}}}} c", ord = 1, cloze = true)!!
        assertEquals("a [...] c" to "a **b** c", nested.first.text to nested.second.text)
    }

    @Test fun htmlBecomesPlain() {
        fun plain(html: String) = AnkiText.plain(html).text
        assertEquals("- one\n- two", plain("<ul><li>one</li><li>two</li></ul>"))
        assertEquals("a\nb", plain("<div>a</div><div>b</div>"))
        assertEquals("x", plain("<style>.card{a:b}</style><span style=\"color: red\">x</span>"))
        assertEquals("a < b & c → d", plain("a &lt; b &amp; c &rarr; d"))
        assertEquals("**bold** and *slanted*", plain("<b>bold </b>and <em>slanted</em>"))
        assertEquals(listOf("a b.png", "c.jpg"), AnkiText.plain("<img class=x src='a b.png'><img src=c.jpg>").pictures)
    }
}
