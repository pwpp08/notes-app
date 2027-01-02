package io.github.pwpp08.notes

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.sync.ChangeLog
import io.github.pwpp08.notes.sync.ConnectionDb
import io.github.pwpp08.notes.sync.RoomTables
import io.github.pwpp08.notes.sync.first
import io.github.pwpp08.notes.sync.run
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** What people wrote with a version they were given is still there after the update. */
@RunWith(AndroidJUnit4::class)
class UpgradeTest : TabletTest() {
    /** Makes the database as [version] did, with the triggers that note what to sync, and fills it. */
    private fun made(version: Int, fill: suspend (ConnectionDb) -> Unit) {
        val layout = InstrumentationRegistry.getInstrumentation().context.assets
            .open("io.github.pwpp08.notes.data.NotesDatabase/$version.json").bufferedReader().use { JSONObject(it.readText()) }.getJSONObject("database")
        fun <T> JSONArray.all(read: JSONArray.(Int) -> T) = List(length()) { read(it) }
        val db = AndroidSQLiteDriver().open(databaseFile.path)
        try {
            for (table in layout.getJSONArray("entities").all { getJSONObject(it) }) {
                fun make(sql: JSONObject) = db.execSQL(sql.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
                make(table)
                table.optJSONArray("indices")?.all { getJSONObject(it) }?.forEach(::make)
            }
            for (sql in layout.getJSONArray("setupQueries").all { getString(it) }) db.execSQL(sql)
            db.execSQL("PRAGMA user_version = $version")
            runBlocking {
                ChangeLog.setUp(ConnectionDb(db))
                fill(ConnectionDb(db))
            }
        } finally {
            db.close()
        }
    }

    @Test fun aPlacedDocumentIsKeptAndAPlayerCanJoinIt() = runBlocking<Unit> {
        made(14) { db ->
            db.run("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES ('s', 'Egyetem', 1, 1)")
            db.run("INSERT INTO pages (id, docId, position, createdAt, changedAt) VALUES ('p', 'a', 0, 1, 1)")
            db.run("INSERT INTO items (id, pageId, z, kind, x, y, width, height, turn, shownDoc, createdAt, changedAt) VALUES ('i', 'p', 1, 'Document', 10, 20, 300, 200, 0, 'b', 1, 1)")
        }
        store().ready()
        val item = database.ink().itemsOn("p").single()
        assertEquals("b", item.shownDoc)
        assertNull(item.recording)
        database.ink().putItems(listOf(item.copy(id = "j", shownDoc = null, recording = "r")))
        assertEquals(listOf("b", "r"), database.ink().itemsOn("p").map { it.shown }.sortedBy { it })
        val noted = RoomTables(database).read { db -> db.first("SELECT COUNT(*) FROM sync_rows WHERE tbl = 'items' AND id = 'j'") { it.getLong(0) } }
        assertEquals(1L, noted)
    }

    @Test fun inkWithoutALookIsKeptAndPagesCanBeMarked() = runBlocking<Unit> {
        made(16) { db ->
            db.run("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES ('s', 'Egyetem', 1, 1)")
            db.run("INSERT INTO pages (id, docId, position, createdAt, changedAt) VALUES ('p', 'a', 0, 1, 1)")
            db.run(
                "INSERT INTO strokes (id, pageId, z, kind, color, size, inputs, changedAt, place_a, place_b, place_c, place_d, place_e, place_f) " +
                    "VALUES ('k', 'p', 7, 'Highlighter', -256, 2.5, x'0102FD', 1, 1, 0, 30, 0, 1, 40)",
            )
            db.run("INSERT INTO items (id, pageId, z, kind, x, y, width, height, turn, recording, createdAt, changedAt) VALUES ('i', 'p', 1, 'Document', 10, 20, 280, 64, 0, 'r', 1, 1)")
        }
        store().ready()
        val stroke = database.ink().strokesOn("p").single()
        assertEquals(listOf("k", 7L, -256, 2.5f, 30f, 40f), listOf(stroke.id, stroke.z, stroke.color, stroke.size, stroke.place.c, stroke.place.f))
        assertEquals(listOf<Byte>(1, 2, -3), stroke.inputs.toList())
        assertNull(stroke.look)
        assertNull(stroke.onItem)
        assertEquals("r", database.ink().itemsOn("p").single().recording)
        val page = database.ink().pages("a").single()
        assertNull(page.bookmark)
        database.ink().putPages(listOf(page.copy(bookmark = 5, bookmarkName = "Limits", changedAt = 2)))
        assertEquals("Limits", database.ink().pages("a").single().bookmarkName)
        val noted = RoomTables(database).read { db -> db.first("SELECT COUNT(*) FROM sync_rows WHERE tbl = 'pages' AND id = 'p'") { it.getLong(0) } }
        assertEquals(1L, noted)
    }

    @Test fun decksOfTheFirstReleaseAreKept() = runBlocking<Unit> {
        made(13) { db ->
            db.run("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES ('s', 'Egyetem', 1, 1)")
            db.run("INSERT INTO decks (id, name, newPerDay, createdAt, changedAt) VALUES ('d', 'Biology', 20, 1, 1)")
            for (i in 1..3) db.run("INSERT INTO cards (id, deckId, front, back, paused, createdAt, changedAt) VALUES (?, 'd', ?, 'back', ?, ?, 1)", "c$i", "front $i", if (i == 3) 1 else 0, i)
            db.run("INSERT INTO reviews (id, cardId, grade, reviewedAt) VALUES ('r', 'c1', 'Good', 1000)")
        }
        val library = store().ready()
        assertEquals(listOf("Egyetem"), library.spaces.map { it.name })
        val study = cards.study.filterNotNull().first()
        assertEquals(listOf("front 1", "front 2", "front 3"), study.cardsIn("d").map { it.front })
        assertEquals(listOf(false, false, true), study.cardsIn("d").map { it.paused })
        assertEquals(listOf("r"), database.cards().reviews().first().map { it.id })
        assertNull(study.card("c1")!!.starredAt)

        // The new columns can be used, and are noted for the other devices.
        cards.star(study.card("c1")!!, true)
        assertNotNull(database.cards().cards().first().single { it.id == "c1" }.starredAt)
        val noted = RoomTables(database).read { db -> db.first("SELECT COUNT(*) FROM sync_cols WHERE tbl = 'cards' AND id = 'c1' AND col = 'starredAt'") { it.getLong(0) } }
        assertEquals(1L, noted)
    }

    @Test fun picturesOfTheFirstReleaseAreKept() = runBlocking<Unit> {
        made(13) { db ->
            db.run("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES ('s', 'Egyetem', 1, 1)")
            db.run("INSERT INTO pages (id, docId, position, createdAt, changedAt) VALUES ('p', 'n', 0, 1, 1)")
            db.run("INSERT INTO items (id, pageId, z, kind, x, y, width, height, turn, image, createdAt, changedAt) VALUES ('i', 'p', 1, 'Image', 10.0, 20.0, 300.0, 200.0, 0.0, 'a.png', 1, 1)")
        }
        store().ready()
        val item = ink.read("n").items.single()
        assertEquals("a.png" to null, item.image to item.data)
        assertEquals(300f, item.width)
    }

    @Test fun version17RowsKeepDefaultsAndAcceptNewMetadata() = runBlocking<Unit> {
        made(17) { db ->
            db.run("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES ('s', 'Egyetem', 1, 1)")
            db.run("INSERT INTO folders (id, spaceId, parentId, name, color, pinned, createdAt, changedAt) VALUES ('f', 's', NULL, 'Maths', 'Blue', 0, 1, 1)")
            db.run("INSERT INTO docs (id, spaceId, folderId, name, type, createdAt, editedAt, changedAt) VALUES ('d', 's', 'f', 'Notes', 'Notebook', 1, 1, 1)")
            db.run("INSERT INTO pages (id, docId, position, createdAt, changedAt) VALUES ('p', 'd', 0, 1, 1)")
        }
        val library = store().ready()
        val folder = library.folder("f")!!
        assertNull(folder.colorArgb)
        assertNull(folder.icon)
        val doc = library.doc("d")!!
        assertEquals(false, doc.starred)
        assertNull(doc.cover)
        val page = database.ink().pages("d").single()
        assertNull(page.paperTint)

        database.library().putFolders(listOf(folder.copy(colorArgb = -65536, icon = "book", changedAt = 2)))
        database.library().putDocs(listOf(doc.copy(starred = true, cover = "navy", changedAt = 2)))
        database.ink().putPages(listOf(page.copy(paperTint = "cream", changedAt = 2)))

        val updatedFolder = database.library().folders().first().single { it.id == "f" }
        assertEquals(-65536 to "book", updatedFolder.colorArgb to updatedFolder.icon)
        val updatedDoc = database.library().docs().first().single { it.id == "d" }
        assertEquals(true to "navy", updatedDoc.starred to updatedDoc.cover)
        assertEquals("cream", database.ink().pages("d").single().paperTint)
    }

    @Test fun version18PagesAndDocumentsGetNoTemplateOrLayout() = runBlocking<Unit> {
        made(18) { db ->
            db.run("INSERT INTO spaces (id, name, createdAt, changedAt) VALUES ('s', 'Egyetem', 1, 1)")
            db.run("INSERT INTO docs (id, spaceId, folderId, name, type, createdAt, editedAt, changedAt, starred, cover) VALUES ('d', 's', NULL, 'Notes', 'Notebook', 1, 1, 1, 0, 'rose')")
            db.run("INSERT INTO pages (id, docId, position, createdAt, changedAt) VALUES ('p', 'd', 0, 1, 1)")
        }
        val doc = store().ready().doc("d")!!
        assertEquals("rose" to null, doc.cover to doc.layout)
        val page = database.ink().pages("d").single()
        assertNull(page.template)
        database.library().putDocs(listOf(doc.copy(layout = "pairs", changedAt = 2)))
        database.ink().putPages(listOf(page.copy(template = "cornell", changedAt = 2)))
        assertEquals("pairs", database.library().docs().first().single { it.id == "d" }.layout)
        assertEquals("cornell", database.ink().pages("d").single().template)
    }

    @Test fun version19DecksStandByThemselvesAndCanBePutInsideEachOther() = runBlocking<Unit> {
        made(19) { db ->
            db.run("INSERT INTO decks (id, name, newPerDay, createdAt, changedAt) VALUES ('a', 'Biology', 20, 1, 1)")
            db.run("INSERT INTO decks (id, name, newPerDay, createdAt, changedAt) VALUES ('b', 'Cells', 20, 1, 1)")
        }
        store().ready()
        val decks = database.cards().decks().first()
        assertEquals(listOf(null, null), decks.map { it.parentId })
        database.cards().putDecks(listOf(decks.single { it.id == "b" }.copy(parentId = "a", changedAt = 2)))
        assertEquals("a", database.cards().decks().first().single { it.id == "b" }.parentId)
    }
}
