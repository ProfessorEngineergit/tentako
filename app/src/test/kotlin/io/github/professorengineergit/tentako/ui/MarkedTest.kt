package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkedTest {
    @Test
    fun keepsParagraphsApartAndDropsPictures() {
        assertEquals("One line\n\nand another", Marked.plain(listOf("One line\uFFFC ", "\uFFFC", "and another")))
        assertEquals("", Marked.plain(emptyList()))
    }
}
