package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.style.CoverArt
import io.github.pwpp08.notes.style.CoverColor
import io.github.pwpp08.notes.style.CoverDesign
import io.github.pwpp08.notes.style.CoverLayout
import io.github.pwpp08.notes.style.PageFlow
import io.github.pwpp08.notes.style.Print
import io.github.pwpp08.notes.style.Template
import io.github.pwpp08.notes.style.TitleBacking
import io.github.pwpp08.notes.style.TitlePlace
import io.github.pwpp08.notes.style.TitleSize
import io.github.pwpp08.notes.style.CoverLettering
import io.github.pwpp08.notes.style.prints
import io.github.pwpp08.notes.style.readable
import io.github.pwpp08.notes.ui.page.Leaf
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.SHEET_WIDTH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleTest {
    private fun pages(n: Int) = List(n) { Page("p$it", "d", it, 0) }

    @Test fun coversAreReadBackAsSaved() {
        val design = CoverDesign(CoverColor.Teal, CoverLayout.Split, CoverArt.Night, "Kémia; \"2\"", "🧪")
        assertEquals(design, CoverDesign.of(design.encode()))
        val lettered = design.copy(lettering = CoverLettering.Book, size = TitleSize.Large, place = TitlePlace.Bottom, backing = TitleBacking.Strip)
        assertEquals(lettered, CoverDesign.of(lettered.encode()))
        assertEquals(CoverDesign(title = ""), CoverDesign.of(CoverDesign(title = "").encode()))
        // Covers made before there were designs, and what cannot be read.
        assertEquals(CoverDesign(CoverColor.Rose), CoverDesign.of("rose"))
        assertEquals(CoverDesign(), CoverDesign.of("{nonsense"))
    }

    @Test fun titlesReadOnEveryColor() {
        fun light(c: Int): Double {
            fun channel(shift: Int): Double {
                val v = (c shr shift and 0xFF) / 255.0
                return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        for (color in CoverColor.entries) {
            val made = light(readable(color.strong))
            assertTrue("$color on white", 1.05 / (made + 0.05) >= 7)
            assertTrue("$color on its pale", (light(color.soft) + 0.05) / (made + 0.05) >= 4.5)
        }
    }

    @Test fun pagesLieSideBySide() {
        val down = Leaf.laidOut(pages(3))
        val across = Leaf.laidOut(pages(3), PageFlow.Across)
        val pairs = Leaf.laidOut(pages(3), PageFlow.Pairs)
        assertEquals(listOf(0f, 0f, 0f), down.map { it.left })
        assertEquals(listOf(0f, 0f, 0f), across.map { it.top })
        assertTrue(across[1].left > across[0].bounds.right)
        // The two of a spread are closer than two spreads.
        assertTrue(pairs[1].left - pairs[0].bounds.right < pairs[2].left - pairs[1].bounds.right)
    }

    @Test fun thingsKeepTheirPlaceOnTheirPageHoweverItLies() {
        val item = PlacedItem("i", "p2", 1, ItemKind.Image, 100f, 200f, 50f, 50f, createdAt = 0)
        val editor = PageEditor(pages(4), emptyList(), listOf(item), 0) {}
        assertEquals("p2", editor.leafNear(0f, editor.leaves[2].top + 10).page.id)
        editor.arrange(PageFlow.Pairs)
        val leaf = editor.leaf("p2")!!
        assertEquals(leaf.left + 100f, editor.boundsOf(item).left, 0.01f)
        assertEquals("p2", editor.leafNear(leaf.left + 10, 500f).page.id)
        assertEquals("p3", editor.leafNear(leaf.bounds.right + SHEET_WIDTH / 2, 0f).page.id)
    }

    @Test fun paperChangesWithItsTemplate() {
        val editor = PageEditor(pages(2), emptyList(), emptyList(), 0) {}
        editor.setPaper(Template.Cornell.base, Template.Cornell)
        editor.addPage()
        assertEquals(listOf("cornell", "cornell", "cornell"), editor.leaves.map { it.page.template })
        editor.setPaper(Paper.Dots)
        assertNull(editor.leaves[0].page.template)
    }

    @Test fun templatesStayOnTheirPage() {
        for (template in Template.entries) for ((w, h) in listOf(SHEET_WIDTH to SHEET_HEIGHT, SHEET_HEIGHT to SHEET_WIDTH)) {
            val printed = prints(template, w, h)
            assertTrue(template.name, printed.isNotEmpty())
            for (p in printed) {
                val (xs, ys) = when (p) {
                    is Print.Line -> listOf(p.x0, p.x1) to listOf(p.y0, p.y1)
                    is Print.Shade -> listOf(p.left, p.right) to listOf(p.top, p.bottom)
                    is Print.Words -> listOf(p.x) to listOf(p.y)
                }
                assertTrue("$template $w: $xs $ys", xs.all { it in 0f..w } && ys.all { it in 0f..h })
            }
        }
    }
}
