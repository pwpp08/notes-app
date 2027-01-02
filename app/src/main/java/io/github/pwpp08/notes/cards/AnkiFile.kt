package io.github.pwpp08.notes.cards

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import com.github.luben.zstd.ZstdInputStream
import io.github.pwpp08.notes.words.tr
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Something about an Anki file that the person should know, in words fit to show. */
class AnkiProblem(message: String, cause: Throwable? = null) : IOException(message, cause)

class AnkiCard(
    val deck: String,
    /** The note's lasting id, and which of its cards this is. */
    val guid: String,
    val ord: Int,
    val front: AnkiSide,
    val back: AnkiSide,
    val paused: Boolean,
    val reviews: List<AnkiReview>,
)

class AnkiReview(val id: String, val grade: Grade, val at: Long)

/**
 * An .apkg or .colpkg file: a zip with an SQLite database and the media. Anki has written
 * three kinds of database over the years; newer files also hold an old one that only says
 * "please update", so the newest that is there is the one to read.
 */
class AnkiFile private constructor(private val zip: ZipFile, private val work: File) : AutoCloseable {
    private val database: ZipEntry
    private val media: Map<String, String>

    init {
        val names = listOf("collection.anki21b", "collection.anki21", "collection.anki2")
        database = names.firstNotNullOfOrNull(zip::getEntry) ?: throw AnkiProblem(NOT_ANKI)
        media = zip.getEntry("media")?.let(::readMedia).orEmpty()
    }

    private val packed get() = database.name == "collection.anki21b"

    private fun open(entry: ZipEntry): InputStream = zip.getInputStream(entry).buffered().let { if (packed) ZstdInputStream(it) else it }

    /** From the name a card uses to the name in the zip. */
    private fun readMedia(entry: ZipEntry): Map<String, String> {
        val bytes = open(entry).use { it.readBytes() }
        if (!packed) {
            val list = JSONObject(bytes.decodeToString().ifBlank { "{}" })
            return list.keys().asSequence().associateBy { list.getString(it) }
        }
        return Proto.of(bytes).filter { it.number == 1 }.mapIndexed { i, file ->
            val name = Proto.of(file.bytes).firstOrNull { it.number == 1 }?.bytes?.decodeToString()
                ?: throw AnkiProblem(tr("This Anki file is damaged."))
            name to "$i"
        }.toMap()
    }

    /** Null when the package does not have it. */
    fun media(name: String): ByteArray? =
        (media[name] ?: media[URLDecoder.decode(name.replace("+", "%2B").replace(Regex("%(?![0-9a-fA-F]{2})"), "%25"), "UTF-8")])?.let(zip::getEntry)?.let { entry -> open(entry).use { it.readBytes() } }

    private class NoteType(val cloze: Boolean, val fields: List<String>, val templates: Map<Int, Pair<String, String>>)

    fun cards(driver: SQLiteDriver): List<AnkiCard> {
        val file = File(work, "collection.db")
        open(database).use { from -> file.outputStream().use { from.copyTo(it) } }
        val db = driver.open(file.path)
        try {
            val modern = db.rows("SELECT COUNT(*) FROM sqlite_master WHERE name = 'notetypes'") { getLong(0) > 0 }.single()
            val types = if (modern) typesFromTables(db) else typesFromText(db)
            val decks = if (modern) {
                // Anki sorts names in a way of its own that SQLite does not know, so its indexes are off limits.
                db.rows("SELECT id, name FROM decks NOT INDEXED") { getLong(0) to getText(1).replace("\u001f", "::") }.toMap()
            } else {
                JSONObject(db.rows("SELECT decks FROM col") { getText(0) }.single()).entries().associate { (id, deck) -> id.toLong() to deck.getString("name") }
            }
            val reviews = reviews(db)
            return db.rows(
                "SELECT c.id, CASE WHEN c.odid = 0 THEN c.did ELSE c.odid END, c.ord, c.queue, n.guid, n.mid, n.flds " +
                    "FROM cards c JOIN notes n ON n.id = c.nid ORDER BY CASE WHEN c.type = 0 THEN c.due ELSE 0 END, c.id",
            ) {
                val type = types[getLong(5)] ?: return@rows null
                val ord = getLong(2).toInt()
                val (front, back) = type.templates[if (type.cloze) 0 else ord] ?: return@rows null
                val fields = type.fields.zip(getText(6).split('\u001f')).toMap()
                val sides = AnkiText.sides(front, back, fields, ord, type.cloze) ?: return@rows null
                AnkiCard(
                    decks[getLong(1)] ?: "Anki", getText(4), ord, sides.first, sides.second,
                    paused = getLong(3) == -1L, reviews = reviews[getLong(0)].orEmpty(),
                )
            }.filterNotNull()
        } finally {
            db.close()
            file.delete()
        }
    }

