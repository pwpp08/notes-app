package io.github.pwpp08.notes.imports

import io.github.pwpp08.notes.words.tr
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

internal fun isZip(head: ByteArray) = head.startsWith("PK".toByteArray())

/** Every section begins with this, whoever wrote it. */
internal fun isOneNote(head: ByteArray) = head.startsWith(guidBytes("7B5C52E4-D88C-4DA7-AEB1-5378D02996D3"))

private fun ByteArray.startsWith(what: ByteArray) = size >= what.size && what.indices.all { this[it] == what[it] }

/** What to say about a file that belongs to a note app but has no ink in it that can be read here. */
internal fun refusal(head: ByteArray?): String? = when {
    head == null -> null
    head.startsWith("MSCF".toByteArray()) -> tr("This is a whole OneNote notebook in one file. In OneNote, export its sections one by one and import those.")
    head.startsWith(guidBytes("43FF2FA1-EFD9-4C76-9EE2-10EA5722765F")) -> tr("This only lists the sections of a OneNote notebook. Pick the files that end with .one.")
    else -> null
}

/** Which app wrote the zip in [file], by the names of what is in it. Null when it is some other zip. */
internal fun appOf(file: File): NoteApp? = try {
    ZipFile(file).use { zip ->
        val names = zip.entries().asSequence().map { it.name }.toList()
        val last = names.mapTo(HashSet()) { it.substringAfterLast('/') }
        when {
            "index.notes.pb" in last || "index.events.pb" in last -> NoteApp.Goodnotes
            // More than one is a backup, which is unpacked first.
            names.count { it.substringAfterLast('/') == "Session.plist" } == 1 || "noteBundle" in last -> NoteApp.Notability
            "note.note" in last || "pageIdInfo.dat" in last || names.any { it.endsWith(".page") } -> NoteApp.Samsung
            else -> null
        }
    }
} catch (e: IOException) {
    throw ImportProblem(tr("That file could not be opened. It may be damaged."), e)
}

private val KNOWN = setOf("goodnotes", "note", "ntb", "nbn", "sdocx", "one", "pdf")

/** The notes and PDFs in a zip, with the names they have there. */
internal fun unpacked(file: File, work: File): List<Pair<String, File>> = try {
    ZipFile(file).use { zip ->
        zip.entries().asSequence().filter { !it.isDirectory && it.name.substringAfterLast('.').lowercase() in KNOWN && "__MACOSX" !in it.name }.sortedBy { it.name }
            .mapIndexed { i, entry -> entry.name to File(File(work, "$i").apply { mkdirs() }, entry.name.substringAfterLast('/')).also { to -> zip.getInputStream(entry).use { from -> to.outputStream().use { from.copyTo(it) } } } }.toList()
    }
} catch (e: IOException) {
    throw ImportProblem(tr("That file could not be read. It may be damaged, or the device may be full."), e)
}
