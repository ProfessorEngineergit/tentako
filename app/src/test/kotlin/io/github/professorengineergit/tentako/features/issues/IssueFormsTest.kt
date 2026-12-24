package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IssueFormsTest {
    private fun fixture(name: String) = javaClass.getResource("/issues/$name")!!.readText()

    @Test
    fun yamlBasics() {
        val tree = Yaml.parse(
            """
            # comment
            a: plain text # trailing comment
            b: "quoted: with colon"
            c: 'it''s'
            d: [x, "y z", 3]
            e:
            - one
            - two
            f:
              g: |-
                line 1
                line 2
              h: >
                folded
                text

                new paragraph
            i: ~
            j: a long
              plain value
            k: "#not a comment"
            """.trimIndent(),
        )
        assertEquals("plain text", tree.str("a"))
        assertEquals("quoted: with colon", tree.str("b"))
        assertEquals("it's", tree.str("c"))
        assertEquals(listOf("x", "y z", "3"), tree.list("d"))
        assertEquals(listOf("one", "two"), tree.list("e"))
        assertEquals("line 1\nline 2", tree.map("f").str("g"))
        assertEquals("folded text\nnew paragraph\n", tree.map("f").str("h"))
        assertNull(tree.str("i"))
        assertEquals("a long plain value", tree.str("j"))
        assertEquals("#not a comment", tree.str("k"))
    }

    /** the row in the settings fills in `version`, and one answer has to be enough */
    @Test
    fun ownFormsAskForOneThing() {
        val forms = listOf("bug.yml", "idea.yml").associateWith { IssueForms.parseTemplate(it, java.io.File("../.github/ISSUE_TEMPLATE/$it").readText())!!.form }
        assertTrue(forms.getValue("bug.yml").any { it is FormElement.Input && it.id == "version" })
        forms.values.forEach { form -> assertEquals(1, IssueForms.missing(form, IssueForms.initialValues(form)).size) }
    }

    @Test
    fun nestedSequencesOfMappings() {
        val tree = Yaml.parse("items:\n  - name: a\n    url: https://x.y/z\n  - name: b\n    tags: [1, 2]\n")
        val items = tree.list("items")!!
        assertEquals("a", items[0].str("name"))
        assertEquals("https://x.y/z", items[0].str("url"))
        assertEquals(listOf("1", "2"), items[1].list("tags"))
    }

    @Test
    fun parsesIssueForm() {
        val template = IssueForms.parseTemplate("bug_report.yml", fixture("bug_report.yml"))!!
        assertEquals("Bug Report", template.name)
        assertEquals("File a bug report.", template.about)
        assertEquals("[Bug]: ", template.title)
        assertEquals(listOf("bug", "triage"), template.labels)
        assertEquals(listOf("octocat"), template.assignees)
        assertEquals("bug", template.type)
        assertEquals(7, template.form.size)
        val intro = template.form[0] as FormElement.Markdown
        assertTrue(intro.value.startsWith("Thanks for taking"))
        assertTrue(intro.value.contains("\n\nPlease search"))
        val version = template.form[3] as FormElement.Dropdown
        assertEquals(listOf("1.0.2 (Default)", "1.0.3 (Edge)"), version.options)
        assertEquals(0, version.default)
        assertTrue(version.required)
        assertTrue((template.form[4] as FormElement.Dropdown).multiple)
        assertEquals("shell", (template.form[5] as FormElement.Textarea).render)
        val terms = template.form[6] as FormElement.Checkboxes
        assertEquals(listOf(true, false), terms.options.map { it.required })
    }

    @Test
    fun buildsBodyLikeGitHub() {
        val form = IssueForms.parseTemplate("bug_report.yml", fixture("bug_report.yml"))!!.form
        val start = IssueForms.initialValues(form)
        assertEquals("A bug happened!", start.text["what-happened"])
        assertEquals(setOf(0), start.chosen["version"])
        assertEquals(listOf("Code of Conduct"), IssueForms.missing(form, start))

        val values = start.copy(
            text = start.text + ("logs" to "error: boom\n"),
            chosen = start.chosen + ("browsers" to setOf(1, 0)) + ("terms" to setOf(0)),
        )
        assertTrue(IssueForms.missing(form, values).isEmpty())
        val expected = """
            ### Contact Details

            _No response_

            ### What happened?

            A bug happened!

            ### Version

            1.0.2 (Default)

            ### What browsers are you seeing the problem on?

            Firefox, Chrome

            ### Relevant log output

            ```shell
            error: boom
            ```

            ### Code of Conduct

            - [X] I agree to follow this project's Code of Conduct
            - [ ] I searched for duplicates
        """.trimIndent()
        assertEquals(expected, IssueForms.buildBody(form, values))
    }

    @Test
    fun parsesMarkdownTemplate() {
        val template = IssueForms.parseTemplate("feature.md", fixture("feature.md"))!!
        assertEquals("Feature request", template.name)
        assertEquals("[Idea] ", template.title)
        assertEquals(listOf("enhancement", "needs triage"), template.labels)
        assertTrue(template.assignees.isEmpty())
        assertFalse(template.isForm)
        assertTrue(template.body.startsWith("**Is your feature request"))
    }

    @Test
    fun parsesConfig() {
        val config = IssueForms.parseConfig(fixture("config.yml"))
        assertFalse(config.blankIssuesEnabled)
        assertEquals(2, config.contactLinks.size)
        assertEquals("Security: report a vulnerability", config.contactLinks[1].name)
        assertEquals("Please report security vulnerabilities privately, not here.", config.contactLinks[1].about)
        assertTrue(IssueForms.parseConfig("").blankIssuesEnabled)
    }

    @Test
    fun templateFiles() {
        assertTrue(IssueForms.isTemplateFile("bug.yaml"))
        assertTrue(IssueForms.isTemplateFile("Feature.md"))
        assertFalse(IssueForms.isTemplateFile("config.yml"))
        assertFalse(IssueForms.isTemplateFile("README.txt"))
    }
}
