package io.github.pwpp08.notes.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NvidiaTrialTest {
    @get:Rule val files = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val person = MutableStateFlow<String?>("jo")

    private object Plain : OwnKey.Safe {
        override fun lock(open: ByteArray) = open
        override fun unlock(locked: ByteArray) = locked
    }

    private fun trial() = NvidiaTrial(File(files.root, "choice"), File(files.root, "key"), person, scope, Plain)

    @After fun end() = scope.cancel()

    @Test fun aKeySwitchesItOn() = runBlocking {
        val trial = trial()
        assertNull("without a key Gemini answers", trial.now())
        trial.keep(KEY)
        assertEquals(NvidiaModel.Nemotron, trial.now()?.second)
        trial.use(NvidiaModel.Qwen)
        assertEquals(NvidiaModel.Qwen, trial.now()?.second)
        assertEquals("the choice is remembered", NvidiaModel.Qwen, trial().model.value)
        trial.use(null)
        assertNull(trial.now())
        assertNull(trial().model.value)
        trial.use(NvidiaModel.Nemotron)
        trial.remove()
        assertNull(trial.now())
        assertNull(trial.model.value)
    }

    private companion object {
        const val KEY = "nvapi-made-up-for-the-test-1234567890"
    }
}
