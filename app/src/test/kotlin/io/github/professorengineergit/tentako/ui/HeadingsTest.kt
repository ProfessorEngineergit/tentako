package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.features.people.markdown.MdOptions
import io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadingsTest {
    @Test fun titlesWithoutTheirSigns() {
        val text = "Intro\n\n# Ink\n\ntext\n\n## [Set up](docs/a.md) `now` ##\n\nmore\n\n### **Bold** one\n\n## Ink\n"
        val found = headings(RichMarkdown.parse(text, MdOptions(null, false, true, true, true)))
        assertEquals(listOf("Ink", "Set up now", "Bold one", "Ink"), found.map { it.title })
        assertEquals(listOf(1, 2, 3, 2), found.map { it.level })
        assertEquals(listOf("ink", "ink-1"), listOf(found.first().id, found.last().id))
    }
}
