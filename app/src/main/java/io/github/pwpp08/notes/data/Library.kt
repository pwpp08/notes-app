package io.github.pwpp08.notes.data

import java.util.UUID

enum class FolderColor { Blue, Green, Orange }

enum class DocType(val label: String) { Canvas("Canvas"), Notebook("Notebook") }

data class Space(val id: String, val name: String)

/** A folder sits directly in its space when [parentId] is null, otherwise inside another folder. */
data class Folder(
    val id: String,
    val spaceId: String,
    val parentId: String?,
    val name: String,
    val color: FolderColor,
    val pinned: Boolean = false,
)

data class Doc(
    val id: String,
    val spaceId: String,
    val folderId: String?,
    val name: String,
    val type: DocType,
    val editedAt: Long,
)

enum class ThemeChoice(val label: String) { System("System"), Light("Light"), Dark("Dark") }

data class Library(
    val userName: String = "",
    val theme: ThemeChoice = ThemeChoice.System,
    val spaces: List<Space> = listOf(Space(id = "my-space", name = "My Space")),
    val folders: List<Folder> = emptyList(),
    val docs: List<Doc> = emptyList(),
) {
    fun space(id: String) = spaces.find { it.id == id }
    fun folder(id: String) = folders.find { it.id == id }
    fun doc(id: String) = docs.find { it.id == id }

    fun foldersIn(spaceId: String, folderId: String?) =
        folders.filter { it.spaceId == spaceId && it.parentId == folderId }

    fun docsIn(spaceId: String, folderId: String?) =
        docs.filter { it.spaceId == spaceId && it.folderId == folderId }

    fun itemCount(folder: Folder) =
        foldersIn(folder.spaceId, folder.id).size + docsIn(folder.spaceId, folder.id).size

    /** The folder and everything above it, outermost first. */
    fun path(folderId: String?): List<Folder> {
        val path = mutableListOf<Folder>()
        var next = folderId?.let(::folder)
        while (next != null && next !in path) {
            path.add(0, next)
            next = next.parentId?.let(::folder)
        }
        return path
    }

    val recents get() = docs.sortedByDescending { it.editedAt }
    val pinned get() = folders.filter { it.pinned }

    /** "Untitled Canvas", then "Untitled Canvas (2)" and so on. */
    fun untitled(type: DocType): String {
        val base = "Untitled ${type.label}"
        val taken = docs.map { it.name }.toSet()
        return if (base !in taken) base
        else generateSequence(2) { it + 1 }.map { "$base ($it)" }.first { it !in taken }
    }
}

fun newId(): String = UUID.randomUUID().toString()
