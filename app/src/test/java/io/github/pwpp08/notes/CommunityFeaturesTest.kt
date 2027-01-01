package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Extra
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.pdf.formatNoteText
import io.github.pwpp08.notes.settings.FolderSort
import io.github.pwpp08.notes.settings.SavedPenPreset
import io.github.pwpp08.notes.settings.TwoFingerTap
import io.github.pwpp08.notes.ui.page.DocLayer
import io.github.pwpp08.notes.ui.page.LayerData
import io.github.pwpp08.notes.ui.page.penStops
import io.github.pwpp08.notes.ui.widgets.ReferenceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityFeaturesTest {
    @Test
    fun savedPenPresetRoundTrip() {
        val original = listOf(
            SavedPenPreset("Red 0.5mm dashed", 0xFFFF383C.toInt(), 2.0f, "dashed"),
            SavedPenPreset("Fine ink", 0, 0.6f, null),
        )
        val decoded = SavedPenPreset.decodeList(SavedPenPreset.encodeList(original))
        assertEquals(original, decoded)
    }

    @Test
    fun minimumPenThicknessIsThinner() {
        assertTrue(penStops.range.start < 0.2f)
    }

    @Test
    fun folderSortAndTwoFingerTapDefaults() {
        assertEquals(FolderSort.EditedDesc, FolderSort.of(null))
        assertEquals(FolderSort.NameAsc, FolderSort.of("NameAsc"))
        assertEquals(TwoFingerTap.LastTool, TwoFingerTap.of("LastTool"))
        assertNull(TwoFingerTap.of("unknown"))
    }

    @Test
    fun stickyLinksRoundTrip() {
        val sticky = Sticky(NoteColor.Blue, folded = false, linksTo = listOf("n2", "n3"))
        val parsed = Extra.of(sticky.json()) as Sticky
        assertEquals(listOf("n2", "n3"), parsed.linksTo)
        assertEquals(NoteColor.Blue, parsed.color)
    }

    @Test
    fun tapeRecallMaskCardIdRoundTrip() {
        val tape = Tape(NoteColor.Pink, cardId = "card-42")
        val parsed = Extra.of(tape.json()) as Tape
        assertEquals("card-42", parsed.cardId)
        val plain = Extra.of(Tape(NoteColor.Yellow).json()) as Tape
        assertNull(plain.cardId)
    }

    @Test
    fun layerDataRoundTripDropsBaseAssignments() {
        val data = LayerData(
            layers = listOf(DocLayer(DocLayer.BASE_ID, "Base"), DocLayer("l2", "Annotations", visible = false, locked = true)),
            activeLayerId = "l2",
            strokeLayers = mapOf("s1" to "l2", "sBase" to DocLayer.BASE_ID),
            itemLayers = mapOf("i1" to "l2"),
        )
        val decoded = LayerData.decode(data.encode())
        assertEquals(2, decoded.layers.size)
        assertEquals("l2", decoded.activeLayerId)
        assertEquals(mapOf("s1" to "l2"), decoded.strokeLayers)
        assertEquals(mapOf("i1" to "l2"), decoded.itemLayers)
        assertEquals(false, decoded.layers[1].visible)
        assertEquals(true, decoded.layers[1].locked)
    }

    @Test
    fun formatNoteTextProducesPlainAndMarkdown() {
        val pages = listOf(Page("p1", "d1", 0, 0L))
        val items = listOf(
            PlacedItem("i1", "p1", 0L, ItemKind.Image, 0f, 0f, 100f, 40f, createdAt = 0L, data = Words("Hello world").json()),
        )
        val txt = formatNoteText("Cardiology", paged = true, pages, items, emptyList(), markdown = false)
        assertTrue(txt.startsWith("Cardiology"))
        assertTrue(txt.contains("Hello world"))

        val md = formatNoteText("Cardiology", paged = true, pages, items, emptyList(), markdown = true)
        assertTrue(md.startsWith("# Cardiology"))
        assertTrue(md.contains("Hello world"))
    }

    @Test
    fun referenceSourceUrlsEncodeQuery() {
        val url = ReferenceSource.PubMed.searchUrl("atrial fibrillation")
        assertTrue(url.startsWith("https://pubmed.ncbi.nlm.nih.gov/"))
        assertTrue(url.contains("atrial"))
    }

    @Test
    fun extractSharedUrlParsesLinkAndTitle() {
        val parsed = extractSharedUrl("Read this: https://www.who.int/news-room.", "WHO update")
        assertEquals("https://www.who.int/news-room", parsed?.first)
        assertEquals("WHO update", parsed?.second)
        assertNull(extractSharedUrl("plain text with no link"))
    }
}
