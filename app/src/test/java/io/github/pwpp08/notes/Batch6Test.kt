package io.github.pwpp08.notes

import io.github.pwpp08.notes.ai.VisualKind
import io.github.pwpp08.notes.ai.VisualStyle
import io.github.pwpp08.notes.ai.anatomyPrompt
import io.github.pwpp08.notes.ai.extractCodeBlock
import io.github.pwpp08.notes.ai.infographicPrompt
import io.github.pwpp08.notes.ai.wrapSvgHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch6Test {
    @Test
    fun extractCodeBlockStripsSvgFence() {
        val raw = """
            Sure, here is your diagram:
            ```svg
            <svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="40" /></svg>
            ```
        """.trimIndent()
        assertEquals(
            "<svg viewBox=\"0 0 100 100\"><circle cx=\"50\" cy=\"50\" r=\"40\" /></svg>",
            extractCodeBlock(raw, VisualKind.Infographic),
        )
    }

    @Test
    fun extractCodeBlockFindsRawSvg() {
        val raw = "Output:\n<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"></svg>\nDone."
        assertEquals(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"></svg>",
            extractCodeBlock(raw, VisualKind.Infographic),
        )
    }

    @Test
    fun extractCodeBlockStripsHtmlFence() {
        val raw = """
            ```html
            <!doctype html>
            <html><body><svg viewBox="0 0 20 20"></svg></body></html>
            ```
        """.trimIndent()
        val extracted = extractCodeBlock(raw, VisualKind.Diagram2D)
        assertTrue(extracted.startsWith("<!doctype html>"))
        assertTrue(extracted.endsWith("</html>"))
    }

    @Test
    fun extractCodeBlockWrapsSvgFallbackForDiagramMode() {
        val raw = "<svg viewBox=\"0 0 20 20\"><rect width=\"10\" height=\"10\"/></svg>"
        val extracted = extractCodeBlock(raw, VisualKind.Diagram2D)
        assertTrue(extracted.contains("<!doctype html>"))
        assertTrue(extracted.contains(raw))
    }

    @Test
    fun infographicPromptIncludesStyleAndPalette() {
        val prompt = infographicPrompt(VisualStyle.Biology, accentHex = "#1E7F4F", paperHex = "#FAF3E0", inkHex = "#111111")
        assertTrue(prompt.contains(VisualStyle.Biology.promptHint))
        assertTrue(prompt.contains("#1E7F4F"))
        assertTrue(prompt.contains("#FAF3E0"))
        assertTrue(prompt.contains("#111111"))
        assertTrue(prompt.contains("<svg>"))
    }

    @Test
    fun anatomyPromptDistinguishes2dAnd3d() {
        val p2d = anatomyPrompt(VisualStyle.Physics, mode3d = false)
        assertTrue(p2d.contains(VisualStyle.Physics.promptHint))
        assertTrue(p2d.contains("cutaway"))
        assertFalse(p2d.contains("OrbitControls"))

        val p3d = anatomyPrompt(VisualStyle.Technical, mode3d = true)
        assertTrue(p3d.contains(VisualStyle.Technical.promptHint))
        assertTrue(p3d.contains("Three.js"))
        assertTrue(p3d.contains("OrbitControls"))
    }

    @Test
    fun visualStyleOfFallsBackToMinimal() {
        assertEquals(VisualStyle.Chemistry, VisualStyle.of("Chemistry"))
        assertEquals(VisualStyle.Minimal, VisualStyle.of("UnknownStyle"))
        assertEquals(VisualStyle.Minimal, VisualStyle.of(null))
    }

    @Test
    fun wrapSvgHtmlEmbedsSvgAndColors() {
        val svg = "<svg viewBox=\"0 0 50 50\"></svg>"
        val html = wrapSvgHtml(svg, backgroundHex = "#FAFAFA", inkHex = "#222222")
        assertTrue(html.contains(svg))
        assertTrue(html.contains("#FAFAFA"))
        assertTrue(html.contains("#222222"))
        assertTrue(html.contains("viewport"))
    }
}