    private fun typesFromTables(db: SQLiteConnection): Map<Long, NoteType> {
        val fields = db.rows("SELECT ntid, ord, name FROM fields NOT INDEXED") { Triple(getLong(0), getLong(1), getText(2)) }.groupBy { it.first }
        val templates = db.rows("SELECT ntid, ord, config FROM templates NOT INDEXED") {
            val config = Proto.of(getBlob(2))
            fun text(number: Int) = config.find { it.number == number }?.bytes?.decodeToString().orEmpty()
            Triple(getLong(0), getLong(1).toInt(), text(1) to text(2))
        }.groupBy { it.first }
        return db.rows("SELECT id, config FROM notetypes NOT INDEXED") {
            getLong(0) to Proto.of(getBlob(1)).any { it.number == 1 && it.value == 1L }
        }.associate { (id, cloze) ->
            id to NoteType(
                cloze,
                fields[id].orEmpty().sortedBy { it.second }.map { it.third },
                templates[id].orEmpty().associate { it.second to it.third },
            )
        }
    }

    private fun typesFromText(db: SQLiteConnection): Map<Long, NoteType> =
        JSONObject(db.rows("SELECT models FROM col") { getText(0) }.single()).entries().associate { (id, type) ->
            id.toLong() to NoteType(
                type.optInt("type") == 1,
                type.getJSONArray("flds").objects().sortedBy { it.getInt("ord") }.map { it.getString("name") },
                type.getJSONArray("tmpls").objects().associate { it.getInt("ord") to (it.getString("qfmt") to it.getString("afmt")) },
            )
        }

    private fun reviews(db: SQLiteConnection): Map<Long, List<AnkiReview>> {
        class Line(val id: Long, val card: Long, val ease: Int, val type: Int, val factor: Long)
        val lines = db.rows("SELECT id, cid, ease, type, factor FROM revlog ORDER BY id") {
            Line(getLong(0), getLong(1), getLong(2).toInt(), getLong(3).toInt(), getLong(4))
        }
        return lines.groupBy { it.card }.mapValues { (card, all) ->
            // "Forget" in Anki makes a card new again, so what came before no longer counts.
            all.drop(all.indexOfLast { it.type == 4 && it.ease == 0 && it.factor == 0L } + 1)
                // Neither does cramming, nor dates that were set by hand.
                .filter { it.ease in 1..4 && !(it.type == 3 && it.factor == 0L) }
                .map { AnkiReview("anki-$card-${it.id}", Grade.entries[it.ease - 1], it.id) }
        }
    }

    override fun close() = zip.close()

