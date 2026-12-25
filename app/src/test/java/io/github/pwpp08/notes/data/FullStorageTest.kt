package io.github.pwpp08.notes.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy

class FullStorageTest {
    @get:Rule val files = TemporaryFolder()

    @Volatile private var room = false
    private val saved = ArrayList<String>()

    /** Only what saving needs. */
    private val dao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(InkDao::class.java)) { _, method, args ->
        if (method.name == "apply") {
            if (!room) throw IllegalStateException("Error code: 13, message: database or disk is full")
            synchronized(saved) { saved += (args[0] as InkChange).pagesAdded.single().id }
        }
        Unit
    } as InkDao

    private fun page(id: String) = InkChange(pagesAdded = listOf(Page(id, "doc", 0, 0)))

    @Test fun whatIsDrawnOnAFullDeviceIsSavedOnceThereIsRoom() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val ink = InkStore(dao, scope)
        ink.save("doc", page("a"))
        ink.save("doc", page("b"))
        withTimeout(5000) { ink.full.first { it } }
        assertEquals(emptyList<String>(), saved)
        room = true
        withTimeout(10_000) { ink.finishWriting() }
        assertEquals(listOf("a", "b"), saved)
        assertFalse(ink.full.value)
        scope.cancel()
    }

    @Test fun setsRoomAsideAndGivesItBack() {
        var left = 1_000_000L
        val file = File(files.root, "spare")
        val spare = Spare(file, 1 shl 16) { left }
        assertTrue(!spare.check() && !file.exists())
        left = 1L shl 30
        assertFalse(spare.check())
        assertEquals(1L shl 16, file.length())
        left = 1000
        assertTrue(spare.check())
        assertFalse(file.exists() || spare.give())
    }

    @Test fun otherTroubleIsNotAFullDevice() {
        assertFalse(IOException("No such table").isFull())
        assertTrue(RuntimeException(IOException("database or disk is full")).isFull())
    }
}
