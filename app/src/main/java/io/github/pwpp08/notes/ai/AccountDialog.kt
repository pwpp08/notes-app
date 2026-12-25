package io.github.pwpp08.notes.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.backup.QuietButton
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.PrivacyDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** Signing in, joining with an invite code, or what is left of the month for whoever is signed in. */
@Composable
fun AccountDialog(tutor: Tutor, onClose: () -> Unit) {
    val person by tutor.account.person.collectAsState()
    when (val who = person) {
        null -> SignInDialog(tutor.account, onClose)
        else -> NotesDialog(tr("Account"), onClose) {
            Txt(who.name.ifBlank { who.email }, style = NotesType.bodyStrong)
            if (who.name.isNotBlank()) Txt(who.email, color = colors.ink3)
            MonthLeft(tutor)
            val scope = rememberCoroutineScope()
            WideButton(tr("Sign out"), { scope.launch { tutor.account.signOut() } })
        }
    }
}

@Composable
private fun MonthLeft(tutor: Tutor) {
    var usage by remember { mutableStateOf<Usage?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tutor) {
        try {
            usage = tutor.usage()
        } catch (e: TutorProblem) {
            problem = e.message
        }
    }
    Txt(
        problem ?: usage?.let { tr("{0} of {1} questions used this month", it.used, it.limit) } ?: tr("Looking up this month\u2026"),
        color = colors.ink2, maxLines = 3,
    )
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.key)) {
        val part = usage?.let { if (it.limit > 0) it.used.toFloat() / it.limit else 1f } ?: 0f
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(if (part < 0.9f) colors.blue else colors.red))
    }
}

@Composable
private fun SignInDialog(account: Account, onClose: () -> Unit) {
    var joining by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Not kept when Android closes the app, since that would write it to disk.
    var password by remember { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var adult by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    if (reading) PrivacyDialog { reading = false }

    NotesDialog(if (joining) tr("Join with an invite") else tr("Sign in"), onClose) {
        Choices(listOf(false, true), joining, {
            joining = it
            problem = null
        }) { Txt(if (it) tr("Join") else tr("Sign in")) }
        if (joining) Entry(tr("Your name"), name, KeyboardType.Text, KeyboardCapitalization.Words) { name = it }
        Entry(tr("Email"), email, KeyboardType.Email) { email = it }
        Entry(if (joining) tr("Password, 8 characters or more") else tr("Password"), password, KeyboardType.Password) { password = it }
        if (joining) {
            Entry(tr("Invite code"), invite, KeyboardType.Text, KeyboardCapitalization.Characters) { invite = it }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
                    .clickable(role = Role.Checkbox) { adult = !adult }.semantics { selected = adult },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(24.dp).background(if (adult) colors.action else colors.surface, NotesShapes.key)
                        .border(1.5.dp, if (adult) colors.action else colors.ink3, NotesShapes.key),
                    contentAlignment = Alignment.Center,
                ) { if (adult) Icon(R.drawable.ic_check, tint = colors.onAction, size = 16.dp) }
                Txt(tr("I am 18 or older"))
            }
            Txt(
                tr("Your notes are then copied to the app's server. What you ask the tutor goes to Google's Gemini, so leave out anything private."),
                style = NotesType.caption, color = colors.ink3, maxLines = 4,
            )
            QuietButton(tr("What is stored and shared")) { reading = true }
        }
        problem?.let { Txt(it, color = colors.red, maxLines = 4) }
        val ready = email.isNotBlank() && password.isNotEmpty() && (!joining || (adult && invite.isNotBlank()))
        WideButton(if (busy) tr("One moment\u2026") else if (joining) tr("Join") else tr("Sign in"), {
            busy = true
            problem = null
            scope.launch {
                try {
                    if (joining) account.join(name, email, password, invite, adult) else account.signIn(email, password)
                    onClose()
                } catch (e: TutorProblem) {
                    problem = e.message
                } finally {
                    busy = false
                }
            }
        }, enabled = ready && !busy)
    }
}

@Composable
internal fun Entry(
    label: String, value: String, type: KeyboardType,
    capitals: KeyboardCapitalization = KeyboardCapitalization.None, onChange: (String) -> Unit,
) {
    Txt(label, style = NotesType.caption, color = colors.ink3)
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().semantics { contentDescription = label },
        singleLine = true,
        textStyle = NotesType.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.blue),
        keyboardOptions = KeyboardOptions(capitalization = capitals, autoCorrectEnabled = false, keyboardType = type),
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { input ->
            Box(Modifier.height(48.dp).border(1.dp, colors.line, NotesShapes.button).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) { input() }
        },
    )
}
