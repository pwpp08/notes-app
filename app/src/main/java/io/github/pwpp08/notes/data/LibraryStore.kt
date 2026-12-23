package io.github.pwpp08.notes.data

import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Holds the library and saves it after every change. This one small file stands in for the
 * database that arrives with documents in step 2; [load] is then used once to move it over.
 */
class LibraryStore(file: File) {
    private val file = AtomicFile(file)

    var library by mutableStateOf(load())
        private set

    fun update(change: (Library) -> Library) {
        library = change(library)
        save(library)
    }

    private fun load(): Library {
        if (!file.baseFile.exists()) return Library()
        return try {
            decode(JSONObject(file.readFully().decodeToString()))
        } catch (e: Exception) {
            Log.e("LibraryStore", "Library could not be read; keeping a copy", e)
            file.baseFile.copyTo(File(file.baseFile.path + ".unreadable"), overwrite = true)
            Library()
        }
    }

    private fun save(library: Library) {
        val out = file.startWrite()
        try {
            out.write(encode(library).toString().encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }
}

private fun encode(l: Library) = JSONObject().apply {
    put("userName", l.userName)
    put("theme", l.theme.name)
    put("spaces", JSONArray(l.spaces.map { JSONObject().put("id", it.id).put("name", it.name) }))
    put("folders", JSONArray(l.folders.map {
        JSONObject().put("id", it.id).put("spaceId", it.spaceId).putOpt("parentId", it.parentId)
            .put("name", it.name).put("color", it.color.name).put("pinned", it.pinned)
    }))
    put("docs", JSONArray(l.docs.map {
        JSONObject().put("id", it.id).put("spaceId", it.spaceId).putOpt("folderId", it.folderId)
            .put("name", it.name).put("type", it.type.name).put("editedAt", it.editedAt)
    }))
}

private fun decode(o: JSONObject) = Library(
    userName = o.getString("userName"),
    theme = ThemeChoice.valueOf(o.getString("theme")),
    spaces = o.getJSONArray("spaces").objects { Space(it.getString("id"), it.getString("name")) },
    folders = o.getJSONArray("folders").objects {
        Folder(
            id = it.getString("id"),
            spaceId = it.getString("spaceId"),
            parentId = it.optionalString("parentId"),
            name = it.getString("name"),
            color = FolderColor.valueOf(it.getString("color")),
            pinned = it.getBoolean("pinned"),
        )
    },
    docs = o.getJSONArray("docs").objects {
        Doc(
            id = it.getString("id"),
            spaceId = it.getString("spaceId"),
            folderId = it.optionalString("folderId"),
            name = it.getString("name"),
            type = DocType.valueOf(it.getString("type")),
            editedAt = it.getLong("editedAt"),
        )
    },
)

private fun JSONObject.optionalString(key: String) = if (has(key)) getString(key) else null

private fun <T> JSONArray.objects(read: (JSONObject) -> T) = List(length()) { read(getJSONObject(it)) }
