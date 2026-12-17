package io.github.professorengineergit.tentako.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox

/**
 * "Done" and "Mark read" on a notification. They go through the outbox, which sends them when
 * there is a connection and retries if needed.
 */
class NotificationActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val threadId = intent.getStringExtra(EXTRA_THREAD)?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) } ?: return
        if (intent.action == REPLY) return reply(context, intent, threadId)
        val kind = when (intent.action) {
            DONE -> Outbox.Kind.DONE
            READ -> Outbox.Kind.READ
            else -> return
        }
        AppGraph.outbox.add(kind, 0, threadId = threadId, account = account(intent))
        val notifier = Notifier(context)
        notifier.cancel(threadId)
        notifier.updateSummary(silent = true, removed = listOf(threadId))
    }

    private fun reply(context: Context, intent: Intent, threadId: String) {
        val body = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(EXTRA_REPLY)?.toString()?.trim().orEmpty()
        val repository = intent.getStringExtra(EXTRA_REPOSITORY)?.takeIf(GitHubLinks::isRepository) ?: return
        val number = intent.getIntExtra(EXTRA_NUMBER, 0).takeIf { it > 0 } ?: return
        val notifier = Notifier(context)
        if (body.isEmpty()) return notifier.cancel(threadId)
        AppGraph.outbox.add(Outbox.Kind.COMMENT, 0, repository = repository, number = number, isPullRequest = intent.getBooleanExtra(EXTRA_PULL, false), body = body, account = account(intent))
        // Replying means it has been seen.
        AppGraph.outbox.add(Outbox.Kind.READ, 0, threadId = threadId, account = account(intent))
        notifier.replied(threadId, intent.getStringExtra(EXTRA_TITLE), body)
    }

    /** Another signed-in account, or null for the active one. */
    private fun account(intent: Intent): String? = intent.getStringExtra(EXTRA_ACCOUNT)
        ?.takeIf { it != AppGraph.session.active.value && it in AppGraph.session.accounts.value }

    companion object {
        const val REPLY = "io.github.professorengineergit.tentako.action.REPLY"
        const val EXTRA_REPLY = "reply"
        const val EXTRA_REPOSITORY = "repository"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_PULL = "pull"
        const val EXTRA_TITLE = "title"
        const val DONE = "io.github.professorengineergit.tentako.action.DONE"
        const val READ = "io.github.professorengineergit.tentako.action.READ"
        const val EXTRA_THREAD = "thread"
    }
}
