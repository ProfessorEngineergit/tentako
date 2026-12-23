package io.github.professorengineergit.tentako.ui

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
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** [version] changes when the thing changes, e.g. updated_at in ms */
data class PreloadTarget(val repository: String, val number: Int, val version: Long) {
    val key get() = "$repository#$number"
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
 * Fetches threads into the HTTP cache on disk. Nothing is dropped when a row scrolls away: the cache throws out what
 * wasn't used for longest once it is full, so the top of the list is still there on the way back
 */
object Preloader {
    private val wifi = PreloadBudget(400)
    private val metered = PreloadBudget(40)
    private val slots = Semaphore(2)
    /** key -> version that is saved */
    private val ready = ConcurrentHashMap<String, Long>()

    fun mode(): PreloadMode? {
        if (!Background.allowed() || AppGraph.session.guest) return null
        // guesses stop long before real requests have to
        if ((AppGraph.limits.state.value["core"]?.remaining ?: Int.MAX_VALUE) < 1_500) return null
        val wanted = AppGraph.settings.value.preload
        if (wanted == PreloadMode.OFF) return null
        if (AppGraph.connectivity.state.value.unmetered) return PreloadMode.WIFI
        if (wanted == PreloadMode.WIFI || dataSaver()) return null
        return PreloadMode.SMART
    }

    private fun dataSaver(): Boolean = AppGraph.context.getSystemService(ConnectivityManager::class.java)
        .restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    fun isReady(target: PreloadTarget) = (ready[target.key] ?: -1) >= target.version

    fun clear() = ready.clear()

    suspend fun load(target: PreloadTarget) {
        if (isReady(target)) return
        slots.withPermit {
            val now = mode() ?: return
            try {
                // a copy from after the last change is as good as a new one
                val saved = runCatching { withContext(SavedOnly()) { AppGraph.api.thread(target.repository, target.number) } }.getOrNull()
                var thread = saved
                if (thread == null || thread.fetchedAt < target.version) {
                    if (!(if (now == PreloadMode.WIFI) wifi else metered).take()) return
                    thread = AppGraph.api.thread(target.repository, target.number, refresh = saved != null)
                    if (thread.stale != null) return
                    if (thread.value.isPullRequest) pull(target, refresh = saved != null, all = now == PreloadMode.WIFI)
                }
                if (ready.size > 2_000) ready.clear()
                ready[target.key] = target.version
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // opening it says what is wrong
            }
        }
    }
}

/** what the top of a pull request shows. Mobile data gets it without reviews and checks */
private suspend fun pull(target: PreloadTarget, refresh: Boolean, all: Boolean) {
    val pull = PullsData.pull(target.repository, target.number, refresh)
    if (!all) return
    PullsData.reviews(target.repository, target.number, refresh)
    PullsData.checks(target.repository, pull.value.headSha, refresh)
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
                            .forEach { Preloader.load(it) }
                    } finally {
                        val stayed = SystemClock.elapsedRealtime() - since
                        rows.forEach { seen[it.key] = (seen[it.key] ?: 0) + stayed }
                    }
                }
        }
    }
}
