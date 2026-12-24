package io.github.pwpp08.notes.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.sync.Sync
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupDialog(backups: Backups, onClose: () -> Unit, onSignIn: () -> Unit) {
    val state by backups.state.collectAsState()
    var deleting by remember { mutableStateOf(false) }
    val opened = state.opened
    DisposableEffect(Unit) { onDispose { backups.forgetMessage() } }
    when {
        opened != null -> RestoreDialog(opened, state.busy, backups)
        deleting -> DeleteAccountDialog(backups.sync!!) { deleting = false }
        else -> NotesDialog("Backup and sync", onClose) {
            backups.sync?.let { SyncPart(it, onSignIn) { deleting = true } }
            BackupPart(backups, state)
        }
    }
}

@Composable
private fun BackupPart(backups: Backups, state: Backups.State) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(backups::saveTo) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(backups::open) }
    val free = state.busy == null
    Txt("Backup", style = NotesType.bodyStrong)
    Txt(
        "One file with every note, picture and PDF. Keep it on your computer or in Google Drive, and open it here to get everything back.",
        color = colors.ink2, maxLines = 5,
    )
    Txt(
        state.busy ?: state.message ?: state.lastSaved?.let { "Last backup: ${moment(it)}" } ?: "No backup yet",
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        NotesType.caption, colors.ink3, maxLines = 3,
    )
    WideButton("Save a backup", { save.launch("Notes backup ${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())}.zip") }, free)
    QuietButton("Restore from a backup", free) { open.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
    if (state.canGoBack) QuietButton("Undo the last restore", free) { backups.goBack() }
}

@Composable
private fun RestoreDialog(opened: Backup.Opened, busy: String?, backups: Backups) =
    NotesDialog("Restore this backup?", backups::cancel) {
        val summary = opened.summary
        val count = if (summary.docs == 1) "1 document" else "${summary.docs} documents"
        Txt("Saved ${moment(summary.createdAt)}, with $count.", maxLines = 3)
        val elsewhere = if (backups.sync == null || backups.sync.state.collectAsState().value == Sync.State.SignedOut) "" else " Your other tablets will change too."
        Txt(
            "It replaces all notes on this tablet.$elsewhere What is here now is kept aside, so you can undo this.",
            color = colors.ink2, maxLines = 5,
        )
        WideButton(busy ?: "Restore", backups::restore, busy == null)
    }

@Composable
private fun SyncPart(sync: Sync, onSignIn: () -> Unit, onDelete: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val state by sync.state.collectAsState()
    val scope = rememberCoroutineScope()
    Txt("Sync", style = NotesType.bodyStrong)
    Txt(
        when (val s = state) {
            Sync.State.SignedOut -> "Sign in to have the same notes on all your tablets."
            Sync.State.Working -> "Syncing\u2026"
            is Sync.State.Done -> "Everything is synced. Last checked ${moment(s.at)}."
            Sync.State.Offline -> "No connection. You can keep writing, and it syncs once you are back online."
            Sync.State.OtherAccount -> "The notes on this tablet belong to another account. Adding them puts them in the account you are signed in to now."
            Sync.State.Failed -> "Syncing did not work. Your notes are safe on this tablet."
        },
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = colors.ink2, maxLines = 5,
    )
    when (state) {
        Sync.State.SignedOut -> QuietButton("Sign in", onClick = onSignIn)
        Sync.State.OtherAccount -> QuietButton("Add them to this account") { scope.launch { sync.useThisAccount() } }
        else -> {
            QuietButton("Sync now", state != Sync.State.Working) { scope.launch { sync.run() } }
            QuietButton("Delete account", state != Sync.State.Working, colors.red, onDelete)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

@Composable
private fun DeleteAccountDialog(sync: Sync, onClose: () -> Unit) = NotesDialog("Delete your account?", onClose) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Txt(
        "This deletes your account and every synced note from the server. It cannot be undone. The notes on this tablet stay, and stop syncing.",
        color = colors.ink2, maxLines = 6,
    )
    if (failed) Txt("The account could not be deleted. Check your connection and try again.", color = colors.red, maxLines = 3)
    WideButton(if (busy) "Deleting\u2026" else "Delete account", {
        busy = true
        scope.launch {
            failed = !sync.deleteAccount()
            busy = false
            if (!failed) onClose()
        }
    }, !busy)
}

@Composable
internal fun QuietButton(text: String, enabled: Boolean = true, color: Color = colors.ink, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button).border(1.dp, colors.line, NotesShapes.button)
        .clickable(enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Txt(text, color = if (enabled) color else colors.onDisabled) }

private fun moment(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))
