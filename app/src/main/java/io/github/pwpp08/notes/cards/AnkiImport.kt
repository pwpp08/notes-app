package io.github.pwpp08.notes.cards

import android.content.Context
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.ZoneId
import java.util.UUID

/** What an import did. */
class Imported(val decks: List<String>, val new: Int, val updated: Int, val reviews: Int, val missingPictures: Int, val sounds: Int) {
    fun summary() = listOfNotNull(
        if (new + updated == 0) tr("There was nothing new in this file.")
        else listOfNotNull(
            if (new > 0) tr("{0} added", counted(new, "card")) else null,
            if (updated > 0) tr("{0} updated", counted(updated, "card")) else null,
        ).joinToString(tr(" and ")) + if (decks.size == 1) tr(" in \u201C{0}\u201D.", decks[0]) else tr(" in {0} decks.", decks.size),
        if (reviews > 0) tr("Your {0} came along, so cards keep their place.", counted(reviews, "earlier review")) else null,
        if (missingPictures > 0) tr("{0} could not be read.", counted(missingPictures, "picture")) else null,
        if (sounds > 0 && new + updated > 0) tr("Sounds were left out.") else null,
    ).joinToString(" ")
}

/**
 * Adds an Anki deck. Ids are made from Anki's own, so importing the same deck again, or on
 * another tablet, updates its cards instead of doubling them.
 */
suspend fun CardStore.importAnki(context: Context, from: Uri): Imported = withContext(Dispatchers.IO) {
    inWorkFolder(context) { work ->
        val file = File(work, "import.apkg")
        val input = context.contentResolver.openInputStream(from) ?: throw IOException("Nothing to read")
        input.use { i -> file.outputStream().use { i.copyTo(it) } }
        AnkiFile.open(file, work).use { anki -> take(anki, anki.cards(AndroidSQLiteDriver())) }
    }
}

private suspend fun CardStore.take(anki: AnkiFile, found: List<AnkiCard>): Imported {
    if (found.isEmpty()) throw AnkiProblem(tr("There are no cards in this file."))
    val study = read()
    val start = time()
    var missing = 0
    // Anki writes a subdeck as "Deck::Subdeck". Each part of that way is a deck here, found again by the whole of it.
    val byPath = study.decks.associateBy { study.path(it.id) }
    val made = LinkedHashMap<String, Deck>()
    fun deck(parts: List<String>): Deck {
        val path = parts.joinToString(" / ")
        byPath[path]?.let { return it }
        return made[path] ?: run {
            val parent = if (parts.size > 1) deck(parts.dropLast(1)).id else null
            val id = ankiDeckId(path)
            // One that was moved or renamed here is still the same deck.
            (study.deck(id) ?: Deck(id, parts.last(), createdAt = start, parentId = parent)).also { made[path] = it }
        }
    }
    val decks = found.map { it.deck }.distinct().associateWith { deck(it.split("::")) }
    // Many cards can show the same picture; it is read and saved once.
    val saved = HashMap<List<String>, String?>()
    suspend fun picture(names: List<String>): String? = if (names.isEmpty()) null else saved.getOrPut(names) {
        val files = names.mapNotNull { name -> anki.media(name)?.let { save(it, name) }.also { if (it == null) missing++ } }
        if (files.size < 2) files.firstOrNull() else stacked(files)
    }

    val rows = found.mapIndexed { i, c ->
        // A card that was exported from here comes back under its own id.
        val id = if (study.card(c.guid) != null) c.guid else "anki-${c.guid}-${c.ord}"
        val old = study.card(id)
        val front = picture(c.front.pictures)
        val back = picture(c.back.pictures)
        old?.copy(front = c.front.text, back = c.back.text, frontPicture = front, backPicture = back)
            ?: Card(id, decks.getValue(c.deck).id, c.front.text, c.back.text, front, back, c.paused, createdAt = start + i)
    }
    val changed = rows.filter { it != study.card(it.id) }
    val updated = changed.count { study.card(it.id) != null }
    val reviews = found.zip(rows).flatMap { (c, row) ->
        val known = study.reviewsOf(row.id)
        val ids = known.map { it.id }.toHashSet()
        val times = known.map { it.reviewedAt }.toHashSet()
        c.reviews.filter { it.id !in ids && it.at !in times }.map { Review(it.id, row.id, it.grade, it.at) }
    }
    val used = rows.map { it.deckId }.toSet()
    // A deck with cards brings the decks around it.
    val needed = HashSet(used)
    for (d in made.values.toList().asReversed()) if (d.id in needed) d.parentId?.let(needed::add)
    put(
        made.values.filter { it.id in needed && study.deck(it.id) == null },
        changed.map { if (study.card(it.id) == null) it else it.copy(changedAt = start) }, reviews,
    )
    return Imported(
        decks.keys.map { it.replace("::", " / ") }, changed.size - updated, updated, reviews.size, missing,
        found.sumOf { it.front.sounds + it.back.sounds },
    )
}

