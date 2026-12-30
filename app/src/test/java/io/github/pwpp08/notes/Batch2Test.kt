package io.github.pwpp08.notes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.ui.DropTarget
import io.github.pwpp08.notes.ui.Place
import io.github.pwpp08.notes.ui.TabList
import io.github.pwpp08.notes.ui.findDropTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Batch2Test {
    @Test fun tabListAllowsOnlyNotebookAndCanvasDocumentTabs() {
        assertFalse(TabList.isTabPlace(Place.HOME))
        assertFalse(TabList.isTabPlace(Place.SETTINGS))
        assertFalse(TabList.isTabPlace(Place.folder("f1")))
        assertFalse(TabList.isTabPlace(Place.space("s1")))
        assertTrue(TabList.isTabPlace(Place.doc("d1")))

        assertTrue(TabList.isTabDoc(Doc("n1", "s1", null, "Notes", DocType.Notebook, createdAt = 0)))
        assertTrue(TabList.isTabDoc(Doc("c1", "s1", null, "Board", DocType.Canvas, createdAt = 0)))
        assertFalse(TabList.isTabDoc(Doc("p1", "s1", null, "Book", DocType.Pdf, createdAt = 0)))

        var tabs = emptyList<String>()
        tabs = TabList.open(tabs, Place.HOME)
        tabs = TabList.open(tabs, Place.folder("f1"))
        tabs = TabList.open(tabs, Place.space("s1"))
        assertEquals(emptyList<String>(), tabs)

        tabs = TabList.open(tabs, Place.doc("d1"))
        tabs = TabList.open(tabs, Place.doc("d2"))
        tabs = TabList.open(tabs, Place.doc("d1"))
        assertEquals(listOf("doc:d1", "doc:d2"), tabs)
    }

    @Test fun tabListCloseSwitchesToNeighbourOrHome() {
        val tabs = listOf("doc:a", "doc:b", "doc:c")

        val (afterInactive, stay) = TabList.close(tabs, "doc:c", "doc:a")
        assertEquals(listOf("doc:a", "doc:b"), afterInactive)
        assertNull(stay)

        val (afterMiddle, prev) = TabList.close(tabs, "doc:b", "doc:b")
        assertEquals(listOf("doc:a", "doc:c"), afterMiddle)
        assertEquals("doc:a", prev)

        val (afterFirst, next) = TabList.close(listOf("doc:a", "doc:b"), "doc:a", "doc:a")
        assertEquals(listOf("doc:b"), afterFirst)
        assertEquals("doc:b", next)

        val (afterLast, home) = TabList.close(listOf("doc:a"), "doc:a", "doc:a")
        assertEquals(emptyList<String>(), afterLast)
        assertEquals(Place.HOME, home)
    }

    @Test fun tabListPrunesMissingAndNonDocumentEntries() {
        val kept = TabList.prune(listOf("doc:a", "doc:gone", "folder:f1", "space:s1")) { it != "doc:gone" }
        assertEquals(listOf("doc:a"), kept)
    }

    @Test fun findDropTargetRespectsParentAndBlockedFolders() {
        val doc = Doc("d1", "s1", "f1", "Notes", DocType.Notebook, createdAt = 0)
        val folder = Folder("f1", "s1", null, "Chem", FolderColor.Blue, createdAt = 0)
        val sameParent = DropTarget("folder:f1", Rect(0f, 0f, 100f, 100f), "s1", "f1", "Chem")
        val otherFolder = DropTarget("folder:f2", Rect(120f, 0f, 220f, 100f), "s1", "f2", "Bio")
        val childFolder = DropTarget("folder:f3", Rect(240f, 0f, 340f, 100f), "s1", "f3", "Organic")
        val targets = listOf(sameParent, otherFolder, childFolder)

        assertNull("outside bounds", findDropTarget(doc, Offset(500f, 50f), targets, emptySet()))
        assertNull("same parent", findDropTarget(doc, Offset(50f, 50f), targets, emptySet()))
        assertEquals(otherFolder, findDropTarget(doc, Offset(150f, 50f), targets, emptySet()))
        assertNull("blocked descendant", findDropTarget(folder, Offset(280f, 50f), targets, setOf("f1", "f3")))
        assertEquals(otherFolder, findDropTarget(folder, Offset(150f, 50f), targets, setOf("f1", "f3")))
    }
}
