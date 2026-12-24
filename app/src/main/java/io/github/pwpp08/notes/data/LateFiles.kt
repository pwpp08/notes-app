package io.github.pwpp08.notes.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Waits for a file whose row is here already while the file itself is still being downloaded. */
suspend fun File.awaitHere() {
    while (!withContext(Dispatchers.IO) { exists() }) delay(2_000)
}
