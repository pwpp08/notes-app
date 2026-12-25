package io.github.pwpp08.notes.sync

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/**
 * Two tablets and one account. With SYNC_URL set these run against a real server instead of
 * the one in memory; see supabase/tests.
 */
class SyncTest {
    @get:Rule val folder = TemporaryFolder()
    private val url = System.getenv("SYNC_URL")
    private val session = TestSession(if (url == null) "jo" else java.util.UUID.randomUUID().toString(), url.orEmpty()).also { if (url != null) it.token = it.userId.value }
    private val fake = FakeServer(session)
    private val server = if (url == null) fake else SupabaseServer(session)
    private val open = mutableListOf<Tablet>()

    private suspend fun tablet() = Tablet(folder.newFolder(), server, session).prepare().also { open += it }
    private suspend fun Tablet.run(expect: Class<out Sync.State> = Sync.State.Done::class.java) {
        sync!!.run()
        assertEquals(expect, sync.state.value::class.java)
    }

    @After fun close() = open.forEach { it.close() }

    private fun two(test: suspend (Tablet, Tablet) -> Unit) = runBlocking { test(tablet(), tablet()) }

    private suspend fun same(a: Tablet, b: Tablet) {
        a.run(); b.run(); a.run()
        assertEquals(a.contents(), b.contents())
        assertEquals(0, a.waiting() + b.waiting())
    }

    /** Every write puts a tablet's clock on by at least a millisecond, so after many at once it is a little ahead of the real time. */
    private fun clocksMoveOn() = Thread.sleep(100)

    private suspend fun Tablet.note() {
        space("s"); doc("d"); page("p", "d"); stroke("k", "p")
    }

    @Test fun notesReachTheOtherTabletWhole() = two { a, b ->
        a.note()
        same(a, b)
        assertArrayEquals(byteArrayOf(1, 2, -3), b.one("SELECT inputs FROM strokes") as ByteArray)
        assertEquals("real", b.one("SELECT typeof(size) FROM strokes"))
        assertEquals(1.0, b.one("SELECT place_a FROM strokes"))
        assertEquals(-16777216L, b.one("SELECT color FROM strokes"))
    }

    @Test fun differentChangesToOneNoteBothSurvive() = two { a, b ->
        a.note(); same(a, b)
        a.sql("UPDATE docs SET name = 'Renamed', changedAt = 5")
        b.sql("UPDATE docs SET editedAt = 99, changedAt = 6")
        same(a, b)
        assertEquals("Renamed", b.one("SELECT name FROM docs"))
        assertEquals(99L, a.one("SELECT editedAt FROM docs"))
    }

    @Test fun theLaterOfTwoNamesWinsWhoeverSyncsFirst() = two { a, b ->
        a.note(); same(a, b)
        a.sql("UPDATE docs SET name = 'Earlier'")
        clocksMoveOn()
        b.sql("UPDATE docs SET name = 'Later'")
        b.run()
        same(a, b)
        assertEquals("Later", a.one("SELECT name FROM docs"))
    }

    @Test fun aMoveAndATurnOfTheSameStrokeNeverMix() = two { a, b ->
        a.note(); same(a, b)
        a.sql("UPDATE strokes SET place_a = 0.5, place_b = 0.5, place_c = 7")
        clocksMoveOn()
        b.sql("UPDATE strokes SET place_c = 100")
        same(a, b)
        assertEquals(listOf(1.0, 0.0, 100.0), listOf("a", "b", "c").map { a.one("SELECT place_$it FROM strokes") })
    }

    @Test fun deletedForGoodStaysDeleted() = two { a, b ->
        a.note(); same(a, b)
        a.sql("DELETE FROM strokes"); a.sql("DELETE FROM pages"); a.sql("DELETE FROM docs")
        b.sql("UPDATE docs SET name = 'Still writing here'")
        b.stroke("late", "p")
        b.page("p2", "d"); b.stroke("later", "p2")
        same(a, b)
        assertEquals(listOf(0L, 0L, 0L), listOf("docs", "pages", "strokes").map { a.one("SELECT COUNT(*) FROM $it") })
    }

    @Test fun attachedPdfsFollowAndGoWithEitherOfTheirDocuments() = two { a, b ->
        suspend fun Tablet.attach(id: String, doc: String, pdf: String) =
            sql("INSERT INTO attachments (id, docId, pdfId, createdAt, changedAt) VALUES (?, ?, ?, 1, 1)", id, doc, pdf)
        a.space("s"); a.doc("notes"); a.doc("other"); a.doc("book"); a.doc("sheet")
        a.attach("1", "notes", "book"); a.attach("2", "notes", "sheet"); a.attach("3", "other", "book")
        same(a, b)
        assertEquals(3L, b.one("SELECT COUNT(*) FROM attachments"))
        // Deleted for good here while it is attached once more there.
        a.sql("DELETE FROM attachments WHERE pdfId = 'book'"); a.sql("DELETE FROM docs WHERE id = 'book'")
        b.doc("third"); b.attach("4", "third", "book")
        same(a, b)
        assertEquals("sheet", a.one("SELECT group_concat(pdfId) FROM attachments"))
        a.sql("DELETE FROM docs WHERE id = 'notes'")
        same(a, b)
        assertEquals(0L, b.one("SELECT COUNT(*) FROM attachments"))
    }

