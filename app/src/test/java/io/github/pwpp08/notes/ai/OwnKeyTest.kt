package io.github.pwpp08.notes.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OwnKeyTest {
    @get:Rule val files = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val person = MutableStateFlow<String?>("jo")
    private val file by lazy { File(files.root, "session.json.key") }

    /** Turns every bit around, which is enough to see that nothing is written as it is. */
    private object Flip : OwnKey.Safe {
        override fun lock(open: ByteArray) = open.map { it.toInt().inv().toByte() }.toByteArray()
        override fun unlock(locked: ByteArray) = lock(locked)
    }

    private fun key() = OwnKey(file, person, scope, Flip)

    @After fun end() = scope.cancel()

    @Test fun aKeyIsRememberedButNotReadable() = runBlocking {
        val first = key()
        assertNull(first.get())
        first.keep(KEY)
        assertEquals(KEY, key().get()?.value)
        assertEquals("the same key can read the same uploads", first.get()?.tag, key().get()?.tag)
        assertFalse(file.readText().contains(KEY))
        assertFalse("${first.get()}".contains(KEY))
        val before = first.get()?.tag
        first.keep(KEY + "2")
        assertNotEquals(before, first.get()?.tag)
        first.remove()
        assertNull(first.get())
        assertNull(key().get())
    }

    @Test fun itGoesWithWhoeverEnteredIt() = runBlocking {
        val key = key()
        key.keep(KEY)
        person.value = "somebody else"
        assertNull("nobody uses another person's key, not even for a moment", key.get())
        withTimeout(10_000) { key.isSet.first { it == false } }
        // Before the first one is back, or nobody would have noticed the other.
        withTimeout(10_000) { while (file.exists()) kotlinx.coroutines.delay(10) }
        person.value = "jo"

        key.keep(KEY)
        person.value = null
        withTimeout(10_000) { while (file.exists()) kotlinx.coroutines.delay(10) }
        assertThrows(TutorProblem::class.java) { runBlocking { key.keep(KEY) } }
        Unit
    }

    @Test fun aBrokenFileIsNoKey() = runBlocking {
        file.writeText("nonsense")
        assertNull(key().get())
        assertFalse(file.exists())
    }

    @Test fun copyingMayAddSpaces() {
        assertEquals(KEY, OwnKey.tidy(" ${KEY.take(9)}\n${KEY.drop(9)} "))
        for (wrong in listOf("", "short", "$KEY\u00e9", "https://aistudio.google.com/apikey")) assertNull(OwnKey.tidy(wrong))
    }

    private companion object {
        const val KEY = "AQ.made-up-key-for-tests_0123456789"
    }
}
