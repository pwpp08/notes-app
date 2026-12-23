package io.github.pwpp08.notes.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TutorServerTest {
    @get:Rule val files = TemporaryFolder()

    private fun read(vararg events: String) = pieces(events.asSequence().flatMap { sequenceOf("data: $it", "") }).toList()
    private fun words(text: String, more: String = "") = """{"candidates":[{"content":{"parts":[{"text":"$text"}]}$more}]}"""

    @Test fun wordsArriveInOrderWithoutThoughts() {
        val thought = """{"candidates":[{"content":{"parts":[{"thought":true,"text":"hm"},{"text":"A"}]}}]}"""
        assertEquals(listOf(Piece.Words("A"), Piece.Words("B")), read(thought, words("B", ""","finishReason":"STOP"""")))
    }

    @Test fun anAnswerThatEndsEarlySaysSo() {
        assertTrue(read(words("A")).last() is Piece.CutOff)
        assertTrue(read(words("A", ""","finishReason":"MAX_TOKENS"""")).last() is Piece.CutOff)
        assertThrows(TutorProblem::class.java) { read() }
        assertThrows(TutorProblem::class.java) { read("""{"promptFeedback":{"blockReason":"SAFETY"}}""") }
        assertThrows(TutorProblem::class.java) { read("""{"candidates":[{"finishReason":"SAFETY"}]}""") }
    }

    @Test fun sourcesComeWithGooglesSuggestions() {
        val found = ""","finishReason":"STOP","groundingMetadata":{"searchEntryPoint":{"renderedContent":"<div>"},"groundingChunks":[
            {"web":{"uri":"https://a.org","title":"A"}},{"web":{"uri":"http://b.org","title":"B"}},{"web":{"uri":"https://a.org/2","title":"A"}}]}"""
        assertEquals(Piece.Sources(listOf(Piece.Sources.Page("A", "https://a.org")), "<div>"), read(words("x", found))[1])
    }

    private fun zip(vararg parts: Pair<String, String>) = files.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, text) in parts) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
    }

    @Test fun wordAndPowerPointBecomeText() {
        val w = "xmlns:w='http://schemas.openxmlformats.org/wordprocessingml/2006/main'"
        assertEquals(
            "Ohm's law\nU = R I",
            officeText(zip("word/document.xml" to "<w:document $w><w:p><w:r><w:t>Ohm's </w:t></w:r><w:r><w:t>law</w:t></w:r></w:p><w:p/><w:p><w:r><w:t>U = R I</w:t></w:r></w:p></w:document>")),
        )
        fun slide(text: String) = "<a:sld xmlns:a='http://schemas.openxmlformats.org/drawingml/2006/main'><a:p><a:r><a:t>$text</a:t></a:r></a:p></a:sld>"
        assertEquals(
            "Slide 2\nTwo\n\nSlide 10\nTen",
            officeText(zip("ppt/slides/slide10.xml" to slide("Ten"), "ppt/slides/slide2.xml" to slide("Two"), "ppt/slides/_rels/slide2.xml.rels" to "<x/>")),
        )
    }

    @Test fun builtTutorsFollowTheReadyMadeOnes() {
        val row = TutorRow("t", "Sheldon", "S", createdAt = 1)
        val blocks = listOf(
            TutorBlock("1", "t", BlockKind.Personality, "Personality", "", 0, 1),
            TutorBlock("2", "t", BlockKind.Custom, "Steps", "Step by step", 1, 1),
        )
        val all = Teacher.all(listOf(row), blocks)
        assertEquals(all.size, all.map { it.id }.distinct().size)
        assertEquals(Teacher("t", "Sheldon", "S", "Step by step", blocks, readyMade = false), all.last())
    }
}
