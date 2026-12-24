package io.github.pwpp08.notes.data

import io.github.pwpp08.notes.sync.Tablet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LeftoversTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun onlyFilesUnusedForAMonthGo() = runBlocking {
        val root = folder.newFolder()
        val pictures = File(root, "pictures").apply { mkdirs() }
        for (name in listOf("used.jpg", "undone.jpg", "gone.jpg", "half.part")) File(pictures, name).writeText(name)
        File(root, "library.json").writeText("not ours to judge")
        val tablet = Tablet(root).prepare()
        tablet.space("s")
        tablet.sql("UPDATE spaces SET picture = 'used.jpg'")
        var day = 0L
        val leftovers = Leftovers(tablet, root, File(root, "unused.json")) { day * 24 * 3_600_000 }
        fun left() = pictures.list()!!.sorted()

        leftovers.clear()
        day = 20
        // Undo brings one back, and it is taken off again later: its month starts anew.
        tablet.sql("UPDATE spaces SET picture = 'undone.jpg'")
        leftovers.clear()
        assertEquals(listOf("gone.jpg", "half.part", "undone.jpg", "used.jpg"), left())
        tablet.sql("UPDATE spaces SET picture = 'used.jpg'")
        leftovers.clear()
        day = 31
        leftovers.clear()
        assertEquals(listOf("undone.jpg", "used.jpg"), left())
        day = 51
        leftovers.clear()
        assertEquals(listOf("used.jpg"), left())
        assertEquals(true, File(root, "library.json").exists())
        tablet.close()
    }
}
