package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.Workflow
import io.github.professorengineergit.tentako.core.WorkflowRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionsLinksTest {
    /** same split MainViewModel does */
    private fun route(url: String): List<String>? {
        val uri = java.net.URI(url)
        val parts = uri.path.split('/').filter { it.isNotEmpty() }
        val query = uri.query.orEmpty().split('&').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        return ActionsLinks.route(parts, query)
    }

    @Test fun runsOfARepository() {
        assertEquals(listOf("octo/hello"), route("https://github.com/octo/hello/actions"))
        assertEquals(listOf("octo/hello", "filter", "branch:main is:failure"), route("https://github.com/octo/hello/actions?query=branch%3Amain+is%3Afailure"))
        assertEquals(listOf("octo/hello", "workflow", "ci.yml"), route("https://github.com/octo/hello/actions/workflows/ci.yml"))
    }

    @Test fun runsJobsAndAttempts() {
        assertEquals(listOf("octo/hello", "runs", "12345678901"), route("https://github.com/octo/hello/actions/runs/12345678901"))
        assertEquals(listOf("octo/hello", "jobs", "34567890123", "logs"), route("https://github.com/octo/hello/actions/runs/12345678901/job/34567890123"))
        assertEquals(listOf("octo/hello", "jobs", "34567890123", "logs"), route("https://github.com/octo/hello/actions/runs/12345678901/job/34567890123?pr=42#step:4:17"))
        assertEquals(listOf("octo/hello", "runs", "12345678901", "attempts", "2"), route("https://github.com/octo/hello/actions/runs/12345678901/attempts/2"))
        assertEquals(listOf("octo/hello", "runs", "1"), route("https://github.com/octo/hello/actions/runs/1/workflow"))
    }

    @Test fun otherPagesStayOnTheWeb() {
        assertNull(route("https://github.com/octo/hello/actions/new"))
        assertNull(route("https://github.com/octo/hello/actions/caches"))
        assertNull(route("https://github.com/octo/hello/actions/runners"))
        assertNull(route("https://github.com/octo/hello/actions/runs/abc"))
        assertNull(route("https://github.com/octo/hello/actions/runs/1/artifacts/2"))
        assertNull(route("https://github.com/octo/hello/pull/3"))
        assertNull(route("https://github.com/octo/hello"))
        assertNull(route("https://github.com/octo/hel%20lo/actions"))
    }

    @Test fun ourOwnPathsMatchTheRoutes() {
        assertEquals(route("https://github.com/o/r/actions/runs/9"), ActionsLinks.run("o/r", 9))
        assertEquals(route("https://github.com/o/r/actions/runs/9/job/7"), ActionsLinks.log("o/r", 7))
    }

    @Test fun githubsFilterTextBecomesApiFilters() {
        val f = RunFilter.parse("branch:main is:failure event:push actor:@me workflow:ci.yml", me = "mona")
        assertEquals(RunFilter(workflowFile = "ci.yml", branch = "main", status = "failure", event = "push", actor = "mona"), f)
        assertEquals("per_page=30&page=2&branch=feature%2Fx&status=failure", RunFilter(branch = "feature/x", status = "failure").query(2, 30))
        assertNull(RunFilter.parse("is:nonsense", null).status)
    }

    @Test fun quotedValuesKeepTheirSpaces() {
        val f = RunFilter.parse("workflow:\"CI build\"  branch:main", null)
        assertEquals("CI build", f.workflowFile)
        assertEquals("main", f.branch)
        assertTrue(f.needsWorkflows)
        assertFalse(RunFilter(workflowFile = "ci.yml").needsWorkflows)
    }

    @Test fun workflowsAreFoundByFileAndByName() {
        val list = listOf(workflow(1, "CI build", "ci.yml"), workflow(2, "ci.yml", "other.yml"))
        assertEquals(1L, RunFilter(workflowFile = "ci.yml").resolve(list).workflowId)
        assertEquals(1L, RunFilter(workflowFile = "ci BUILD").resolve(list).workflowId)
        assertEquals(RunFilter(workflowFile = "gone.yml"), RunFilter(workflowFile = "gone.yml").resolve(list))
        assertEquals(RunFilter(workflowId = 9), RunFilter(workflowId = 9).resolve(list))
    }

    private fun workflow(id: Long, name: String, file: String) = Workflow(id, name, ".github/workflows/$file", "active", "")

    private fun run(id: Long, state: RunState = RunState.SUCCESS, at: Long = id * 1000) = WorkflowRun(
        id = id, repository = "o/r", workflowId = 1, name = "CI", title = "t", number = 1, attempt = 1, event = "push", state = state,
        branch = "main", sha = "a", actor = null, triggeringActor = null, createdAt = at, startedAt = at, updatedAt = at + 5000,
        commitMessage = null, path = null, pullRequests = emptyList(), headRepository = null, webUrl = "",
    )

    @Test fun aNewFirstPageKeepsWhatWasLoadedBelow() {
        val shown = listOf(run(5), run(4), run(3), run(2), run(1))
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L, 1L), mergeRuns(shown, listOf(run(6), run(5), run(4)), RunFilter(), 3).map { it.id })
        // 4 was deleted meanwhile
        assertEquals(listOf(6L, 5L, 3L, 2L, 1L), mergeRuns(shown, listOf(run(6), run(5), run(3)), RunFilter(), 3).map { it.id })
    }

    @Test fun finishedRunsLeaveTheRunningFilter() {
        val shown = listOf(run(3, RunState.IN_PROGRESS), run(2, RunState.IN_PROGRESS), run(1, RunState.IN_PROGRESS))
        val fresh = listOf(run(3, RunState.IN_PROGRESS))
        assertEquals(listOf(3L), mergeRuns(shown, fresh, RunFilter(status = "in_progress"), 1).map { it.id })
        // a first page that is not full is all there is
        assertEquals(listOf(3L), mergeRuns(shown, fresh, RunFilter(), 2).map { it.id })
    }

    @Test fun waitingIsNotRunTime() {
        assertNull(run(1, RunState.QUEUED).runTime(99_000))
        assertNull(run(1, RunState.SKIPPED).runTime(99_000))
        assertNull(run(1, RunState.ACTION_REQUIRED).runTime(99_000))
        assertEquals(5000L, run(1).runTime(99_000))
        assertEquals(98_000L, run(1, RunState.IN_PROGRESS).runTime(99_000))
    }

    @Test fun zerosAtTheEndAreNotSaid() {
        assertEquals(Triple(0L, 3L, 0L), durationParts(180_400))
        assertEquals(Triple(0L, 3L, 12L), durationParts(192_000))
        assertEquals(Triple(0L, 0L, 0L), durationParts(300))
        assertEquals(Triple(1L, 0L, 0L), durationParts(3_612_000))
        assertEquals(Triple(1L, 4L, 0L), durationParts(3_841_000))
    }

    @Test fun aLogCanNameItsStep() {
        assertEquals(listOf("o/r", "jobs", "7", "logs", "4"), ActionsLinks.log("o/r", 7, 4))
    }
}
