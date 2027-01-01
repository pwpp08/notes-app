package io.github.pwpp08.notes.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import java.text.Normalizer
import java.util.UUID

enum class FolderColor(private val said: String) { Blue(english("Blue")), Green(english("Green")), Orange(english("Orange")); val label get() = tr(said) }

enum class DocType(private val said: String) {
    Canvas(english("Canvas")), Notebook(english("Notebook")), Pdf("PDF");
    val label get() = tr(said)

    /** Sheets of paper on a desk, rather than one without edges. */
    val paged get() = this != Canvas
}

/** The color around a notebook's pages. */
enum class Desk(private val said: String) { Plain(english("Plain")), Sky(english("Sky")), Amber(english("Amber")); val label get() = tr(said) }

enum class ThemeChoice(private val said: String) { System(english("System")), Light(english("Light")), Dark(english("Dark")); val label get() = tr(said) }

/**
 * Anything that can be named, moved to the trash and, later, synced. Ids are made on the
 * tablet and [changedAt] moves with every change, so two devices can be merged in step 9.
 */
sealed interface Item {
    val id: String
    val name: String
    val changedAt: Long
    val trashedAt: Long?
}

@Entity(tableName = "spaces")
data class Space(
    @PrimaryKey override val id: String,
    override val name: String,
    /** File name in the pictures folder, or null for the drawn picture. */
    val picture: String? = null,
    val createdAt: Long,
    override val changedAt: Long = createdAt,
    override val trashedAt: Long? = null,
) : Item

/** A folder sits directly in its space when [parentId] is null, otherwise inside another folder. */
@Entity(tableName = "folders")
data class Folder(
    @PrimaryKey override val id: String,
    val spaceId: String,
    val parentId: String?,
    override val name: String,
    val color: FolderColor,
    val pinned: Boolean = false,
    val createdAt: Long,
    override val changedAt: Long = createdAt,
    override val trashedAt: Long? = null,
    /** Custom or palette folder color as ARGB, or null to use [color]. */
    val colorArgb: Int? = null,
    /** Icon key for the folder, or null for the default folder icon. */
    val icon: String? = null,
) : Item

@Entity(tableName = "docs")
data class Doc(
    @PrimaryKey override val id: String,
    val spaceId: String,
    val folderId: String?,
    override val name: String,
    val type: DocType,
    val createdAt: Long,
    /** When its content last changed. Renaming and moving do not count. */
    val editedAt: Long = createdAt,
    override val changedAt: Long = createdAt,
    override val trashedAt: Long? = null,
    /** Null means plain. */
    val desk: Desk? = null,
    /** An imported PDF's file name in filesDir/pdfs. */
    val pdf: String? = null,
    /** What its handwriting is read as, "en" or "hu". Null means the tablet's own language. */
    val language: String? = null,
    /** What the pen's button does here, by the name of a PenButton. Null means as chosen in the settings. */
    val penButton: String? = null,
    @ColumnInfo(defaultValue = "0")
    val starred: Boolean = false,
    /** Cover key or color for a notebook, or null for the default look. */
    val cover: String? = null,
    /** Which way its pages follow each other, by the key of a PageFlow. Null means one below the other. */
    val layout: String? = null,
) : Item

/**
 * A PDF that is at hand in a notebook, with a tab of its own over the page. Both are documents and
 * live on when this goes. Taken off and added again it is a new row, because a deleted one stays deleted.
 */
