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

internal fun extractPdfUri(intent: Intent?): Uri? = when (intent?.action) {
    Intent.ACTION_VIEW -> intent.data
    Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
    else -> null
}

class MainActivity : ComponentActivity() {
    private var incomingPdf by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) extractPdfUri(intent)?.let { incomingPdf = it }
        val app = application as NotesApplication
        setContent {
            NotesApp(
                app.store, app.ink, app.widgets, app.cards, app.tools, app.tutor, app.autoCards, app.voice,
                app.backups, app.readings, app.updates, app.crashes, app.boards,
                incomingPdf = incomingPdf,
                onConsumeIncomingPdf = { incomingPdf = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPdfUri(intent)?.let { incomingPdf = it }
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
