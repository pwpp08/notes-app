package io.github.pwpp08.notes.ui.page

import android.content.ActivityNotFoundException
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.FileProvider
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.scan.LocalPaperScanner
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.voice.Listening
import io.github.pwpp08.notes.voice.Voice
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Everything that can be put into a document from one menu. Null for what cannot be, here. */
class Attaching(
    val pdf: (() -> Unit)?,
    val record: () -> Unit,
    val image: () -> Unit,
    val camera: () -> Unit,
    val scan: () -> Unit,
    val audio: () -> Unit,
    val drawing: () -> Unit,
    val note: () -> Unit,
    val table: (rows: Int, columns: Int) -> Unit,
)

/** The ways in that go through another app and back: the camera, the scanner and the file picker. */
class Bringing(val camera: () -> Unit, val scan: () -> Unit, val audio: () -> Unit)

@Composable
fun rememberBringing(docId: String, view: PageView?, listening: Listening, onNotice: (String) -> Unit): Bringing {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notice by rememberUpdatedState(onNotice)
    // Remembered, because Android may close the app while the camera is open.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var taken by rememberSaveable { mutableStateOf<String?>(null) }
    var scans by rememberSaveable { mutableStateOf<List<Uri>>(emptyList()) }
    var sound by rememberSaveable { mutableStateOf<Uri?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { done ->
        val file = photo?.let(::File)
        photo = null
        if (done) taken = file?.path else file?.delete()
    }
    val scanner = LocalPaperScanner.current.remember { scans = it }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { sound = it }

    // What came back waits here until the page is on the screen again.
    LaunchedEffect(view, taken) {
        val file = taken?.let(::File) ?: return@LaunchedEffect
        val page = view ?: return@LaunchedEffect
        while (page.width == 0) withFrameNanos {}
        if (page.placeImage(Uri.fromFile(file)) == null) notice(tr("That picture could not be opened."))
        file.delete()
        taken = null
    }
    LaunchedEffect(view, scans) {
        if (scans.isEmpty()) return@LaunchedEffect
        val page = view ?: return@LaunchedEffect
        while (page.width == 0) withFrameNanos {}
        val aside = 24 * page.resources.displayMetrics.density
        var failed = false
        scans.forEachIndexed { i, from ->
            val placed = page.placeImage(from, page.width / 2f + i * aside, page.freeHeight / 2f + i * aside)
            // The scanner has cut out the sheet already.
            if (placed == null) failed = true else page.editor.stopCropping()
        }
        if (failed) notice(tr("That picture could not be opened."))
        scans = emptyList()
    }
    LaunchedEffect(view, sound) {
        val from = sound ?: return@LaunchedEffect
        if (view == null) return@LaunchedEffect
        sound = null
        // Not in this effect, which ends when the page does and would leave half a file.
        scope.launch {
            try {
                val recording = bringAudio(context, listening.voice, docId, from)
                if (recording == null) notice(tr("That audio file could not be opened.")) else listening.place(recording)
            } catch (_: Voice.TooLarge) {
                notice(tr("That audio file is too large. The most is 50 MB."))
            }
        }
    }

    return remember(camera, scanner, picker) {
        Bringing(
            camera = {
                val folder = File(context.cacheDir, "camera").apply { mkdirs() }
                val file = File(folder, "photo-${System.currentTimeMillis()}.jpg")
                photo = file.path
                try {
                    camera.launch(FileProvider.getUriForFile(context, context.packageName + ".camera", file))
                } catch (e: ActivityNotFoundException) {
                    Log.w("Attach", "No camera app", e)
                    notice(tr("There is no camera app on this device."))
                }
            },
            scan = scanner,
            audio = { picker.launch(arrayOf("audio/*", "application/ogg")) },
        )
    }
}

private suspend fun bringAudio(context: Context, voice: Voice, docId: String, from: Uri) = try {
    val resolver = context.contentResolver
    val name = resolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    val extension = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,5}")) }
        ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(resolver.getType(from)) ?: "audio"
    resolver.openInputStream(from)?.use { voice.bring(docId, name?.substringBeforeLast('.'), extension, it, ::lengthOf) }
} catch (e: Voice.TooLarge) {
    throw e
} catch (e: IOException) {
    Log.w("Attach", "Audio could not be read", e)
    null
} catch (e: SecurityException) {
    Log.w("Attach", "Audio may not be read", e)
    null
}

/** In milliseconds, or null when there is no sound in it. */
internal fun lengthOf(file: File): Long? {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(file.path)
        if (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == null) null
        else reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    } catch (e: RuntimeException) {
        Log.w("Attach", "Not a sound", e)
        null
    } finally {
        reader.release()
    }
}

/** The button on the toolbar, and its menu. */
@Composable
internal fun AttachTool(attaching: Attaching) = Box {
    var open by remember { mutableStateOf(false) }
    ToolButton(tr("Attach"), R.drawable.ic_paperclip, open) { open = true }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        ToolTray { AttachList(attaching) { open = false } }
    }
}

/** What the menu holds, and after "Table" the grid that asks how large. */
@Composable
internal fun AttachList(attaching: Attaching, onDone: () -> Unit) {
    var sizing by remember { mutableStateOf(false) }
    if (sizing) {
        TableSize { rows, columns ->
            onDone()
            attaching.table(rows, columns)
        }
        return
    }
    @Composable
    fun row(name: String, icon: Int, onClick: () -> Unit) = Row(
        Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon)
        Txt(name)
    }
    @Composable
    fun take(name: String, icon: Int, what: () -> Unit) = row(name, icon) {
        onDone()
        what()
    }
    attaching.pdf?.let { take(tr("PDF"), R.drawable.ic_file_plus, it) }
    take(tr("Voice recording"), R.drawable.ic_mic, attaching.record)
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(colors.line))
    take(tr("Image"), R.drawable.ic_image, attaching.image)
    take(tr("Camera"), R.drawable.ic_camera, attaching.camera)
    take(tr("Document scan"), R.drawable.ic_scan, attaching.scan)
    take(tr("Audio file"), R.drawable.ic_music, attaching.audio)
    take(tr("Drawing"), R.drawable.ic_palette, attaching.drawing)
    take(tr("Sticky note"), R.drawable.ic_sticky_note, attaching.note)
    row(tr("Table"), R.drawable.ic_table) { sizing = true }
}
