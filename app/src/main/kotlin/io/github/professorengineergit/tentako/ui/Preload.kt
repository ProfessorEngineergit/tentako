package io.github.professorengineergit.tentako.ui

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CoroutineScope
import io.github.professorengineergit.tentako.features.issues.IssuesStore
import io.github.professorengineergit.tentako.features.Features
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.CoroutineStart
import io.github.professorengineergit.tentako.features.pulls.PullsData
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.professorengineergit.tentako.core.SavedOnly
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.PreloadMode
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

/** [version] changes when the thing changes, e.g. updated_at in ms */
data class PreloadTarget(val repository: String, val number: Int, val version: Long, /** any other page instead of a thread */ val page: Route.Screen? = null) {
    val key get() = if (page != null) "$page" else "$repository#$number"

    companion object {
        /** null for pages that have nothing to fetch ahead */
        fun page(route: Route?, version: Long): PreloadTarget? =
            (route as? Route.Screen)?.takeIf { Features.byId(it.feature)?.preloads(it.path) == true }?.let { PreloadTarget("", 0, version, it) }
    }
}

/**
 * Which rows to have ready. People stop on what interests them and fling past the rest, so a stop counts and a fling
 * doesn't; and they mostly go on in the direction they came from.
 */
object PreloadPlan {
    data class Row(val key: Any, /** how long on screen, over all visits */ val seenMs: Long, /** at least half visible */ val whole: Boolean)

    const val SETTLE_MS = 250L
    const val METERED_SETTLE_MS = 1_200L
    private const val AHEAD = 5
    private const val BEHIND = 2
    private const val METERED_ROWS = 2
    private const val GLANCE_MS = 1_000L

    /** [visible] top to bottom. [before] and [after]: nearest first. [down]: last direction, null at the start */
    fun order(visible: List<Row>, before: List<Any>, after: List<Any>, down: Boolean?, metered: Boolean): List<Any> {
        // longest looked at first. ties keep the reading order
        val looked = visible.filter { it.whole }.sortedByDescending { it.seenMs / 500 }
        // mobile data: only what was really looked at, nothing on a guess
        if (metered) return looked.filter { it.seenMs >= GLANCE_MS }.take(METERED_ROWS).map { it.key }
        val (ahead, behind) = if (down == false) before to after else after to before
        return (looked.map { it.key } + visible.filterNot { it.whole }.map { it.key } + ahead.take(AHEAD) + if (down == null) emptyList() else behind.take(BEHIND)).distinct()
    }
}

/** at most this much on a guess. Over it, rows load when they are opened, as always */
class PreloadBudget(private val perHour: Int, private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private val spent = ArrayDeque<Long>()

    @Synchronized
    fun take(): Boolean {
        val now = clock()
        while (spent.isNotEmpty() && now - spent.first() > 3_600_000) spent.removeFirst()
        if (spent.size >= perHour) return false
        spent.addLast(now)
        return true
    }
}

/**
 * Runs what rows need, several at a time and in their order. First what a page shows at once, for every row, and as
 * soon as a row has that, what lies further down, beside the others. A row is never asked for twice at the same time.
 */
class PreloadQueue<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> String,
    private val version: (T) -> Long,
    /** false: not now, try again another time */
    private val first: suspend (T) -> Boolean,
    private val rest: suspend (T) -> Unit,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private val front = Semaphore(4)
    private val back = Semaphore(3)
    /** key -> version that is saved */
    private val ready = ConcurrentHashMap<String, Long>()
    private val whole = ConcurrentHashMap<String, Long>()
    private val refused = ConcurrentHashMap<String, Long>()
    private val running = ConcurrentHashMap<String, Job>()

    fun isReady(item: T) = (ready[key(item)] ?: -1) >= version(item)

    fun isWhole(item: T) = (whole[key(item)] ?: -1) >= version(item)

    /** also what is on its way: it was asked for in another account's name */
    fun clear() {
        running.values.forEach { it.cancel() }
        running.clear()
        ready.clear()
        whole.clear()
        refused.clear()
    }

    /** opened while it was being fetched: the rest of that is quicker than asking again */
    suspend fun join(key: String) {
        running[key]?.join()
    }

    /** what started ends, also when this is cancelled because the list moves on: half an answer is wasted data */
    suspend fun load(items: List<T>) = coroutineScope {
        items.forEach { item ->
            // undispatched: they queue up in the order of the list
            launch(start = CoroutineStart.UNDISPATCHED) {
                if (!isReady(item)) step(front, key(item), item, ready, first)
                if (isReady(item) && !isWhole(item)) step(back, key(item) + "+", item, whole) { rest(it); true }
            }
        }
    }

    private suspend fun step(slots: Semaphore, name: String, item: T, done: ConcurrentHashMap<String, Long>, work: suspend (T) -> Boolean) {
        running[name]?.let { return it.join() }
        // GitHub said no a moment ago
        if (clock() - (refused[name] ?: Long.MIN_VALUE / 2) < REFUSED_MS) return
        slots.acquire()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (work(item)) {
                    if (done.size > 2_000) done.clear()
                    done[key(item)] = version(item)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // opening it says what is wrong
                refused[name] = clock()
            } finally {
                // before it counts as ended: whoever waited may ask again at once
                running.remove(name, coroutineContext.job)
            }
        }
        val other = running.putIfAbsent(name, job)
        if (other != null) {
            job.cancel()
            slots.release()
            return other.join()
        }
        job.invokeOnCompletion { running.remove(name, job); slots.release() }
        job.join()
    }

    private companion object {
        const val REFUSED_MS = 5 * 60_000L
    }
}

