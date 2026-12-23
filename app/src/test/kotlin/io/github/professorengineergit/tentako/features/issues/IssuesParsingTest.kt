package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IssuesParsingTest {
    private fun fixture(name: String) = javaClass.getResource("/issues/$name")!!.readText()

    @Test
    fun timeline() {
        val events = IssuesParsing.parseTimeline(fixture("timeline.json"))
        assertEquals(9, events.size) // the last event has no time and is left out
        assertEquals(TimelineEvent("labeled", "octocat", events[0].createdAt, "bug", "d73a4a"), events[0])
        assertEquals("hubot", events[1].subject)
        assertEquals("New title", events[2].subject)
        assertEquals("Old", events[2].detail)
        assertEquals("other/repo#99", events[3].subject)
        assertEquals("https://github.com/other/repo/issues/99", events[3].url)
        assertEquals("Fixed in main.", events[4].detail)
        assertEquals("Mona", events[5].actor)
        assertEquals("abcdef1", events[5].subject)
        assertEquals("Fix crash", events[5].detail)
        assertEquals("not_planned", events[6].subject)
        assertTrue(events[7].minor)
        assertEquals("some_future_event", events[8].kind)
    }

    @Test
    fun threadDetails() {
        val meta = IssuesParsing.parseMeta(fixture("meta.json"), "o/r")
        assertEquals("I_42", meta.nodeId)
        assertEquals(Permission.TRIAGE, meta.permission)
        assertTrue(meta.permission.canTriage)
        assertFalse(meta.permission.canWrite)
        assertEquals(listOf("octocat"), meta.assignees.map { it.login })
        assertEquals("v2", meta.milestone?.title)
        assertEquals(4, meta.participantCount)
        assertEquals(Subscription.SUBSCRIBED, meta.subscription)
        assertEquals("too heated", meta.lockReason)
        assertTrue(meta.pinned)
        assertEquals(mapOf(Reaction.THUMBS_UP to 3), meta.reactions.counts)
        assertEquals(setOf(Reaction.THUMBS_UP), meta.reactions.mine)
        val comment = meta.comments.getValue(7001)
        assertEquals("IC_7", comment.nodeId)
        assertTrue(comment.minimized)
        assertEquals(2, comment.reactions.counts[Reaction.HEART])
        assertEquals(LinkedItem("o/r", 50, "Fix it", ItemState.MERGED, true), meta.linked.single())
    }

    @Test
    fun search() {
        val page = IssuesParsing.parseSearch(fixture("search.json"))
        assertEquals(2, page.total)
        assertEquals(listOf(false, true), page.items.map { it.isPullRequest })
        val row = page.items.first()
        assertEquals("o/r", row.repository)
        assertEquals(12, row.number)
        assertEquals(listOf("bug"), row.labels.map { it.name })
    }

    @Test
    fun pinned() {
        val body = """{"data":{"repository":{"pinnedIssues":{"nodes":[{"issue":{"number":3}},{"issue":{"number":8}}]}}}}"""
        assertEquals(setOf(3, 8), IssuesParsing.parsePinned(body))
        assertEquals(emptySet<Int>(), IssuesParsing.parsePinned("""{"data":{"repository":null}}"""))
    }

    @Test
    fun pullRequestsCloseWithoutAReason() {
        assertEquals("""{"state":"closed"}""", Change.Close("o/r", 4, "").request().body)
        assertEquals("""{"state":"closed","state_reason":"completed"}""", Change.Close("o/r", 4, "completed").request().body)
    }

    @Test
    fun changesSurviveTheOutboxTag() {
        val change = Change.SetLabels("o/r", 4, listOf("bug"), listOf("d73a4a"))
        assertEquals(change, Change.fromTag(Change.tag(change)))
        assertEquals(null, Change.fromTag("labels:o/r#4"))
        val request = Change.SetMilestone("o/r", 4, null, null).request()
        assertEquals("PATCH", request.method)
        assertEquals("/repos/o/r/issues/4", request.path)
        assertEquals("{\"milestone\":null}", request.body)
        assertFalse(Change.Create("o/r", "t", "b").request().idempotent)
    }

    @Test
    fun pendingReactionsApply() {
        val meta = IssuesParsing.parseMeta(fixture("meta.json"), "o/r")
        val after = Change.React("o/r", 42, "I_42", null, Reaction.THUMBS_UP, add = false).apply(meta)
        assertEquals(mapOf(Reaction.THUMBS_UP to 2), after.reactions.counts)
        assertTrue(after.reactions.mine.isEmpty())
        val comment = Change.React("o/r", 42, "IC_7", 7001, Reaction.HEART, add = true).apply(meta).comments.getValue(7001)
        assertEquals(3, comment.reactions.counts[Reaction.HEART])
    }

    @Test
    fun olderCommentsFollow() {
        fun page(info: String) = """{"data":{"repository":{"issueOrPullRequest":{"__typename":"Issue","comments":{"pageInfo":$info,
            "nodes":[{"id":"c5","databaseId":5,"isMinimized":true,"minimizedReason":"spam","viewerCanMinimize":true,"reactionGroups":[]}]}}}}}"""
        val more = page("""{"hasPreviousPage":true,"startCursor":"abc"}""")
        assertEquals("abc", IssuesParsing.olderComments(more))
        assertEquals(true, IssuesParsing.parseComments(more)[5L]?.minimized)
        assertEquals(null, IssuesParsing.olderComments(page("""{"hasPreviousPage":false,"startCursor":"abc"}""")))
    }
}
