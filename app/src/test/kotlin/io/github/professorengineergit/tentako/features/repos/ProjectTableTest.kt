package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Outbox
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTableTest {
    private val table = ProjectTables.parse(
        """
{"data":{"node":{"id":"P","title":"Roadmap","url":"https://github.com/orgs/o/projects/1","viewerCanUpdate":true,
"fields":{"nodes":[{"id":"T","name":"Title","dataType":"TITLE"},{"id":"A","name":"Assignees","dataType":"ASSIGNEES"},
 {"id":"S","name":"Status","dataType":"SINGLE_SELECT","options":[{"id":"o1","name":"Todo","color":"GREEN"},{"id":"o2","name":"Done","color":"PURPLE"}]},
 {"id":"N","name":"Size","dataType":"NUMBER"},{"id":"I","name":"Sprint","dataType":"ITERATION","configuration":{"iterations":[{"id":"i2","title":"Two","startDate":"2026-12-21","duration":14}],"completedIterations":[{"id":"i1","title":"One","startDate":"2026-12-07","duration":14}]}},
 {"id":"X","name":"Tracks","dataType":"TRACKS"}]},
"views":{"nodes":[{"id":"v1","name":"Mine","layout":"TABLE_LAYOUT","filter":"assignee:@me","fields":{"nodes":[{"id":"T"},{"id":"N"},{"id":"X"}]},"sortByFields":{"nodes":[{"direction":"DESC","field":{"id":"N"}}]},"groupByFields":{"nodes":[{"id":"S"}]},"verticalGroupByFields":{"nodes":[]}},
 {"id":"v2","name":"Board","layout":"BOARD_LAYOUT","filter":null,"fields":{"nodes":[]},"sortByFields":{"nodes":[]},"groupByFields":{"nodes":[]},"verticalGroupByFields":{"nodes":[{"id":"S"}]}}]},
"items":{"totalCount":4,"pageInfo":{"hasNextPage":false,"endCursor":"c"},"nodes":[
 {"id":"r1","fieldValues":{"nodes":[{},{"optionId":"o2","name":"Done","field":{"id":"S"}},{"number":3.0,"field":{"id":"N"}}]},"content":{"__typename":"Issue","number":7,"title":"One","state":"CLOSED","stateReason":"NOT_PLANNED","repository":{"nameWithOwner":"o/r"},"milestone":null,"assignees":{"nodes":[{"login":"kim"}]},"labels":{"nodes":[]}}},
 {"id":"r2","fieldValues":{"nodes":[{"optionId":"o1","name":"Todo","field":{"id":"S"}},{"number":12.5,"field":{"id":"N"}},{"iterationId":"i1","title":"One","field":{"id":"I"}}]},"content":{"__typename":"PullRequest","number":8,"title":"Two","state":"OPEN","isDraft":true,"repository":{"nameWithOwner":"o/r"},"milestone":null,"assignees":{"nodes":[]},"labels":{"nodes":[]},"reviewRequests":{"nodes":[{"requestedReviewer":null}]}}},
 {"id":"r3","fieldValues":{"nodes":[]},"content":{"__typename":"DraftIssue","id":"D","title":"Three","body":"text","assignees":{"nodes":[]}}},
 {"id":"r4","fieldValues":{"nodes":[]},"content":null}]}}}}
""",
    )!!

    private fun edit(id: String, field: String, typed: String?) = Outbox.Pending(
        id = "p", kind = Outbox.Kind.REQUEST, createdAt = 0, notBefore = 0, tag = "repos:cell:$id:$field",
        body = ProjectTables.body("P", id, field, typed?.let { ProjectTables.value(table.field(field)!!, it) }),
    )

    @Test fun readsRowsOfEveryKind() {
        assertEquals(listOf(RowKind.ISSUE, RowKind.PULL_REQUEST, RowKind.DRAFT, RowKind.HIDDEN), table.rows.map { it.kind })
        assertEquals(listOf(ItemState.NOT_PLANNED, ItemState.DRAFT), table.rows.take(2).map { it.state })
        assertEquals("kim", table.rows[0].cells["A"]?.text)
        assertEquals("12.5", table.rows[1].cells["N"]?.text)
        assertEquals("3", table.rows[0].cells["N"]?.text)
        assertEquals("D", table.rows[2].draftId)
        assertNull(table.next)
        assertEquals("2026-12-21 – 2027-01-03", table.field("I")?.options?.first()?.detail)
    }

    @Test fun aViewDecidesWhatIsShown() {
        val (mine, board) = table.views
        // titles are always there, and what the app can't show leaves no empty column
        assertEquals(listOf("Size"), table.columns(mine).map { it.name })
        assertEquals(listOf("Assignees", "Status", "Size", "Sprint"), table.columns(board).map { it.name })
        assertEquals("assignee:@me", mine.filter)
        assertEquals("S", table.boardField(board)?.id)
        assertEquals("S", table.boardField(null)?.id)
    }

    @Test fun emptyCellsComeLastBothWays() {
        assertEquals(listOf("r1", "r2", "r3", "r4"), ProjectTables.sorted(table, ProjectSort("N", false)).map { it.id })
        assertEquals(listOf("r2", "r1", "r3", "r4"), ProjectTables.sorted(table, ProjectSort("N", true)).map { it.id })
        // by the order of the options, not by their names
        assertEquals(listOf("r2", "r1"), ProjectTables.sorted(table, ProjectSort("S", false)).map { it.id }.take(2))
    }

    @Test fun groupsFollowTheOptions() {
        val groups = ProjectTables.grouped(table.rows, table.field("S"))
        assertEquals(listOf("Todo", "Done", null), groups.map { it.first?.text })
        assertEquals(2, groups.last().second.size)
    }

    @Test fun whatWaitsIsShownAlready() {
        val now = ProjectTables.withEdits(table, listOf(edit("r1", "S", "o1"), edit("r2", "N", null), edit("r3", "N", "1,5"), edit("r2", "I", "i2")), emptyList(), 0)
        assertEquals("Todo", now.rows[0].cells["S"]?.text)
        assertFalse("N" in now.rows[1].cells)
        assertEquals("Two", now.rows[1].cells["I"]?.text)
        assertEquals(1.5, now.rows[2].cells["N"]?.number)
        // refused ones don't count
        val refused = ProjectTables.withEdits(table, listOf(edit("r1", "S", "o1").copy(error = "no")), emptyList(), 0)
        assertEquals("Done", refused.rows[0].cells["S"]?.text)
    }

    @Test fun onlyValidValuesGoOut() {
        assertNull(ProjectTables.value(table.field("N")!!, "many"))
        assertNull(ProjectTables.value(table.field("N")!!, "NaN"))
        assertEquals("""{"number":1.5}""", ProjectTables.value(table.field("N")!!, " 1,5 ").toString())
        assertNull(ProjectTables.value(ProjectField("d", "Due", FieldKind.DATE), "tomorrow"))
        assertNull(ProjectTables.value(table.field("A")!!, "kim"))
        val clear = Json.parseToJsonElement(ProjectTables.body("P", "r1", "S", null)).toString()
        assertTrue("clearProjectV2ItemFieldValue" in clear && "\"v\"" !in clear)
    }
}
