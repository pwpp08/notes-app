package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.GlyphStroke
import io.github.pwpp08.notes.reading.HandGlyph
import io.github.pwpp08.notes.reading.PersonalTypeface
import io.github.pwpp08.notes.reading.TypefaceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Batch4Test {
    private fun lineStroke(x1: Float, y1: Float, x2: Float, y2: Float) =
        GlyphStroke(listOf(x1 to y1, x2 to y2))

    @Test fun personalTypefaceJsonRoundTripPreservesSyllablesAndStrokes() {
        val original = PersonalTypeface(
            mapOf(
                "a" to HandGlyph("a", listOf(lineStroke(0.2f, 0.5f, 0.6f, 0.75f)), 0.54f),
                "sz" to HandGlyph("sz", listOf(lineStroke(0.1f, 0.45f, 0.8f, 0.75f), lineStroke(0.1f, 0.75f, 0.8f, 0.45f)), 0.84f),
            ),
        )
        val parsed = PersonalTypeface.fromJson(original.toJson())
        assertEquals(original, parsed)
        assertEquals(2, parsed.maxKeyLength)
    }

    @Test fun renderPrefersLongestSyllableMatchAndHandlesSpacesAndCaseFallback() {
        val typeface = PersonalTypeface(
            mapOf(
                "s" to HandGlyph("s", listOf(lineStroke(0.1f, 0.5f, 0.3f, 0.7f)), 0.4f),
                "z" to HandGlyph("z", listOf(lineStroke(0.1f, 0.5f, 0.3f, 0.7f)), 0.4f),
                "sz" to HandGlyph("sz", listOf(lineStroke(0.1f, 0.45f, 0.8f, 0.75f), lineStroke(0.8f, 0.45f, 0.1f, 0.75f)), 0.9f),
                "i" to HandGlyph("i", listOf(lineStroke(0.2f, 0.45f, 0.2f, 0.75f)), 0.32f),
            ),
        )
        // "sz" has 2 strokes while "s"+"z" also has 2; verify "sz" starts at startX=10 and next glyph "i" starts at 10 + 0.9*100 = 100.
        val rendered = typeface.render("Sz i", startX = 10f, baselineY = 100f, size = 100f)
        assertEquals(3, rendered.size) // 2 strokes for "sz" + 1 stroke for "i"
        val iStart = rendered[2].first().first
        assertEquals(10f + 0.9f * 100f + 0.42f * 100f, iStart, 0.01f)
    }

    @Test fun typefaceStoreSavesReloadsDeletesAndClears() {
        val tmp = File.createTempFile("typeface-test", ".json").apply { delete() }
        try {
            val store = TypefaceStore(tmp)
            store.saveGlyph("ch", listOf(lineStroke(0.1f, 0.3f, 0.7f, 0.75f)))
            assertTrue("ch" in store.typeface.value.glyphs)

            val reloaded = TypefaceStore(tmp)
            assertTrue("ch" in reloaded.typeface.value.glyphs)
            assertEquals(1, reloaded.typeface.value.glyphs.size)

            reloaded.deleteGlyph("ch")
            assertFalse("ch" in reloaded.typeface.value.glyphs)

            reloaded.saveGlyph("a", listOf(lineStroke(0.2f, 0.5f, 0.5f, 0.75f)))
            reloaded.clearAll()
            assertTrue(reloaded.typeface.value.glyphs.isEmpty())
        } finally {
            tmp.delete()
        }
    }
}
