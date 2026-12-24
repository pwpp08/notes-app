package io.github.pwpp08.notes

import io.github.pwpp08.notes.backup.Backup
import io.github.pwpp08.notes.backup.BackupException
import io.github.pwpp08.notes.sync.Tablet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val folder = TemporaryFolder()

    private suspend fun tablet() = Tablet(folder.newFolder()).prepare()
    private fun Tablet.backup() = Backup(this, root, File(root, "restore"))
    private suspend fun Tablet.saved() = ByteArrayOutputStream().also { backup().save(it, mapOf("userName" to "Jo")) }.toByteArray()
    private suspend fun Tablet.restore(bytes: ByteArray) = backup().run { restore(open(ByteArrayInputStream(bytes))) }

    private suspend fun full() = tablet().apply {
        space("s", "Egyetem ő 🎓"); doc("d", "Line\nbreak \"quoted\""); page("p", "d"); stroke("k", "p")
        File(root, "pictures").mkdirs()
        File(root, "pictures/x.jpg").writeText("picture")
        sql("UPDATE spaces SET picture = 'x.jpg'")
    }

    /** The same zip with one entry changed, or left out when [change] gives null. */
    private fun ByteArray.with(entry: String, change: (ByteArray) -> ByteArray?): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { to ->
            ZipInputStream(inputStream()).use { from ->
                while (true) {
                    val e = from.nextEntry ?: break
                    val bytes = from.readBytes().let { if (e.name == entry) change(it) else it } ?: continue
                    to.putNextEntry(ZipEntry(e.name))
                    to.write(bytes)
                }
            }
        }
        return out.toByteArray()
    }

    @Test fun everythingComesBackOnAnEmptyTablet() = runBlocking {
        val a = full()
        val b = tablet()
        b.space("starter")
        val opened = b.backup().open(ByteArrayInputStream(a.saved()))
        assertEquals(1, opened.summary.docs)
        assertEquals("Jo", opened.summary.settings["userName"])
        b.backup().restore(opened)
        assertEquals(a.contents(), b.contents())
        assertEquals("picture", File(b.root, "pictures/x.jpg").readText())
        assertFalse(File(b.root, "restore").exists())
    }

    @Test fun restoringUndoesWhatCameAfterAndSyncsOnlyThat() = runBlocking {
        val a = full()
        val before = a.contents()
        val bytes = a.saved()
        a.sql("UPDATE sync_rows SET sent = changed")
        a.sql("DELETE FROM strokes"); a.doc("new"); a.sql("UPDATE docs SET name = 'Oops' WHERE id = 'd'")
        a.restore(bytes)
        assertEquals(before, a.contents())
        // The stroke, the new note and the name. The space and the page never changed.
        assertEquals(3, a.waiting())
    }

    @Test fun aDamagedBackupChangesNothing() = runBlocking {
        val a = full()
        val good = a.saved()
        val before = a.contents()
        val bad = mapOf(
            "cut short" to good.copyOf(good.size / 2),
            "not a zip" to "hello".toByteArray(),
            "empty" to ByteArray(0),
            "a row missing" to good.with("rows/strokes.jsonl") { ByteArray(0) },
            "a table missing" to good.with("rows/strokes.jsonl") { null },
            "a file missing" to good.with("files/pictures/x.jpg") { null },
            "garbled" to good.with("rows/docs.jsonl") { "{oops\n".toByteArray() },
            "no manifest" to good.with("manifest.json") { null },
        )
        for ((what, bytes) in bad) {
            assertThrows(what, BackupException::class.java) { runBlocking { a.restore(bytes) } }
            assertEquals(what, before, a.contents())
        }
    }

    @Test fun aRowThatDoesNotFitUndoesTheWholeRestore() = runBlocking {
        val a = full()
        val bytes = a.saved().with("rows/strokes.jsonl") { "{\"id\":\"k\",\"pageId\":null}\n".toByteArray() }
        a.sql("UPDATE docs SET name = 'Now'")
        val before = a.contents()
        assertTrue(runCatching { a.restore(bytes) }.isFailure)
        assertEquals(before, a.contents())
    }

    @Test fun aNewerBackupIsRefusedAndAnOlderOneIsNot() = runBlocking {
        val newer = full()
        newer.sql("ALTER TABLE docs ADD COLUMN mood TEXT")
        val older = full()
        assertTrue(runCatching { runBlocking { older.restore(newer.saved()) } }.isSuccess)
        newer.sql("UPDATE docs SET mood = 'bright'")
        assertThrows(BackupException::class.java) { runBlocking { older.restore(newer.saved()) } }

        newer.sql("CREATE TABLE moods (id TEXT NOT NULL PRIMARY KEY)")
        newer.sql("INSERT INTO moods VALUES ('k')")
        newer.restore(older.saved())
        assertEquals("a table the backup never knew is left alone", 1L, newer.one("SELECT COUNT(*) FROM moods"))
    }

    @Test fun aFileThatIsNotHereYetIsCounted() = runBlocking {
        val a = full()
        File(a.root, "pictures/x.jpg").delete()
        assertEquals(1, a.backup().save(ByteArrayOutputStream(), emptyMap()).missing)
    }

    @Test fun filesOutsideTheirFoldersAreIgnored() = runBlocking {
        val a = full()
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            ZipInputStream(a.saved().inputStream()).use { from ->
                while (true) {
                    zip.putNextEntry(ZipEntry((from.nextEntry ?: break).name))
                    from.copyTo(zip)
                }
            }
            for (name in listOf("../evil", "files/../evil", "files/pictures/../../evil", "files/other/evil", "/evil")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(1)
            }
        }
        val b = tablet()
        b.restore(out.toByteArray())
        assertEquals(listOf("x.jpg"), folder.root.walk().filter { it.isFile && it.path.startsWith(b.root.path) }.map { it.name }.toList())
        assertFalse(File(b.root.parentFile, "evil").exists())
    }
}
