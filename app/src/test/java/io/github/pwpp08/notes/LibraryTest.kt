package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Attachment
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.ui.ago
import io.github.pwpp08.notes.ui.greeting
import io.github.pwpp08.notes.ui.page.tinted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** home / outer / inner / note, and an empty space called other. */
class LibraryTest {
    private val home = Space("home", "Home", createdAt = 1)
    private val other = Space("other", "Other", createdAt = 2)
    private val outer = Folder("outer", "home", null, "Outer", FolderColor.Blue, createdAt = 1)
    private val inner = Folder("inner", "home", "outer", "Inner", FolderColor.Green, createdAt = 2)
    private val note = Doc("note", "home", "inner", "Vektorgeometria jegyzet", DocType.Notebook, createdAt = 1)
    private val library = Library(Rows(listOf(home, other), listOf(outer, inner), listOf(note)))

    private fun Library.with(changed: Rows): Library {
        fun <T : Item> merge(old: List<T>, new: List<T>) = old.filter { o -> new.none { it.id == o.id } } + new
        return Library(
            Rows(merge(rows.spaces, changed.spaces), merge(rows.folders, changed.folders), merge(rows.docs, changed.docs)),
        )
    }

    private fun Library.without(gone: Rows) =
        Library(Rows(rows.spaces - gone.spaces.toSet(), rows.folders - gone.folders.toSet(), rows.docs - gone.docs.toSet()))

    @Test fun trashingAFolderHidesWhatIsInsideAndRestoringBringsItBack() {
        val trashed = library.with(library.trashed(outer, 9))
        assertEquals(emptyList<Folder>(), trashed.folders)
        assertEquals(emptyList<Doc>(), trashed.docs)
        assertEquals(listOf("outer"), trashed.trash.map { it.id })

        val back = trashed.with(trashed.restored(trashed.trash.single(), 10))
        assertEquals("Home / Outer / Inner", back.where(back.doc("note")!!))
    }

    @Test fun restoringWhenItsPlaceIsGoneUsesTheNearestOneLeft() {
        val noteThenFolder = library.with(library.trashed(note, 8)).let { it.with(it.trashed(outer, 9)) }
        val back = noteThenFolder.with(noteThenFolder.restored(noteThenFolder.trash.first { it.id == "note" }, 10))
        assertNull(back.doc("note")!!.folderId)
        assertEquals("home", back.doc("note")!!.spaceId)

        val noteThenSpace = library.with(library.trashed(note, 8)).let { it.with(it.trashed(home, 9)) }
        val moved = noteThenSpace.with(noteThenSpace.restored(noteThenSpace.trash.first { it.id == "note" }, 10))
        assertEquals("other", moved.doc("note")!!.spaceId)

        // A document hidden only because its folder is trashed can still be rescued on its own.
        val folderOnly = library.with(library.trashed(outer, 9))
        val rescued = folderOnly.with(folderOnly.restored(folderOnly.rows.docs.single { it.id == "note" }, 10))
        assertEquals("home", rescued.doc("note")!!.spaceId)
        assertNull(rescued.doc("note")!!.folderId)

        // Even if every space is trashed temporarily, restoring does not crash.
        val noLiveSpaces = noteThenSpace.with(noteThenSpace.trashed(other, 10))
        assertEquals("home", noLiveSpaces.restored(noLiveSpaces.rows.docs.single { it.id == "note" }, 11).docs.single().spaceId)
    }

    @Test fun attachedPdfsAreInOrderAndOnlyOnesThatCanBeOpened() {
        fun pdf(id: String, trashedAt: Long? = null) = Doc(id, "home", null, id, DocType.Pdf, createdAt = 1, trashedAt = trashedAt)
        fun at(id: String, pdf: String, time: Long, doc: String = "note") = Attachment(id, doc, pdf, time)
        val book = pdf("book")
        val sheet = pdf("sheet")
        val library = Library(
            Rows(listOf(home), listOf(outer, inner), listOf(note, book, sheet, pdf("old", trashedAt = 5))),
            // The book twice, as from two tablets, and one that has not arrived yet.
            attachments = listOf(at("1", "sheet", 3), at("2", "book", 2), at("3", "book", 4), at("4", "old", 1), at("5", "missing", 1)),
        )
        assertEquals(listOf(book, sheet), library.attached(note))
        assertEquals(emptyList<Doc>(), library.attached(book))
        assertEquals(note, library.homeOf(note, null))
        assertEquals(note, library.homeOf(book, note))
        assertNull("opened from the library", library.homeOf(book, null))
        assertNull("opened from a document that it is not attached to", library.homeOf(book, sheet))
    }

    @Test fun movingAFolderToAnotherSpaceTakesEverythingAlong() {
        val moved = library.with(library.moved(outer, "other", null, 9))
        assertEquals("Other / Outer / Inner", moved.where(moved.doc("note")!!))
        assertEquals(emptyList<Folder>(), moved.foldersIn("home", null))
    }

