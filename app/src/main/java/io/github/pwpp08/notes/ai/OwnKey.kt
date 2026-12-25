package io.github.pwpp08.notes.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Gemini key a person brought themselves, so that the tutor and transcribing use their own
 * limit at Google. It is a secret: encrypted, in a file that belongs to no backup and no sync,
 * and it goes with whoever entered it when they sign out. Never put it in a log or an error.
 */
class OwnKey(private val file: File, private val userId: StateFlow<String?>, scope: CoroutineScope, private val safe: Safe) {
    /** Keeps the file unreadable to anyone who only has the file. */
    interface Safe {
        fun lock(open: ByteArray): ByteArray
        fun unlock(locked: ByteArray): ByteArray
    }

    /** [tag] tells keys apart without saying anything about them. */
    class Saved(val value: String, val tag: String, internal val userId: String) {
        override fun toString() = "a key"
    }

    private class Held(val key: Saved?)

    // Null until the file has been read.
    private val held = MutableStateFlow<Held?>(null)
    private val turn = Mutex()

    /** Whether the person who is signed in has a key here. Null while that is being looked up. */
    val isSet: StateFlow<Boolean?> = combine(held, userId) { h, id -> h?.let { it.key != null && it.key.userId == id } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            // A key entered before this gets its turn is newer than the file it would read.
            turn.withLock { if (held.value == null) held.value = Held(withContext(Dispatchers.IO) { read() }) }
            userId.collect { id -> turn.withLock { if (held.value?.key?.let { it.userId != id } == true) erase() } }
        }
    }

    /** The key to send along, or null when the server's is to be used. */
    suspend fun get(): Saved? = held.first { it != null }!!.key?.takeIf { it.userId == userId.value }

    suspend fun keep(value: String): Unit = turn.withLock {
        val id = userId.value ?: throw TutorProblem(tr("Sign in first."), signIn = true)
        val made = Saved(value, UUID.randomUUID().toString(), id)
        try {
            withContext(Dispatchers.IO) {
                val fresh = File(file.path + ".new")
                fresh.writeBytes(safe.lock(JSONObject().put("user", id).put("key", value).put("tag", made.tag).toString().toByteArray()))
                if (!fresh.renameTo(file)) throw IOException("The key could not be moved into place")
            }
        } catch (e: Exception) {
            Log.w("OwnKey", "Not saved: ${e.javaClass.name}")
            throw TutorProblem(tr("The key could not be saved on this device."))
        }
        held.value = Held(made)
    }

    suspend fun remove(): Unit = turn.withLock { erase() }

    private suspend fun erase() {
        withContext(Dispatchers.IO) { file.delete() }
        held.value = Held(null)
    }

    private fun read(): Saved? = try {
        if (!file.exists()) null else JSONObject(String(safe.unlock(file.readBytes()))).run { Saved(getString("key"), getString("tag"), getString("user")) }
    } catch (e: Exception) {
        // Android can lose what it was encrypted with, for example after a repair. JSON errors quote what they read.
        Log.w("OwnKey", "Not readable: ${e.javaClass.name}")
        file.delete()
        null
    }

    companion object {
        /** Spaces and line ends slip in when copying. Null when this can't be a key. */
        fun tidy(text: String): String? = text.filterNot { it.isWhitespace() }.takeIf { Regex("[A-Za-z0-9_.-]{20,300}").matches(it) }
    }
}

/** Encrypts with a key that never leaves Android's own key store. */
class AndroidSafe : OwnKey.Safe {
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(NAME, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    override fun lock(open: ByteArray): ByteArray = Cipher.getInstance(KIND).run {
        init(Cipher.ENCRYPT_MODE, secret())
        iv + doFinal(open)
    }

    override fun unlock(locked: ByteArray): ByteArray = Cipher.getInstance(KIND).run {
        init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, locked, 0, IV))
        doFinal(locked, IV, locked.size - IV)
    }

    private companion object {
        const val NAME = "own-gemini-key"
        const val KIND = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