    @Test fun undoingADeleteBringsItBackEverywhere() = two { a, b ->
        a.note(); same(a, b)
        a.sql("DELETE FROM strokes")
        same(a, b)
        assertEquals(0L, b.one("SELECT COUNT(*) FROM strokes"))
        a.stroke("k", "p", byteArrayOf(9))
        same(a, b)
        assertArrayEquals(byteArrayOf(9), b.one("SELECT inputs FROM strokes") as ByteArray)
    }

    @Test fun nothingIsSentTwiceOrForNothing() = runBlocking {
        val a = tablet()
        a.note()
        assertEquals(4, a.waiting())
        a.run()
        assertEquals(0, a.waiting())
        a.sql("UPDATE docs SET name = name")
        assertEquals("writing the same value is no change", 0, a.waiting())
        if (url == null) assertEquals("own rows are not fetched back", 0, fake.pulls)
    }

    @Test fun rowsFromBeforeSyncingAreIncluded() = two { a, b ->
        // Stands in for an older version of the app, which had no triggers.
        a.read { db -> db.list("SELECT name FROM sqlite_master WHERE type = 'trigger'") { it.getText(0) } }.forEach { a.sql("DROP TRIGGER $it") }
        a.note()
        assertEquals(0, a.waiting())
        a.setUp()
        assertEquals(4, a.waiting())
        same(a, b)
        assertEquals("d", b.one("SELECT name FROM docs"))
    }

    @Test fun aSecondTabletDoesNotAddItsEmptyStartingSpace() = two { a, b ->
        a.space("mine", "University", at = 5); a.doc("d", space = "mine")
        b.space("starter", "My Space", at = 9)
        same(a, b)
        assertEquals(listOf("University"), b.read { db -> db.list("SELECT name FROM spaces") { it.getText(0) } })
    }

    @Test fun aSpaceThatWasUsedIsKept() = two { a, b ->
        a.space("mine")
        b.space("other"); b.doc("d", space = "other")
        same(a, b)
        assertEquals(2L, a.one("SELECT COUNT(*) FROM spaces"))
    }

    @Test fun picturesFollowTheirRows() = two { a, b ->
        a.space("s")
        File(a.root, "pictures").mkdirs()
        File(a.root, "pictures/x.jpg").writeText("picture")
        a.sql("UPDATE spaces SET picture = 'x.jpg'")
        same(a, b)
        assertEquals("picture", File(b.root, "pictures/x.jpg").readText())
        assertEquals(listOf("x.jpg"), File(b.root, "pictures").list()!!.toList())
    }

    @Test fun aFileNameFromOutsideCannotLeaveItsFolder() = two { a, b ->
        a.space("s")
        a.sql("UPDATE spaces SET picture = '../../evil'")
        same(a, b)
        assertEquals(emptyList<File>(), b.root.walk().filter { it.isFile }.toList())
    }

    @Test fun manyRowsInManyRounds() = two { a, b ->
        a.space("s"); a.doc("d"); a.page("p", "d")
        a.write { db ->
            for (i in 1..1500) db.run(
                "INSERT INTO strokes (id, pageId, z, kind, color, size, place_a, place_b, place_c, place_d, place_e, place_f, inputs, changedAt) " +
                    "VALUES (?, 'p', ?, 'Pen', 1, 1.5, 1, 0, 0, 0, 1, 0, ?, 1)", "k$i", i, ByteArray(300) { (it * i).toByte() },
            )
        }
        same(a, b)
        assertEquals(1500L, b.one("SELECT COUNT(*) FROM strokes"))
    }

