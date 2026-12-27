package io.github.pwpp08.notes

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.pwpp08.notes.ui.NotesApp
import io.github.pwpp08.notes.ui.page.SPen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NotesApplication
        setContent { NotesApp(app.store, app.ink, app.widgets, app.cards, app.tools, app.tutor, app.autoCards, app.voice, app.backups, app.readings, app.updates, app.crashes, app.boards) }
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
