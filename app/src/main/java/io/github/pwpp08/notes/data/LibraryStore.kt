package io.github.pwpp08.notes.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import io.github.pwpp08.notes.pdf.ImportedPdf
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.sync.isFileName
import io.github.pwpp08.notes.ui.page.lying
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The one way in and out of the saved library. Every function returns once its change is on disk. */
class LibraryStore(
    private val context: Context,
    private val dao: LibraryDao,
    private val settings: SharedPreferences,
    private val oldFile: OldLibraryFile,
    val pictures: File,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    /** For whatever else belongs to a document. Called once it is deleted for good. */
    private val onDeleted: suspend (List<Doc>) -> Unit = {},
) {
    val pdfs = Pdfs(context, File(pictures.parentFile, "pdfs"), scope)

    private val you = MutableStateFlow(
        (settings.getString("userName", null) ?: "") to
            ThemeChoice.entries.first { it.name == settings.getString("theme", ThemeChoice.System.name) },
    )

    /** Null for the moment it takes to open the database. */
    val library: StateFlow<Library?> = flow {
        prepare()
        emitAll(combine(dao.spaces(), dao.folders(), dao.docs(), dao.attachments(), you) { spaces, folders, docs, attachments, (name, theme) ->
            Library(Rows(spaces, folders, docs), name, theme, attachments)
        })
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private suspend fun prepare() {
        if (dao.spaceCount() > 0) return
        if (oldFile.exists()) {
            try {
                val old = withContext(Dispatchers.IO) { oldFile.read(now()) }
                dao.save(old.rows)
                setYou(old.userName, old.theme)
                oldFile.retire(".imported")
            } catch (e: Exception) {
                Log.e("LibraryStore", "The old library could not be read; keeping it aside", e)
                oldFile.retire(".unreadable")
            }
        }
        if (dao.spaceCount() == 0) {
            dao.save(Rows(spaces = listOf(Space(newId(), tr("My Space"), createdAt = now()))))
        }
    }

    /** Nobody has named themselves, chosen a look or made anything yet. [setYou] ends it. */
    fun isNew(library: Library) = !settings.contains("userName") && library.rows.docs.isEmpty()

    fun setYou(name: String, theme: ThemeChoice) {
        settings.edit { putString("userName", name).putString("theme", theme.name) }
        you.value = name to theme
    }

    private suspend fun current() = library.filterNotNull().first()

    /** Waits until the new row shows in [library], so the caller can open it straight away. */
    suspend fun addSpace(name: String): Space {
        val space = Space(newId(), name, createdAt = now())
        dao.save(Rows(spaces = listOf(space)))
        library.first { it?.space(space.id) != null }
        return space
    }

    suspend fun addFolder(name: String, color: FolderColor, spaceId: String, parentId: String?, colorArgb: Int? = null, icon: String? = null) {
        dao.save(Rows(folders = listOf(Folder(newId(), spaceId, parentId, name, color, createdAt = now(), colorArgb = colorArgb, icon = icon))))
    }

    suspend fun addDoc(
        name: String,
        type: DocType,
        spaceId: String,
        folderId: String?,
        way: Orientation = Orientation.Portrait,
        paper: Paper? = null,
        paperTint: String? = null,
        cover: String? = null,
    ): Doc {
        val doc = Doc(newId(), spaceId, folderId, name, type, createdAt = now(), cover = cover)
        // A document without pages gets an upright one when it is first opened.
        if (way == Orientation.Portrait && paper == null && paperTint == null) dao.save(Rows(docs = listOf(doc)))
        else dao.save(doc, listOf(Page(newId(), doc.id, 0, now(), paper = paper, paperTint = paperTint).lying(way)))
        library.first { it?.doc(doc.id) != null }
        return doc
    }

    /** Puts a page that somebody shares in the library, or takes it back out of the trash. Its content is here already. */
    suspend fun addShared(id: String, name: String, type: DocType, spaceId: String, folderId: String?) {
        val now = current()
        if (now.doc(id) != null) return
        val existing = now.rows.docs.find { it.id == id }
        if (existing != null) dao.save(now.restored(existing, now()))
        else dao.save(Rows(docs = listOf(Doc(id, spaceId, folderId, name, type, createdAt = now()))))
        library.first { it?.doc(id) != null }
    }

    /** Makes a document of an imported PDF, with one page for each of its pages. */
    suspend fun addPdf(pdf: ImportedPdf, spaceId: String, folderId: String?): Doc {
        val doc = Doc(newId(), spaceId, folderId, pdf.name, DocType.Pdf, createdAt = now(), pdf = pdf.file)
        val pages = pdf.pages.mapIndexed { i, size ->
            Page(newId(), doc.id, i, now(), width = size.width * pdf.scale, height = size.height * pdf.scale, pdfPage = i)
        }
        dao.save(doc, pages)
        library.first { it?.doc(doc.id) != null }
        return doc
    }

    /** Saves a document that was put together elsewhere, with everything on its pages. */
    suspend fun addWhole(doc: Doc, pages: List<Page>, strokes: List<StrokeRow>, items: List<PlacedItem>): Doc {
        dao.save(doc, pages, strokes, items)
        library.first { it?.doc(doc.id) != null }
        return doc
    }

    suspend fun togglePin(folder: Folder) =
        dao.save(Rows(folders = listOf(folder.copy(pinned = !folder.pinned, changedAt = now()))))

    suspend fun toggleStar(doc: Doc) =
        dao.save(Rows(docs = listOf(doc.copy(starred = !doc.starred, changedAt = now()))))

    suspend fun setDesk(doc: Doc, desk: Desk) =
        dao.save(Rows(docs = listOf(doc.copy(desk = desk, changedAt = now()))))

    suspend fun setCover(doc: Doc, cover: String?) =
        dao.save(Rows(docs = listOf(doc.copy(cover = cover, changedAt = now()))))

    suspend fun setLayout(doc: Doc, layout: String?) =
        dao.save(Rows(docs = listOf(doc.copy(layout = layout, changedAt = now()))))

    suspend fun setLanguage(doc: Doc, language: String) =
        dao.save(Rows(docs = listOf(doc.copy(language = language, changedAt = now()))))

    /** Null goes back to the choice in the settings. */
    suspend fun setPenButton(doc: Doc, button: String?) =
        dao.save(Rows(docs = listOf(doc.copy(penButton = button, changedAt = now()))))

    /** Puts PDFs at hand in [doc]. Those that are already there stay as they are. */
    suspend fun attach(doc: Doc, pdfs: List<Doc>) {
        val there = current().attached(doc)
        val at = now()
        dao.putAttachments(pdfs.filter { it !in there }.mapIndexed { i, pdf -> Attachment(newId(), doc.id, pdf.id, at + i) })
        library.first { now -> now == null || now.attached(doc).map { it.id }.containsAll(pdfs.map { it.id }) }
    }

    /** The PDF itself stays in the library. */
    suspend fun detach(doc: Doc, pdf: Doc) = dao.dropAttachment(doc.id, pdf.id)

    suspend fun rename(item: Item, name: String) = dao.save(current().renamed(item, name, now()))

    suspend fun move(item: Item, spaceId: String, folderId: String?) =
        dao.save(current().moved(item, spaceId, folderId, now()))

    suspend fun trash(item: Item) = dao.save(current().trashed(item, now()))

    suspend fun restore(id: String) {
        val library = current()
        library.trash.find { it.id == id }?.let { dao.save(library.restored(it, now())) }
    }

    suspend fun deleteForever(items: List<Item>) {
        val library = current()
        val rows = items.fold(Rows()) { all, item -> all + library.deleted(item) }
        dao.delete(rows)
        onDeleted(rows.docs)
        withContext(Dispatchers.IO) {
            for (space in rows.spaces) space.picture?.takeIf(::isFileName)?.let { File(pictures, it).delete() }
        }
        for (doc in rows.docs) doc.pdf?.let { pdfs.delete(it) }
    }

    /** False when the picture cannot be read. */
    suspend fun setPicture(space: Space, source: Uri): Boolean {
        val file = "${newId()}.jpg"
        try {
            withContext(Dispatchers.IO) { copySquare(source, File(pictures, file)) }
        } catch (e: IOException) {
            Log.w("LibraryStore", "Picture could not be read", e)
            return false
        } catch (e: SecurityException) {
            Log.w("LibraryStore", "Picture may not be read", e)
            return false
        }
        dao.save(Rows(spaces = listOf(space.copy(picture = file, changedAt = now()))))
        withContext(Dispatchers.IO) { space.picture?.takeIf(::isFileName)?.let { File(pictures, it).delete() } }
        return true
    }

    /** Shown at 20dp, so a small square is plenty. */
    private fun copySquare(source: Uri, target: File) {
        val side = 192
        val small = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source)) { d, info, _ ->
            val scale = side.toFloat() / minOf(info.size.width, info.size.height)
            d.setTargetSize(
                maxOf(side, (info.size.width * scale).toInt()),
                maxOf(side, (info.size.height * scale).toInt()),
            )
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val square = Bitmap.createBitmap(small, (small.width - side) / 2, (small.height - side) / 2, side, side)
        pictures.mkdirs()
        target.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }
}