    /** Random work on both tablets, syncing now and then, always ends with both alike. */
    @Test fun whateverHappensTheTabletsAgree() {
        for (seed in 1..(if (url == null) 60 else 8)) runBlocking {
            val random = Random(seed)
            session.userId.value = if (url == null) "user$seed" else java.util.UUID.randomUUID().toString()
            if (url != null) session.token = session.userId.value
            val tablets = listOf(tablet(), tablet(), tablet())
            repeat(60) {
                val t = tablets.random(random)
                val id = "d${random.nextInt(5)}"
                when (random.nextInt(7)) {
                    0 -> t.sql("INSERT OR IGNORE INTO docs (id, spaceId, name, type, createdAt, editedAt, changedAt) VALUES (?, 's', 'new', 'Canvas', 1, 1, 1)", id)
                    1 -> t.sql("UPDATE docs SET name = ? WHERE id = ?", "n$it", id)
                    2 -> t.sql("UPDATE docs SET folderId = ?, changedAt = ? WHERE id = ?", if (random.nextBoolean()) "f$it" else null, it, id)
                    3 -> t.sql("DELETE FROM docs WHERE id = ?", id)
                    4 -> t.sql("INSERT OR REPLACE INTO docs (id, spaceId, name, type, createdAt, editedAt, changedAt) VALUES (?, 's', ?, 'Canvas', 1, 1, 1)", id, "r$it")
                    else -> t.run()
                }
            }
            repeat(2) { tablets.forEach { it.run() } }
            assertEquals("seed $seed", 1, tablets.map { it.contents() }.toSet().size)
            assertEquals("seed $seed", 0, tablets.sumOf { it.waiting() })
        }
    }

    // What follows needs the server in memory, to make it misbehave.

    @Test fun writingOfflineIsSentLater() = two { a, b ->
        if (url != null) return@two
        fake.offline = true
        a.note()
        a.run(Sync.State.Offline::class.java)
        assertEquals(4, a.waiting())
        fake.offline = false
        same(a, b)
        assertEquals(1L, b.one("SELECT COUNT(*) FROM strokes"))
    }

    @Test fun anotherTabletGettingInFirstLosesNothing() = two { a, b ->
        if (url != null) return@two
        a.note(); same(a, b)
        a.sql("UPDATE docs SET name = 'From A'")
        b.sql("UPDATE docs SET folderId = 'f'")
        fake.beforePush = { b.run() }
        a.run()
        same(a, b)
        assertEquals("From A" to "f", b.one("SELECT name FROM docs") to b.one("SELECT folderId FROM docs"))
    }

    @Test fun aChangeMadeWhileSendingIsSentNextTime() = two { a, b ->
        if (url != null) return@two
        a.note()
        fake.beforePush = { a.sql("UPDATE docs SET name = 'Just now'") }
        same(a, b)
        assertEquals("Just now", b.one("SELECT name FROM docs"))
    }

    @Test fun aNewerVersionsColumnsAndTablesAreKeptForLater() = two { a, b ->
        if (url != null) return@two
        a.sql("ALTER TABLE docs ADD COLUMN mood TEXT")
        a.sql("CREATE TABLE moods (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
        a.setUp()
        a.note()
        a.sql("UPDATE docs SET mood = 'bright'")
        a.sql("INSERT INTO moods VALUES ('k', 'Words')")
        a.run(); b.run()
        b.sql("UPDATE docs SET name = 'From the old version'")
        b.run(); a.run()
        assertEquals("bright" to "From the old version", a.one("SELECT mood FROM docs") to a.one("SELECT name FROM docs"))

        // Then the other tablet is updated too.
        b.sql("ALTER TABLE docs ADD COLUMN mood TEXT")
        b.sql("CREATE TABLE moods (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
        b.setUp()
        same(a, b)
        assertEquals("bright" to "Words", b.one("SELECT mood FROM docs") to b.one("SELECT name FROM moods"))
    }

    @Test fun anotherAccountIsNotMixedInWithoutAsking() = runBlocking {
        if (url != null) return@runBlocking
        val a = tablet()
        a.note(); a.run()
        session.userId.value = "sam"
        a.run(Sync.State.OtherAccount::class.java)
        assertEquals(4, fake.pushed)
        a.sync!!.useThisAccount()
        assertEquals(8, fake.pushed)
    }

    @Test fun deletingTheAccountKeepsTheNotesHere() = runBlocking {
        if (url != null) return@runBlocking
        val a = tablet()
        a.note(); a.run()
        fake.offline = true
        assertFalse(a.sync!!.deleteAccount())
        assertEquals("jo", Changes(a).account())
        fake.offline = false
        assertTrue(a.sync.deleteAccount())
        assertNull(Changes(a).account())
        assertEquals(1L, a.one("SELECT COUNT(*) FROM strokes"))
        assertNull(session.userId.value)
        session.userId.value = "jo"
        assertEquals(emptyList<RowState>(), fake.pull(0, 10))
    }

    @Test fun filesGoAMonthAfterTheirLastUse() = runBlocking {
        if (url != null) return@runBlocking
        val a = tablet()
        var day = 0L
        val sync = Sync(a, session, fake, a.root, now = { day * 24 * 3_600_000 })
        val file = File(a.root, "pictures/x.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        a.space("s"); a.sql("UPDATE spaces SET picture = 'x.jpg'")
        sync.run()
        a.sql("UPDATE spaces SET picture = NULL")
        day = 1; sync.run()
        day = 30; sync.run()
        assertTrue(file.exists() && fake.files.size == 1)
        day = 32; sync.run()
        assertTrue(!file.exists() && fake.files.isEmpty())
    }
}
