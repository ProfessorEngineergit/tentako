package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.WorkflowRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EndedRunTest {
    private val minute = 60_000L
    private val at = 100 * minute

    private fun run(id: Long, updated: Long, state: RunState = RunState.FAILURE, name: String = "CI", created: Long = updated - 5 * minute) = WorkflowRun(
        id = id, repository = "o/r", workflowId = 1, name = name, title = "t", number = 1, attempt = 1, event = "push", state = state, branch = "main",
        sha = "a", actor = null, triggeringActor = null, createdAt = created, startedAt = null, updatedAt = updated, commitMessage = null, path = null,
        pullRequests = emptyList(), headRepository = null, webUrl = "",
    )

    private fun find(vararg runs: WorkflowRun, outcome: String? = "failed") = ActionsData.endedRun(runs.toList(), "CI", at, outcome)

    @Test fun theLastOneThatHadEndedByThen() {
        assertEquals(2L, find(run(1, at - 30 * minute), run(2, at - minute / 2), run(3, at + 20 * minute, created = at + 15 * minute)))
    }

    @Test fun anotherWorkflowOrOutcomeIsNotIt() {
        assertEquals(1L, find(run(1, at - 2 * minute), run(2, at - minute, RunState.SUCCESS), run(3, at, name = "Lint")))
        assertEquals(2L, find(run(1, at - 2 * minute), run(2, at - minute, RunState.SUCCESS), outcome = "succeeded"))
        assertEquals(1L, find(run(1, at - 2 * minute, RunState.TIMED_OUT), run(2, at, RunState.IN_PROGRESS)))
    }

    @Test fun oneThatWasRunAgainSinceIsStillFound() {
        assertEquals(2L, find(run(1, at - 300 * minute), run(2, at + 40 * minute, RunState.SUCCESS, created = at - 6 * minute)))
    }

    @Test fun nothingFitsWithoutARun() = assertNull(find(run(3, at, name = "Lint")))

    @Test fun branchesSeenOnceStay() {
        val main = run(1, at)
        assertEquals(listOf("dev", "main"), seenBranches(listOf("dev"), listOf(main, main.copy(branch = null), main.copy(branch = "dev"))))
    }
}
