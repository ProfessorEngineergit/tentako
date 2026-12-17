package io.github.professorengineergit.tentako.features.copilot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.Action
import io.github.professorengineergit.tentako.features.Feature
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks

/**
 * Copilot, only for people who switch it on in Settings (off by default, never a tab of its
 * own): hand an open issue to the Copilot coding agent, ask Copilot to review a pull request,
 * and open Copilot chat on the web. The agent's pull request then shows up like anyone's.
 */
object CopilotFeature : Feature {
    override val id = "copilot"

    /** GitHub's Copilot chat; there is no API for it, so it opens in the in-app tab. */
    const val CHAT = "https://github.com/copilot"

    /** The logins GitHub gives Copilot as an assignee and as a reviewer. */
    const val AGENT = "copilot-swe-agent[bot]"
    const val REVIEWER = "copilot-pull-request-reviewer[bot]"

    @Composable
    override fun Screen(path: List<String>, main: MainViewModel) {
        LaunchedEffect(Unit) {
            main.webLink = CHAT
            main.back()
        }
    }

    override fun threadActions(thread: Thread): List<Action> {
        if (!AppGraph.settings.value.copilot) return emptyList()
        val open = thread.state == ItemState.OPEN || thread.state == ItemState.DRAFT
        return buildList {
            if (open && !thread.isPullRequest) add(Action(R.string.copilot_assign, run = { assign(thread) }))
            if (open && thread.isPullRequest) add(Action(R.string.copilot_review, run = { review(thread) }))
            add(Action(R.string.copilot_chat, run = { main -> main.webLink = CHAT }))
        }
    }

    private fun assign(thread: Thread) = send(
        thread, "/repos/${thread.repository}/issues/${thread.number}/assignees",
        CopilotBodies.assignees(AGENT), R.string.copilot_snack_assigned,
    )

    private fun review(thread: Thread) = send(
        thread, "/repos/${thread.repository}/pulls/${thread.number}/requested_reviewers",
        CopilotBodies.reviewers(REVIEWER), R.string.copilot_snack_review,
    )

    private fun send(thread: Thread, path: String, body: String, snack: Int) {
        if (AppGraph.session.demo) {
            Snacks.show(Snack(snack))
            return
        }
        AppGraph.outbox.add(
            Outbox.Kind.REQUEST, delayMillis = 0, repository = thread.repository, number = thread.number,
            isPullRequest = thread.isPullRequest, method = "POST", path = path, body = body, idempotent = true,
        )
        Snacks.show(Snack(snack))
    }
}

/** Request bodies, apart so they can be tested. */
object CopilotBodies {
    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    fun assignees(login: String) = "{\"assignees\":[${quote(login)}]}"
    fun reviewers(login: String) = "{\"reviewers\":[${quote(login)}]}"
}
