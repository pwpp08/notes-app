package io.github.pwpp08.notes.scan

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.LocalTutor
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.LocalReadings
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sheets in one go. Each takes a few seconds and stays in memory until it is saved. */
private const val MOST_SHEETS = 10

/** Where photos of paper come from. Tests bring their own, since nobody holds a sheet up to a virtual tablet. */
fun interface PaperScanner {
    /** Returns what opens it. [onPhotos] gets one photo for each sheet. */
    @Composable fun remember(onPhotos: (List<Uri>) -> Unit): () -> Unit
}

val LocalPaperScanner = staticCompositionLocalOf { PaperScanner { rememberPaperScanner(it) } }

/**
 * Opens Google's document scanner, which takes the photo, finds the edges of the sheet and puts it
 * straight. It is a part of Google Play; where that is missing, a photo can be picked instead.
 */
@Composable
private fun rememberPaperScanner(onPhotos: (List<Uri>) -> Unit): () -> Unit {
    val activity = LocalActivity.current
    val done by rememberUpdatedState(onPhotos)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MOST_SHEETS)) { if (it.isNotEmpty()) done(it) }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val photos = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty().map { it.imageUri }
        if (photos.isNotEmpty()) done(photos)
    }
    return {
        fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        if (activity == null) pick() else GmsDocumentScanning.getClient(
            // Its filters would take away colors, and its cleaning may take away writing.
            GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(true).setPageLimit(MOST_SHEETS)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE).build(),
        ).getStartScanIntent(activity).addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }.addOnFailureListener {
            Log.w("Scan", "No document scanner here", it)
            pick()
        }
    }
}

private enum class Look(private val said: String) { Paper(english("As on paper")), Mine(english("My handwriting")); val label get() = tr(said) }

/** Shows what became of the photos and how they can be kept: with the ink of the paper, or in the person's own handwriting. */
@Composable
fun ScanDialog(photos: List<Uri>, language: String?, onClose: () -> Unit, onSave: suspend (Scan) -> Unit) = NotesDialog(tr("Scan paper"), onClose, 560.dp) {
    val context = LocalContext.current
    val tutor = LocalTutor.current
    val readings = LocalReadings.current
    val scope = rememberCoroutineScope()
    var sheets by remember { mutableStateOf<List<Sheet>?>(null) }
    var failed by remember { mutableIntStateOf(0) }
    LaunchedEffect(photos) {
        val found = photos.map { sheetOf(context, it) }
        failed = found.count { it == null }
        sheets = found.filterNotNull()
    }
    val all = sheets
    if (all == null) return@NotesDialog Txt(tr("Tracing the ink\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
    if (all.isEmpty()) {
        Txt(if (failed == 1) tr("That photo could not be opened.") else tr("Those photos could not be opened."), maxLines = 2)
        return@NotesDialog WideButton(tr("OK"), onClose)
    }

    var look by remember { mutableStateOf(Look.Paper) }
    var hand by remember { mutableStateOf<Hand?>(null) }
    var mine by remember { mutableStateOf<List<Rewritten>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // Without a connection, or when the questions of the month are used up, the device can still read.
    var online by remember { mutableStateOf(tutor.account.person.value != null) }
    LaunchedEffect(look, attempt, online) {
        if (look != Look.Mine || mine != null) return@LaunchedEffect
        problem = null
        try {
            val own = hand ?: withContext(Dispatchers.Default) { Hand.learn(readings?.written().orEmpty()) }.also { hand = it }
            if (own.isEmpty) return@LaunchedEffect
            val read = all.map { it.read(tutor, readings, Language.of(language) ?: Language.preferred, online) }
            mine = withContext(Dispatchers.Default) { all.zip(read).map { (sheet, texts) -> sheet.traced.rewritten(texts, own) } }
        } catch (e: TutorProblem) {
            problem = e.message
        }
    }

    var at by remember { mutableIntStateOf(0) }
    val written = mine.takeIf { look == Look.Mine }
    val pages = written?.map { it.page } ?: all.map { it.traced }
    val shown = pages[at]
    val picture by produceState<Bitmap?>(null, shown) {
        value = null // Never the old one beside the new words.
        value = shown.picture(context, 1400f)
    }
    val shape = (shown.width / shown.height).coerceIn(0.5f, 2f)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Preview(tr("The paper"), all[at].photo, shape, Modifier.weight(1f))
        Preview(tr("Your page"), picture, shape, Modifier.weight(1f))
    }
    if (all.size > 1) Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        IconButton(R.drawable.ic_chevron_left, tr("Page before"), { if (at > 0) at-- })
        Txt(tr("{0} of {1}", at + 1, all.size), color = colors.ink2)
        IconButton(R.drawable.ic_chevron_right, tr("Next page"), { if (at < all.lastIndex) at++ })
    }
    Choices(Look.entries, look, { look = it }) { Txt(it.label) }
    val own = hand
    val says = when {
        look == Look.Paper -> tr("The strokes and colors of the paper, as ink you can edit.")
        problem != null -> problem.orEmpty()
        own != null && own.isEmpty -> tr("There is too little of your handwriting to learn from. Write a page or two in Notely, or copy the sentences of the handwriting test in Settings.")
        written != null && written.sumOf { it.all } == 0 -> tr("No writing was found, so everything stays as on paper.")
        written != null -> written.let { w ->
            val (done, words) = w.sumOf { it.words } to w.sumOf { it.all }
            (if (done == words) tr("All {0} words are in your handwriting.", words) else tr("{0} of {1} words are in your handwriting. The others stay as on paper, because a letter is missing or the word was not clear.", done, words)) +
                tr(" Check them against the photo.")
        }
        own == null -> tr("Learning your handwriting from your notes\u2026")
        online -> tr("Gemini is reading the photo\u2026")
        else -> tr("Reading on this device\u2026 Gemini reads better, once you sign in.")
    }
    Txt(says, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink2, maxLines = 6)
    if (problem != null && look == Look.Mine) {
        WideButton(tr("Try again"), { attempt++ })
        if (online) WideButton(tr("Read on this device"), { online = false })
    }
    if (failed > 0) Txt(if (failed == 1) tr("1 photo could not be opened.") else tr("{0} photos could not be opened.", failed), color = colors.ink3)
    var saving by remember { mutableStateOf(false) }
    WideButton(if (saving) tr("Saving\u2026") else tr("Save"), {
        saving = true
        val title = all[0].texts?.minByOrNull { it.ink.box.top }?.text
        scope.launch { onSave(Scan(pages, title)) }
    }, !saving && (look == Look.Paper || written != null))
}

@Composable
private fun Preview(name: String, picture: Bitmap?, shape: Float, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Txt(name, style = NotesType.caption, color = colors.ink3)
    Box(Modifier.fillMaxWidth().aspectRatio(shape).clip(NotesShapes.control).border(1.dp, colors.line, NotesShapes.control), Alignment.Center) {
        if (picture != null) Image(remember(picture) { picture.asImageBitmap() }, name, contentScale = ContentScale.Fit)
        else Txt(tr("Drawing\u2026"), color = colors.ink3)
    }
}
