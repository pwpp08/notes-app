package io.github.pwpp08.notes.together

import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.sync.Tablet
import io.github.pwpp08.notes.sync.TestSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

/** Two people with a tablet each. With SYNC_URL set these run against a real server, see supabase/tests. */
class BoardTest {
    @get:Rule val folder = TemporaryFolder()
    private val url = System.getenv("SYNC_URL")
    private val fake = FakeBoards()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val doc = UUID.randomUUID().toString()

    private inner class Person(val name: String) {
        val user = UUID.randomUUID().toString()
        val session = TestSession(user, url.orEmpty(), user)
        val tablet = Tablet(folder.newFolder(), session = session)
        val saved = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val boards = Boards(
            tablet, session, if (url == null) fake.of(user) else SupabaseBoards(session), tablet.root, scope, saved,
            readable = { it.isNotEmpty() },
        )

        suspend fun join(code: String) = boards.join(code, name) { tablet.doc(it.doc, it.name) }

        /** Has the page open just long enough for one exchange. */
        suspend fun look() {
            var ended = false
            val job = scope.launch { boards.follow(doc) { ended = true } }
            // Two rounds, since the first can still be under way when something changes.
            Thread.sleep(if (url == null) 60 else 250)
            job.cancelAndJoin()
            Thread.sleep(if (url == null) 60 else 150)
            end = ended
        }

        var end = false
        suspend fun strokes() = tablet.read { db -> db.use("SELECT id FROM strokes ORDER BY id") { s -> buildList { while (s.step()) add(s.getText(0)) } } }
        val code get() = boards.shared.value.getValue(doc).code
    }

    private val people = mutableListOf<Person>()
    private suspend fun person(name: String) = Person(name).also { people += it; it.tablet.prepare(); it.tablet.space("s") }

    @After fun close() {
        Thread.sleep(50)
        people.forEach { it.tablet.close() }
    }

    private fun together(test: suspend (Person, Person) -> Unit) = runBlocking {
        val host = person("Host")
        host.tablet.doc(doc, "Maths")
        host.tablet.page("p-$doc", doc)
        host.tablet.stroke("a", "p-$doc")
        host.boards.start(Doc(doc, "s", null, "Maths", DocType.Notebook, 1), "Host")
        test(host, person("Guest"))
    }

    @Test fun aGuestGetsThePageAndBothSeeWhatTheOtherWrites() = together { host, guest ->
        assertEquals(doc, guest.join(host.code.lowercase().chunked(4).joinToString(" ")))
        assertEquals(listOf("a"), guest.strokes())
        assertArrayEquals(byteArrayOf(1, 2, -3), guest.tablet.one("SELECT inputs FROM strokes") as ByteArray)
        assertEquals("Maths", guest.tablet.one("SELECT name FROM docs"))
        guest.tablet.stroke("b", "p-$doc")
        guest.look(); host.look()
        assertEquals(listOf("a", "b"), host.strokes())
        assertEquals(listOf("Guest"), host.boards.shared.value.getValue(doc).people)
        host.tablet.sql("DELETE FROM strokes WHERE id = 'a'")
        host.tablet.sql("UPDATE strokes SET color = 5 WHERE id = 'b'")
        host.look(); guest.look()
        assertEquals(listOf("b"), guest.strokes())
        assertEquals(5L, guest.tablet.one("SELECT color FROM strokes"))
        assertEquals(host.tablet.contents().getValue("strokes"), guest.tablet.contents().getValue("strokes"))
    }

    @Test fun whatIsWrittenWithoutAConnectionGoesOutLater() = together { host, guest ->
        if (url != null) return@together
        guest.join(host.code)
        fake.offline = true
        host.tablet.stroke("h", "p-$doc")
        guest.tablet.stroke("g", "p-$doc")
        guest.tablet.sql("DELETE FROM strokes WHERE id = 'a'")
        host.look(); guest.look()
        assertTrue(guest.boards.shared.value.getValue(doc).offline)
        fake.offline = false
        host.look(); guest.look(); host.look()
        assertEquals(listOf("g", "h"), host.strokes())
        assertEquals(listOf("g", "h"), guest.strokes())
    }

    @Test fun aPageThatWasMovedLastStillBringsItsInk() = together { host, guest ->
        repeat(700) { host.tablet.stroke("s$it", "p-$doc") }
        host.look()
        host.tablet.sql("UPDATE pages SET position = 3")
        host.look()
        guest.join(host.code)
        assertEquals(701, guest.strokes().size)
    }

    @Test fun aLinkToAWebsiteComesAlongButNotWhereASnapshotIsFromNorBookmarks() = together { host, guest ->
        suspend fun item(id: String, url: String, data: String?) = host.tablet.sql(
            "INSERT INTO items (id, pageId, z, kind, x, y, width, height, turn, createdAt, changedAt, sourceUrl, image, data) VALUES (?, ?, 1, 'Image', 1, 2, 3, 4, 0, 1, 1, ?, 'x', ?)",
            id, "p-$doc", url, data,
        )
        item("snapshot", "https://example.org", null)
        item("link", "https://example.org", Link().json())
        item("bad-link", "intent://evil", Link().json())
        host.tablet.sql("UPDATE pages SET bookmark = 1, bookmarkName = 'Mine', pdfPage = 2")
        host.look()
        guest.join(host.code)
        assertEquals("link", guest.tablet.one("SELECT group_concat(id) FROM items WHERE sourceUrl IS NOT NULL"))
        assertEquals(2L, guest.tablet.one("SELECT COUNT(*) FROM items"))
        assertNull(guest.tablet.one("SELECT bookmarkName FROM pages"))
        assertNull(guest.tablet.one("SELECT pdfPage FROM pages"))
    }

