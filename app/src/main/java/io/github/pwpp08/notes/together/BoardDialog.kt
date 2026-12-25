package io.github.pwpp08.notes.together

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ai.Entry
import io.github.pwpp08.notes.backup.QuietButton
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** Null where nothing can be shared. */
val LocalBoards = staticCompositionLocalOf<Boards?> { null }

/** "ABCD EFGH", which is easier to read out. */
internal fun spaced(code: String) = code.chunked(4).joinToString(" ")

/** Runs one thing at a time and keeps what went wrong, for the dialogs below. */
private class Work(private val run: (suspend () -> Unit) -> Unit) {
    var busy by mutableStateOf(false)
    var problem by mutableStateOf<String?>(null)

    operator fun invoke(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        run {
            try {
                block()
            } catch (e: BoardProblem) {
                problem = e.message
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun rememberWork(): Work {
    val scope = rememberCoroutineScope()
    return remember { Work { scope.launch { it() } } }
}

/** Shares a document, or shows its code and who is on it. */
@Composable
fun ShareBoardDialog(doc: Doc, boards: Boards, me: String, onAccount: () -> Unit, onClose: () -> Unit) = NotesDialog(tr("Write together"), onClose) {
    val user by boards.signedIn.collectAsState()
    val shared = boards.shared.collectAsState().value[doc.id]
    val context = LocalContext.current
    val work = rememberWork()
    when {
        user == null -> SignInFirst(onAccount)
        shared == null -> {
            Txt(tr("Others can open \u201C{0}\u201D with a code and write on it with you. They see all of it, and everybody keeps a copy.", doc.name), color = colors.ink2, maxLines = 6)
            Txt(tr("Recordings and other documents on it stay with you."), style = NotesType.caption, color = colors.ink3, maxLines = 3)
        }
        else -> {
            Txt(tr("Others enter this code under Join a shared page:"), color = colors.ink2, maxLines = 3)
            Box(Modifier.fillMaxWidth().background(colors.page, NotesShapes.button).padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                Txt(spaced(shared.code), Modifier.semantics { contentDescription = tr("Code {0}", spaced(shared.code)) }, NotesType.greeting)
            }
            Txt(status(shared), color = if (shared.offline || shared.full) colors.red else colors.ink2, maxLines = 4)
        }
    }
    work.problem?.let { Txt(it, color = colors.red, maxLines = 4) }
    if (user != null && shared == null) WideButton(if (work.busy) tr("One moment\u2026") else tr("Get a code"), { work { boards.start(doc, me) } }, !work.busy)
    if (shared != null) {
        WideButton(tr("Send the code"), {
            val text = tr("Write with me on \u201C{0}\u201D in Notely. The code is {1}", doc.name, spaced(shared.code))
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        })
        QuietButton(if (shared.own) tr("Stop sharing") else tr("Leave"), !work.busy, colors.red) { work { boards.leave(doc.id) } }
    }
}

internal fun status(shared: Boards.Sharing) = when {
    shared.full -> tr("The page is too full to share more. What you write now stays on this device.")
    shared.offline -> tr("The others can't be reached. You can go on writing, and it is sent later.")
    shared.people.isEmpty() -> tr("Nobody else is here right now.")
    else -> tr("Here now: {0}", shared.people.joinToString())
}

@Composable
private fun SignInFirst(onAccount: () -> Unit) {
    Txt(tr("Writing together needs an account, for you and for the others."), color = colors.ink2, maxLines = 4)
    WideButton(tr("Sign in"), onAccount)
}

/** Asks for the code of somebody's page. [onJoin] opens it. */
@Composable
fun JoinBoardDialog(boards: Boards, onAccount: () -> Unit, onClose: () -> Unit, onJoin: suspend (code: String) -> Unit) = NotesDialog(tr("Join a shared page"), onClose) {
    val user by boards.signedIn.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }
    val work = rememberWork()
    if (user == null) SignInFirst(onAccount)
    else {
        Txt(tr("Whoever shares the page finds its code under Write together."), color = colors.ink2, maxLines = 3)
        Entry(tr("Code"), code, KeyboardType.Text, KeyboardCapitalization.Characters) { code = it.take(20) }
        work.problem?.let { Txt(it, color = colors.red, maxLines = 4) }
        WideButton(if (work.busy) tr("One moment\u2026") else tr("Join"), { work { onJoin(code) } }, !work.busy && code.count(Char::isLetterOrDigit) == 8)
    }
}
