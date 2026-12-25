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
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

private const val MAKE_ONE = "https://build.nvidia.com"

/** The key and the switch for trying NVIDIA's models in the tutor. */
@Composable
fun NvidiaDialog(tutor: Tutor, onClose: () -> Unit) {
    val person by tutor.account.person.collectAsState()
    if (person == null) return AccountDialog(tutor, onClose)
    val nvidia = tutor.account.nvidia
    val isSet by nvidia.key.isSet.collectAsState()
    val model by nvidia.model.collectAsState()
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val web = LocalUriHandler.current

    NotesDialog(tr("NVIDIA trial"), onClose) {
        Txt(tr("With a key from NVIDIA, the tutor asks one of its free models instead of Gemini. Cards, scans and transcribing stay with Gemini."), color = colors.ink2, maxLines = 6)
        Txt(
            tr("NVIDIA records what you send and may use it to improve its products. The tutor sends the whole page around what you circle, so only ask on pages without names or anything private."),
            color = colors.red, maxLines = 8,
        )
        if (isSet == true) {
            Toggle(tr("Use NVIDIA for the tutor"), model != null) { nvidia.use(if (it) NvidiaModel.Nemotron else null) }
            if (model != null) for (some in NvidiaModel.entries.chunked(if (LocalRoom.current.phone) 1 else 2)) {
                Choices(some, model, { nvidia.use(it) }) { Txt(it?.label.orEmpty()) }
            }
            Txt(tr("The tutor can't read added files this way, and Find gives search links only."), style = NotesType.caption, color = colors.ink3, maxLines = 4)
        }
        Button(tr("Get a key from NVIDIA"), { web.openUri(MAKE_ONE) }, icon = R.drawable.ic_globe)
        Entry(if (isSet == true) tr("Another key") else tr("Your key"), key, KeyboardType.Password) {
            key = it
            problem = null
        }
        problem?.let { Txt(it, color = colors.red, maxLines = 4) }
        WideButton(if (busy) tr("Trying the key\u2026") else tr("Save"), {
            busy = true
            problem = null
            scope.launch {
                try {
                    tutor.useNvidiaKey(key)
                    key = ""
                } catch (e: TutorProblem) {
                    problem = e.message
                } finally {
                    busy = false
                }
            }
        }, enabled = key.isNotBlank() && !busy)
        if (isSet == true) Button(tr("Remove my key"), { scope.launch { nvidia.remove() } }, icon = R.drawable.ic_trash_2)
    }
}