    companion object {
        private val NOT_ANKI get() = tr("This is not an Anki deck. Pick a file that ends in .apkg or .colpkg.")

        /** [work] is a folder of our own to unpack into. */
        fun open(file: File, work: File): AnkiFile {
            val zip = try {
                ZipFile(file)
            } catch (e: ZipException) {
                throw AnkiProblem(NOT_ANKI, e)
            }
            return try {
                AnkiFile(zip, work)
            } catch (e: Exception) {
                zip.close()
                throw e
            }
        }

        /** Writes a deck in Anki's older layout, which every version of Anki can import. */
        fun write(to: File, work: File, driver: SQLiteDriver, study: Study, deck: Deck, pictures: File, days: StudyDays, now: Long) {
            val cards = study.cardsUnder(deck.id)
            val file = File(work, "export.db").also { it.delete() }
            val db = driver.open(file.path)
            try {
                AnkiExport(db, study, deck, days, now).write(cards)
            } finally {
                db.close()
            }
            val names = cards.flatMap { listOfNotNull(it.frontPicture, it.backPicture) }.distinct().filter { File(pictures, it).exists() }
            ZipOutputStream(to.outputStream().buffered()).use { zip ->
                fun add(name: String, from: InputStream) {
                    zip.putNextEntry(ZipEntry(name))
                    from.use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                add("collection.anki2", file.inputStream())
                names.forEachIndexed { i, name -> add("$i", File(pictures, name).inputStream()) }
                add("media", JSONObject(names.withIndex().associate { "${it.index}" to it.value }).toString().byteInputStream())
            }
            file.delete()
        }
    }
}

/** Just enough of Google's wire format to read the few settings Anki keeps in it. */
internal class Proto private constructor(val number: Int, val value: Long, val bytes: ByteArray) {
    companion object {
        fun of(all: ByteArray): List<Proto> = buildList {
            var at = 0
            fun number(): Long {
                var out = 0L
                var shift = 0
                while (true) {
                    if (at >= all.size || shift > 63) throw AnkiProblem(tr("This Anki file is damaged."))
                    val b = all[at++].toLong()
                    out = out or ((b and 0x7f) shl shift)
                    if (b >= 0) return out
                    shift += 7
                }
            }
            fun take(n: Long): ByteArray {
                if (n < 0 || n > all.size - at) throw AnkiProblem(tr("This Anki file is damaged."))
                return all.copyOfRange(at, at + n.toInt()).also { at += n.toInt() }
            }
            while (at < all.size) {
                val key = number()
                val field = (key ushr 3).toInt()
                when ((key and 7).toInt()) {
                    0 -> add(Proto(field, number(), ByteArray(0)))
                    1 -> add(Proto(field, 0, take(8)))
                    2 -> add(Proto(field, 0, take(number())))
                    5 -> add(Proto(field, 0, take(4)))
                    else -> throw AnkiProblem(tr("This Anki file is damaged."))
                }
            }
        }
    }
}

internal fun <T> SQLiteConnection.rows(sql: String, read: SQLiteStatement.() -> T): List<T> = prepare(sql).use { s ->
    buildList { while (s.step()) add(s.read()) }
}

private fun JSONObject.entries() = keys().asSequence().map { it to getJSONObject(it) }.toList()
private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

private class AnkiExport(private val db: SQLiteConnection, private val study: Study, private val deck: Deck, private val days: StudyDays, private val now: Long) {
    private fun ankiId(deck: String) = 1_600_000_000_000 + (deck.hashCode().toLong() and 0x7fffffff)
    private val deckId = ankiId(deck.id)

    /** Anki counts due days from the day the collection began. */
    private val dayOne = study.cardsUnder(deck.id).mapNotNull { study.reviewsOf(it.id).firstOrNull()?.reviewedAt }
        .plus(now).minOf(days::of)

    fun write(cards: List<Card>) {
        layout.forEach(db::execSQL)
        db.execSQL("BEGIN")
        collection()
        val notes = db.prepare("INSERT INTO notes VALUES (?, ?, $NOTE_TYPE, ?, -1, '', ?, ?, ?, 0, '')")
        val rows = db.prepare("INSERT INTO cards VALUES (?, ?, ?, 0, ?, -1, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, ?)")
        val log = db.prepare("INSERT INTO revlog VALUES (?, ?, -1, ?, ?, ?, 2500, 0, ?)")
        val used = HashSet<Long>()
        cards.forEachIndexed { i, card ->
            val id = now + i
            val front = AnkiText.html(card.front, card.frontPicture)
            val plain = AnkiText.plain(front).text
            notes.run(id, card.id, now / 1000, front + "\u001f" + AnkiText.html(card.back, card.backPicture), plain, checksum(plain))
            card(rows, card, id, i)
            history(log, card, id, used)
        }
        for (s in listOf(notes, rows, log)) s.close()
        db.execSQL("COMMIT")
    }

