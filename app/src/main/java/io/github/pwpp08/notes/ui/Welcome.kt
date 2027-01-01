package io.github.pwpp08.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.backup.QuietButton
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

private class Point(val icon: Int, val title: String, val text: String)

private val stays get() = Point(R.drawable.ic_shield_check, tr("Your notes stay here"), tr("They are kept on this device. They go online only when you sign in to sync them."))

private val onTablet get() = listOf(
    Point(R.drawable.ic_pencil, tr("Write with the pen"), tr("A finger moves the page. Scribble over a word to delete it.")),
    Point(R.drawable.ic_lasso, tr("Circle to ask"), tr("Tap Ask tutor, circle a problem and get the next step. This needs an account.")),
    stays,
)

/** Nothing is written on a phone. */
private val onPhone get() = listOf(
    Point(R.drawable.ic_book_open, tr("Read your notes"), tr("Sign in to see what you wrote on your tablet.")),
    Point(R.drawable.ic_gallery_vertical_end, tr("Study your flashcards"), tr("A few minutes a day, wherever you are.")),
    stays,
)

/** The first thing somebody new sees, once. The name can stay empty. */
@Composable
fun Welcome(onStart: (name: String) -> Unit) = Box(
    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()),
    contentAlignment = Alignment.Center,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var reading by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Icon(R.drawable.ic_sparkles, size = 36.dp)
            Txt(tr("Welcome to Notely"), Modifier.semantics { heading() }, NotesType.greeting.copy(textAlign = TextAlign.Center), maxLines = 2)
        }
        for (point in if (LocalRoom.current.viewer) onPhone else onTablet) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(42.dp).background(colors.key, NotesShapes.control), contentAlignment = Alignment.Center) { Icon(point.icon) }
            Column(Modifier.weight(1f)) {
                Txt(point.title, style = NotesType.bodyStrong)
                Txt(point.text, color = colors.ink2, maxLines = 4)
            }
        }
        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            Field(tr("Your name"), name, tr("Shown in the greeting")) { name = it }
            WideButton(tr("Start"), { onStart(name.trim()) })
            QuietButton(tr("What is stored and shared")) { reading = true }
        }
    }
    if (reading) PrivacyDialog { reading = false }
}
