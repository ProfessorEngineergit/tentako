package io.github.professorengineergit.tentako.core

/** how a check stands, the same wherever it shows: pull request, Actions, lists, widget, notification */
enum class CheckState {
    SUCCESS, FAILURE,
    /** nothing runs until somebody approves it or signs something */
    ACTION_REQUIRED,
    PENDING, QUEUED, NEUTRAL, SKIPPED, CANCELLED;

    /** what it means for the whole */
    enum class Group { PASSED, FAILED, NEEDS_YOU, RUNNING, OTHER }

    val group: Group get() = when (this) {
        SUCCESS -> Group.PASSED
        FAILURE -> Group.FAILED
        ACTION_REQUIRED -> Group.NEEDS_YOU
        PENDING, QUEUED -> Group.RUNNING
        NEUTRAL, SKIPPED, CANCELLED -> Group.OTHER
    }

    companion object {
        /** check runs and workflow runs: `status` and `conclusion` */
        fun of(status: String?, conclusion: String?): CheckState = of(RunState.of(status, conclusion))

        fun of(run: RunState): CheckState = when (run) {
            RunState.SUCCESS -> SUCCESS
            RunState.FAILURE, RunState.TIMED_OUT, RunState.STARTUP_FAILURE -> FAILURE
            RunState.ACTION_REQUIRED -> ACTION_REQUIRED
            RunState.IN_PROGRESS -> PENDING
            RunState.QUEUED, RunState.WAITING -> QUEUED
            // GitHub gave up on it, that says nothing about the change
            RunState.STALE, RunState.NEUTRAL -> NEUTRAL
            RunState.SKIPPED -> SKIPPED
            RunState.CANCELLED -> CANCELLED
        }

        /** commit statuses (`success`) and GraphQL's `statusCheckRollup.state` (`SUCCESS`) */
        fun ofStatus(state: String?): CheckState = when (state?.lowercase()) {
            "success" -> SUCCESS
            "failure", "error" -> FAILURE
            else -> PENDING
        }

        /** one sign for many: what needs attention first. null without any */
        fun worst(states: Collection<CheckState>): CheckState? = states.minByOrNull(CheckState::urgency)
    }

    private val urgency: Int get() = when (this) {
        FAILURE -> 0
        ACTION_REQUIRED -> 1
        PENDING -> 2
        QUEUED -> 3
        SUCCESS -> 4
        CANCELLED -> 5
        NEUTRAL -> 6
        SKIPPED -> 7
    }
}
