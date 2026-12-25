package io.github.pwpp08.notes.crash

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.backup.QuietButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** Shows the whole report before anything is done with it. Nothing leaves the device but by the person's own app. */
@Composable
fun CrashDialog(report: String, onClose: () -> Unit, onDelete: () -> Unit) = NotesDialog(tr("Notely closed by itself"), onClose) {
    val context = LocalContext.current
    Txt(
        tr("Sorry about that. What you wrote is saved. This report helps to find out why, and nobody gets it unless you share it. " +
            "Send it to the person who gave you Notely."),
        color = colors.ink2, maxLines = 7,
    )
    Box(Modifier.fillMaxWidth().heightIn(max = 180.dp).background(colors.page, NotesShapes.control).verticalScroll(rememberScrollState()).padding(12.dp)) {
        Txt(report, style = NotesType.caption, color = colors.ink3, maxLines = Int.MAX_VALUE)
    }
    WideButton(tr("Share the report"), {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, tr("Notely crash report")).putExtra(Intent.EXTRA_TEXT, report)
        context.startActivity(Intent.createChooser(send, null))
        onClose()
    })
    QuietButton(tr("Delete the report"), onClick = onDelete)
}