    private fun card(rows: SQLiteStatement, card: Card, id: Long, position: Int) {
        val s = study.schedule(card.id)
        val type = when (s?.stage) {
            null -> 0
            Stage.Learning -> 1
            Stage.Review -> 2
            Stage.Relearning -> 3
        }
        val due = when {
            s == null -> position.toLong()
            s.stage == Stage.Review -> days.of(s.due) - dayOne
            else -> s.due / 1000
        }
        rows.run(
            id, id, ankiId(card.deckId), now / 1000, type,
            if (card.paused) -1 else minOf(type, if (type == 3) 1 else 2), due,
            s?.days?.coerceAtLeast(if (type == 3) 1 else 0) ?: 0,
            if (s == null) 0 else 2500, s?.reviews ?: 0,
            study.reviewsOf(card.id).drop(1).count { it.grade == Grade.Again },
            when (s?.stage) {
                Stage.Learning -> 2 - s.step
                Stage.Relearning -> 1
                else -> 0
            },
            if (s == null) "" else JSONObject(mapOf("s" to s.stability, "d" to s.difficulty, "lrt" to s.reviewedAt / 1000)).toString(),
        )
    }

    private fun history(log: SQLiteStatement, card: Card, id: Long, used: HashSet<Long>) {
        val fsrs = Fsrs(days)
        var before: Schedule? = null
        fun length(s: Schedule?) = if (s == null) 0L else if (s.days > 0) s.days.toLong() else -(s.due - s.reviewedAt) / 1000
        for (review in study.reviewsOf(card.id)) {
            val after = fsrs.after(card.id, before, review.grade, review.reviewedAt)
            // Anki knows a review by its time, so no two may share one.
            var at = review.reviewedAt
            while (!used.add(at)) at++
            log.run(at, id, review.grade.ordinal + 1, length(after), length(before), before?.stage?.ordinal ?: 0)
            before = after
        }
    }

    private fun collection() {
        val nothing = JSONArray()
        fun template() = JSONObject(
            mapOf(
                "name" to "Card 1", "ord" to 0, "qfmt" to "{{Front}}", "afmt" to "{{FrontSide}}\n\n<hr id=answer>\n\n{{Back}}",
                "did" to JSONObject.NULL, "bqfmt" to "", "bafmt" to "",
            ),
        )
        fun field(name: String, ord: Int) =
            JSONObject(mapOf("name" to name, "ord" to ord, "sticky" to false, "rtl" to false, "font" to "Arial", "size" to 20, "media" to nothing))
        val type = JSONObject(
            mapOf(
                "id" to NOTE_TYPE, "name" to "Basic (Notely app)", "type" to 0, "mod" to now / 1000, "usn" to -1, "sortf" to 0, "did" to deckId,
                "tmpls" to JSONArray(listOf(template())), "flds" to JSONArray(listOf(field("Front", 0), field("Back", 1))),
                "css" to ".card { font-family: arial; font-size: 20px; text-align: center; color: black; background-color: white; }",
                "latexPre" to "\\documentclass[12pt]{article}\n\\begin{document}\n", "latexPost" to "\\end{document}",
                "tags" to nothing, "vers" to nothing, "req" to JSONArray(listOf(JSONArray(listOf(0, "any", JSONArray(listOf(0)))))),
            ),
        )
        fun deck(id: Long, name: String) = JSONObject(
            mapOf(
                "id" to id, "name" to name, "mod" to now / 1000, "usn" to -1, "desc" to "", "dyn" to 0, "conf" to 1, "collapsed" to false,
                "extendNew" to 0, "extendRev" to 0, "newToday" to JSONArray(listOf(0, 0)), "revToday" to JSONArray(listOf(0, 0)),
                "lrnToday" to JSONArray(listOf(0, 0)), "timeToday" to JSONArray(listOf(0, 0)),
            ),
        )
        // By the whole way to each, so that it comes back into the same place.
        val decks = JSONObject(
            mapOf("1" to deck(1, "Default")) +
                study.subtree(this.deck.id).associate { id -> "${ankiId(id)}" to deck(ankiId(id), study.path(id).replace(" / ", "::")) },
        )
        val options = JSONObject(
            mapOf(
                "1" to JSONObject(
                    mapOf(
                        "id" to 1, "name" to "Default", "mod" to 0, "usn" to 0, "maxTaken" to 60, "autoplay" to true, "timer" to 0, "replayq" to true,
                        "new" to JSONObject(mapOf("delays" to JSONArray(listOf(1, 10)), "ints" to JSONArray(listOf(1, 4, 7)), "initialFactor" to 2500, "order" to 1, "perDay" to deck.newPerDay, "bury" to false)),
                        "rev" to JSONObject(mapOf("perDay" to 200, "ease4" to 1.3, "ivlFct" to 1, "maxIvl" to 36500, "bury" to false, "hardFactor" to 1.2)),
                        "lapse" to JSONObject(mapOf("delays" to JSONArray(listOf(10)), "mult" to 0, "minInt" to 1, "leechFails" to 8, "leechAction" to 1)),
                    ),
                ),
            ),
        )
        db.prepare("INSERT INTO col VALUES (1, ?, ?, ?, 11, 0, 0, 0, ?, ?, ?, ?, '{}')").use {
            it.run(
                days.start(dayOne) / 1000, now, now,
                JSONObject(mapOf("nextPos" to 1, "curDeck" to deckId, "curModel" to NOTE_TYPE, "activeDecks" to JSONArray(listOf(deckId)))).toString(),
                JSONObject(mapOf("$NOTE_TYPE" to type)).toString(), decks.toString(), options.toString(),
            )
        }
    }

