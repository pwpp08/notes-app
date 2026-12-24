package io.github.pwpp08.notes.sync

import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.Space
import org.junit.Assert.assertEquals
import org.junit.Test

class RepairTest {
    private fun space(id: String, at: Long = 1, trashed: Long? = null) = Space(id, id, createdAt = at, trashedAt = trashed)
    private fun folder(id: String, parent: String?, space: String = "s") = Folder(id, space, parent, id, FolderColor.Blue, createdAt = 1)
    private fun doc(id: String, folder: String?, space: String = "s") = Doc(id, space, folder, id, DocType.Canvas, createdAt = 1)

    private fun fixed(rows: Rows, vararg gone: String): Library {
        val change = repaired(rows, gone.toSet(), 9) { space("new") }
        return Library(
            Rows(
                rows.spaces.filter { old -> change.spaces.none { it.id == old.id } } + change.spaces,
                rows.folders.filter { old -> change.folders.none { it.id == old.id } } + change.folders,
                rows.docs.filter { old -> change.docs.none { it.id == old.id } } + change.docs,
            ),
        )
    }

    @Test fun nothingWrongChangesNothing() {
        val rows = Rows(listOf(space("s")), listOf(folder("a", null), folder("b", "a")), listOf(doc("d", "b")))
        assertEquals(Rows(), repaired(rows, emptySet(), 9) { error("not needed") })
    }

    @Test fun foldersMovedIntoEachOtherComeApart() {
        val l = fixed(Rows(listOf(space("s")), listOf(folder("a", "b"), folder("b", "a"), folder("c", "b")), listOf(doc("d", "c"))))
        assertEquals("s / a / b / c", l.where(l.docs.single()))
    }

    @Test fun aNoteInADeletedFolderMovesUp() {
        val l = fixed(Rows(listOf(space("s")), docs = listOf(doc("d", "x"))), "x")
        assertEquals("s", l.where(l.docs.single()))
    }

    @Test fun aFolderStillOnItsWayIsWaitedFor() {
        assertEquals(Rows(), repaired(Rows(listOf(space("s")), docs = listOf(doc("d", "x"))), emptySet(), 9) { error("") })
    }

    @Test fun aNoteFollowsItsFolderToAnotherSpace() {
        val l = fixed(Rows(listOf(space("s"), space("t")), listOf(folder("a", null, "t"), folder("b", "a")), listOf(doc("d", "b"))))
        assertEquals(listOf("d"), l.docsIn("t", "b").map { it.id })
    }

    @Test fun aNoteInADeletedSpaceGoesToTheFirst() {
        val l = fixed(Rows(listOf(space("t", 2), space("u", 1)), docs = listOf(doc("d", null))), "s")
        assertEquals("u", l.docs.single().spaceId)
    }

    @Test fun thereIsAlwaysASpace() {
        assertEquals(listOf("new"), fixed(Rows()).spaces.map { it.id })
        assertEquals(listOf("t"), fixed(Rows(listOf(space("s", trashed = 3), space("t", trashed = 4)))).spaces.map { it.id })
    }
}
