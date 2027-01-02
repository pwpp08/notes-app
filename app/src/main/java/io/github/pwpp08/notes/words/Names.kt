package io.github.pwpp08.notes.words

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * The order of names as a dictionary of the app's language has it. By the letters' numbers,
 * which is how text compares otherwise, "Állattan" would stand behind "Zene".
 */
fun byName(locale: Locale = Words.speech.locale): Comparator<String> {
    val collator = Collator.getInstance(locale)
    return Comparator { a, b -> collator.compare(composed(a), composed(b)) }
}

/**
 * A name with each accented letter as one sign. Files that come from a Mac have the letter and
 * the accent apart, which looks the same and is not found by typing it.
 */
fun composed(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFC)

private val CENTRAL_EUROPE = setOf("hu", "cs", "sk", "pl", "sl", "hr", "ro")

/**
 * What a text or table file says. Most are UTF-8, but Excel on Windows still saves tables in the
 * computer's old code page, where every accented letter would be lost if read as UTF-8. The file
 * does not say which page that was, so it is taken from the languages of the app and the device.
 */
fun textOf(bytes: ByteArray, languages: List<String> = listOf(Words.speech.tag, Locale.getDefault().language)): String {
    val wide = bytes.size > 1 && (bytes[0].toInt() and 0xFF) + (bytes[1].toInt() and 0xFF) == 0xFF + 0xFE
    if (wide) return String(bytes, Charsets.UTF_16)
    return try {
        // A decoder of its own stops at a wrong byte instead of putting a question mark there.
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        String(bytes, Charset.forName(if (languages.any { it in CENTRAL_EUROPE }) "windows-1250" else "windows-1252"))
    }
}
