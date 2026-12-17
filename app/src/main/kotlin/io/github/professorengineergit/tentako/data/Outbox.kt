package io.github.professorengineergit.tentako.data

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.core.RateLimitException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Everything that changes something on GitHub goes through here. Changes wait for the undo
 * window, survive the app being closed, are sent when a connection is back, and a comment is
 * never posted twice: if it is unclear whether a send arrived, GitHub is checked first.
 */
class Outbox(
    private val context: Context,
    private val api: GitHubApi,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    /** The API of another signed-in account, for changes made in the combined inbox. */
    private val accountApi: (String) -> GitHubApi = { api },
) {
    /**
     * [REQUEST] is any other change, described by [Pending.method], [Pending.path] and [Pending.body].
     * Features use it for their changes (labels, reviews, stars...).
     */
    enum class Kind { READ, DONE, COMMENT, CLOSE, CLOSE_NOT_PLANNED, REOPEN, REQUEST }

    @Serializable
    data class Pending(
        val id: String,
        val kind: Kind,
        val threadId: String? = null,
        val repository: String? = null,
        val number: Int? = null,
        val isPullRequest: Boolean = false,
        val body: String? = null,
        val createdAt: Long,
        val notBefore: Long,
        /** A send may have arrived although no answer came back. */
        val uncertain: Boolean = false,
        /** Set when GitHub refused for good; the user decides whether to retry or discard. */
        val error: String? = null,
        val method: String? = null,
        val path: String? = null,
        /**
         * Safe to send twice (setting labels, starring). If not, and it is unclear whether a send
         * arrived, it is not sent again on its own: the person checks and decides.
         */
        val idempotent: Boolean = true,
        /** Lets a feature find its own pending changes, e.g. "labels:owner/repo#12". */
        val tag: String? = null,
        /** Sent as this other signed-in account; null for the active one. */
        val account: String? = null,
    )

    private val prefs = context.getSharedPreferences("outbox", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val current = MutableStateFlow(read())
    val state: StateFlow<List<Pending>> = current.asStateFlow()
    private val lock = Mutex()
    private val answers = MutableStateFlow<Map<String, String>>(emptyMap())

    /**
     * GitHub's answers to recently sent [Kind.REQUEST]s, by pending id and by tag (the latest
     * per tag), so a feature can open what it just created. Kept in memory only, for the last 20.
     */
    val results: StateFlow<Map<String, String>> = answers.asStateFlow()
    private var timer: Job? = null

    fun add(
        kind: Kind,
        delayMillis: Long,
        threadId: String? = null,
        repository: String? = null,
        number: Int? = null,
        isPullRequest: Boolean = false,
        body: String? = null,
        method: String? = null,
        path: String? = null,
        idempotent: Boolean = true,
        tag: String? = null,
        account: String? = null,
    ): Pending {
        val now = clock()
        val item = Pending(
            UUID.randomUUID().toString(), kind, threadId, repository, number, isPullRequest, body, now, now + delayMillis,
            method = method, path = path, idempotent = idempotent, tag = tag, account = account,
        )
        save(current.value + item)
        schedule()
        return item
    }

    /** Undo. Only possible while it has not been sent. */
    fun cancel(id: String): Pending? {
        val item = current.value.firstOrNull { it.id == id } ?: return null
        save(current.value - item)
        return item
    }

    fun retry(id: String) {
        save(current.value.map { if (it.id == id) it.copy(error = null, notBefore = clock()) else it })
        schedule()
    }

    fun clear() = save(emptyList())

    /** Sends everything that is due. Safe to call often and from anywhere. */
    suspend fun flush() = lock.withLock {
        for (item in current.value.sortedBy { it.createdAt }) {
            if (item.error != null || item.notBefore > clock()) continue
            if (current.value.none { it.id == item.id }) continue // undone meanwhile
            try {
                send(item)
                save(current.value.filterNot { it.id == item.id })
            } catch (e: CancellationException) {
                throw e
            } catch (e: RateLimitException) {
                break
            } catch (e: GitHubException) {
                if (e.code == 401) break
                update(item.id) { it.copy(error = e.message ?: "HTTP ${e.code}") }
            } catch (e: IOException) {
                if (item.kind == Kind.COMMENT || (item.kind == Kind.REQUEST && !item.idempotent)) update(item.id) { it.copy(uncertain = true) }
                break // no connection: keep everything for later
            }
        }
        schedule()
    }

    private suspend fun send(item: Pending) {
        val api = item.account?.let(accountApi) ?: this.api
        when (item.kind) {
            Kind.READ -> api.markRead(item.threadId!!)
            Kind.DONE -> api.markDone(item.threadId!!)
            Kind.CLOSE, Kind.CLOSE_NOT_PLANNED, Kind.REOPEN -> api.setState(
                item.repository!!, item.number!!,
                open = item.kind == Kind.REOPEN,
                isPullRequest = item.isPullRequest,
                notPlanned = item.kind == Kind.CLOSE_NOT_PLANNED,
            )
            Kind.REQUEST -> {
                if (item.uncertain && !item.idempotent) throw GitHubException(0, UNCLEAR)
                val answer = api.write(item.method!!, item.path!!, item.body)
                val keys = listOfNotNull(item.id, item.tag)
                answers.value = (answers.value - keys.toSet() + keys.map { it to answer }).entries.toList().takeLast(40).associate { it.toPair() }
            }
            Kind.COMMENT -> {
                if (item.uncertain && alreadyPosted(item)) return
                api.addComment(item.repository!!, item.number!!, item.body!!)
            }
        }
    }

    private suspend fun alreadyPosted(item: Pending): Boolean {
        val thread = api.thread(item.repository!!, item.number!!, refresh = true)
        if (thread.stale != null) throw OfflineException()
        val me = api.viewer()
        return thread.value.comments.any {
            it.author == me && it.createdAt >= item.createdAt - 60_000 && it.body.trim() == item.body!!.trim()
        }
    }

    /** In the app a timer sends; if the app is closed, WorkManager sends once there is a connection. */
    private fun schedule() {
        timer?.cancel()
        val due = current.value.filter { it.error == null }.minOfOrNull { it.notBefore } ?: return
        val wait = (due - clock()).coerceAtLeast(0)
        timer = scope.launch {
            delay(wait)
            flush()
        }
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<OutboxWorker>()
                .setInitialDelay(wait + 2_000, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    private fun update(id: String, change: (Pending) -> Pending) = save(current.value.map { if (it.id == id) change(it) else it })

    private fun save(items: List<Pending>) {
        current.value = items
        prefs.edit { putString(KEY, json.encodeToString(items)) }
    }

    private fun read(): List<Pending> =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString<List<Pending>>(it) }.getOrNull() }.orEmpty()

    companion object {
        /** Error text of a change that may or may not have reached GitHub. */
        const val UNCLEAR = "It is unclear whether this reached GitHub. Check there before sending it again."
        private const val KEY = "items"
        private const val WORK = "outbox"
    }
}

class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val outbox = AppGraph.outbox
        outbox.flush()
        return if (outbox.state.value.any { it.error == null }) Result.retry() else Result.success()
    }
}
