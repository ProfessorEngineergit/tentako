package io.github.professorengineergit.tentako.features.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownPiecesTest {
    private fun texts(md: String, breaks: Boolean = true) = MarkdownPieces.of(md, breaks).texts
    private fun with(md: String, breaks: Boolean = true, change: (String) -> String): String = MarkdownPieces.of(md, breaks).run { build(texts.map(change)) }

    private val readme = """
        # Ink *sketch*

        <p align="center">
          <a href="https://a.b"><img src="x.png" alt="Logo"></a>
        </p>

        [![CI](https://a.b/c.svg)](https://a.b) ![shot](docs/a.png)

        Draw with `Pen.down()` and
        read the [guide](docs/guide.md#start "Guide").

        - [x] Undo, thanks @octo and #12
        - See https://a.b/c_(d) for more

        > [!NOTE]
        > Needs Android 7

        | Key | What |
        |---|:--|
        | `a \| b` | either one |

        ```kotlin
        val a = "do not touch"
        ```

            also code

        [guide]: https://a.b "Title"

        ```mermaid
        graph TD
        ```
        The end.
    """.trimIndent()

    @Test fun nothingChangesWhenTheTranslatorAnswersTheSame() {
        assertEquals(readme, with(readme) { it })
        assertEquals("a b\n\n* c\r\n\n  ", with("a b\n\n* c\r\n\n  ") { it })
    }

    @Test fun onlyWordsAreSent() {
        val sent = texts(readme, breaks = false)
        assertEquals(
            listOf("Ink *sketch*", "Draw with {0} and read the {1}guide{2}.", "Undo, thanks {0} and", "See {0} for more", "Needs Android 7", "Key", "What", "either one", "The end."), sent,
        )
    }

    @Test fun theNameOnTopOfAReadmeStays() {
        assertEquals(listOf("A pen", "Install"), texts("# Ink\n\nA pen\n\n# Install", breaks = false))
        assertEquals(listOf("Question"), texts("# Question"))
    }

    @Test fun marksMayMove() {
        assertEquals("Mit `a` öffne [die Seite](b).", with("Open [the page](b) with `a`.") { assertEquals("Open {0}the page{1} with {2}.", it); "Mit {2} öffne { 0 } die Seite {1}.".replace("{ 0 } ", "{0}").replace(" {1}", "{1}") })
    }

    @Test fun brokenMarksAreAskedAgainInBits() {
        val pieces = MarkdownPieces.of("Use `a` for [this](b) now", true)
        listOf("Nimm {0} dafür", "{0} {1} {1}", "{2} {1} {0}", "").forEach { assertTrue(it, pieces.broken(listOf(it)).isNotEmpty()) }
        val bits = pieces.broken(listOf("Nimm")).getValue(0)
        assertEquals(listOf("Use", "for", "this", "now"), bits)
        assertEquals("Nimm `a` für [das](b) jetzt", pieces.build(listOf("Nimm"), mapOf(0 to listOf("Nimm", "für", "das", "jetzt"))))
    }

    @Test fun starsNeverShowUp() {
        assertEquals("Das ist **wichtig** hier", with("This is **important** here") { "Das ist ** wichtig ** hier" })
        assertEquals("Das ist wichtig hier", with("This is **important** here") { "Das ist wichtig** hier" })
    }

    @Test fun codeWithoutWordsAroundIsLeftOut() {
        assertEquals(emptyList<String>(), texts("`a b c`\n\nhttps://a.b\n\n@octo\n\n:tada:\n\n---\n\n12 %\n\n<br>"))
        assertEquals(listOf("你好"), texts("你好"))
    }

    @Test fun commentsKeepTheirLinesAndFilesJoinThem() {
        assertEquals(listOf("one line", "two line"), texts("one line\ntwo line"))
        assertEquals(listOf("one line two line"), texts("one line\ntwo line", breaks = false))
        assertEquals(listOf("one line", "two line"), texts("one line\n- two line", breaks = false))
        assertEquals(listOf("one line", "two line"), texts("one line  \ntwo line", breaks = false))
        assertEquals(listOf("words", "Title"), texts("words\nTitle\n---", breaks = false))
    }

    @Test fun tagsOverSeveralLinesStay() {
        assertEquals(listOf("Hello there"), texts("<img src=\"a\"\n  alt=\"some words\">\nHello there"))
        assertEquals(listOf("Hello there"), texts("<!-- a secret\nnote -->\nHello there"))
        assertEquals(listOf("More to read", "hidden part"), texts("<details><summary>More to read</summary>\n\nhidden part\n</details>"))
        assertEquals(listOf("if a <b then stop", "next line"), texts("if a <b then stop\nnext line"))
    }

    @Test fun aPipeInACellDoesNotSplitIt() {
        assertEquals("|a|\n|-|\n|x \\| y|".replace("|a|", "|a|"), with("|a|\n|-|\n|either one|") { if (it == "either one") "x | y" else it })
    }

    @Test fun linksFollowTheirHeading() {
        val original = "[Setup](#getting-started)\n\n## Getting started\n\nText"
        assertEquals("[Einrichten](#erste-schritte)\n\n## Erste Schritte\n\nText", HeadingLinks.repair(original, "[Einrichten](#getting-started)\n\n## Erste Schritte\n\nText"))
    }

    @Test fun longTextsGoInParts() {
        val texts = List(50) { "x".repeat(100) }
        val parts = Translators.chunks(texts, 1_000)
        assertEquals(texts, parts.flatten())
        assertTrue(parts.all { p -> p.sumOf { it.length } <= 1_000 })
        assertEquals(1, Translators.chunks(listOf("y".repeat(9_000)), 1_000).size)
    }

    @Test fun hugeAndOddTextsComeBack() {
        listOf("[".repeat(3_000), "`".repeat(3_001) + "a", "<".repeat(3_000) + "ab", "{0} is a mark {1}", "a ](b) c", "**", "| a\n|-", "> > - [ ] deep words").forEach { md ->
            assertEquals(md, with(md) { it })
            assertEquals(md, with(md, breaks = false) { it })
        }
    }

    @Test fun othersAreOnlyUsedWhenChosen() {
        val offline = Translator(Translators.OFFLINE, "a")
        val other = Translator("com.deepl.mobiletranslator", "b")
        assertEquals(null, Translators.choose(listOf(other), ""))
        assertEquals(null, Translators.choose(listOf(other), "gone"))
        assertEquals(other, Translators.choose(listOf(offline, other), other.packageName))
        assertEquals(offline, Translators.choose(listOf(offline, other), ""))
    }

    @Test fun onlyTranslatorsAreOffered() {
        listOf("com.google.android.apps.translate", "com.deepl.mobiletranslator").forEach { assertTrue(it, Translators.translates(it)) }
        listOf("com.google.android.googlequicksearchbox", "org.wikipedia").forEach { assertTrue(it, !Translators.translates(it)) }
    }
}
