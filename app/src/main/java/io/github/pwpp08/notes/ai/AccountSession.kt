package io.github.pwpp08.notes.ai

import io.github.pwpp08.notes.sync.Session
import java.io.IOException

/** The same sign-in, the way sync wants it. */
class AccountSession(private val account: Account) : Session {
    override val url get() = account.backend.url
    override val key get() = account.backend.key
    override val userId get() = account.userId

    override suspend fun token() = try {
        account.token()
    } catch (e: TutorProblem) {
        // Being signed out gives null, so this is only ever a server out of reach.
        throw IOException(e)
    }

    override fun forget() = account.forget()
}