@Entity(tableName = "attachments", indices = [Index("docId"), Index("pdfId")])
data class Attachment(
    @PrimaryKey val id: String,
    val docId: String,
    val pdfId: String,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/** A set of rows to save or delete together. */
data class Rows(
    val spaces: List<Space> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val docs: List<Doc> = emptyList(),
) {
    operator fun plus(other: Rows) =
        Rows(spaces + other.spaces, folders + other.folders, docs + other.docs)
}

/** Everything stored, and the rules for what is where. [rows] includes what is in the trash. */
class Library(val rows: Rows, val userName: String = "", val theme: ThemeChoice = ThemeChoice.System, val attachments: List<Attachment> = emptyList()) {
    private val allFolders = rows.folders.associateBy { it.id }

    val spaces = rows.spaces.filter { it.trashedAt == null }.sortedBy { it.createdAt }
    private val spaceIds = spaces.map { it.id }.toSet()

    // Trashing a folder or space marks only that one; what is inside goes out of sight with it.
    val folders = rows.folders.filter { f -> f.spaceId in spaceIds && chain(f.id).let { c -> c.isNotEmpty() && c.all { it.trashedAt == null } } }
        .sortedBy { it.createdAt }
    private val folderIds = folders.map { it.id }.toSet()
    val docs = rows.docs.filter { it.trashedAt == null && isLive(it.spaceId, it.folderId) }

    val trash: List<Item> =
        (rows.spaces + rows.folders + rows.docs).filter { it.trashedAt != null }.sortedByDescending { it.trashedAt }

    val recents = docs.sortedByDescending { it.editedAt }
    val starred = recents.filter { it.starred }
    val pinned = folders.filter { it.pinned }

    /** The folder and all above it, outermost first. Empty when one of them no longer exists. */
    private fun chain(folderId: String): List<Folder> {
        val chain = mutableListOf<Folder>()
        var next: String? = folderId
        while (next != null) {
            val folder = allFolders[next]
            if (folder == null || folder in chain) return emptyList()
            chain.add(0, folder)
            next = folder.parentId
        }
        return chain
    }

    private fun isLive(spaceId: String, folderId: String?) =
        spaceId in spaceIds && (folderId == null || folderId in folderIds)

    fun space(id: String) = spaces.find { it.id == id }
    fun folder(id: String) = folders.find { it.id == id }
    fun doc(id: String) = docs.find { it.id == id }

    /** The PDFs at hand in [doc], in the order they were added. Two tablets may each have added the same one. */
    fun attached(doc: Doc): List<Doc> =
        attachments.filter { it.docId == doc.id }.sortedWith(compareBy({ it.createdAt }, { it.id })).mapNotNull { doc(it.pdfId) }.distinct()

    /** Where the tabs over [open] belong: to itself, or to the notebook it was opened [from]. */
    fun homeOf(open: Doc, from: Doc?): Doc? = if (open.type != DocType.Pdf) open else from?.takeIf { open in attached(it) }

    fun path(folderId: String?) = folderId?.let(::chain).orEmpty()

    fun foldersIn(spaceId: String, folderId: String?) =
        folders.filter { it.spaceId == spaceId && it.parentId == folderId }

    fun docsIn(spaceId: String, folderId: String?) =
        docs.filter { it.spaceId == spaceId && it.folderId == folderId }

    fun itemCount(folder: Folder) =
        foldersIn(folder.spaceId, folder.id).size + docsIn(folder.spaceId, folder.id).size

    /** "University / Year 1". */
    fun where(spaceId: String, folderId: String?) =
        (listOfNotNull(space(spaceId)?.name) + path(folderId).map { it.name }).joinToString(" / ")

    fun where(item: Item) = when (item) {
        is Space -> tr("Space")
        is Folder -> where(item.spaceId, item.parentId)
        is Doc -> where(item.spaceId, item.folderId)
    }

    /** Matches every word typed, in any order, ignoring capitals and accents. */
    fun search(text: String): List<Item> {
        val words = plain(text).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return (spaces + folders + recents).filter { item -> plain(item.name).let { n -> words.all { it in n } } }
    }

    /** "Untitled Canvas", then "Untitled Canvas (2)" and so on. */
    fun untitled(type: DocType): String {
        val base = tr("Untitled {0}", type.label)
        val taken = docs.map { it.name }.toSet()
        return if (base !in taken) base
        else generateSequence(2) { it + 1 }.map { "$base ($it)" }.first { it !in taken }
    }

    // Each change below returns the rows it touches, for the store to save in one go.

    fun renamed(item: Item, name: String, now: Long) = when (item) {
        is Space -> Rows(spaces = listOf(item.copy(name = name, changedAt = now)))
        is Folder -> Rows(folders = listOf(item.copy(name = name, changedAt = now)))
        is Doc -> Rows(docs = listOf(item.copy(name = name, changedAt = now)))
    }

    fun trashed(item: Item, now: Long) = marked(item, now, now)

    private fun marked(item: Item, trashedAt: Long?, now: Long) = when (item) {
        is Space -> Rows(spaces = listOf(item.copy(trashedAt = trashedAt, changedAt = now)))
        is Folder -> Rows(folders = listOf(item.copy(trashedAt = trashedAt, changedAt = now)))
        is Doc -> Rows(docs = listOf(item.copy(trashedAt = trashedAt, changedAt = now)))
    }

    /** Folders that [item] cannot move into: itself and everything inside it. */
    fun blockedFor(item: Item): Set<String> =
        if (item is Folder) folders.filter { item in chain(it.id) }.map { it.id }.toSet() else emptySet()

    fun moved(item: Item, spaceId: String, folderId: String?, now: Long): Rows = when (item) {
        is Space -> Rows()
        is Doc -> Rows(docs = listOf(item.copy(spaceId = spaceId, folderId = folderId, changedAt = now)))
        is Folder -> {
            require(folderId == null || chain(folderId).none { it.id == item.id }) { "A folder cannot go inside itself" }
            val top = Rows(folders = listOf(item.copy(spaceId = spaceId, parentId = folderId, changedAt = now)))
            // What is inside keeps its place, but has to follow into another space.
            if (item.spaceId == spaceId) top else top + inside(item.id, stopAtTrash = false).let { r ->
                Rows(
                    folders = r.folders.map { it.copy(spaceId = spaceId, changedAt = now) },
                    docs = r.docs.map { it.copy(spaceId = spaceId, changedAt = now) },
                )
            }
        }
    }

    /** Puts [item] back where it was, or as near as still exists. */
    fun restored(item: Item, now: Long): Rows = when (item) {
        is Space -> marked(item, null, now)
        is Folder -> nearest(item.spaceId, item.parentId).let { (space, folder) ->
            moved(item.copy(trashedAt = null), space, folder, now)
        }
        is Doc -> nearest(item.spaceId, item.folderId).let { (space, folder) ->
            moved(item.copy(trashedAt = null), space, folder, now)
        }
    }

    private fun nearest(spaceId: String, folderId: String?): Pair<String, String?> =
        if (spaceId in spaceIds) spaceId to folderId.takeIf { isLive(spaceId, it) } else (spaces.firstOrNull()?.id ?: spaceId) to null

    /**
     * The rows that go when [item] is deleted for good. Things inside it that were trashed
     * on their own stay in the trash, where they can still be restored.
     */
    fun deleted(item: Item): Rows = when (item) {
        is Doc -> Rows(docs = listOf(item))
        is Folder -> Rows(folders = listOf(item)) + inside(item.id, stopAtTrash = true)
        is Space -> rows.folders.filter { it.spaceId == item.id && it.parentId == null && it.trashedAt == null }
            .fold(Rows(listOf(item), docs = rows.docs.filter { it.spaceId == item.id && it.folderId == null && it.trashedAt == null })) { all, f ->
                all + Rows(folders = listOf(f)) + inside(f.id, stopAtTrash = true)
            }
    }

    private fun inside(folderId: String, stopAtTrash: Boolean): Rows {
        fun keep(item: Item) = !stopAtTrash || item.trashedAt == null
        val folders = rows.folders.filter { it.parentId == folderId && keep(it) }
        val docs = rows.docs.filter { it.folderId == folderId && keep(it) }
        return folders.fold(Rows(folders = folders, docs = docs)) { all, f -> all + inside(f.id, stopAtTrash) }
    }
}

private val marks = Regex("\\p{M}+")
private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase()

fun newId(): String = UUID.randomUUID().toString()