    @Test fun picturesComeAlongButRecordingsAndOtherDocumentsDoNot() = together { host, guest ->
        File(host.tablet.root, "images").mkdirs()
        File(host.tablet.root, "images/x.webp").writeBytes(byteArrayOf(7, 8, 9))
        suspend fun item(id: String, column: String, value: String) = host.tablet.sql(
            "INSERT INTO items (id, pageId, z, kind, x, y, width, height, turn, createdAt, changedAt, sourceDoc, $column) VALUES (?, ?, 1, 'Image', 1, 2, 3, 4, 0, 1, 1, 'secret', ?)",
            id, "p-$doc", value,
        )
        item("picture", "image", "x.webp"); item("card", "shownDoc", "other"); item("player", "recording", "r")
        host.tablet.sql("UPDATE strokes SET recording = 'r', recordedAt = 5")
        host.look()
        guest.join(host.code)
        assertEquals("picture", guest.tablet.one("SELECT group_concat(id) FROM items"))
        assertNull(guest.tablet.one("SELECT sourceDoc FROM items"))
        assertNull(guest.tablet.one("SELECT recording FROM strokes"))
        assertArrayEquals(byteArrayOf(7, 8, 9), File(guest.tablet.root, "images/x.webp").readBytes())
        guest.tablet.sql("UPDATE strokes SET color = 9")
        guest.look(); host.look()
        assertEquals("the host's own recording stays", "r", host.tablet.one("SELECT recording FROM strokes WHERE color = 9"))
        assertEquals(3L, host.tablet.one("SELECT COUNT(*) FROM items"))
    }

    @Test fun aBoardHasNoSayOverTheRestOfTheLibrary() = together { host, guest ->
        guest.tablet.doc("own"); guest.tablet.page("own-page", "own"); guest.tablet.stroke("own-stroke", "own-page")
        guest.join(host.code)
        host.tablet.stroke("own-stroke", "p-$doc")
        host.look()
        host.tablet.sql("UPDATE strokes SET kind = 'Nonsense' WHERE id = 'a'")
        host.tablet.stroke("empty", "p-$doc", ByteArray(0))
        host.look(); guest.look()
        assertEquals("own-page", guest.tablet.one("SELECT pageId FROM strokes WHERE id = 'own-stroke'"))
        assertEquals("Pen", guest.tablet.one("SELECT kind FROM strokes WHERE id = 'a'"))
        assertEquals(listOf("a", "own-stroke"), guest.strokes())
    }

    @Test fun trashingOrRestoringTakesNothingFromTheOthers() = together { host, guest ->
        guest.join(host.code)
        guest.tablet.sql("UPDATE docs SET trashedAt = 1")
        guest.tablet.sql("DELETE FROM strokes")
        guest.look(); host.look()
        assertEquals(listOf("a"), host.strokes())
        guest.tablet.write { it.forgetBoards() }
        guest.tablet.sql("UPDATE docs SET trashedAt = NULL")
        guest.look(); host.look()
        assertEquals(listOf("a"), host.strokes())
    }

    @Test fun whenItEndsEverybodyKeepsThePage() = together { host, guest ->
        guest.join(host.code)
        val code = host.code
        host.boards.leave(doc)
        guest.look()
        assertTrue(guest.end)
        assertEquals(listOf("a"), guest.strokes())
        assertTrue(guest.boards.shared.value.isEmpty())
        assertEquals("There is no shared page with this code. It may have ended.", runCatching { person("Late").join(code) }.exceptionOrNull()?.message)
    }

    @Test fun aStrokeGoesOutAsSoonAsItIsSaved() = together { host, guest ->
        guest.join(host.code)
        val jobs = listOf(host, guest).map { scope.launch { it.boards.follow(doc) {} } }
        host.tablet.stroke("quick", "p-$doc")
        host.saved.emit(doc)
        withTimeout(5_000) { while ("quick" !in guest.strokes()) kotlinx.coroutines.delay(50) }
        jobs.forEach { it.cancelAndJoin() }
    }

    @Test fun paperTintSyncsOnlyWhenKnown() = together { host, guest ->
        host.tablet.sql("UPDATE pages SET paperTint = 'cream'")
        host.look()
        guest.join(host.code)
        assertEquals("cream", guest.tablet.one("SELECT paperTint FROM pages"))
        host.tablet.sql("UPDATE pages SET paperTint = 'purple'")
        host.look(); guest.look()
        assertEquals("cream", guest.tablet.one("SELECT paperTint FROM pages"))
    }
}
