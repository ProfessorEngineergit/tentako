package io.github.professorengineergit.tentako.widget

import android.content.Context
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.Session
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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

    const val REVIEWS_QUERY = WidgetApi.REVIEWS_QUERY

    private class Placed(val byKind: Map<WidgetKind, List<Int>>) {
        fun ids(kind: WidgetKind) = byKind[kind].orEmpty()
        val isEmpty get() = byKind.values.all { it.isEmpty() }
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
            return@withLock
        }
        schedule(context, WidgetLayout.refreshMinutes(placed.all()))
        val kind = AppGraph.session.state.value
        if (kind != Session.Kind.ACCOUNT) {
            // signed out / demo: nothing to fetch, demo data is built while drawing
            WidgetStore.updateSnapshot { Snapshot(kind = kind) }
            updateWidgets(context)
            return@withLock
        }
        busyState.value = true
        try {
            val now = System.currentTimeMillis()
            val start = WidgetStore.snapshot.value.takeIf { it.kind == kind } ?: Snapshot(kind = kind)
            val logins = placed.ids(WidgetKind.GRAPH).flatMap { (WidgetStore.config(it) ?: GraphConfig()).logins }.toSet()
            val calendars = logins.associateWith { login -> loadCalendar(login, start.calendars[login], force) }

            val inboxUsers = placed.settings(WidgetKind.INBOX) + placed.settings(WidgetKind.BADGE)
            val inbox = if (inboxUsers.isEmpty()) null else {
                val maxAge = minutes(inboxUsers)
                val includeRead = placed.settings(WidgetKind.INBOX).any { !it.unreadOnly }
                val saved = start.inbox
                if (!force && saved != null && saved.withRead == includeRead && now - saved.fetchedAt < maxAge && !saved.stale) saved
                else loadInbox(saved, includeRead, force)
            }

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
            val viewer = start.viewer ?: calendars[GraphConfig.ME]?.login
                ?: if (wantsViewer) runCatching { AppGraph.api.viewer() }.getOrNull() else null
            WidgetStore.updateSnapshot { current ->
                // keep a "mark all as read" that happened mid-refresh
                val readBefore = maxOf(start.readBefore, current.readBefore.takeIf { current.kind == kind } ?: 0)
                Snapshot(kind, calendars, inbox, null, lists, runs, readBefore, viewer)
            }
        } finally {
            busyState.value = false
        }
        updateWidgets(context)
    }

    private fun minutes(configs: List<WidgetConfig>): Long =
        (configs.minOf { it.refreshMinutes } * 60_000L - SLACK).coerceAtLeast(FORCED_MIN_AGE)

    /** for the config screen. Saves what it loads so the widget doesn't need its own request */
    suspend fun calendar(context: Context, login: String): CalendarEntry = lock.withLock {
        WidgetStore.load(context)
        val kind = AppGraph.session.state.value
        when (kind) {
            Session.Kind.SIGNED_OUT -> CalendarEntry(problem = GraphProblem.SIGN_IN)
            Session.Kind.DEMO -> demoCalendar(login)
            Session.Kind.ACCOUNT -> {
                val saved = WidgetStore.snapshot.value.takeIf { it.kind == kind }?.calendars?.get(login)
                val entry = loadCalendar(login, saved, force = false)
                if (entry != saved) {
                    WidgetStore.updateSnapshot { s ->
                        val base = if (s.kind == kind) s else Snapshot(kind = kind)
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
                saved.problem != null || saved.stale -> FAILED_RETRY_AFTER
                force -> 10 * 60_000L
                else -> CALENDAR_MAX_AGE
            }
            if (now - saved.attemptedAt < wait) return saved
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
        } catch (_: IOException) {
            keep(saved, now)
        }
    }

    /** on failure keep the old data, marked stale */
    private fun keep(saved: CalendarEntry?, now: Long) =
        if (saved != null && saved.hasData) saved.copy(stale = true, attemptedAt = now)
        else CalendarEntry(problem = GraphProblem.UNAVAILABLE, attemptedAt = now)

    private suspend fun loadInbox(saved: InboxEntry?, includeRead: Boolean, force: Boolean): InboxEntry? = try {
        val loaded = AppGraph.api.notifications(includeRead = includeRead, refresh = force, maxPages = 1)
        inboxOf(loaded.value, loaded.fetchedAt, loaded.stale != null).copy(withRead = includeRead)
    } catch (_: IOException) {
        saved?.copy(stale = true)
    }

    fun inboxOf(all: List<Notification>, fetchedAt: Long, stale: Boolean): InboxEntry =
        InboxEntry.of(all, more = all.size >= PAGE, fetchedAt = fetchedAt, stale = stale)

    private suspend fun loadList(key: String, saved: ListEntry?, wait: Long, force: Boolean, now: Long): ListEntry {
        if (saved != null) {
            val minAge = when {
                saved.problem == LoadProblem.INVALID || saved.problem == LoadProblem.NOT_FOUND -> RETRY_AFTER
                force -> FORCED_MIN_AGE
                else -> (wait - SLACK).coerceAtLeast(FORCED_MIN_AGE)
            }
            if (now - saved.attemptedAt < minAge) return saved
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
                else -> saved?.copy(stale = true, attemptedAt = now) ?: ListEntry(problem = LoadProblem.UNAVAILABLE, attemptedAt = now)
            }
        } catch (_: IOException) {
            saved?.copy(stale = true, attemptedAt = now) ?: ListEntry(problem = LoadProblem.UNAVAILABLE, attemptedAt = now)
        }
    }

    private suspend fun loadRun(repo: String, saved: RunsEntry?, wait: Long, force: Boolean, now: Long): RunsEntry {
        if (saved != null) {
            val minAge = when {
                saved.problem == LoadProblem.NOT_FOUND -> RETRY_AFTER
                force -> FORCED_MIN_AGE
                else -> (wait - SLACK).coerceAtLeast(FORCED_MIN_AGE)
            }
            if (now - saved.attemptedAt < minAge) return saved
        }
        return try {
            val loaded = AppGraph.api.read(WidgetApi.runsPath(repo), refresh = force, parse = WidgetApi::parseLatestRun)
            RunsEntry(loaded.value, loaded.fetchedAt, loaded.stale != null, attemptedAt = now)
        } catch (e: GitHubException) {
            when (e.code) {
                404 -> RunsEntry(problem = LoadProblem.NOT_FOUND, attemptedAt = now)
                401 -> RunsEntry(problem = LoadProblem.SIGN_IN, attemptedAt = now)
                else -> saved?.copy(stale = true, attemptedAt = now) ?: RunsEntry(problem = LoadProblem.UNAVAILABLE, attemptedAt = now)
            }
        } catch (_: IOException) {
            saved?.copy(stale = true, attemptedAt = now) ?: RunsEntry(problem = LoadProblem.UNAVAILABLE, attemptedAt = now)
        }
    }

    suspend fun updateWidgets(context: Context) {
        WidgetKind.entries.map(Widgets::widget).forEach { it.updateAll(context) }
    }

    suspend fun anyWidgets(context: Context): Boolean = !placed(context).isEmpty

    /** keeps the timing if nothing changed */
    fun schedule(context: Context, minutes: Long = 60) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        val policy = if (prefs.getLong("interval", -1) == minutes) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE
        prefs.edit { putLong("interval", minutes) }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, policy, request)
    }

    /** debounced, e.g. after a widget was added or changed */
    fun refreshSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    private const val PAGE = 50
    private const val PERIODIC = "widgets"
    private const val ONCE = "widgets-now"

    class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            Widgets.refreshAll(applicationContext)
            return Result.success()
        }
    }
}
