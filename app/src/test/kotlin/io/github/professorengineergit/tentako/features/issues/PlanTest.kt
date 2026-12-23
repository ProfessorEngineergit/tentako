package io.github.professorengineergit.tentako.features.issues

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    private val bug = LabelInfo("bug", "d73a4a", "Broken")
    private val docs = LabelInfo("docs", "0075ca")

    @Test fun labelRequests() {
        val new = Change.SaveLabel("o/r", null, "good first/issue", "7057ff", "For newcomers").request()
        assertEquals(listOf("POST", "/repos/o/r/labels", false), listOf(new.method, new.path, new.idempotent))
        assertEquals("""{"name":"good first/issue","color":"7057ff","description":"For newcomers"}""", new.body)
        val renamed = Change.SaveLabel("o/r", "good first/issue", "starter", "7057ff", "").request()
        assertEquals(listOf("PATCH", "/repos/o/r/labels/good%20first%2Fissue"), listOf(renamed.method, renamed.path))
        assertEquals("""{"new_name":"starter","color":"7057ff","description":""}""", renamed.body)
        assertEquals("/repos/o/r/labels/a%20b", Change.DeleteLabel("o/r", "a b").request().path)
    }

    @Test fun milestoneRequests() {
        val day = 1_798_675_200_000 // 2026-12-31 in UTC
        assertEquals("""{"title":"2.0","description":"","due_on":"2026-12-31T08:00:00Z"}""", Change.SaveMilestone("o/r", null, "2.0", "", day).request().body)
        assertEquals("""{"title":"2.0","description":""}""", Change.SaveMilestone("o/r", null, "2.0", "", null).request().body)
        // a day that was taken away has to be said
        val edited = Change.SaveMilestone("o/r", 3, "2.0", "x", null).request()
        assertEquals(listOf("PATCH", "/repos/o/r/milestones/3", """{"title":"2.0","description":"x","due_on":null}"""), listOf(edited.method, edited.path, edited.body))
        assertEquals("""{"state":"closed"}""", Change.OpenMilestone("o/r", 3, false).request().body)
    }

    @Test fun labelsShowOwnChanges() {
        val all = listOf(bug, docs)
        assertEquals(listOf("bug", "docs", "new"), all.withLabels(listOf(Change.SaveLabel("o/r", null, "new", "ffffff", ""))).map { it.name })
        assertEquals(listOf("defect", "docs"), all.withLabels(listOf(Change.SaveLabel("o/r", "bug", "defect", "ffffff", ""))).map { it.name })
        assertEquals(listOf(docs), all.withLabels(listOf(Change.DeleteLabel("o/r", "Bug"))))
        // already in GitHub's answer
        assertEquals(1, listOf(bug).withLabels(listOf(Change.SaveLabel("o/r", null, "bug", "d73a4a", "Broken"))).size)
    }

    @Test fun milestonesShowOwnChanges() {
        val one = MilestoneInfo(1, "1.0", openIssues = 2)
        val added = listOf(one).withMilestones(listOf(Change.SaveMilestone("o/r", null, "2.0", "", null), Change.SaveMilestone("o/r", null, "3.0", "", null)))
        assertEquals(3, added.map { it.number }.toSet().size)
        assertEquals(MilestoneInfo(1, "1.1", openIssues = 2, open = false), listOf(one).withMilestones(listOf(Change.SaveMilestone("o/r", 1, "1.1", "", null), Change.OpenMilestone("o/r", 1, false))).single())
        assertTrue(listOf(one).withMilestones(listOf(Change.DeleteMilestone("o/r", 1, "1.0"))).isEmpty())
    }

    @Test fun changesSurviveTheTag() {
        val change = Change.SaveMilestone("o/r", 3, "2.0", "x", 5)
        assertEquals(change, Change.fromTag(Change.tag(change)))
    }

    @Test fun links() {
        assertEquals(listOf("o/r", "labels"), IssueLinks.route(listOf("o", "r", "labels"), emptyMap()))
        assertEquals(listOf("o/r", "milestones"), IssueLinks.route(listOf("o", "r", "milestones"), emptyMap()))
        assertEquals(listOf("o/r", "milestones", "4"), IssueLinks.route(listOf("o", "r", "milestone", "4"), emptyMap()))
        assertNull(IssueLinks.route(listOf("o", "r", "milestone", "x"), emptyMap()))
    }

    @Test fun answersAreRead() {
        val m = IssuesParsing.parseMilestone("""{"number":3,"title":"2.0","state":"closed","due_on":"2026-12-31T08:00:00Z","description":null,"open_issues":1,"closed_issues":4}""")
        assertEquals(listOf(3, "2.0", false, "", 1, 4), listOf(m.number, m.title, m.open, m.description, m.openIssues, m.closedIssues))
        assertTrue(isHexColor("00FFaa"))
        assertFalse(isHexColor("00ffa"))
    }
}
