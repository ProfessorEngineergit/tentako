package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.SavedFirst
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.core.Workflow
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RunsState(
    val runs: List<WorkflowRun> = emptyList(),
    val total: Int = 0,
    val filter: RunFilter = RunFilter(),
    val workflows: List<Workflow> = emptyList(),
    val me: String? = null,
    val fetchedAt: Long? = null,
    val stale: Staleness? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loadedOnce: Boolean = false,
    val problem: Problem? = null,
    /** the next page failed, only a tap tries again */
    val moreProblem: Problem? = null,
    /** e.g. "cancel:123" */
    val active: Set<String> = emptySet(),
    val failed: List<Outbox.Pending> = emptyList(),
    val autoRefresh: Boolean = false,
    /** for the branch filter */
    val branches: List<String> = emptyList(),
) {
    val canLoadMore: Boolean get() = runs.size < total && !loading && !loadingMore && moreProblem == null
    val anyRunning: Boolean get() = runs.any { it.state.isActive }
}

class RunsViewModel(val repository: String, initialFilter: String?, workflowFile: String?) : ViewModel() {
    private val graph = AppGraph

    private data class Local(
        val runs: List<WorkflowRun> = emptyList(),
        val total: Int = 0,
        val page: Int = 0,
        val filter: RunFilter = RunFilter(),
        val workflows: List<Workflow> = emptyList(),
        val me: String? = null,
        val fetchedAt: Long? = null,
        val stale: Staleness? = null,
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loadedOnce: Boolean = false,
        val problem: Problem? = null,
        val moreProblem: Problem? = null,
        val autoRefresh: Boolean = false,
        /** of every run seen here, a filter must not take away the way to the others */
        val seen: List<String> = emptyList(),
        val branches: List<String> = emptyList(),
    )

    private val local = MutableStateFlow(Local())
    private var job: Job? = null
    private var more: Job? = null
    private var settling: Job? = null

    val state: StateFlow<RunsState> = combine(local, ActionsWrites.active(repository), ActionsWrites.failed(repository)) { l, active, failed ->
        RunsState(
            runs = l.runs.filter { ActionsWrites.key(Change.DELETE_RUN, it.id) !in active },
            total = l.total, filter = l.filter, workflows = l.workflows, me = l.me,
            fetchedAt = l.fetchedAt, stale = l.stale, loading = l.loading, loadingMore = l.loadingMore,
            loadedOnce = l.loadedOnce, problem = l.problem, moreProblem = l.moreProblem, active = active, failed = failed, autoRefresh = l.autoRefresh,
            branches = (l.seen + l.branches).distinct().take(MENU_BRANCHES),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RunsState())

    init {
        viewModelScope.launch {
            val viewer = async { ActionsData.viewer() }
            val needsViewer = initialFilter != null && RunFilter.needsViewer(initialFilter)
            val filter = initialFilter?.let { RunFilter.parse(it, if (needsViewer) viewer.await() else null) } ?: RunFilter(workflowFile = workflowFile)
            local.update { it.copy(filter = filter) }
            // names and me are only for the chips, the runs need not wait
            if (filter.needsWorkflows) loadWorkflows() else launch { loadWorkflows() }
            load(refresh = false)
            // opened for one branch: its runs name no other
            if (filter.branch != null) launch { loadBranches() }
            local.update { it.copy(me = viewer.await()) }
        }
        // our change reached GitHub, show their version
        viewModelScope.launch {
            var before = emptySet<String>()
            ActionsWrites.waitingIds(repository).collect { now ->
                if ((before - now).isNotEmpty()) settle()
                before = now
            }
        }
        viewModelScope.launch {
            graph.connectivity.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect {
                if (local.value.stale != null || local.value.problem != null) load(refresh = true)
            }
        }
    }

    /** GitHub accepts a change first and carries it out a little later */
    private fun settle() {
        settling?.cancel()
        settling = viewModelScope.launch {
            for (wait in SETTLE) {
                delay(wait)
                load(refresh = true, quiet = true)
            }
        }
    }

    private suspend fun loadWorkflows() {
        try {
            val workflows = ActionsData.workflows(repository, refresh = false).value
            local.update { it.copy(workflows = workflows, filter = it.filter.resolve(workflows)) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // filter chips work without the list, runs show the error
        }
    }

    private suspend fun loadBranches() {
        val names = try {
            ActionsData.branches(repository).first.map { it.name }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // typing a name always works
            return
        }
        local.update { it.copy(branches = names) }
    }

    /** [quiet] keeps what's shown and merges the new first page in (auto-refresh) */
    fun load(refresh: Boolean, quiet: Boolean = false) {
        if (quiet && job?.isActive == true) return
        job?.cancel()
        if (!quiet) {
            more?.cancel()
            local.update { it.copy(loading = true, loadingMore = false, problem = null, moreProblem = null) }
        }
        job = viewModelScope.launch {
            try {
                val filter = local.value.filter
                SavedFirst.run(refresh, load = { ActionsData.runs(repository, filter, 1, it) }) { page -> local.update { l ->
                    val fresh = page.value.runs
                    val runs = if (quiet) mergeRuns(l.runs, fresh, l.filter) else fresh
                    l.copy(
                        runs = runs, seen = seenBranches(l.seen, fresh), total = page.value.total, page = if (runs.size > fresh.size) maxOf(1, l.page) else 1,
                        fetchedAt = page.fetchedAt, stale = page.stale, loading = false, loadedOnce = true, problem = null,
                    )
                } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, loadedOnce = true, problem = e.problem(graph.context)) }
            }
        }
    }

    fun loadMore() {
        val l = local.value
        // the saved first page is still being checked
        if (l.loadingMore || l.loading || job?.isActive == true || l.runs.size >= l.total) return
        local.update { it.copy(loadingMore = true, moreProblem = null) }
        more = viewModelScope.launch {
            try {
                val next = ActionsData.runs(repository, l.filter, l.page + 1, refresh = false)
                local.update { cur ->
                    val ids = cur.runs.map { it.id }.toSet()
                    cur.copy(seen = seenBranches(cur.seen, next.value.runs), runs = cur.runs + next.value.runs.filter { it.id !in ids }, page = cur.page + 1, loadingMore = false,
                        total = if (next.value.runs.isEmpty()) cur.runs.size else next.value.total)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loadingMore = false, moreProblem = e.problem(graph.context)) }
            }
        }
    }

    fun setFilter(filter: RunFilter) {
        if (filter == local.value.filter) return
        local.update { it.copy(filter = filter, runs = emptyList(), total = 0, page = 0, loadedOnce = false, stale = null) }
        load(refresh = false)
    }

    fun setAutoRefresh(on: Boolean) = local.update { it.copy(autoRefresh = on) }

    private companion object {
        /** as many as a menu is still quick to read, "another one" takes the rest */
        const val MENU_BRANCHES = 20
    }
}

internal fun seenBranches(seen: List<String>, runs: List<WorkflowRun>): List<String> = (seen + runs.mapNotNull { it.branch }).distinct()

/** a new first page over what is shown. older rows stay, unless the filter is about a state they may have left by now */
internal fun mergeRuns(shown: List<WorkflowRun>, fresh: List<WorkflowRun>, filter: RunFilter, perPage: Int = ActionsData.PER_PAGE): List<WorkflowRun> {
    if (filter.passing || fresh.size < perPage) return fresh
    val ids = fresh.map { it.id }.toSet()
    val oldest = fresh.minOf { it.createdAt }
    return fresh + shown.filter { it.id !in ids && it.createdAt < oldest }
}
