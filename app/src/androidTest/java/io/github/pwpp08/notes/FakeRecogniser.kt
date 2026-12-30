package io.github.pwpp08.notes

import io.github.pwpp08.notes.reading.InkLine
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.Recogniser

/** Reads whatever the test says is written. Lines are told apart by how many strokes they have. */
class FakeRecogniser : Recogniser {
    @Volatile var says: Map<Int, List<String>> = emptyMap()
    /** What a language reads, where it differs from [says]. */
    @Volatile var saysIn: Map<Language, Map<Int, List<String>>> = emptyMap()
    @Volatile var online = true
    val languages: MutableSet<Language> = java.util.Collections.synchronizedSet(mutableSetOf())
    private val here = java.util.Collections.synchronizedSet(mutableSetOf<Language>())

    override suspend fun ready(language: Language) = language in here

    override suspend fun prepare(language: Language) {
        if (!online) throw java.io.IOException("No internet")
        here += language
    }

    override suspend fun read(line: InkLine, language: Language, before: String): List<String> {
        languages += language
        return (saysIn[language]?.get(line.scraps.size) ?: says[line.scraps.size]).orEmpty()
    }
}
