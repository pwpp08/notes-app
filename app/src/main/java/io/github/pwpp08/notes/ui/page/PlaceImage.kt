package io.github.pwpp08.notes.ui.page

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.net.Uri
import android.view.DragEvent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StoredImage
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** Where a snapshot was taken, to go back to. [area] is measured like ink, on [page]. */
class SnapshotSource(val doc: String? = null, val page: String? = null, val area: Bounds? = null, val url: String? = null)

/** Puts a picture on the page around a point of the view, normally its middle, and selects it. */
fun PageView.placeImage(
    image: StoredImage,
    source: SnapshotSource? = null,
    x: Float = width / 2f,
    y: Float = freeHeight / 2f,
): PlacedItem {
    val v = viewport
    val leaf = editor.leafNear(v.toPageX(x), v.toPageY(y))
    val seen = Bounds(v.toPageX(0f), v.toPageY(0f), v.toPageX(width.toFloat()), v.toPageY(freeHeight))
    val paper = leaf.bounds.takeIf { type.paged }
    val box = placeFor(image.width, image.height, v.toPageX(x), v.toPageY(y), seen, paper)
    val now = System.currentTimeMillis()
    return editor.addItem(leaf) { pageId, z ->
        PlacedItem(
            newId(), pageId, z, ItemKind.Image,
            x = box.left - leaf.left, y = box.top - leaf.top, width = box.right - box.left, height = box.bottom - box.top,
            image = image.name,
            sourceDoc = source?.doc, sourcePage = source?.page,
            sourceArea = source?.area?.run { "$left,$top,$right,$bottom" }, sourceUrl = source?.url,
            createdAt = now,
        )
    }.also { editor.selectItem(it.id) }
}

/** Keeps a copy of a snapshot and places it. */
suspend fun PageView.placeImage(bitmap: Bitmap, source: SnapshotSource? = null): PlacedItem =
    placeImage(ImageFiles(context).add(bitmap), source)

/** Keeps a copy of a picture from elsewhere and places it, ready to be cropped. Null when it cannot be read. */
suspend fun PageView.placeImage(from: Uri, x: Float = width / 2f, y: Float = freeHeight / 2f): PlacedItem? =
    ImageFiles(context).add(from)?.let { placeImage(it, null, x, y) }?.also { editor.startCropping(it.id) }

/** The ways to bring in a picture. [copied] is true while the newest thing copied is a picture from another app. */
class PictureTools(val copied: Boolean, val choose: () -> Unit, val paste: () -> Unit)

@Composable
fun rememberPictureTools(view: PageView?, tools: Tools, onNotice: (String) -> Unit): PictureTools {
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val notice by rememberUpdatedState(onNotice)

    suspend fun bring(to: PageView, from: Uri, x: Float = to.width / 2f, y: Float = to.freeHeight / 2f) {
        if (to.placeImage(from, x, y) == null) notice(tr("That picture could not be opened."))
    }

    // Remembered, because Android may close the app while the picker is open.
    var chosen by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { chosen = it }
    LaunchedEffect(view, chosen) {
        val from = chosen ?: return@LaunchedEffect
        if (view == null) return@LaunchedEffect
        while (view.width == 0) withFrameNanos {}
        bring(view, from)
        chosen = null
    }

    DisposableEffect(view, activity) {
        view?.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> event.clipDescription?.hasMimeType("image/*") == true
                DragEvent.ACTION_DROP -> {
                    val pass = activity?.requestDragAndDropPermissions(event)
                    val from = event.clipData.run { List(itemCount) { getItemAt(it).uri } }.filterNotNull()
                    val (x, y) = event.x to event.y
                    val aside = 24 * view.resources.displayMetrics.density
                    scope.launch {
                        from.forEachIndexed { i, uri -> bring(view, uri, x + i * aside, y + i * aside) }
                        pass?.release()
                    }
                    from.isNotEmpty()
                }
                else -> true
            }
        }
        onDispose { view?.setOnDragListener(null) }
    }

    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    var copies by remember { mutableIntStateOf(0) }
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { copies++ }
        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }
    // Android tells what is copied only to the app in front.
    val inFront = LocalWindowInfo.current.isWindowFocused
    val copied = remember(copies, inFront, tools.clipboard) {
        clipboard.primaryClipDescription?.let { it.hasMimeType("image/*") && it.timestamp > tools.copiedAt } == true
    }
    return PictureTools(
        copied,
        choose = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        paste = {
            val from = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (view != null && from != null) scope.launch { bring(view, from) } else notice(tr("That picture could not be opened."))
        },
    )
}