/**
 * Fetches pages into the caches on disk. Nothing is dropped when a row scrolls away: the cache throws out what
 * wasn't used for longest once it is full, so the top of the list is still there on the way back
 */
object Preloader {
    private val wifi = PreloadBudget(400)
    private val metered = PreloadBudget(40)
    private val queue = PreloadQueue(AppGraph.scope, PreloadTarget::key, PreloadTarget::version, ::open, ::rest)

    fun mode(): PreloadMode? {
        if (!Background.allowed() || AppGraph.session.guest) return null
        // guesses stop long before real requests have to
        val limits = AppGraph.limits.state.value
        if ((limits["core"]?.remaining ?: Int.MAX_VALUE) < 1_500 || (limits["graphql"]?.remaining ?: Int.MAX_VALUE) < 1_500) return null
        val wanted = AppGraph.settings.value.preload
        if (wanted == PreloadMode.OFF) return null
        if (AppGraph.connectivity.state.value.unmetered) return PreloadMode.WIFI
        if (wanted == PreloadMode.WIFI || dataSaver()) return null
        return PreloadMode.SMART
    }

    private fun dataSaver(): Boolean = AppGraph.context.getSystemService(ConnectivityManager::class.java)
        .restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    fun clear() = queue.clear()

    /** before asking GitHub for a page somebody opened. What is saved is on screen already */
    suspend fun join(key: String) {
        if (currentCoroutineContext()[SavedOnly] == null) queue.join(key)
    }

    suspend fun join(page: Route.Screen) = join("$page")

    suspend fun load(targets: List<PreloadTarget>) = queue.load(targets)

    private suspend fun open(target: PreloadTarget): Boolean {
        val now = mode() ?: return false
        val budget = if (now == PreloadMode.WIFI) wifi else metered
        if (target.page != null) {
            if (!budget.take()) return false
            Features.byId(target.page.feature)?.preload(target.page.path, all = false)
            return true
        }
        // a copy from after the last change is as good as a new one
        val saved = runCatching { withContext(SavedOnly()) { AppGraph.api.thread(target.repository, target.number) } }.getOrNull()
        if (saved != null && saved.fetchedAt >= target.version) return true
        if (!budget.take()) return false
        return AppGraph.api.thread(target.repository, target.number, refresh = saved != null).stale == null
    }

    private suspend fun rest(target: PreloadTarget) {
        val all = mode() == PreloadMode.WIFI
        if (target.page != null) {
            if (all) Features.byId(target.page.feature)?.preload(target.page.path, all = true)
            return
        }
        val thread = withContext(SavedOnly()) { AppGraph.api.thread(target.repository, target.number) }.value
        coroutineScope {
            if (all) launch { IssuesStore.warm(target.repository, target.number) }
            if (thread.isPullRequest) pull(target, all)
        }
    }
}

/** what the top of a pull request shows. Mobile data gets it without reviews and checks */
private suspend fun pull(target: PreloadTarget, all: Boolean) = coroutineScope {
    if (all) {
        launch { PullsData.quietly { PullsData.reviews(target.repository, target.number, false) } }
        launch { PullsData.quietly { PullsData.repository(target.repository, false) } }
        launch { PullsData.access(target.repository, target.number) }
    }
    val pull = PullsData.pull(target.repository, target.number, false)
    if (all) PullsData.quietly { PullsData.checks(target.repository, pull.value.headSha, false) }
}

/** [targets] in list order, by the item key used in the list. Rows without one (headers) don't matter */
@Composable
fun PreloadRows(state: LazyListState, targets: Map<Any, PreloadTarget>) {
    val wanted by rememberUpdatedState(targets)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle) {
        if (AppGraph.session.demo) return@LaunchedEffect
        val seen = HashMap<Any, Long>()
        var down: Boolean? = null
        var last = 0 to 0
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // position too, a list that grows or reorders counts as a new view
            snapshotFlow { Triple(state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset, state.isScrollInProgress, wanted) }
                .collectLatest { (at, scrolling, now) ->
                    if (at != last) {
                        down = at.first > last.first || (at.first == last.first && at.second > last.second)
                        last = at
                    }
                    if (scrolling || now.isEmpty()) return@collectLatest
                    val mode = Preloader.mode() ?: return@collectLatest
                    val metered = mode == PreloadMode.SMART
                    val info = state.layoutInfo
                    val rows = info.visibleItemsInfo.filter { it.key in now }
                    if (rows.isEmpty()) return@collectLatest
                    val since = SystemClock.elapsedRealtime()
                    try {
                        // a new touch or scroll cancels here, before anything was asked
                        delay(if (metered) PreloadPlan.METERED_SETTLE_MS else PreloadPlan.SETTLE_MS)
                        val lookedAt = rows.map { row ->
                            val shown = minOf(row.offset + row.size, info.viewportEndOffset) - maxOf(row.offset, info.viewportStartOffset)
                            PreloadPlan.Row(row.key, (seen[row.key] ?: 0) + SystemClock.elapsedRealtime() - since, shown * 2 >= row.size)
                        }
                        val keys = now.keys.toList()
                        val first = keys.indexOf(rows.first().key)
                        val end = keys.indexOf(rows.last().key)
                        PreloadPlan.order(lookedAt, keys.subList(0, first).asReversed(), keys.subList(end + 1, keys.size), down, metered)
                            .mapNotNull { now[it] }
                            .let { Preloader.load(it) }
                    } finally {
                        val stayed = SystemClock.elapsedRealtime() - since
                        rows.forEach { seen[it.key] = (seen[it.key] ?: 0) + stayed }
                    }
                }
        }
    }
}
