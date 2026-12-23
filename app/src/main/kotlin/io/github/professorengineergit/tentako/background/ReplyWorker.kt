package io.github.professorengineergit.tentako.background

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** a comment written in the shade. [id]: its item in the outbox */
data class Reply(
    val id: String,
    val threadId: String,
    val account: String?,
    val repository: String,
    val number: Int,
    val pull: Boolean,
    val body: String,
)

enum class ReplyFate {
    WAITING, SENT,
    /** a notification of its own says why */
    REFUSED,
    /** discarded in the app, or sent by a process that is gone */
    GONE;

    companion object {
        fun of(id: String, outbox: List<Outbox.Pending>, delivered: List<Freshness.Delivered>): ReplyFate {
            val item = outbox.firstOrNull { it.id == id }
            return when {
                item == null -> if (delivered.any { it.item.id == id }) SENT else GONE
                item.error != null -> REFUSED
                else -> WAITING
            }
        }
    }
}

/** keeps the "sending" notification honest: "sent" only once GitHub took it. The sending itself is the outbox's job */
class ReplyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val reply = read(inputData) ?: return Result.failure()
        fun fate() = ReplyFate.of(reply.id, AppGraph.outbox.state.value, Freshness.recent.value)
        val fate = withTimeoutOrNull(WAIT_MS) {
            AppGraph.outbox.state.first { fate() != ReplyFate.WAITING }
            // the system shows and removes notifications with a small delay, "sending" has to be there first
            delay(500)
            fate()
        } ?: return Result.retry()
        val notifier = Notifier(applicationContext)
        when (fate) {
            ReplyFate.WAITING -> return Result.retry()
            ReplyFate.SENT -> notifier.reply(Notifier.ReplyState.SENT, reply)
            ReplyFate.REFUSED, ReplyFate.GONE -> {
                notifier.cancel(reply.threadId)
                notifier.updateSummary(silent = true, removed = listOf(reply.threadId))
            }
        }
        return Result.success()
    }

    companion object {
        private const val WAIT_MS = 5 * 60_000L

        fun watch(context: Context, reply: Reply) {
            val request = OneTimeWorkRequestBuilder<ReplyWorker>()
                .setInputData(write(reply))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()
            // a second reply to the same thread takes over its notification
            WorkManager.getInstance(context).enqueueUniqueWork("reply-" + reply.threadId, ExistingWorkPolicy.REPLACE, request)
        }

        // work data holds 10 KB, a comment can be longer and only its start is shown
        private const val SHOWN = 1_000

        internal fun write(r: Reply): Data = workDataOf(
            "id" to r.id, "thread" to r.threadId, "account" to r.account, "repository" to r.repository,
            "number" to r.number, "pull" to r.pull, "body" to r.body.take(SHOWN),
        )

        internal fun read(d: Data): Reply? {
            return Reply(
                id = d.getString("id") ?: return null,
                threadId = d.getString("thread") ?: return null,
                account = d.getString("account"),
                repository = d.getString("repository") ?: return null,
                number = d.getInt("number", 0),
                pull = d.getBoolean("pull", false),
                body = d.getString("body").orEmpty(),
            )
        }
    }
}
