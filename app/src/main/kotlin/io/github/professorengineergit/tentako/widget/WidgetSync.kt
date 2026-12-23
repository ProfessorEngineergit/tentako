package io.github.professorengineergit.tentako.widget

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.RateLimitException
import io.github.professorengineergit.tentako.core.SavedOnly
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.data.Session
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * each login/search/repo fetched once per refresh, however many widgets use it.
 * REST goes through the HTTP cache, 304s don't count against the rate limit
 */
object WidgetSync {
    private val lock = Mutex()
    private val busyState = MutableStateFlow(false)

    val busy: StateFlow<Boolean> = busyState.asStateFlow()

    /** GraphQL has no ETags -> at most hourly */
    private const val CALENDAR_MAX_AGE = 55 * 60_000L
    /** retry delay for unknown logins / failed attempts */
    private const val RETRY_AFTER = 6 * 60 * 60_000L
    private const val FAILED_RETRY_AFTER = 15 * 60_000L
    /** floor, even for the refresh button */
    private const val FORCED_MIN_AGE = 60_000L
    /** scheduled runs drift a bit, don't skip a turn because of it */
    private const val SLACK = 3 * 60_000L

    /** outbox tag of the widget's "all read" */
    const val MARK_ALL = "widget:mark-all-read"
    private const val MARK_ALL_LAG = 2 * 60_000L

    const val REVIEWS_QUERY = WidgetApi.REVIEWS_QUERY

    private class Placed(val byKind: Map<WidgetKind, List<Int>>) {
        fun ids(kind: WidgetKind) = byKind[kind].orEmpty()
        val kinds get() = byKind.filterValues { it.isNotEmpty() }.keys
        val isEmpty get() = kinds.isEmpty()
        fun settings(kind: WidgetKind) = ids(kind).map { WidgetStore.settings(it, kind) }
        fun all() = byKind.flatMap { (kind, ids) -> ids.map { WidgetStore.settings(it, kind) } }
    }

    private suspend fun placed(context: Context): Placed {
        val manager = GlanceAppWidgetManager(context)
        return Placed(WidgetKind.entries.associateWith { kind -> manager.getGlanceIds(Widgets.widgetClass(kind)).map(manager::getAppWidgetId) })
    }

