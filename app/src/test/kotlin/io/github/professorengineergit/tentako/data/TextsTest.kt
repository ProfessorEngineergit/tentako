package io.github.professorengineergit.tentako.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class TextsTest {
    /** the words of GitHub in GitHub's spelling, so the app and the website say the same */
    @Test fun englishTextsAreSpelledLikeGitHub() {
        val british = Regex("\\b(organis|colour|licence|customis|favourit|behaviour|recognis|synchronis|authoris|summaris|minimis|centre\\b|grey\\b)\\w*", RegexOption.IGNORE_CASE)
        val text = Regex("<(string|item)\\b[^>]*>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL)
        val files = File("src/main/res/values").listFiles { f -> f.name.startsWith("strings") }.orEmpty()
        assertEquals(true, files.isNotEmpty())
        val found = files.flatMap { f -> text.findAll(f.readText()).flatMap { british.findAll(it.groupValues[2]) }.map { "${f.name}: ${it.value}" } }
        assertEquals(emptyList<String>(), found)
    }
}
