package io.github.pwpp08.notes.update

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.pwpp08.notes.backup.QuietButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.update.Updates.Step

@Composable
fun UpdateDialog(updates: Updates, onClose: () -> Unit) {
    val state by updates.state.collectAsState()
    val context = LocalContext.current
    // The switch is on a page of Android's settings, which says nothing about how it was left.
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (updates.mayInstall) updates.install()
    }
    val update = state.update
    NotesDialog(if (update == null) "Updates" else "A new version is here", onClose) {
        if (update != null) {
            Txt("Version ${update.name}. You have ${updates.currentName}.", color = colors.ink2, maxLines = 2)
            if (update.notes.isNotEmpty()) Txt(update.notes, maxLines = 12)
        }
        state.message?.let {
            Txt(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (update == null) colors.ink2 else colors.red, maxLines = 5)
        }
        when (state.step) {
            Step.Resting -> {
                Txt("Version ${updates.currentName}", style = NotesType.caption, color = colors.ink3)
                WideButton("OK", onClose)
            }
            Step.Looking -> Txt("Looking for a new version\u2026", color = colors.ink2)
            Step.Found -> {
                WideButton("Download, ${update?.megabytes} MB", updates::fetch)
                QuietButton("Later", onClick = onClose)
            }
            Step.Fetching -> {
                Txt("Downloading, ${(state.progress * 100).toInt()} of 100%", color = colors.ink2)
                Progress(state.progress)
            }
            Step.Ready -> {
                val allowed = updates.mayInstall
                Txt(
                    if (allowed) "Notes closes for a moment while it is replaced. Your notes stay. Open it again afterwards."
                    else "Android asks once whether Notes may install its own updates. Turn the switch on and come back.",
                    color = colors.ink2, maxLines = 4,
                )
                WideButton(if (allowed) "Update now" else "Open the setting", {
                    if (updates.mayInstall) updates.install()
                    else allow.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                })
                QuietButton("Later", onClick = onClose)
            }
            Step.Installing -> Txt("Installing\u2026 Notes closes by itself. Open it again afterwards.", color = colors.ink2, maxLines = 3)
        }
    }
}

@Composable
private fun Progress(done: Float) = Box(
    Modifier.fillMaxWidth().height(6.dp).clip(NotesShapes.button).background(colors.line)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(done, 0f..1f) },
) { Box(Modifier.fillMaxWidth(done).height(6.dp).background(colors.action)) }
