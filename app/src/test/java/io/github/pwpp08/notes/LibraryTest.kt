package io.github.pwpp08.notes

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
}
