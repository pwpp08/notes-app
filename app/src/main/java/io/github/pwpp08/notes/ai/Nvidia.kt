package io.github.pwpp08.notes.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** A model the server can ask at NVIDIA. The list in supabase/functions/ask/nvidia.ts has to match. */
enum class NvidiaModel(val id: String, val label: String) {
    Nemotron("nvidia/nemotron-3.5-super-vl-120b-a12b", "Nemotron 3.5 Super VL"),
    Qwen("qwen/qwen4-35b-a3b", "Qwen4 35B"),
    InklingMini("thinkingmachines/inkling-2-mini", "Inkling 2 Mini"),
    Lightning30B("nvidia/nemotron-3.5-lightning-30b-a3b", "Nemotron 3.5 Lightning"),
}

/** Specialized NVIDIA endpoints from the architecture spec. */
const val NVIDIA_EMBED_MODEL = "nvidia/nemotron-3.5-embed-1b"
const val NVIDIA_ASR_MODEL = "nvidia/parakeet-tdt-0.6b"

/** The tutor's own questions and 3D visuals. Everything else stays with Gemini. */
internal val NVIDIA_ACTIONS = setOf("next", "find", "explain", "check", "chat", "visual3d")

/**
 * A trial of NVIDIA's free models for the tutor. Entering a key switches it on; without one Gemini
 * answers. The key is kept like the Gemini one, and the switch is a file beside it that names the model.
 */
class NvidiaTrial(private val choice: File, keyFile: File, userId: StateFlow<String?>, scope: CoroutineScope, safe: OwnKey.Safe) {
    val key = OwnKey(keyFile, userId, scope, safe)

    private val chosen = MutableStateFlow(readChoice())

    private fun readChoice(): NvidiaModel? = try {
        if (!choice.exists()) null else choice.readText().let { id -> NvidiaModel.entries.find { it.id == id } }
    } catch (_: IOException) {
        null
    }

    /** The model the tutor is to ask. Null while the switch is off. */
    val model = chosen.asStateFlow()

    init {
        // Whoever signs in next starts with the switch off.
        scope.launch(Dispatchers.IO) { userId.collect { if (it == null) use(null) } }
    }

    fun use(model: NvidiaModel?) {
        if (model == null) choice.delete() else choice.writeText(model.id)
        chosen.value = model
    }

    /** What to send with a question for the tutor, or null when Gemini is to answer it. */
    suspend fun now(): Pair<OwnKey.Saved, NvidiaModel>? {
        val model = chosen.value ?: return null
        return key.get()?.let { it to model }
    }

    /** With a key NVIDIA is who answers, with the model chosen before if there was one. */
    suspend fun keep(value: String) {
        key.keep(value)
        use(chosen.value ?: NvidiaModel.entries.first())
    }

    suspend fun remove() {
        use(null)
        key.remove()
    }
}