/** The same for the same deck on every tablet. */
private fun ankiDeckId(path: String) = UUID.nameUUIDFromBytes("anki:$path".encodeToByteArray()).toString()

/**
 * Anki decks that came in before there were subdecks carry their whole way in their name, as
 * "Medicine / Anatomy". Those are put inside each other. Only an imported deck whose name still
 * is what it came in as is touched, and any tablet that does it arrives at the same rows.
 */
internal fun nested(decks: List<Deck>, now: Long): List<Deck> {
    val flat = decks.filter { it.parentId == null && " / " in it.name && it.id == ankiDeckId(it.name) }
    if (flat.isEmpty()) return emptyList()
    val have = decks.mapTo(HashSet()) { it.id }
    return buildList {
        for (deck in flat) {
            val parts = deck.name.split(" / ")
            for (i in 1 until parts.size) {
                val path = parts.take(i).joinToString(" / ")
                val id = ankiDeckId(path)
                if (have.add(id)) add(Deck(id, parts[i - 1], createdAt = deck.createdAt, changedAt = now, parentId = if (i == 1) null else ankiDeckId(parts.take(i - 1).joinToString(" / "))))
            }
            add(deck.copy(name = parts.last(), parentId = ankiDeckId(parts.dropLast(1).joinToString(" / ")), changedAt = now))
        }
    }
}

/** Keeps a picture under a name made from what is in it. Null when Android cannot show it. */
private suspend fun CardStore.save(bytes: ByteArray, name: String): String? {
    val file = "anki-" + MessageDigest.getInstance("SHA-256").digest(bytes).take(16).joinToString("") { "%02x".format(it) } +
        "." + name.substringAfterLast('.', "jpg").lowercase().filter { it.isLetterOrDigit() }.take(5)
    if (File(pictures, file).exists()) return file
    addPicture(bytes, file)
    return if (read(File(pictures, file), 64) != null) file else null.also { File(pictures, file).delete() }
}

/** Several pictures on one side become one, from top to bottom. */
private suspend fun CardStore.stacked(files: List<String>): String? {
    val parts = files.mapNotNull { read(File(pictures, it), 800) }
    val width = parts.maxOfOrNull { it.width } ?: return null
    val whole = createBitmap(width, parts.sumOf { it.height } + 16 * (parts.size - 1))
    val canvas = Canvas(whole)
    var y = 0f
    for (part in parts) {
        canvas.drawBitmap(part, (width - part.width) / 2f, y, null)
        y += part.height + 16
    }
    val bytes = ByteArrayOutputStream().also { whole.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    return save(bytes, "stack.png")
}

/** Saves a deck with its pictures and all its reviews as an Anki file. */
suspend fun CardStore.exportAnki(context: Context, deck: Deck, to: Uri) = withContext(Dispatchers.IO) {
    inWorkFolder(context) { work ->
        val file = File(work, "export.apkg")
        AnkiFile.write(file, work, AndroidSQLiteDriver(), read(), deck, pictures, StudyDays(ZoneId.systemDefault()), time())
        val output = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("Nowhere to write")
        output.use { o -> file.inputStream().use { it.copyTo(o) } }
        Unit
    }
}

private suspend fun <T> inWorkFolder(context: Context, block: suspend (File) -> T): T {
    val work = File(context.cacheDir, "anki-${newId()}").apply { mkdirs() }
    fun problem(e: Exception) = AnkiProblem(tr("The Anki file could not be read or written. It may be damaged, or the device may be full."), e)
    return try {
        block(work)
    } catch (e: AnkiProblem) {
        throw e
    } catch (e: IOException) {
        throw problem(e).also { Log.w("Anki", "File trouble", e) }
    } catch (e: SQLiteException) {
        throw problem(e).also { Log.w("Anki", "Database trouble", e) }
    } catch (e: JSONException) {
        throw problem(e).also { Log.w("Anki", "Layout trouble", e) }
    } catch (e: SecurityException) {
        throw problem(e).also { Log.w("Anki", "No access", e) }
    } finally {
        work.deleteRecursively()
    }
}
