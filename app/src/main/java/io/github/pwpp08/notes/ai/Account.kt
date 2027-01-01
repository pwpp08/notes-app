package io.github.pwpp08.notes.ai

import android.util.Log
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Who is signed in. */
data class Person(val id: String, val email: String, val name: String)

/**
 * Signing in with Supabase. The session is a file of its own in a folder that Android never
 * backs up, so it cannot end up in a backup or on another tablet.
 */
class Account(
    val backend: Backend,
    private val file: File,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    safe: OwnKey.Safe = AndroidSafe(),
) {
    private class Session(val person: Person, val access: String, val refresh: String, val endsAt: Long)

    private val session = MutableStateFlow(read())
    private val turn = Mutex()

    val person: StateFlow<Person?> = session.map { it?.person }.stateIn(scope, SharingStarted.Eagerly, session.value?.person)
    val userId: StateFlow<String?> = session.map { it?.person?.id }.stateIn(scope, SharingStarted.Eagerly, session.value?.person?.id)

    /** Beside the session, for the same reason, and gone with it. */
    val ownKey = OwnKey(File(file.path + ".key"), userId, scope, safe)
    val nvidia = NvidiaTrial(File(file.path + ".nvidia"), File(file.path + ".nvidia-key"), userId, scope, safe)

    /** Set when the app's free quota ran out, until the person has been shown how to make a key. */
    val wantsKey = MutableStateFlow(false)

    suspend fun signIn(email: String, password: String): Unit = turn.withLock {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val (status, answer) = call("/auth/v1/token?grant_type=password", body)
        when (status) {
            200 -> keep(answer)
            400 -> throw TutorProblem(tr("That email and password don't match."))
            429 -> throw TutorProblem(tr("Too many tries. Wait a minute and try again."))
            else -> throw TutorProblem(tr("Signing in didn't work. Try again in a minute."))
        }
        Unit
    }

    /** Makes an account and signs in to it. */
    suspend fun join(name: String, email: String, password: String, adult: Boolean) {
        val body = JSONObject().put("name", name.trim()).put("email", email.trim()).put("password", password).put("adult", adult)
        val (status, answer) = call("/functions/v1/join", body)
        if (status != 201) throw TutorProblem(answer.optString("message").ifEmpty { tr("The account could not be made. Try again in a minute.") })
        signIn(email, password)
    }

    suspend fun signOut(): Unit = turn.withLock {
        val old = session.value ?: return@withLock
        forget()
        try {
            call("/auth/v1/logout?scope=local", JSONObject(), old.access)
        } catch (e: TutorProblem) {
            Log.i("Account", "Signed out here only; the server could not be told", e)
        }
    }

    /** A token that is good for at least another minute, or null when nobody is signed in. */
    suspend fun token(): String? = turn.withLock {
        val old = session.value ?: return@withLock null
        if (old.endsAt - now() > 60_000) return@withLock old.access
        val (status, answer) = call("/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", old.refresh))
        when (status) {
            200 -> keep(answer).access
            // The server no longer knows this session.
            400, 401, 403 -> {
                forget()
                null
            }
            else -> throw TutorProblem(tr("The tutor's server is not answering. Try again in a minute."))
        }
    }

    private suspend fun call(path: String, body: JSONObject, token: String? = null): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        try {
            val call = backend.open("POST", path, token).send(body.toString())
            val text = call.body()
            call.responseCode to try { JSONObject(text) } catch (_: JSONException) { JSONObject() }
        } catch (e: IOException) {
            throw offline(e)
        }
    }

    private suspend fun keep(answer: JSONObject): Session {
        val made = try {
            val user = answer.getJSONObject("user")
            val email = user.optString("email")
            Session(
                Person(user.getString("id"), email, user.optJSONObject("user_metadata")?.optString("name").orEmpty()),
                answer.getString("access_token"), answer.getString("refresh_token"),
                now() + answer.getLong("expires_in") * 1000,
            )
        } catch (e: JSONException) {
            throw TutorProblem(tr("The tutor's server is not answering. Try again in a minute."))
        }
        withContext(Dispatchers.IO) { write(made) }
        session.value = made
        return made
    }

    /** Signs out on this tablet only, for when the account itself is gone. */
    fun forget() {
        file.delete()
        session.value = null
    }

    private fun write(s: Session) {
        val json = JSONObject().put("id", s.person.id).put("email", s.person.email).put("name", s.person.name)
            .put("access", s.access).put("refresh", s.refresh).put("endsAt", s.endsAt)
        // A refresh token works once, so half a file would sign the person out.
        val fresh = File(file.path + ".new")
        fresh.writeText(json.toString())
        if (!fresh.renameTo(file)) throw IOException("The session could not be saved")
    }

    private fun read(): Session? = try {
        if (!file.exists()) null else JSONObject(file.readText()).run {
            Session(Person(getString("id"), getString("email"), getString("name")), getString("access"), getString("refresh"), getLong("endsAt"))
        }
    } catch (e: JSONException) {
        Log.w("Account", "The saved session could not be read", e)
        null
    } catch (e: IOException) {
        Log.w("Account", "The saved session could not be read", e)
        null
    }
}
