package io.github.pwpp08.notes

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import io.github.pwpp08.notes.ui.NotesApp
import io.github.pwpp08.notes.ui.page.SPen

private val urlPattern = Regex("""https?://\S+""")

internal fun extractSharedUrl(rawText: String?, rawSubject: String? = null): Pair<String, String?>? {
    val text = rawText?.trim().orEmpty()
    val url = urlPattern.find(text)?.value?.trimEnd('.', ',', ';', ')', ']') ?: return null
    val subject = rawSubject?.trim()?.takeIf { it.isNotEmpty() }
    val title = subject ?: text.replace(url, "").trim().takeIf { it.isNotEmpty() }?.take(80)
    return url to title
}

/** The files another app opens Notely with or shares to it, one or many. */
internal fun extractFiles(intent: Intent?): List<Uri> = when (intent?.action) {
    Intent.ACTION_VIEW -> listOfNotNull(intent.data)
    Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
    Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull()
    else -> emptyList()
}

class MainActivity : ComponentActivity() {
    private var incomingFiles by mutableStateOf<List<Uri>>(emptyList())
    private var incomingUrl by mutableStateOf<Pair<String, String?>?>(null)

    private fun handleIntent(intent: Intent?) {
        // Opened again from the recent apps, the files were taken in already and may no longer be read.
        if (intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val files = extractFiles(intent)
        if (files.isNotEmpty()) {
            incomingFiles = files
            return
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            extractSharedUrl(
                intent.getStringExtra(Intent.EXTRA_TEXT),
                intent.getStringExtra(Intent.EXTRA_SUBJECT),
            )?.let { incomingUrl = it }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        val app = application as NotesApplication
        setContent {
            NotesApp(
                app.store, app.ink, app.widgets, app.cards, app.tools, app.tutor, app.autoCards, app.voice,
                app.backups, app.readings, app.updates, app.crashes, app.boards, app.imports,
                incomingFiles = incomingFiles,
                onConsumeIncomingFiles = { incomingFiles = emptyList() },
                incomingUrl = incomingUrl,
                onConsumeIncomingUrl = { incomingUrl = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as NotesApplication).updates.lookNowAndThen()
    }

    override fun dispatchTouchEvent(event: MotionEvent) = super.dispatchTouchEvent(SPen.read(event))

    override fun dispatchGenericMotionEvent(event: MotionEvent) = super.dispatchGenericMotionEvent(SPen.read(event))

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (SPen.readKey(event)) return true
        return super.dispatchKeyEvent(event)
    }
}
