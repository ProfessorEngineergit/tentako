package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IssueQueryTest {
    @Test
    fun defaultFilterQuery() {
        assertEquals("repo:octo/app is:issue is:open", IssueFilter().query("octo/app"))
    }

    @Test
    fun fullFilterQuery() {
        val filter = IssueFilter(
            state = StateFilter.CLOSED, assignedToMe = true, createdByMe = true, mentionsMe = true,
            labels = listOf("bug", "good first issue"), milestone = "v2.0", noAssignee = true,
            sort = IssueSort.UPDATED, text = "crash",
        )
        assertEquals(
            "repo:octo/app is:issue is:closed assignee:@me author:@me mentions:@me label:bug label:\"good first issue\" milestone:v2.0 no:assignee crash",
            filter.query("octo/app"),
        )
        assertEquals("updated", filter.sort.field)
    }

    @Test
    fun severalRepositories() {
        assertEquals(
            "repo:a/b repo:c/d is:issue is:open no:label",
            IssueFilter(noLabel = true, sort = IssueSort.OLDEST).queryIn(listOf("repo:a/b", "repo:c/d")),
        )
        assertEquals("org:github is:issue is:open", IssueFilter().queryIn(listOf("org:github")))
    }

    @Test
    fun parsesWebsiteQuery() {
        val filter = IssueFilter.parse("is:issue state:open label:\"good first issue\" assignee:@me sort:updated-desc repo:x/y flaky test")
        assertEquals(StateFilter.OPEN, filter.state)
        assertEquals(listOf("good first issue"), filter.labels)
        assertEquals(true, filter.assignedToMe)
        assertEquals(IssueSort.UPDATED, filter.sort)
        assertEquals("flaky test", filter.text)
    }

    @Test
    fun withoutStateMeansAll() {
        assertEquals(StateFilter.ALL, IssueFilter.parse("author:@me").state)
    }

    @Test
    fun roundTrip() {
        val filter = IssueFilter(labels = listOf("needs triage"), milestone = "Q1 2027", noLabel = false, sort = IssueSort.COMMENTS, text = "type:bug")
        assertEquals(filter, IssueFilter.parse(filter.visibleQuery()))
    }

    @Test
    fun triageQueue() {
        assertEquals("repo:o/r is:issue is:open no:label no:assignee", IssueFilter.triage(true, true, null).query("o/r"))
        assertEquals("repo:o/r is:issue is:open label:\"needs triage\"", IssueFilter.triage(true, false, "needs triage").query("o/r"))
        assertEquals(IssueSort.OLDEST, IssueFilter.triage(true, true, null).sort)
    }

    @Test
    fun plusIsPartOfAName() {
        assertEquals(listOf("C++"), IssueFilter.parse("label:C++").labels)
        assertEquals("c++ crash", IssueFilter.parse("c++ crash").text)
        assertEquals("repo:o/r is:issue label:\"needs C++ help\"", IssueFilter.parse("label:\"needs C++ help\"").query("o/r"))
    }

    @Test
    fun pullRequestsWithALabel() {
        val filter = IssueFilter.parse("is:pr is:open label:\"good first issue\"")
        assertTrue(filter.pulls)
        assertEquals("repo:o/r is:pr is:open label:\"good first issue\"", filter.query("o/r"))
        assertEquals(filter, IssueFilter.parse(filter.visibleQuery()))
    }

    @Test
    fun typingKeepsTheChips() {
        val filter = IssueFilter(labels = listOf("bug"), text = "old")
        assertEquals(filter.copy(text = "new words"), filter.typed("new words"))
        assertEquals(filter.copy(text = "", state = StateFilter.CLOSED, labels = listOf("bug", "ui")), filter.typed("is:closed label:ui"))
        assertEquals(filter.copy(text = ""), filter.typed(""))
    }

    @Test
    fun whatStillBelongsInTheList() {
        val row = IssueRow("o/r", 1, "t", ItemState.OPEN, "ann", listOf(LabelInfo("Bug", "ff0000")), listOf(Person("me", "")), "v1", 0, 0, 0, "")
        assertTrue(IssueFilter(labels = listOf("bug"), milestone = "V1", assignedToMe = true).keeps(row, "me"))
        assertFalse(IssueFilter().keeps(row.copy(state = ItemState.NOT_PLANNED), "me"))
        assertTrue(IssueFilter().keeps(row.copy(state = ItemState.DRAFT), "me"))
        assertTrue(IssueFilter(state = StateFilter.CLOSED).keeps(row.copy(state = ItemState.MERGED), "me"))
        assertFalse(IssueFilter(noLabel = true).keeps(row, "me"))
        assertFalse(IssueFilter(noAssignee = true).keeps(row, "me"))
        assertFalse(IssueFilter(assignedToMe = true).keeps(row, "you"))
        assertTrue(IssueFilter(assignedToMe = true).keeps(row, null))
    }

    @Test
    fun links() {
        assertEquals(listOf("o/r", "issues"), IssueLinks.route(listOf("o", "r", "issues"), emptyMap()))
        assertEquals(
            listOf("o/r", "issues", "is:open label:bug"),
            IssueLinks.route(listOf("o", "r", "issues"), mapOf("q" to "is:open+label:bug")),
        )
        assertEquals(listOf("o/r", "new"), IssueLinks.route(listOf("o", "r", "issues", "new", "choose"), emptyMap()))
        val path = IssueLinks.route(listOf("o", "r", "issues", "new"), mapOf("template" to "bug.yml", "title" to "Hello+world"))!!
        assertEquals(listOf("o/r", "new", "template=bug.yml", "title=Hello world"), path)
        assertEquals(mapOf("template" to "bug.yml", "title" to "Hello world"), IssueLinks.newIssueParams(path))
        assertNull(IssueLinks.route(listOf("o", "r", "issues", "12"), emptyMap()))
        assertNull(IssueLinks.route(listOf("o", "r", "pulls"), emptyMap()))
        assertNull(IssueLinks.route(listOf("o", "..", "issues"), emptyMap()))
    }

    @Test
    fun peopleRoundTrip() {
        val filter = IssueFilter(author = "dependabot[bot]", assignee = "coral")
        assertEquals("is:open author:app/dependabot assignee:coral", filter.visibleQuery())
        assertEquals(filter, IssueFilter.parse(filter.visibleQuery()))
        assertEquals(IssueFilter(createdByMe = true), IssueFilter().typed("author:@me"))
        assertEquals("assignee:*", IssueFilter().typed("assignee:*").text)
    }

    @Test
    fun staleSortAndSortsNobodyKnows() {
        assertEquals(IssueSort.STALE, IssueFilter.parse("is:open sort:updated-asc").sort)
        assertEquals(IssueSort.UPDATED, IssueFilter.parse("is:open sort:updated").sort)
        val own = IssueFilter.parse("is:open sort:interactions-desc crash")
        assertTrue(own.ownSort)
        assertTrue("sort:interactions-desc" in own.query("o/r"))
        assertEquals(own, IssueFilter.parse(own.visibleQuery()))
        assertFalse(IssueFilter.parse("is:open sort:updated-asc").ownSort)
    }
}