    suspend fun refresh(context: Context, force: Boolean = false) = lock.withLock {
        WidgetStore.load(context)
        val placed = placed(context)
        if (placed.isEmpty) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            // nothing shows it, so private titles needn't stay on disk
            if (WidgetStore.snapshot.value != Snapshot()) WidgetStore.updateSnapshot { Snapshot() }
            return@withLock
        }
        schedule(context, WidgetLayout.refreshMinutes(placed.all()))
        // once more if the account changed meanwhile, the answers belong to the former one
        while (!load(context, placed, force)) Unit
    }

    /** false if the account changed while loading */
    private suspend fun load(context: Context, placed: Placed, force: Boolean): Boolean {
        val session = AppGraph.session
        val kind = session.state.value
        val owner = session.owner
        fun same() = session.state.value == kind && session.owner == owner
        if (kind != Session.Kind.ACCOUNT) {
            // signed out / demo: nothing to fetch, demo data is built while drawing
            WidgetStore.updateSnapshot { Snapshot(kind = kind) }
            updateWidgets(context, placed.kinds)
            return same()
        }
        val before = WidgetStore.snapshot.value
        val start = before.takeIf { it.kind == kind && it.owner == owner } ?: Snapshot(kind = kind, owner = owner)
        if (start !== before) {
            // off the home screen right away, the new data can take a while
            WidgetStore.updateSnapshot { start }
            updateWidgets(context, placed.kinds)
        }
        busyState.value = true
        try {
            val now = System.currentTimeMillis()
            val logins = placed.ids(WidgetKind.GRAPH).flatMap { (WidgetStore.config(it) ?: GraphConfig()).logins }.toSet()
            val calendars = logins.associateWith { login -> loadCalendar(login, start.calendars[login], force) }

            val inboxUsers = placed.settings(WidgetKind.INBOX) + placed.settings(WidgetKind.BADGE)
            val inbox = if (inboxUsers.isEmpty()) null else {
                val saved = start.inbox
                val wait = if (force || saved?.problem == LoadProblem.SIGN_IN) FORCED_MIN_AGE else if (saved?.stale == true) FAILED_RETRY_AFTER else minutes(inboxUsers)
                if (saved != null && now - saved.attemptedAt in 0 until wait) saved else loadInbox(saved, force)
            }
            val markedRead = markAllUnconfirmed()

            // per search, the shortest max age any widget wants
            val searches = mutableMapOf<String, Long>()
            fun want(key: String, config: WidgetConfig) {
                val wait = config.refreshMinutes * 60_000L
                searches[key] = minOf(searches[key] ?: Long.MAX_VALUE, wait)
            }
            placed.settings(WidgetKind.REVIEWS).forEach { want(WidgetApi.key(SearchType.ISSUES, REVIEWS_QUERY), it) }
            placed.settings(WidgetKind.PULLS).forEach { want(WidgetApi.key(SearchType.ISSUES, WidgetApi.pullsQuery(it.pulls)), it) }
            placed.settings(WidgetKind.SEARCH).filter { it.query.isNotBlank() }.forEach { want(WidgetApi.key(it.searchType, it.query), it) }
            val lists = searches.mapValues { (key, wait) -> loadList(key, start.lists[key], wait, force, now) }

            val repoWaits = mutableMapOf<String, Long>()
            placed.settings(WidgetKind.CI).forEach { c ->
                c.repos.forEach { repoWaits[it] = minOf(repoWaits[it] ?: Long.MAX_VALUE, c.refreshMinutes * 60_000L) }
            }
            val runs = repoWaits.mapValues { (repo, wait) -> loadRun(repo, start.runs[repo], wait, force, now) }

            val wantsViewer = placed.settings(WidgetKind.ACTIONS).any { QuickAction.PROFILE in it.actions }
            val viewer = session.login ?: start.viewer ?: calendars[GraphConfig.ME]?.login
                ?: if (wantsViewer) attempt { AppGraph.api.viewer() } else null
            if (!same()) return false
            WidgetStore.updateSnapshot { current ->
                // the inbox may have been redone or marked as read mid-refresh
                val newer = current.inbox?.takeIf { it.attemptedAt > (inbox?.attemptedAt ?: 0) } ?: inbox
                val confirmed = !markedRead && current.readBefore == start.readBefore && newer != null && !newer.stale && newer.fetchedAt > current.readBefore
                Snapshot(kind, owner, calendars, newer, null, lists, runs, if (confirmed) 0 else current.readBefore, viewer)
            }
            busyState.value = false
            // rows say how old they are, so they are drawn again even if nothing came in
            updateWidgets(
                context,
                placed.kinds.filter {
                    when (it) {
                        WidgetKind.GRAPH -> calendars != start.calendars || calendars.values.any { c -> c.stale }
                        WidgetKind.ACTIONS -> viewer != start.viewer
                        else -> true
                    }
                },
            )
        } finally {
            busyState.value = false
        }
        return same()
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** GitHub works on "all read" for a while after accepting it, and lists threads as unread until then */
    private fun markAllUnconfirmed(): Boolean =
        AppGraph.outbox.state.value.any { it.tag == MARK_ALL && it.error == null } ||
            Freshness.recent.value.any { it.item.tag == MARK_ALL && System.currentTimeMillis() - it.at < MARK_ALL_LAG }

    /**
     * The inbox changed in the app: count again without waiting for the next refresh. Uses the answer the app just saved,
     * [ask] when GitHub knows more than that.
     */
    suspend fun refreshInbox(context: Context, ask: Boolean) = lock.withLock {
        WidgetStore.load(context)
        val session = AppGraph.session
        val owner = session.owner
        if (session.state.value != Session.Kind.ACCOUNT) return@withLock
        val kinds = placed(context).kinds.filter { it == WidgetKind.INBOX || it == WidgetKind.BADGE }
        val snapshot = WidgetStore.snapshot.value
        if (kinds.isEmpty() || snapshot.owner != owner) return@withLock
        val saved = snapshot.inbox
        val inbox = if (ask) loadInbox(saved, force = true) else {
            attempt { withContext(SavedOnly()) { inbox(refresh = false) } }?.let { it.copy(stale = false, attemptedAt = maxOf(saved?.attemptedAt ?: 0, it.fetchedAt)) } ?: return@withLock
        }
        if (session.owner != owner || inbox == saved) return@withLock
        WidgetStore.updateSnapshot { if (it.owner == owner) it.copy(inbox = inbox) else it }
        updateWidgets(context, kinds)
    }

    private fun minutes(configs: List<WidgetConfig>): Long =
        (configs.minOf { it.refreshMinutes } * 60_000L - SLACK).coerceAtLeast(FORCED_MIN_AGE)

    /** for the config screen. Saves what it loads so the widget doesn't need its own request */
    suspend fun calendar(context: Context, login: String): CalendarEntry = lock.withLock {
        WidgetStore.load(context)
        val kind = AppGraph.session.state.value
        val owner = AppGraph.session.owner
        when (kind) {
            Session.Kind.SIGNED_OUT, Session.Kind.GUEST -> CalendarEntry(problem = GraphProblem.SIGN_IN)
            Session.Kind.DEMO -> demoCalendar(login)
            Session.Kind.ACCOUNT -> {
                val saved = WidgetStore.snapshot.value.takeIf { it.kind == kind && it.owner == owner }?.calendars?.get(login)
                val entry = loadCalendar(login, saved, force = false)
                if (entry != saved && AppGraph.session.owner == owner) {
                    WidgetStore.updateSnapshot { s ->
                        val base = if (s.kind == kind && s.owner == owner) s else Snapshot(kind = kind, owner = owner)
                        base.copy(calendars = base.calendars + (login to entry))
                    }
                }
                entry
            }
        }
    }

    fun demoCalendar(login: String): CalendarEntry =
        CalendarEntry.of(Demo.contributions(login.ifEmpty { null }), System.currentTimeMillis(), false, System.currentTimeMillis())

    private suspend fun loadCalendar(login: String, saved: CalendarEntry?, force: Boolean): CalendarEntry {
        val now = System.currentTimeMillis()
        if (saved != null) {
            val wait = when {
                saved.problem == GraphProblem.NOT_FOUND -> RETRY_AFTER
                // signing in again keeps the snapshot, so ask soon
                saved.problem == GraphProblem.SIGN_IN -> FORCED_MIN_AGE
                saved.problem != null || saved.stale -> FAILED_RETRY_AFTER
                force -> 10 * 60_000L
                else -> CALENDAR_MAX_AGE
            }
            if (now - saved.attemptedAt in 0 until wait) return saved
        }
        return try {
            val loaded = AppGraph.api.contributions(login.ifEmpty { null })
            CalendarEntry.of(loaded.value, loaded.fetchedAt, loaded.stale != null, now)
        } catch (e: GitHubException) {
            when (e.code) {
                404 -> CalendarEntry(problem = GraphProblem.NOT_FOUND, attemptedAt = now)
                401 -> CalendarEntry(problem = GraphProblem.SIGN_IN, attemptedAt = now)
                else -> keep(saved, now)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // an answer that can't be read too, or everything after it would stay on "Loading"
            keep(saved, now)
        }
    }

    /** on failure keep the old data, marked stale */
    private fun keep(saved: CalendarEntry?, now: Long) =
        if (saved != null && saved.hasData) saved.copy(stale = true, attemptedAt = now)
        else CalendarEntry(problem = GraphProblem.UNAVAILABLE, attemptedAt = now)

    private suspend fun loadInbox(saved: InboxEntry?, force: Boolean): InboxEntry {
        val now = System.currentTimeMillis()
        fun failed(problem: LoadProblem) = InboxEntry(0, false, emptyList(), 0, false, problem = problem, attemptedAt = now)
        fun kept() = saved?.takeIf { it.problem == null }?.copy(stale = true, attemptedAt = now)
        return try {
            inbox(refresh = force).copy(attemptedAt = now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GitHubException) {
            if (e.code == 401) failed(LoadProblem.SIGN_IN) else kept() ?: failed(problemOf(e))
        } catch (_: Exception) {
            kept() ?: failed(LoadProblem.UNAVAILABLE)
        }
    }

    /** the same request as the app's inbox, so both share one saved answer and say the same number */
    private suspend fun inbox(refresh: Boolean): InboxEntry {
        val account = AppGraph.session.account
        val loaded = AppGraph.api.notifications(includeRead = true, refresh = refresh, maxPages = PAGES)
        val waiting = AppGraph.outbox.state.value.filter { it.error == null && (it.account == null || it.account == account) }
        // GitHub's list can be a little behind what it just accepted
        val sent = Freshness.recent.value.filter { it.item.account == null || it.item.account == account }
        val done = waiting.filter { it.kind == Outbox.Kind.DONE }.mapNotNullTo(HashSet()) { it.threadId }
        val read = sent.filter { it.item.kind == Outbox.Kind.READ }.mapNotNull { d -> d.item.threadId?.let { it to d.at } }.toMap() +
            waiting.filter { it.kind == Outbox.Kind.READ }.mapNotNull { p -> p.threadId?.let { it to Long.MAX_VALUE } }
        val visible = InboxEntry.visible(loaded.value, { AppGraph.doneThreads.hides(it) || AppGraph.snoozes.isSnoozed(it) }, done, read)
        return InboxEntry.of(
            visible, more = visible.count { it.unread } >= PAGES * PAGE, fetchedAt = loaded.fetchedAt,
            stale = loaded.stale != null, login = AppGraph.session.login,
        ).copy(attemptedAt = System.currentTimeMillis())
    }

    /** a limit or a server that is down passes, a missing permission doesn't */
    internal fun problemOf(e: GitHubException): LoadProblem =
        if (e !is RateLimitException && e.code == 403) LoadProblem.NO_ACCESS else LoadProblem.UNAVAILABLE

    private suspend fun loadList(key: String, saved: ListEntry?, wait: Long, force: Boolean, now: Long): ListEntry {
        if (saved != null) {
            val minAge = when {
                saved.problem == LoadProblem.INVALID || saved.problem == LoadProblem.NOT_FOUND -> RETRY_AFTER
                force || saved.problem == LoadProblem.SIGN_IN -> FORCED_MIN_AGE
                else -> (wait - SLACK).coerceAtLeast(FORCED_MIN_AGE)
            }
            if (now - saved.attemptedAt in 0 until minAge) return saved
        }
        val type = WidgetApi.typeOf(key)
        return try {
            val loaded = AppGraph.api.read(WidgetApi.searchPath(type, WidgetApi.queryOf(key)), refresh = force) { body ->
                if (type == SearchType.REPOSITORIES) WidgetApi.parseRepositories(body) else WidgetApi.parseIssues(body)
            }
            loaded.value.copy(fetchedAt = loaded.fetchedAt, stale = loaded.stale != null, attemptedAt = now)
        } catch (e: GitHubException) {
            when (e.code) {
                422 -> ListEntry(problem = LoadProblem.INVALID, attemptedAt = now)
                401 -> ListEntry(problem = LoadProblem.SIGN_IN, attemptedAt = now)
                else -> saved?.takeIf { it.problem == null }?.copy(stale = true, attemptedAt = now) ?: ListEntry(problem = problemOf(e), attemptedAt = now)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved?.takeIf { it.problem == null }?.copy(stale = true, attemptedAt = now) ?: ListEntry(problem = LoadProblem.UNAVAILABLE, attemptedAt = now)
        }
    }

    private suspend fun loadRun(repo: String, saved: RunsEntry?, wait: Long, force: Boolean, now: Long): RunsEntry {
        if (saved != null) {
            val minAge = when {
                saved.problem == LoadProblem.NOT_FOUND -> RETRY_AFTER
                force || saved.problem == LoadProblem.SIGN_IN -> FORCED_MIN_AGE
                else -> (wait - SLACK).coerceAtLeast(FORCED_MIN_AGE)
            }
            if (now - saved.attemptedAt in 0 until minAge) return saved
        }
        return try {
            val branch = AppGraph.api.read("/repos/$repo", refresh = false, parse = WidgetApi::parseDefaultBranch).value
            var loaded = AppGraph.api.read(WidgetApi.runsPath(repo, branch), refresh = force, parse = WidgetApi::parseWorstRun)
            // workflows that only run for tags leave the branch empty
            if (loaded.value == null && branch != null) loaded = AppGraph.api.read(WidgetApi.runsPath(repo, null), refresh = force, parse = WidgetApi::parseWorstRun)
            RunsEntry(loaded.value, loaded.fetchedAt, loaded.stale != null, attemptedAt = now)
        } catch (e: GitHubException) {
            when (e.code) {
                404 -> RunsEntry(problem = LoadProblem.NOT_FOUND, attemptedAt = now)
                401 -> RunsEntry(problem = LoadProblem.SIGN_IN, attemptedAt = now)
                else -> saved?.takeIf { it.problem == null }?.copy(stale = true, attemptedAt = now) ?: RunsEntry(problem = problemOf(e), attemptedAt = now)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved?.takeIf { it.problem == null }?.copy(stale = true, attemptedAt = now) ?: RunsEntry(problem = LoadProblem.UNAVAILABLE, attemptedAt = now)
        }
    }

    suspend fun updateWidgets(context: Context, kinds: Collection<WidgetKind> = WidgetKind.entries) {
        kinds.map(Widgets::widget).forEach { it.updateAll(context) }
    }

    suspend fun anyWidgets(context: Context): Boolean = !placed(context).isEmpty

    /** keeps the timing if nothing changed */
    fun schedule(context: Context, minutes: Long = 60) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        // another key than before the battery rule, so work that is already planned gets it too
        val policy = if (prefs.getLong("minutes", -1) == minutes) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE
        prefs.edit { putLong("minutes", minutes); remove("interval") }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, policy, request)
    }

    /** debounced, e.g. after a widget was added or changed */
    fun refreshSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().build()
        // not KEEP: a refresh that already runs doesn't know the new widget
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** a tap on refresh. As work, because a widget's tap only gets a few seconds */
    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setInputData(workDataOf(RefreshWorker.FORCE to true))
            // before 12 this would need a notification
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(FORCED, ExistingWorkPolicy.KEEP, request)
    }

    // as many as the app's inbox loads
    private const val PAGES = 3
    private const val PAGE = 50
    private const val FORCED = "widgets-forced"
    private const val PERIODIC = "widgets"
    private const val ONCE = "widgets-now"

    class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            Widgets.refreshAll(applicationContext, inputData.getBoolean(FORCE, false))
            return Result.success()
        }

        companion object {
            const val FORCE = "force"
        }
    }
}
