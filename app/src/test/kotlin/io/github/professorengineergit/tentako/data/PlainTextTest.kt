package io.github.professorengineergit.tentako.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainTextTest {
    @Test fun marksGoTheWordsStay() {
        val md = """
            > quoted reply
            <!-- template -->
            **Thanks!** See [the docs](https://example.com) and ![shot](https://x/y.png)

            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        assertEquals("Thanks! See the docs and val x = 1", plainText(md))
        assertEquals("What changed one two", plainText("## What changed\n- one\n- [x] *two*\n\n---"))
        assertEquals("这是重要的", plainText("这是**重要**的"))
    }

    @Test fun whatOnlyLooksLikeAMarkStays() {
        assertEquals("Fixes #42 and #43", plainText("Fixes #42 and #43"))
        assertEquals("my_function_name in some_file.kt", plainText("my_function_name in some_file.kt"))
        assertEquals("a * b * c, 2*3*4, ~5 minutes", plainText("a * b * c, 2*3*4, ~5 minutes"))
        assertEquals("a < b and c > d", plainText("a < b and c > d"))
        assertEquals("use __init__ or **kwargs", plainText("use `__init__` or `**kwargs`"))
        assertEquals("*not bold*", plainText("\\*not bold\\*"))
        assertEquals("https://example.com/a_b_c", plainText("<https://example.com/a_b_c>"))
    }

    @Test fun aSuggestionShowsItsCode() {
        assertEquals("val list_size = a > b", plainText("```suggestion\nval list_size = a > b\n```"))
        assertEquals("", plainText("> only a quote"))
        assertEquals("open end", plainText("```\nopen end"))
    }

    @Test fun shortenedBetweenWholeCharacters() {
        assertEquals(10, plainText("a".repeat(50), max = 10).length)
        assertEquals("abc…", shortened("abc😀😀", 5))
        assertEquals("abc", shortened("abc", 3))
    }

    @Test fun emojiCodesBecomeEmojiButNotInCode() {
        assertEquals("\uD83D\uDC1B fixed, see :bug:", plainText(":bug: **fixed**, see `:bug:`"))
    }
}