    @Test fun aFolderCannotMoveIntoItself() {
        assertEquals(setOf("outer", "inner"), library.blockedFor(outer))
        assertThrows(IllegalArgumentException::class.java) { library.moved(outer, "home", "inner", 9) }
    }

    @Test fun deletingForGoodSparesWhatWasTrashedOnItsOwn() {
        val both = library.with(library.trashed(note, 8)).let { it.with(it.trashed(outer, 9)) }
        val gone = both.deleted(both.trash.first { it.id == "outer" })
        assertEquals(setOf("outer", "inner"), gone.folders.map { it.id }.toSet())
        assertEquals(emptyList<Doc>(), gone.docs)

        val after = both.without(gone)
        assertEquals("Home", after.with(after.restored(after.trash.single(), 10)).let { it.where(it.doc("note")!!) })
    }

    @Test fun deletingASpaceTakesEverythingInIt() {
        val gone = library.deleted(home)
        assertEquals(listOf(1, 2, 1), listOf(gone.spaces.size, gone.folders.size, gone.docs.size))
    }

    @Test fun searchIgnoresAccentsCapitalsAndWordOrder() {
        val named = library.with(library.renamed(note, "Őszi Félév – Matek", 9))
        for (typed in listOf("oszi", "FÉLÉV", "matek felev", " ősz ")) {
            assertEquals(typed, listOf("note"), named.search(typed).map { it.id })
        }
        assertEquals(emptyList<Item>(), named.search("  "))
        assertEquals(emptyList<Item>(), named.search("oszi fizika"))
    }

    @Test fun words() {
        assertEquals("Good morning, Jo", greeting(8, "Jo Smith"))
        assertEquals("Good evening", greeting(23, " "))
        assertEquals("just now", ago(30_000))
        assertEquals("3h ago", ago(3 * 3_600_000L))
        val untitled = library.with(library.renamed(note, "Untitled Canvas", 9))
        assertEquals("Untitled Canvas (2)", untitled.untitled(DocType.Canvas))
    }

    @Test fun starredDocumentsExcludeTrashedAndSortByRecency() {
        val older = Doc("a", "home", null, "Older", DocType.Notebook, createdAt = 1, editedAt = 10, starred = true, cover = "blue")
        val newer = Doc("b", "home", "inner", "Newer", DocType.Notebook, createdAt = 2, editedAt = 20, starred = true, cover = "green")
        val plain = Doc("c", "home", null, "Plain", DocType.Canvas, createdAt = 3, editedAt = 30, starred = false)
        val trashed = Doc("d", "home", null, "Gone", DocType.Notebook, createdAt = 4, editedAt = 40, trashedAt = 50, starred = true)
        val lib = Library(Rows(listOf(home), listOf(outer, inner), listOf(older, newer, plain, trashed)))

        assertEquals(listOf("b", "a"), lib.starred.map { it.id })
        assertEquals("blue", lib.doc("a")!!.cover)

        // Trashing a folder hides starred documents inside it.
        val after = lib.with(lib.trashed(outer, 60))
        assertEquals(listOf("a"), after.starred.map { it.id })
    }

    @Test fun folderCustomColorAndIconSurviveRenameAndMove() {
        val custom = Folder("custom", "home", null, "Physics", FolderColor.Blue, createdAt = 3, colorArgb = 0xFF6D5BFF.toInt(), icon = "lightbulb")
        val lib = Library(Rows(listOf(home, other), listOf(custom), emptyList()))

        val renamed = lib.with(lib.renamed(custom, "Quantum", 10))
        assertEquals(0xFF6D5BFF.toInt(), renamed.folder("custom")!!.colorArgb)
        assertEquals("lightbulb", renamed.folder("custom")!!.icon)

        val moved = renamed.with(renamed.moved(renamed.folder("custom")!!, "other", null, 11))
        assertEquals(0xFF6D5BFF.toInt(), moved.folder("custom")!!.colorArgb)
        assertEquals("lightbulb", moved.folder("custom")!!.icon)
    }

    @Test fun folderIconsAndPaperTints() {
        assertEquals(10, io.github.pwpp08.notes.ui.folderIcons.size)
        assertEquals(12, io.github.pwpp08.notes.ui.folderPalette.size)
        for ((key, _) in io.github.pwpp08.notes.ui.folderIcons) {
            assert(io.github.pwpp08.notes.ui.folderIconRes(key) != null) { "Missing icon for $key" }
        }
        assertNull(io.github.pwpp08.notes.ui.folderIconRes("unknown"))

        val base = io.github.pwpp08.notes.ui.page.PaperColors(0, 0xFF123456.toInt(), 1, 2, 3, 4, 5, 6)
        assertEquals(base.paper, base.tinted(null).paper)
        assertEquals(0xFFFFFFFF.toInt(), base.tinted("white").paper)
        assertEquals(0xFFFAF3E0.toInt(), base.tinted("cream").paper)
        assertEquals(0xFF1E1E22.toInt(), base.tinted("dark").paper)
    }
}
