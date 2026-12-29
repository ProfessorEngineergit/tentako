package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownColoursTest {
    private fun tokens(text: String) = Highlighter.tokenize(text, Highlighter.languageFor("README.md")!!).map { text.substring(it.start, it.end) to it.type }

    @Test fun signsAreColoured() {
        assertEquals(listOf("# Ink" to TokenType.KEYWORD), tokens("# Ink\n#hashtag\nplain"))
        assertEquals(listOf("- [x]" to TokenType.NUMBER, "`a`" to TokenType.STRING, "[b](c)" to TokenType.PROPERTY), tokens("- [x] done `a` and [b](c)"))
        assertEquals(listOf("> quoted" to TokenType.COMMENT), tokens("> quoted"))
    }

    @Test fun codeHasItsOwnColours() {
        assertEquals(listOf("```kotlin" to TokenType.META, "val" to TokenType.KEYWORD, "```" to TokenType.META, "# b" to TokenType.KEYWORD), tokens("```kotlin\nval a\n```\n# b").let { listOf(it[0]) + it.filter { t -> t.first == "val" } + it.takeLast(2) })
        // still being typed
        assertEquals(listOf("```" to TokenType.META), tokens("```\n# a"))
    }

    @Test fun oddTextsStayInside() = listOf("", "\n", "```", "`".repeat(2_000), "[".repeat(3_000), "**".repeat(1_500)).forEach { text ->
        assertTrue(Highlighter.tokenize(text, Highlighter.languageFor("a.md")!!).all { it.start in 0..it.end && it.end <= text.length })
    }
}
