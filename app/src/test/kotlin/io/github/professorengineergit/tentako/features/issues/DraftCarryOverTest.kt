package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftCarryOverTest {
    private fun area(id: String) = FormElement.Textarea(id, id, null, null, "", null, false)
    private fun input(id: String) = FormElement.Input(id, id, null, null, "", false)

    @Test
    fun answersStayWithTheirField() {
        val saved = NewDraft(title = "Crash", text = mapOf("steps" to "1. open", "gone" to "my logs"), chosen = mapOf("os" to setOf(2)), template = 1)
        val fresh = NewDraft(text = mapOf("steps" to "", "more" to ""), chosen = mapOf("os" to setOf(0)), template = 2)
        val next = carryOver(saved, fresh, listOf(input("steps"), area("more")))
        assertEquals("Crash", next.title)
        assertEquals("1. open", next.text["steps"])
        assertEquals("my logs", next.text["more"])
        assertEquals(setOf(0), next.chosen["os"])
        assertEquals(2, next.template)
    }

    @Test
    fun markdownKeepsWhatWasWritten() {
        val next = carryOver(NewDraft(body = "old text", template = 1), NewDraft(body = "## New", template = 2), emptyList())
        assertEquals("## New\n\nold text", next.body)
    }

    @Test
    fun stampFollowsTheFields() {
        fun template(vararg form: FormElement) = IssueTemplate("bug.yml", "Bug", "", "", emptyList(), emptyList(), null, form.toList(), "")
        assertEquals(template(area("a")).stamp(), template(area("a")).stamp())
        assertNotEquals(template(area("a")).stamp(), template(area("a"), input("b")).stamp())
    }

    @Test
    fun withoutATextBoxTheRestStaysVisible() {
        val next = carryOver(NewDraft(text = mapOf("gone" to "my logs"), template = 1), NewDraft(template = 2), listOf(input("steps")))
        assertEquals("my logs", next.body)
    }

    @Test
    fun fieldsWithoutIdFollowTheirLabel() {
        fun form(vararg labels: String) = IssueForms.parseForm("a.yml", "name: Bug\nbody:\n" + labels.joinToString("") { "  - type: input\n    attributes:\n      label: $it\n" })!!.form
        val first = form("Version", "Device").associate { it.label to it.id }
        val second = form("Device", "Version").associate { it.label to it.id }
        assertEquals(first, second)
        assertEquals(2, form("Same", "Same").map { it.id }.toSet().size)
    }

    @Test
    fun linksPickOptions() {
        val os = FormElement.Dropdown("os", "OS", null, listOf("Android", "iOS"), false, null, false)
        assertEquals(mapOf("os" to setOf(1)), IssueForms.chosenBy(listOf(os), mapOf("os" to "ios")))
        assertEquals(emptyMap<String, Set<Int>>(), IssueForms.chosenBy(listOf(os), mapOf("os" to "Windows")))
    }

    private val os = FormElement.Dropdown("os", "OS", null, listOf("Android", "iOS"), false, null, false)
    private val old = listOf(input("steps"), os)
    private val written = NewDraft(title = "Crash", text = mapOf("steps" to "1. open"), chosen = mapOf("os" to setOf(1)), labels = listOf("bug"), milestone = 3, template = 1).rendered(old)
    private val moved = listOf(area("more"), os.copy(options = listOf("Web", "Android", "iOS")))
    private val fresh = NewDraft(template = 2, chosen = mapOf("os" to setOf(0)))

    @Test
    fun aChangedFormLeavesTheTextAlone() {
        val shown = opened(written, fresh, moved)
        assertTrue(shown.plain)
        assertEquals("### steps\n\n1. open\n\n### OS\n\niOS", shown.body)
        assertEquals(listOf("bug"), shown.labels)
        assertEquals(3, shown.milestone)
        // still to be decided after another start
        assertEquals(shown, opened(shown.rendered(moved), fresh, moved))
        assertEquals(1, shown.template)
    }

    @Test
    fun mergingBringsAnswersAndChoicesOver() {
        val next = carryOver(opened(written, fresh, moved), fresh, moved)
        assertFalse(next.plain)
        assertEquals("1. open", next.text["more"])
        assertEquals(setOf(2), next.chosen["os"])
        assertEquals("", next.body)
        assertEquals("Crash", next.title)
        assertEquals(listOf("bug"), next.labels)
        assertEquals(2, next.template)
    }

    @Test
    fun mergingAfterEditingKeepsTheEdit() {
        val shown = opened(written, fresh, moved)
        val added = carryOver(shown.copy(body = shown.body + "\n\nalso this"), fresh, moved)
        assertEquals("also this\n\n1. open", added.text["more"])
        val rewritten = carryOver(shown.copy(body = "all new words"), fresh, moved)
        assertEquals("all new words", rewritten.text["more"])
        assertEquals(setOf(0), rewritten.chosen["os"])
    }

    @Test
    fun keptAsTextStaysText() {
        val kept = opened(written, fresh, moved).copy(template = 2)
        assertEquals(kept, opened(kept, fresh, moved))
    }

    @Test
    fun anUnchangedTemplateOpensAsWritten() {
        assertEquals(written, opened(written, fresh.copy(template = 1), old))
        assertTrue(written.same(written.copy(template = null, rendered = null, picked = emptyMap())))
        assertFalse(written.same(written.copy(milestone = 4)))
        // markdown waits for the choice too
        val text = NewDraft(body = "mine", template = 1)
        assertEquals(text, opened(text, fresh, emptyList()))
    }

    @Test
    fun answersToDifferentFormsMeetAsText() {
        val merged = mergeNewDraft(NewDraft(text = mapOf("more" to "second"), template = 2).rendered(moved), written)
        assertTrue(merged.plain)
        assertTrue(merged.body.contains("1. open") && merged.body.contains("second"))
        assertEquals(merged.body, carryOver(merged, fresh, moved).text["more"])
    }
}
