package io.github.pwpp08.notes.sync

import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.LibraryDao
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.flow.first

/**
 * Changes that are fine on their own can clash once merged: two folders moved into each
 * other, or a note put in a folder that was deleted elsewhere. Returns the rows to save so
 * that nothing is out of reach. Every tablet comes to the same answer by itself.
 *
 * [gone] holds folders and spaces deleted for good. One that is merely missing may still be on its way.
 */
fun repaired(rows: Rows, gone: Set<String>, now: Long, newSpace: () -> Space): Rows {
    val spaces = rows.spaces.associateBy { it.id }.toMutableMap()
    if (spaces.values.none { it.trashedAt == null }) {
        val back = spaces.values.maxWithOrNull(compareBy<Space>({ it.trashedAt }, { it.id }))?.copy(trashedAt = null, changedAt = now) ?: newSpace()
        spaces[back.id] = back
    }
    val home = spaces.values.filter { it.trashedAt == null }.minWith(compareBy({ it.createdAt }, { it.id })).id

    val folders = rows.folders.associateBy { it.id }.toMutableMap()
    fun change(folder: Folder, spaceId: String = folder.spaceId, parentId: String? = folder.parentId) {
        if (spaceId != folder.spaceId || parentId != folder.parentId) {
            folders[folder.id] = folder.copy(spaceId = spaceId, parentId = parentId, changedAt = now)
        }
    }
    for (id in folders.keys.sorted()) {
        val folder = folders.getValue(id)
        val seen = mutableSetOf(id)
        var above = folder.parentId
        while (above != null && above != id && seen.add(above)) above = folders[above]?.parentId
        if (above == id || folder.parentId in gone) change(folder, parentId = null)
    }

    // The outermost folder says which space everything inside it is in.
    fun top(folder: Folder): Folder = folder.parentId?.let(folders::get)?.let(::top) ?: folder
    fun settled(spaceId: String) = if (spaceId in gone) home else spaceId
    for (folder in folders.values.toList()) change(folder, spaceId = settled(top(folder).spaceId))

    val docs = rows.docs.map { doc ->
        val folderId = doc.folderId.takeIf { it !in gone }
        val spaceId = folderId?.let(folders::get)?.spaceId ?: settled(doc.spaceId)
        if (folderId == doc.folderId && spaceId == doc.spaceId) doc else doc.copy(folderId = folderId, spaceId = spaceId, changedAt = now)
    }
    return Rows(
        spaces.values.filter { it !in rows.spaces },
        folders.values.filter { it !in rows.folders },
        docs.filterIndexed { i, doc -> doc != rows.docs[i] },
    )
}

suspend fun LibraryDao.repair(gone: Set<String>, now: Long = System.currentTimeMillis()) {
    val rows = Rows(spaces().first(), folders().first(), docs().first())
    val changed = repaired(rows, gone, now) { Space(newId(), tr("My Space"), createdAt = now) }
    if (changed.spaces.isNotEmpty() || changed.folders.isNotEmpty() || changed.docs.isNotEmpty()) save(changed)
}
