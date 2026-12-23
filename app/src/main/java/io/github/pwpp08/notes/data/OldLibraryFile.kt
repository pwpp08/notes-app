package io.github.pwpp08.notes.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Reads library.json, where test build 2 kept everything, so an update loses nothing. */
class OldLibraryFile(private val file: File) {
    class Contents(val userName: String, val theme: ThemeChoice, val rows: Rows)

    fun exists() = file.exists()

    fun read(now: Long): Contents {
        val o = JSONObject(file.readText())
        return Contents(
            userName = o.getString("userName"),
            theme = ThemeChoice.valueOf(o.getString("theme")),
            rows = Rows(
                // The list order was the order on screen, so it becomes the order of creation.
                spaces = o.getJSONArray("spaces").objects { i, it ->
                    Space(it.getString("id"), it.getString("name"), createdAt = now + i)
                },
                folders = o.getJSONArray("folders").objects { i, it ->
                    Folder(
                        id = it.getString("id"),
                        spaceId = it.getString("spaceId"),
                        parentId = it.optionalString("parentId"),
                        name = it.getString("name"),
                        color = FolderColor.valueOf(it.getString("color")),
                        pinned = it.getBoolean("pinned"),
                        createdAt = now + i,
                    )
                },
                docs = o.getJSONArray("docs").objects { _, it ->
                    Doc(
                        id = it.getString("id"),
                        spaceId = it.getString("spaceId"),
                        folderId = it.optionalString("folderId"),
                        name = it.getString("name"),
                        type = DocType.valueOf(it.getString("type")),
                        createdAt = it.getLong("editedAt"),
                    )
                },
            ),
        )
    }

    /** Kept under another name rather than deleted. */
    fun retire(suffix: String) {
        file.renameTo(File(file.path + suffix))
    }
}

private fun JSONObject.optionalString(key: String) = if (has(key)) getString(key) else null

private fun <T> JSONArray.objects(read: (Int, JSONObject) -> T) = List(length()) { read(it, getJSONObject(it)) }
