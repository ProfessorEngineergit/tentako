package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.people.markdown.AlertKind
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.features.people.markdown.InlineMath
import io.github.professorengineergit.tentako.features.people.markdown.MathText
import io.github.professorengineergit.tentako.features.people.markdown.InlineSize
import io.github.professorengineergit.tentako.features.people.markdown.MdBlock
import io.github.professorengineergit.tentako.features.people.markdown.MdImage
import io.github.professorengineergit.tentako.features.people.markdown.MdOptions
import io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichMarkdownTest {
    private val repo = MdOptions(repository = "octo/repo")
    private fun text(markdown: String, options: MdOptions = repo) = (RichMarkdown.parse(markdown, options).single() as MdBlock.Text).markdown

    @Test fun emojiShortcodes() {
        assertEquals("Ship it 🎉🚀", Emoji.replace("Ship it :tada::rocket:"))
        assertEquals("🦦 👨\u200D💻", Emoji.replace(":otter: :man_technologist:"))
        assertEquals("at 10:30:00 :not_an_emoji:", Emoji.replace("at 10:30:00 :not_an_emoji:"))
        assertEquals("👍 done", text(":+1: done"))
    }

    @Test fun mentionsBecomeLinks() {
        assertEquals("Thanks [@mona](https://github.com/mona)!", text("Thanks @mona!"))
        assertEquals("cc [@octo/docs](https://github.com/orgs/octo/teams/docs)", text("cc @octo/docs"))
        // a package, not a team
        assertEquals("Upgrade @angular/cli", text("Upgrade @angular/cli"))
    }

    @Test fun emailsCodeAndLinksAreLeftAlone() {
        assertEquals("mail me@example.com", text("mail me@example.com"))
        assertEquals("run `npm i @scope/pkg` now", text("run `npm i @scope/pkg` now"))
        assertEquals("[@mona](https://example.com)", text("[@mona](https://example.com)"))
        assertEquals("see https://github.com/o/r/issues/1#issuecomment-2", text("see https://github.com/o/r/issues/1#issuecomment-2"))
        val fenced = "```\n@mona #12 :tada:\n```"
        assertEquals(MdBlock.Code("", "@mona #12 :tada:"), RichMarkdown.parse(fenced, repo).single())
    }

    @Test fun issueReferences() {
        assertEquals("Fixes [#12](https://github.com/octo/repo/issues/12).", text("Fixes #12."))
        assertEquals("Fixes [GH-12](https://github.com/octo/repo/issues/12)", text("Fixes GH-12"))
        assertEquals("Fixes #12.", text("Fixes #12.", MdOptions()))
        assertEquals("See [other/lib#3](https://github.com/other/lib/issues/3)", text("See other/lib#3", MdOptions()))
        assertEquals("# Heading", text("# Heading"))
        assertEquals("&#123; stays", text("&#123; stays"))
    }

    @Test fun smartTextCanBeTurnedOff() {
        assertEquals("@mona #1 :tada:", text("@mona #1 :tada:", repo.copy(smart = false)))
    }

    @Test fun alerts() {
        val blocks = RichMarkdown.parse("Before\n\n> [!WARNING]\n> Careful with **this**.\n> Second line\n\nAfter")
        assertEquals(3, blocks.size)
        val alert = blocks[1] as MdBlock.Alert
        assertEquals(AlertKind.WARNING, alert.kind)
        assertEquals("Careful with **this**.\nSecond line", (alert.blocks.single() as MdBlock.Text).markdown)
        assertEquals(AlertKind.NOTE, (RichMarkdown.parse("> [!note]\n> x").single() as MdBlock.Alert).kind)
        // plain quote, not an alert
        assertTrue(RichMarkdown.parse("> just a quote").single() is MdBlock.Text)
    }

    @Test fun detailsAreCollapsible() {
        val blocks = RichMarkdown.parse("<details>\n<summary><b>Logs</b></summary>\n\n```\nerror\n```\n</details>\n\nEnd")
        val details = blocks[0] as MdBlock.Details
        assertEquals("**Logs**", details.summary)
        assertFalse(details.open)
        assertEquals(MdBlock.Code("", "error"), details.blocks.single())
        assertEquals("End", (blocks[1] as MdBlock.Text).markdown)
        assertTrue((RichMarkdown.parse("<details open><summary>S</summary>\nx\n</details>")[0] as MdBlock.Details).open)
    }

    @Test fun nestedDetails() {
        val outer = RichMarkdown.parse("<details><summary>A</summary>\n<details><summary>B</summary>\ninner\n</details>\n</details>").single() as MdBlock.Details
        assertEquals("A", outer.summary)
        assertEquals("B", (outer.blocks.single() as MdBlock.Details).summary)
    }

    @Test fun mermaidAndMathBlocks() {
        val blocks = RichMarkdown.parse("```mermaid\ngraph TD\nA-->B\n```\n\n```math\nx^2\n```\n\n$$\n\\frac{a}{b}\n$$\n\n\$\$E=mc^2\$\$")
        assertEquals(MdBlock.Mermaid("graph TD\nA-->B"), blocks[0])
        assertEquals(MdBlock.Math("x^2"), blocks[1])
        assertEquals(MdBlock.Math("\\frac{a}{b}"), blocks[2])
        assertEquals(MdBlock.Math("E=mc^2"), blocks[3])
        val off = RichMarkdown.parse("```mermaid\ngraph TD\n```", MdOptions(mermaid = false)).single()
        assertEquals(MdBlock.Code("mermaid", "graph TD"), off)
    }

    @Test fun inlineMath() {
        assertEquals("Area ${InlineMath.markdown("A = \\pi r^2")}, done", text("Area \$A = \\pi r^2\$, done"))
        assertEquals("costs \$5 and \$10", text("costs \$5 and \$10"))
        assertEquals("${InlineMath.markdown("x^2")} code-safe", text("\$`x^2`\$ code-safe"))
        assertEquals("a ${InlineMath.markdown("x", display = true)} b", text("a \$\$x\$\$ b"))
        assertEquals("# On ${InlineMath.markdown("x_1", heading = 1)}", text("# On \$x_1\$"))
        assertEquals("> ${InlineMath.markdown("a + b", display = true)}", text("> \$\$\n> a + b\n> \$\$"))
        assertEquals("`\$x\$` and \\\$5\$", text("`\$x\$` and \\\$5\$"))
        assertEquals("√(x+1)", MathText.toUnicode("\\sqrt{x+1}"))
        assertEquals("(a+b)/2", MathText.toUnicode("\\frac{a+b}{2}"))
        assertEquals("xᵢ ≤ ∑ yⁿ", MathText.toUnicode("x_i \\leq \\sum y^n"))
        assertEquals("ℝ", MathText.toUnicode("\\mathbb{R}"))
        assertEquals("e^(iπ)", MathText.toUnicode("e^{i\\pi}"))
    }

    @Test fun formulasSurviveTheTrip() {
        val tex = "\\frac{a_1}{b} @user #12 :tada: [x](y) | \\| ü"
        val md = InlineMath.markdown(tex)
        val link = md.substringAfter("](").removeSuffix(")")
        assertTrue(InlineMath.isFormula(link))
        assertEquals(tex, InlineMath.tex(link))
        assertEquals(md, RichMarkdown.imagesAsLinks(md))
        assertEquals("see $md now", text("see \$$tex\$ now"))
        assertEquals("${InlineMath.markdown("a < b")}, ${InlineMath.markdown("c > d")}", text("\$a < b\$, \$c > d\$"))
        assertEquals("[a](https://x.test/\$b\$/c)", text("[a](https://x.test/\$b\$/c)"))
    }

    @Test fun footnotes() {
        val blocks = RichMarkdown.parse("Claim[^1] and more[^note].\n\n[^1]: First source.\n[^note]: Second.")
        assertEquals("Claim¹ and more².", (blocks[0] as MdBlock.Text).markdown)
        assertEquals(MdBlock.Footnotes(listOf("1" to "First source.", "note" to "Second.")), blocks[1])
    }

    @Test fun picturesFollowTheTheme() {
        val picture = """
            <picture>
              <source media="(prefers-color-scheme: dark)" srcset="https://x.test/dark.png">
              <source media="(prefers-color-scheme: light)" srcset="https://x.test/light.png">
              <img alt="Logo" src="https://x.test/fallback.png">
            </picture>
        """.trimIndent()
        fun src(dark: Boolean) = RichMarkdown.parse(picture, MdOptions(dark = dark)).filterIsInstance<MdBlock.Images>().single().items.single()
        assertEquals("https://x.test/dark.png", src(true).src)
        assertEquals("https://x.test/light.png", src(false).src)
        assertEquals("Logo", src(true).alt)
    }

    @Test fun themeOnlyImages() {
        val md = "![a](https://x.test/d.png#gh-dark-mode-only)![b](https://x.test/l.png#gh-light-mode-only)"
        fun src(dark: Boolean) = (RichMarkdown.parse(md, MdOptions(dark = dark)).single() as MdBlock.Images).items.single().src
        assertEquals("https://x.test/d.png", src(true))
        assertEquals("https://x.test/l.png", src(false))
    }

    @Test fun readmeHtml() {
        val blocks = RichMarkdown.parse("<p align=\"center\"><img src=\"https://x.test/a.png\" alt=\"A\" width=\"100\"></p>\n<a href=\"https://x.test\">Site</a><br>\n<!-- hidden -->")
        assertEquals(MdBlock.Images(listOf(MdImage("https://x.test/a.png", "A", null, 100, null, null)), center = true), blocks[0])
        assertEquals("[Site](https://x.test)", (blocks[1] as MdBlock.Text).markdown.trim())
        assertEquals(2, blocks.size)
    }

    @Test fun referenceLinksSurviveSplitting() {
        val blocks = RichMarkdown.parse("See [docs][d].\n\n```mermaid\ngraph TD\nA-->B\n```\n\nAgain [docs][d].\n\n[d]: https://x.test")
        val texts = blocks.filterIsInstance<MdBlock.Text>()
        assertEquals(listOf("See [docs](https://x.test).", "Again [docs](https://x.test)."), texts.map { it.markdown })
    }

    @Test fun plainTextTakesTheFastPath() {
        assertTrue(RichMarkdown.isPlain("Looks good to me"))
        assertFalse(RichMarkdown.isPlain("cc @mona"))
    }

    @Test fun badgeLineBecomesTappableImageRow() {
        val line = "[![CI](https://img.shields.io/ci.svg)](https://github.com/o/r/actions) [![License: GPL](https://img.shields.io/l.svg \"GPL\")](<https://github.com/o/r/blob/main/LICENSE>) ![plain](https://x.org/p.png)"
        val row = RichMarkdown.imageLine(line)!!
        assertEquals(3, row.items.size)
        assertEquals("https://github.com/o/r/actions", row.items[0].link)
        assertEquals("https://img.shields.io/l.svg", row.items[1].src)
        assertEquals("https://github.com/o/r/blob/main/LICENSE", row.items[1].link)
        assertEquals(null, row.items[2].link)
        val blocks = RichMarkdown.parse("# Title\n\n$line\n\nText", MdOptions())
        assertTrue(blocks.any { it is MdBlock.Images })
    }

    @Test fun imageInsideProseStaysTextButKeepsItsLink() {
        assertEquals(null, RichMarkdown.imageLine("See [![x](https://a/b.png)](https://c/d) here"))
        assertEquals(mapOf("https://a/b.png" to "https://c/d"), RichMarkdown.imageLinks("See [![x](https://a/b.png)](https://c/d) here"))
    }

    @Test fun htmlListsQuotesAndCode() {
        val all = RichMarkdown.parse("<ul><li>one</li><li>two</li></ul>\n\n<ol><li>a</li><li>b</li></ol>", repo).filterIsInstance<MdBlock.Text>().joinToString("\n") { it.markdown }
        assertTrue(all, "- one" in all && "- two" in all && "1. a" in all && "2. b" in all)
        assertTrue(text("<blockquote>wise words</blockquote>").contains("> wise words"))
        assertTrue(text("press <code>ctrl</code> and <s>old</s>").let { "`ctrl`" in it && "~~old~~" in it })
        assertEquals(MdBlock.Code("", "x < y"), RichMarkdown.parse("<pre>x &lt; y</pre>", repo).single())
    }

    @Test fun readmeRewriteKeepsHtmlForTheRenderer() {
        val out = io.github.professorengineergit.tentako.features.repos.ReadmeLinks.rewrite(
            "<details><summary>More</summary>\n\nhidden\n\n</details>\n\n<img src=\"logo.png\" width=\"100px;\">", "o/r", "main", "", true,
        )
        assertTrue(out, "<details>" in out && "<summary>More</summary>" in out)
        assertTrue(out, "src=\"https://raw.githubusercontent.com/o/r/main/logo.png\"" in out && "width=\"100px;\"" in out)
        val blocks = RichMarkdown.parse(out, repo)
        assertTrue(blocks.toString(), blocks.any { it is MdBlock.Details })
        val image = blocks.filterIsInstance<MdBlock.Images>().single().items.single()
        assertEquals(100, image.width)
    }

    @Test fun tablesBecomeBlocks() {
        val t = RichMarkdown.parse("| Name | Notes |\n| :-- | --: |\n| a \\| b | `x|y` |\n| c |", repo).single() as MdBlock.Table
        assertEquals(listOf("Name", "Notes"), t.header)
        assertEquals(listOf('l', 'r'), t.align)
        assertEquals(listOf("a | b", "`x|y`"), t.rows[0])
        assertEquals(listOf("c", ""), t.rows[1])
    }

    @Test fun codeSpansKeepTheirHtml() {
        assertEquals("Use `Vec<i>` and `<div>`", text("Use `Vec<i>` and `<div>`"))
        assertEquals("`<!-- x -->` stays", text("`<!-- x -->` stays"))
        assertEquals("``a ` <b>`` and *i*", text("``a ` <b>`` and <i>i</i>"))
        // an unclosed one is plain text
        assertEquals("a ` **b**", text("a ` <b>b</b>"))
    }

    @Test fun codeSpanTexts() {
        assertEquals("Vec<i>", RichMarkdown.codeSpanText("`Vec<i>`"))
        assertEquals("a ` b", RichMarkdown.codeSpanText("`` a ` b ``"))
        assertEquals("``", RichMarkdown.codeSpanText("``"))
    }

    @Test fun picturesAsLinks() {
        assertEquals("[Logo](https://x.test/a.png) [CI](https://x.test) `![a](b)` [c.svg](https://x.test/c.svg?s=1)",
            RichMarkdown.imagesAsLinks("![Logo](https://x.test/a.png#size=20x) [![CI](https://x.test/ci.svg)](https://x.test) `![a](b)` ![](https://x.test/c.svg?s=1)"))
    }

    @Test fun codeInListsAndQuotesStaysAsWritten() {
        val list = "1. Install\n\n    ```sh\n    npm i @octo/cli #12 <b>x</b> :tada:\n    ```\n\n2. Run"
        assertEquals(list, text(list))
        val quote = "> ```\n> npm i @octo/cli #12\n> ```\n> cc"
        assertEquals(quote, text(quote))
        val indented = "Run:\n\n    npm i @octo/cli #12 <b>x</b>\n\nDone"
        assertEquals(indented, text(indented))
        // deeper list items are text, not code
        assertTrue(text("- a\n\n    see #12").contains("[#12]("))
        assertTrue(text("- a\n    - see #12").contains("[#12]("))
    }

    @Test fun aLanguageOfADiagramInAListIsNoBlock() {
        assertTrue(RichMarkdown.parse("- x\n  ```kotlin\n  val a = 1\n  ```", repo).none { it is MdBlock.Code })
    }

    @Test fun emphasisAsHtml() {
        assertEquals("*Hello* **world**", text("<em>Hello</em> <b>world</b>"))
        assertEquals("a **b** c", text("a<b> b </b>c"))
        assertEquals("**Name:**\u200Avalue", text("<b>Name:</b>value"))
        assertEquals("***both***", text("<b><i>both</i></b>"))
    }

    @Test fun centredTextIsMarked() {
        val blocks = RichMarkdown.parse("<div align=\"center\">\n\n# Title\n\n<p>Hello <em>there</em></p>\n\n```\ncode\n```\n\nStill\n</div>\n\nLeft")
        val texts = blocks.filterIsInstance<MdBlock.Text>()
        assertEquals(listOf(true, true, false), listOf(texts.first(), texts[texts.size - 2], texts.last()).map { it.center })
        assertEquals("Left", texts.last().markdown)
        assertTrue(blocks.contains(MdBlock.Code("", "code")))
        // the end tag is missing often enough
        assertEquals(listOf(true, false), RichMarkdown.parse("<p align=center>One\n<p>Two").filterIsInstance<MdBlock.Text>().map { it.center })
        assertTrue((RichMarkdown.parse("<h1 align=\"center\">Hi</h1>").single() as MdBlock.Text).let { it.center && it.markdown == "# Hi" && it.anchor == "hi" })
    }

    @Test fun inlinePicturesKeepTheirSize() {
        assertEquals("# Hi ![w](https://x.test/w.gif#size=28x)", text("<h1>Hi <img src=\"https://x.test/w.gif\" width=\"28px\" alt=\"w\"></h1>"))
        assertEquals("https://x.test/w.gif" to InlineSize(28, null, null), InlineSize.split("https://x.test/w.gif#size=28x"))
        assertEquals("https://x.test/w.gif" to InlineSize(null, null, .5f), InlineSize.split(InlineSize.of("50%", null).on("https://x.test/w.gif")))
        assertEquals("https://x.test/w.gif#top" to InlineSize(null, null, null), InlineSize.split("https://x.test/w.gif#top"))
        assertEquals(InlineSize(4000, null, null), InlineSize.of("99999999", "abc"))
    }

    @Test fun invisiblePicturesAreDropped() {
        for (size in listOf("width=\"0\" height=\"0\"", "width=1 height=1", "height=\"0\"", "width=\"0%\"")) {
            assertEquals(size, "a  b", text("a <img src=\"https://x.test/count.svg\" $size> b"))
            assertTrue(size, RichMarkdown.parse("<img src=\"https://x.test/count.svg\" $size>").isEmpty())
        }
    }

    @Test fun anchorsLikeOnTheWeb() {
        assertEquals("-features", RichMarkdown.slug("🚀 Features"))
        assertEquals("a--b", RichMarkdown.slug("A & B"))
        assertEquals("übersicht", RichMarkdown.slug("Übersicht"))
        assertEquals("übersicht", RichMarkdown.fragment("#%C3%BCbersicht"))
        val blocks = RichMarkdown.parse("<a name=\"top\"></a>\n\n## See [docs][d][^1]\n\n## See\n\n[d]: https://x.test\n[^1]: note").filterIsInstance<MdBlock.Text>()
        assertEquals("see-docs", blocks[0].anchor?.removeSuffix("1"))
        assertEquals(listOf("top"), blocks[0].ids)
        assertEquals("see", blocks[1].anchor)
    }

    @Test fun labelsThatLookLikeIssues() {
        assertEquals("Fix [#123](https://x.test/123)", text("Fix [#123]\n\n[#123]: https://x.test/123").trim())
        val table = RichMarkdown.parse("| a |\n| - |\n| [docs][1] |\n\n> [!NOTE]\n> [x][1]\n\n[1]: https://x.test", repo)
        assertEquals("[docs](https://x.test)", (table[0] as MdBlock.Table).rows[0][0])
        assertEquals("[x](https://x.test)", ((table[1] as MdBlock.Alert).blocks[0] as MdBlock.Text).markdown)
        assertEquals("[![b](https://x.test/b.svg)](https://x.test)", RichMarkdown.parse("a [![b][i]][l]\n\n[i]: https://x.test/b.svg\n[l]: https://x.test").filterIsInstance<MdBlock.Text>().single().markdown.trim().removePrefix("a "))
        // task lists and array access are no labels
        assertEquals("- [x] done [0]", text("- [x] done [0]\n\n[d]: https://x.test").trim())
    }

    @Test fun tablesInsideAPageKeepWhatIsAround() {
        val blocks = RichMarkdown.parse("Before\n<table><tr><td>a<td>b<tr><td><code>x|y</code></td><td>d</td></tr></table>\nAfter", repo)
        assertEquals("Before", (blocks.first() as MdBlock.Text).markdown.trim())
        assertEquals(listOf(listOf("`x|y`", "d")), (blocks[1] as MdBlock.Table).rows)
        assertEquals("After", (blocks.last() as MdBlock.Text).markdown.trim())
    }

    /** a comment can have 65,000 characters. each of these took seconds or minutes when a pattern started over at every tag */
    @Test(timeout = 300_000) fun hostileTextIsReadOnce() {
        val cpu = java.lang.management.ManagementFactory.getThreadMXBean()
        for (piece in listOf(
            "<!--", "<a ", "<a href=x>", "<pre>", "<picture>", "<b>", "<i><b>", "<table>", "<details>", "<h1>", "<div align=center>", "<p>", "`", "``` ", "``", "[", "![", "[a](", "![a](",
            "[a][", "$", "$$\n", "$\\", "<", "<img ", "<img src=a>", "\n> ", "> [!NOTE]\n", "<li>", "|a", "|a|\n|-|\n", ":a", "@a", "[^a]", "*", "_", "[a]: b\n", "a\n\n", "    a\n", "\n```\n", "<br>", " \n", "&", "[![a](", "<td>", "<tr>", "# ", " #", "| - ", " ", "\n", "\t", "\n ", " <br>", "\n<p>x", "- a\n    ", "https://", "<summary>",
        )) {
            val text = piece.repeat(65_000 / piece.length)
            fun read(): Long {
                val start = cpu.currentThreadCpuTime
                RichMarkdown.parse(text, repo)
                RichMarkdown.parse("[a]: b\n<b>`x`</b>\n# $text<b>x</b>", repo)
                RichMarkdown.isPlain(text)
                return (cpu.currentThreadCpuTime - start) / 1_000_000
            }
            // the time this thread worked, a busy machine doesn't count. Once more before it fails
            val ms = read().let { if (it < 8000) it else read() }
            assertTrue("${piece.trim()} took $ms ms", ms < 8000)
        }
    }
}
