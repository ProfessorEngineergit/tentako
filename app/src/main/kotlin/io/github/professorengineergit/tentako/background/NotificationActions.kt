package io.github.professorengineergit.tentako.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox

/** "Done" / "Mark read", sent via the outbox (retries, waits for a connection) */
class NotificationActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == RunFollower.ACTION_STOP) return RunFollower.onStop(context, intent)
        val threadId = intent.getStringExtra(EXTRA_THREAD)?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) } ?: return
        // signed out since, nobody else may answer for that account
        if (account(intent)?.let { it !in AppGraph.session.accounts.value } == true) return Notifier(context).cancel(threadId)
        if (intent.action == REPLY) return reply(context, intent, threadId)
        val kind = when (intent.action) {
            DONE -> Outbox.Kind.DONE
            READ -> Outbox.Kind.READ
            else -> return
        }
        // done up to what the notification told about, anything newer brings the thread back
        if (kind == Outbox.Kind.DONE) AppGraph.doneThreads.add(mapOf(threadId to intent.getLongExtra(EXTRA_UPDATED, System.currentTimeMillis())))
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
        val account = account(intent) ?: AppGraph.session.account
        val pull = intent.getBooleanExtra(EXTRA_PULL, false)
        val item = AppGraph.outbox.add(Outbox.Kind.COMMENT, 0, repository = repository, number = number, isPullRequest = pull, body = body, account = account)
        // replying = seen
        AppGraph.outbox.add(Outbox.Kind.READ, 0, threadId = threadId, account = account)
        val reply = Reply(item.id, threadId, account, repository, number, pull, body)
        notifier.reply(if (AppGraph.connectivity.state.value.online) Notifier.ReplyState.SENDING else Notifier.ReplyState.WAITING, reply)
        ReplyWorker.watch(context, reply)
    }

    /** null only in notifications of older versions */
    private fun account(intent: Intent): String? = intent.getStringExtra(EXTRA_ACCOUNT)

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
        const val EXTRA_UPDATED = "updated"
    }
}
