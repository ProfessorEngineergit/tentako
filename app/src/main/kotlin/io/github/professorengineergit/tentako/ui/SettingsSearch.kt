package io.github.professorengineergit.tentako.ui

import java.text.Normalizer
import java.util.Locale

/** No Android here so it's testable; the screen builds entries from localized strings. */
object SettingsSearch {
    /** [where] = page it's on, [terms] = extra words that should find it */
    data class Entry(val id: String, val title: String, val where: String, val terms: String = "")

    /** lowercase, no accents, umlauts to base letter: "grosse" finds "Größe" */
    fun normalize(text: String): String {
        val folded = text.lowercase(Locale.ROOT).replace("ß", "ss")
        return Normalizer.normalize(folded, Normalizer.Form.NFD).replace(MARKS, "")
    }

    /** Must contain every word. Title prefix first, then word prefix, then the rest; stable otherwise. */
    fun search(entries: List<Entry>, query: String): List<Entry> {
        val words = normalize(query).split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val whole = words.joinToString(" ")
        return entries.mapNotNull { entry ->
            val title = normalize(entry.title)
            val haystack = "$title ${normalize(entry.where)} ${normalize(entry.terms)}"
            if (!words.all { it in haystack }) return@mapNotNull null
            val rank = when {
                title.startsWith(whole) -> 0
                title.split(SPACES).any { w -> w.startsWith(words.first()) } -> 1
                words.all { it in title } -> 2
                else -> 3
            }
            rank to entry
        }.sortedBy { it.first }.map { it.second }.distinctBy { it.id }
    }

    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("[\\s,.;:/()-]+")
}
