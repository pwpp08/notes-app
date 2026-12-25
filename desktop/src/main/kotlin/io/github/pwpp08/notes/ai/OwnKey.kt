package io.github.pwpp08.notes.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** On a computer there is no tutor yet, so there is no key of one's own either. This fills its place in the shared account. */
@Suppress("UNUSED_PARAMETER")
class OwnKey(file: File, userId: StateFlow<String?>, scope: CoroutineScope, safe: Safe) {
    interface Safe
    class Saved(val value: String)
}

class AndroidSafe : OwnKey.Safe
