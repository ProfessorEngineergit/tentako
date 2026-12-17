package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.people.markdown.MdBlock
import io.github.professorengineergit.tentako.features.people.markdown.MdOptions
import io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryTest {
    private fun images(md: String, dark: Boolean = false) = RichMarkdown.parse(md, MdOptions(dark = dark)).filterIsInstance<MdBlock.Images>()

    @Test
    fun centredBannerWithWidth() {
        val md = "<p align=\"center\">\n  <img src=\"https://example.com/banner.gif\" width=\"600\" alt=\"Hi\">\n</p>\n\nSome text."
        val blocks = RichMarkdown.parse(md)
        val row = blocks.filterIsInstance<MdBlock.Images>().single()
        assertTrue(row.center)
        assertEquals(600, row.items.single().width)
        assertEquals("Hi", row.items.single().alt)
        assertTrue(blocks.any { it is MdBlock.Text && it.markdown.contains("Some text.") })
    }

    @Test
    fun linkedBadgesStayLinked() {
        val md = "<div align=\"center\">\n" +
            "<a href=\"https://x.com/me\"><img src=\"https://img.shields.io/a.svg\" height=\"28\"/></a>\n" +
            "<a href=\"https://linkedin.com/in/me\"><img src=\"https://img.shields.io/b.svg\" height=\"28\"/></a>\n" +
            "[![Stars](https://img.shields.io/c.svg)](https://github.com/me)\n</div>"
        val row = images(md).single()
        assertEquals(listOf("https://x.com/me", "https://linkedin.com/in/me", "https://github.com/me"), row.items.map { it.link })
        assertEquals(28, row.items.first().height)
    }

    @Test
    fun pictureFollowsTheTheme() {
        val md = "<picture>\n  <source media=\"(prefers-color-scheme: dark)\" srcset=\"https://e.com/dark.svg\">\n  <img src=\"https://e.com/light.svg\" width=\"100%\">\n</picture>"
        assertEquals("https://e.com/dark.svg", images(md, dark = true).single().items.single().src)
        assertEquals("https://e.com/light.svg", images(md, dark = false).single().items.single().src)
        assertEquals(1f, images(md).single().items.single().widthShare)
    }

    @Test
    fun tableOfCardsBecomesARow() {
        val md = "<table><tr>\n<td><img src=\"https://s.com/stats.svg\"></td>\n<td><img src=\"https://s.com/langs.svg\"></td>\n</tr></table>"
        assertEquals(2, images(md).single().items.size)
    }

    @Test
    fun tableOfTextBecomesMarkdownTable() {
        val md = "<table>\n<tr><th>Tool</th><th>Use</th></tr>\n<tr><td><b>Kotlin</b></td><td>Apps</td></tr>\n</table>"
        val text = RichMarkdown.parse(md).filterIsInstance<MdBlock.Text>().joinToString { it.markdown }
        assertTrue(text, text.contains("| Tool | Use |"))
        assertTrue(text, text.contains("| Kotlin | Apps |"))
    }

    @Test
    fun imagesWithTextAroundStayInline() {
        assertNull(images("<p>Hello <img src=\"https://e.com/wave.gif\" width=\"20\"> there</p>").firstOrNull())
    }
}