    private fun checksum(text: String): Long =
        MessageDigest.getInstance("SHA-1").digest(text.encodeToByteArray()).take(4).fold(0L) { n, b -> (n shl 8) or (b.toLong() and 0xff) }

    private fun SQLiteStatement.run(vararg values: Any) {
        values.forEachIndexed { i, v -> if (v is String) bindText(i + 1, v) else bindLong(i + 1, (v as Number).toLong()) }
        step()
        reset()
    }

    private companion object {
        /** Always the same, so every deck from this app shares one note type in Anki. */
        const val NOTE_TYPE = 1_766_500_000_001L
        val layout = listOf(
            "CREATE TABLE col (id integer primary key, crt integer not null, mod integer not null, scm integer not null, ver integer not null, dty integer not null, usn integer not null, ls integer not null, conf text not null, models text not null, decks text not null, dconf text not null, tags text not null)",
            "CREATE TABLE notes (id integer primary key, guid text not null, mid integer not null, mod integer not null, usn integer not null, tags text not null, flds text not null, sfld integer not null, csum integer not null, flags integer not null, data text not null)",
            "CREATE TABLE cards (id integer primary key, nid integer not null, did integer not null, ord integer not null, mod integer not null, usn integer not null, type integer not null, queue integer not null, due integer not null, ivl integer not null, factor integer not null, reps integer not null, lapses integer not null, left integer not null, odue integer not null, odid integer not null, flags integer not null, data text not null)",
            "CREATE TABLE revlog (id integer primary key, cid integer not null, usn integer not null, ease integer not null, ivl integer not null, lastIvl integer not null, factor integer not null, time integer not null, type integer not null)",
            "CREATE TABLE graves (usn integer not null, oid integer not null, type integer not null)",
            "CREATE INDEX ix_notes_usn on notes (usn)", "CREATE INDEX ix_cards_usn on cards (usn)", "CREATE INDEX ix_revlog_usn on revlog (usn)",
            "CREATE INDEX ix_cards_nid on cards (nid)", "CREATE INDEX ix_cards_sched on cards (did, queue, due)",
            "CREATE INDEX ix_revlog_cid on revlog (cid)", "CREATE INDEX ix_notes_csum on notes (csum)",
        )
    }
}
