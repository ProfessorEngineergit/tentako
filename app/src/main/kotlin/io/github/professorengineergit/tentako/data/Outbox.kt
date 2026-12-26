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
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.OfflineException
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.features.issues.Change
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * All GitHub writes go here: undo window, survives restarts, retries when online. One sender that nothing cancels.
 * What can't be repeated is marked on disk before it goes out, so an unclear send is checked first or left to the user
 */
class Outbox(
    private val context: Context,
    private val api: GitHubApi,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    // the account an item belongs to, so a switch never changes who is speaking
    private val accountApi: (String) -> GitHubApi = { api },
    private val active: () -> String? = { null },
    private val serverAhead: () -> Long = { 0 },
    private val wakeLater: (Long) -> Unit = { enqueue(context, it) },
) {
    /** REQUEST = anything else, via [Pending.method]/[Pending.path]/[Pending.body] */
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
        /** may have arrived even though no response came back */
        val uncertain: Boolean = false,
        /** permanent refusal; user retries or discards */
        val error: String? = null,
        val method: String? = null,
        val path: String? = null,
        /** safe to send twice (labels, stars). if not and a send is uncertain, no auto-resend, the user decides */
        val idempotent: Boolean = true,
        /** e.g. "labels:owner/repo#12" */
        val tag: String? = null,
        /** null only while the login isn't known yet */
        val account: String? = null,
        /** the token was refused, goes on after signing in again */
        val signIn: Boolean = false,
        val attempts: Int = 0,
    )

    private val prefs = context.getSharedPreferences("outbox", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val current = MutableStateFlow(read())
    val state: StateFlow<List<Pending>> = current.asStateFlow()
    private val sender = Mutex()
    @Volatile private var inFlight: String? = null
    private val answers = MutableStateFlow<Map<String, String>>(emptyMap())

    /** responses to recent REQUESTs, by id and by tag (latest). memory only, last 20 */
    val results: StateFlow<Map<String, String>> = answers.asStateFlow()

    private val refusals = MutableSharedFlow<Pending>(extraBufferCapacity = 16)

    /** just refused for good, with the reason in [Pending.error] */
    val refused: SharedFlow<Pending> = refusals.asSharedFlow()
    private var timer: Job? = null
    @Volatile private var held = 0
    private var unwritten = false

    /** account -> don't try before. memory only */
    private val pauses = ConcurrentHashMap<String, Long>()
    private val misses = ConcurrentHashMap<String, Int>()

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
        val owner = account ?: active()
        // a second tap on the same one-time action, e.g. merge
        if (kind == Kind.REQUEST && !idempotent && tag != null) {
            current.value.firstOrNull {
                it.error == null && it.tag == tag && it.method == method && it.path == path && it.body == body && it.account == owner
            }?.let { return it }
        }
        val item = Pending(
            UUID.randomUUID().toString(), kind, threadId, repository, number, isPullRequest, body, now, now + delayMillis,
            method = method, path = path, idempotent = idempotent, tag = tag, account = owner,
        )
        change { it + item }
        schedule()
        return item
    }

    /** many changes in [block] are one write and one alarm, not one each */
    fun <T> together(block: () -> T): T {
        synchronized(this) { held++ }
        try {
            return block()
        } finally {
            synchronized(this) { if (--held == 0 && unwritten) write(now = false) }
            schedule()
        }
    }

    /** they wait this long from now on. @return the ones that had not left yet */
    fun hold(ids: Set<String>, delayMillis: Long): Set<String> {
        val kept = mutableSetOf<String>()
        change { items ->
            items.map { if (it.id in ids && it.id != inFlight && it.error == null) it.copy(notBefore = clock() + delayMillis).also { held -> kept += held.id } else it }
        }
        schedule()
        return kept
    }

    /** null once it is on its way */
    fun cancel(id: String): Pending? {
        var item: Pending? = null
        change { items ->
            item = items.firstOrNull { it.id == id && it.id != inFlight }
            item?.let { items - it } ?: items
        }
        item?.let(::showAgain)
        return item
    }

    /** the user decided, so an unclear request goes out again. Comments are still looked up first */
    fun retry(id: String) {
        update(id) { it.copy(error = null, signIn = false, attempts = 0, notBefore = clock(), uncertain = it.uncertain && it.kind == Kind.COMMENT) }
        current.value.firstOrNull { it.id == id }?.let { pauses.remove(it.account.orEmpty()) }
        schedule()
    }

    /** after signing in again */
    fun resume(login: String) {
        pauses.remove(login)
        change { items -> items.map { if (it.signIn && (it.account ?: login) == login) it.copy(error = null, signIn = false, account = login) else it } }
        schedule()
    }

    /** true if [login] can stop being the active account without anything going out under the wrong name */
    fun canSwitch(): Boolean = inFlight == null && current.value.none { it.account == null }

    /** the login behind [Session.UNKNOWN] became known */
    fun adopt(login: String) = change { items -> items.map { if (it.account == null) it.copy(account = login) else it } }

    /** null = everything */
    fun clear(login: String? = null) = change { items -> if (login == null) emptyList() else items.filterNot { it.account == null || it.account == login } }

    /** Safe to call often. Cancelling the caller only stops the waiting, never a send */
    suspend fun flush() = scope.launch { drain() }.join()

    /** connection is back, or the user asked for it now */
    suspend fun reconnected() {
        pauses.clear()
        misses.clear()
        flush()
    }

    private suspend fun drain() {
        sender.withLock {
            for (id in current.value.sortedBy { it.createdAt }.map { it.id }) {
                val item = claim(id) ?: continue
                try {
                    deliver(item)
                } finally {
                    inFlight = null
                }
            }
        }
        schedule()
    }

    /** marks it as on its way, null if it is gone, not due or waiting for its account */
    private fun claim(id: String): Pending? = synchronized(this) {
        val item = current.value.firstOrNull { it.id == id } ?: return null
        if (item.error != null || due(item) > clock()) return null
        inFlight = id
        // on disk before the first byte leaves, the process can die any time after
        if (item.once && !item.uncertain) update(id, now = true) { it.copy(uncertain = true) }
        item
    }

    private suspend fun deliver(item: Pending) {
        fun put(change: (Pending) -> Pending) = update(item.id, change = change)
        // the mark from claim(), taken back when GitHub surely did nothing
        fun back(it: Pending) = it.copy(uncertain = item.uncertain)
        try {
            send(item)
            Freshness.delivered(item, clock())
            pauses.remove(item.account.orEmpty())
            misses.remove(item.account.orEmpty())
            change { items -> items.filterNot { it.id == item.id } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RateLimitException) {
            put(::back)
            pauses[item.account.orEmpty()] = maxOf(e.resetAt, clock() + 1_000)
        } catch (e: Unclear) {
            refuse(item, context.getString(R.string.outbox_unclear)) { it }
        } catch (e: GitHubException) {
            when {
                e.code == 401 -> refuse(item, context.getString(R.string.outbox_sign_in, item.account ?: "GitHub")) { back(it).copy(signIn = true) }
                // GitHub is down. it may still have done it
                e.code >= 500 && item.attempts < MAX_ATTEMPTS -> {
                    put { it.copy(attempts = it.attempts + 1) }
                    pause(item)
                }
                else -> refuse(item, e.message ?: "HTTP ${e.code}", ::back)
            }
        } catch (e: IOException) {
            put { if (e is OfflineException && !e.sent) back(it) else it }
            pause(item)
        } catch (e: Exception) {
            // unreadable answer or a bad item, trying again would not help
            refuse(item, e.message ?: e.javaClass.simpleName) { it }
        }
    }

    private fun pause(item: Pending) {
        val account = item.account.orEmpty()
        val before = misses[account] ?: 0
        misses[account] = before + 1
        pauses[account] = clock() + backoff(before)
    }

    private fun refuse(item: Pending, reason: String, change: (Pending) -> Pending) {
        update(item.id) { change(it).copy(error = reason) }
        val now = current.value.firstOrNull { it.id == item.id } ?: return
        showAgain(now)
        refusals.tryEmit(now)
    }

    private fun showAgain(item: Pending) {
        if (item.kind == Kind.DONE && item.threadId != null) AppGraph.doneThreads.remove(setOf(item.threadId))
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
                if (item.uncertain && !item.idempotent) throw Unclear()
                val answer = try {
                    api.write(item.method!!, item.path!!, item.body)
                } catch (e: GitHubException) {
                    val plain = Change.withoutTemplate(item.tag, e.message) ?: throw e
                    api.write(plain.method, plain.path, plain.body)
                }
                val keys = listOfNotNull(item.id, item.tag)
                answers.value = (answers.value - keys.toSet() + keys.map { it to answer }).entries.toList().takeLast(40).associate { it.toPair() }
            }
            Kind.COMMENT -> {
                if (item.uncertain && alreadyPosted(api, item)) return
                api.addComment(item.repository!!, item.number!!, item.body!!)
            }
        }
    }

    private suspend fun alreadyPosted(api: GitHubApi, item: Pending): Boolean {
        fun String.plain() = replace("\r\n", "\n").trim()
        // by GitHub's clock, the phone's may be off
        val since = item.createdAt + serverAhead() - 60_000
        return api.ownComments(item.repository!!, item.number!!, since).any { it.plain() == item.body!!.plain() }
    }

    private fun due(item: Pending): Long {
        val now = clock()
        // the clock was set back since, don't wait for it to catch up
        val planned = if (item.createdAt > now + 60_000) now else item.notBefore
        return maxOf(planned, pauses[item.account.orEmpty()]?.takeIf { it < now + MAX_PAUSE } ?: 0)
    }

    /** timer while the process lives, WorkManager once there's a connection in case it doesn't */
    @Synchronized
    private fun schedule() {
        if (held > 0) return
        timer?.cancel()
        val due = current.value.filter { it.error == null && it.id != inFlight }
            .minOfOrNull(::due) ?: return
        val wait = (due - clock()).coerceAtLeast(0)
        timer = scope.launch {
            delay(wait)
            // on its own, the next schedule() must only cancel the waiting
            scope.launch { drain() }
        }
        wakeLater(wait + 2_000)
    }

    private fun update(id: String, now: Boolean = false, change: (Pending) -> Pending) =
        change(now) { items -> items.map { if (it.id == id) change(it) else it } }

    @Synchronized
    private fun change(now: Boolean = false, next: (List<Pending>) -> List<Pending>) {
        val items = next(current.value)
        if (items == current.value) return
        current.value = items
        if (held > 0 && !now) unwritten = true else write(now)
    }

    private fun write(now: Boolean) {
        unwritten = false
        prefs.edit(commit = now) { putString(KEY, json.encodeToString(current.value)) }
    }

    private fun read(): List<Pending> =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString<List<Pending>>(it) }.getOrNull() }.orEmpty()

    /** may have arrived already and can't be looked up */
    private class Unclear : IOException()

    /** sending it twice would show */
    private val Pending.once get() = kind == Kind.COMMENT || (kind == Kind.REQUEST && !idempotent)

    companion object {
        private const val KEY = "items"
        private const val WORK = "outbox"
        private const val MAX_ATTEMPTS = 6
        private const val MAX_PAUSE = 2 * 3_600_000L

        /** 5 s, 10 s, 20 s ... up to 10 min */
        fun backoff(attempts: Int): Long = (5_000L shl attempts.coerceIn(0, 7)).coerceAtMost(10 * 60_000L)

        private fun enqueue(context: Context, wait: Long) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<OutboxWorker>()
                    .setInitialDelay(wait, TimeUnit.MILLISECONDS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
    }
}

/** the outbox queues the next one itself while something is left */
class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppGraph.outbox.flush()
        return Result.success()
    }
}
