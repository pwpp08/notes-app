package io.github.pwpp08.notes.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

private const val MAKE_ONE = "https://aistudio.google.com/apikey"

/** Comes up by itself when the app's free quota has run out, over whatever was open. */
@Composable
fun OutOfQuota(tutor: Tutor) {
    val wanted by tutor.account.wantsKey.collectAsState()
    if (wanted) OwnKeyDialog(tutor, outOfQuota = true) { tutor.account.wantsKey.value = false }
}

/** Entering, replacing or removing a Gemini key of one's own. Asks to sign in first, since the server only answers people it knows. */
@Composable
fun OwnKeyDialog(tutor: Tutor, outOfQuota: Boolean = false, onClose: () -> Unit) {
    val person by tutor.account.person.collectAsState()
    if (person == null) return AccountDialog(tutor, onClose)
    val isSet by tutor.account.ownKey.isSet.collectAsState()
    // Not kept when Android closes the app, since that would write it to disk.
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val web = LocalUriHandler.current

    NotesDialog(tr("Your own Gemini key"), onClose) {
        if (isSet == true) {
            Txt(tr("Your key is in use on this device. The tutor and transcribing use your own limit at Google."), color = colors.ink2, maxLines = 5)
        } else {
            Txt(
                if (outOfQuota) tr("The app's free quota is used up. To carry on, make a free Gemini key of your own.")
                else tr("With a key of your own, the tutor and transcribing use your own limit at Google."),
                color = colors.ink2, maxLines = 5,
            )
            Txt(tr("1. Tap Get a key from Google and sign in with your Google account."), maxLines = 4)
            Txt(tr("2. Tap Create API key, then copy the key."), maxLines = 4)
            Txt(tr("3. Come back here, paste it below and tap Save."), maxLines = 4)
        }
        Button(tr("Get a key from Google"), { web.openUri(MAKE_ONE) }, icon = R.drawable.ic_globe)
        Entry(if (isSet == true) tr("Another key") else tr("Your key"), key, KeyboardType.Password) {
            key = it
            problem = null
        }
        Txt(
            tr("It is kept encrypted on this device only, so enter it on each of yours. It goes along with what you ask and is not kept on the app's server. Signing out removes it."),
            style = NotesType.caption, color = colors.ink3, maxLines = 5,
        )
        problem?.let { Txt(it, color = colors.red, maxLines = 4) }
        WideButton(if (busy) tr("Trying the key\u2026") else tr("Save"), {
            busy = true
            problem = null
            scope.launch {
                try {
                    tutor.useKey(key)
                    onClose()
                } catch (e: TutorProblem) {
                    problem = e.message
                } finally {
                    busy = false
                }
            }
        }, enabled = key.isNotBlank() && !busy)
        if (isSet == true) Button(tr("Remove my key"), { scope.launch { tutor.account.ownKey.remove() } }, icon = R.drawable.ic_trash_2)
    }
}
