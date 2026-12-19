package io.github.professorengineergit.tentako.features.actions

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
    /** e.g. "cancel:123" */
    val active: Set<String> = emptySet(),
    val failed: List<Outbox.Pending> = emptyList(),
    val autoRefresh: Boolean = false,
) {
    val canLoadMore: Boolean get() = runs.size < total && !loadingMore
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
        val autoRefresh: Boolean = false,
    )

    private val local = MutableStateFlow(Local())
    private var job: Job? = null

    val state: StateFlow<RunsState> = combine(local, ActionsWrites.active(repository), ActionsWrites.failed(repository)) { l, active, failed ->
        RunsState(
            runs = l.runs.filter { ActionsWrites.key(Change.DELETE_RUN, it.id) !in active },
            total = l.total, filter = l.filter, workflows = l.workflows, me = l.me,
            fetchedAt = l.fetchedAt, stale = l.stale, loading = l.loading, loadingMore = l.loadingMore,
            loadedOnce = l.loadedOnce, problem = l.problem, active = active, failed = failed, autoRefresh = l.autoRefresh,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RunsState())

    init {
        viewModelScope.launch {
            val me = ActionsData.viewer()
            val filter = initialFilter?.let { RunFilter.parse(it, me) } ?: RunFilter(workflowFile = workflowFile)
            local.update { it.copy(me = me, filter = filter) }
            loadWorkflows()
            load(refresh = false)
        }
        // our change reached GitHub, show their version
        viewModelScope.launch {
            var before = emptySet<String>()
            ActionsWrites.waitingIds(repository).collect { now ->
                if ((before - now).isNotEmpty()) load(refresh = true, quiet = true)
                before = now
            }
        }
        viewModelScope.launch {
            graph.connectivity.state.map { it.online }.distinctUntilChanged().drop(1).filter { it }.collect {
                if (local.value.stale != null || local.value.problem != null) load(refresh = true)
            }
        }
    }

    private suspend fun loadWorkflows() {
        try {
            val workflows = ActionsData.workflows(repository, refresh = false).value
            local.update { l ->
                val file = l.filter.workflowFile
                val resolved = if (file != null) workflows.firstOrNull { it.fileName == file }?.id else l.filter.workflowId
                l.copy(workflows = workflows, filter = l.filter.copy(workflowId = resolved, workflowFile = if (resolved != null) null else file))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // filter chips work without the list, runs show the error
        }
    }

    /** [quiet] keeps what's shown and merges the new first page in (auto-refresh) */
    fun load(refresh: Boolean, quiet: Boolean = false) {
        job?.cancel()
        if (!quiet) local.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                val filter = local.value.filter
                val page = ActionsData.runs(repository, filter, 1, refresh)
                local.update { l ->
                    val fresh = page.value.runs
                    val ids = fresh.map { it.id }.toSet()
                    val oldest = fresh.minOfOrNull { it.createdAt } ?: Long.MAX_VALUE
                    val kept = if (quiet) l.runs.filter { it.id !in ids && it.createdAt < oldest } else emptyList()
                    l.copy(
                        runs = fresh + kept, total = page.value.total, page = if (quiet) maxOf(1, l.page) else 1,
                        fetchedAt = page.fetchedAt, stale = page.stale, loading = false, loadedOnce = true, problem = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, loadedOnce = true, problem = e.problem(graph.context)) }
            }
        }
    }

    fun loadMore() {
        val l = local.value
        if (l.loadingMore || l.loading || l.runs.size >= l.total) return
        local.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val next = ActionsData.runs(repository, l.filter, l.page + 1, refresh = false)
                local.update { cur ->
                    val ids = cur.runs.map { it.id }.toSet()
                    cur.copy(runs = cur.runs + next.value.runs.filter { it.id !in ids }, page = cur.page + 1, loadingMore = false,
                        total = if (next.value.runs.isEmpty()) cur.runs.size else next.value.total)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loadingMore = false, problem = e.problem(graph.context)) }
            }
        }
    }

    fun setFilter(filter: RunFilter) {
        if (filter == local.value.filter) return
        local.update { it.copy(filter = filter, runs = emptyList(), total = 0, page = 0, loadedOnce = false) }
        load(refresh = false)
    }

    fun setAutoRefresh(on: Boolean) = local.update { it.copy(autoRefresh = on) }

    /** for the branch filter */
    fun knownBranches(): List<String> = local.value.runs.mapNotNull { it.branch }.distinct().take(20)
}
