package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IssueChangesTest {
    private val fromTemplate = Change.Create("o/r", "Crash", "Text", template = "Something doesn't work", repositoryId = "R_1")

    @Test fun labelsOfATemplateAreLeftToGitHub() {
        val request = fromTemplate.request()
        assertEquals("/graphql", request.path)
        assertTrue(request.body!!.contains("\"template\":\"Something doesn't work\""))
        assertFalse("may not be sent twice", request.idempotent)
        assertEquals(12, IssuesParsing.parseCreated("""{"data":{"createIssue":{"issue":{"number":12}}}}"""))
        assertEquals(13, IssuesParsing.parseCreated("""{"number":13,"title":"x"}"""))
    }

    @Test fun withoutTemplateOrRepositoryItGoesTheOldWay() {
        assertEquals("/repos/o/r/issues", fromTemplate.copy(template = null).request().path)
        assertEquals("/repos/o/r/issues", fromTemplate.copy(repositoryId = null).request().path)
    }

    @Test fun anUnknownTemplateDoesNotLoseTheIssue() {
        val tag = Change.tag(fromTemplate)
        val plain = Change.withoutTemplate(tag, "Could not find an issue template with name Something doesn't work")
        assertEquals("/repos/o/r/issues", plain!!.path)
        assertNull(Change.withoutTemplate(tag, "Issues are disabled"))
        assertNull(Change.withoutTemplate(Change.tag(fromTemplate.copy(template = null)), "Could not find an issue template"))
    }

    @Test fun statuses() {
        val body = """{"data":{"repository":{"planningStatuses":{"nodes":[
            {"id":"a","name":"Backlog","category":{"key":"backlog","state":"OPEN"}},{"id":"b","name":"In progress","category":{"key":"started","state":"OPEN"}},
            {"id":"d","name":"Draft","category":{"key":"backlog","state":"OPEN"}},{"id":"c","name":"Done","category":{"key":"completed","state":"CLOSED"}}]},
            "issueOrPullRequest":{"status":{"id":"a","name":"Backlog","category":{"key":"backlog","state":"OPEN"}}}}}}"""
        val (now, all) = IssuesParsing.parseStatus(body)
        assertEquals(IssueStatus("a", "Backlog", open = true, plain = true), now)
        assertEquals(listOf(true, true, true, false), all.map { it.open })
        assertFalse("a draft is worth showing", all[2].plain)
        val meta = ThreadMeta("I_1", "R_1", false, Permission.WRITE, status = now, statuses = all)
        assertEquals("In progress", Change.SetStatus("o/r", 1, "I_1", "b", "In progress").apply(meta).status?.name)
        assertEquals(null to emptyList<IssueStatus>(), IssuesParsing.parseStatus("""{"data":{"repository":{"issueOrPullRequest":{}}}}"""))
    }
}
