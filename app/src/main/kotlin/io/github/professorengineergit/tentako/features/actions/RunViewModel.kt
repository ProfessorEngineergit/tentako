package io.github.professorengineergit.tentako.features.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Annotation
import io.github.professorengineergit.tentako.core.Artifact
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.PendingDeployment
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job as Task
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class RunDetailState(
    val run: Loaded<WorkflowRun>? = null,
    val jobs: List<Job> = emptyList(),
    val annotations: Map<Long, List<Annotation>> = emptyMap(),
    val artifacts: List<Artifact> = emptyList(),
    val deployments: List<PendingDeployment> = emptyList(),
    val loading: Boolean = false,
    val problem: Problem? = null,
    val active: Set<String> = emptySet(),
    val failed: List<Outbox.Pending> = emptyList(),
)

/** a run or one attempt, with jobs, annotations, artifacts, pending deployments */
class RunViewModel(val repository: String, val runId: Long, val attempt: Int?) : ViewModel() {
    private data class Local(
        val run: Loaded<WorkflowRun>? = null,
        val jobs: List<Job> = emptyList(),
        val annotations: Map<Long, List<Annotation>> = emptyMap(),
        val artifacts: List<Artifact> = emptyList(),
        val deployments: List<PendingDeployment> = emptyList(),
        val loading: Boolean = false,
        val problem: Problem? = null,
    )

    private val local = MutableStateFlow(Local())
    private var task: Task? = null

    val state: StateFlow<RunDetailState> = combine(local, ActionsWrites.active(repository), ActionsWrites.failed(repository)) { l, active, failed ->
        val mine = setOf(runId.toString()) + l.jobs.map { it.id.toString() }
        RunDetailState(
            l.run, l.jobs, l.annotations, l.artifacts, l.deployments, l.loading, l.problem,
            active, failed.filter { it.tag?.substringAfterLast(':') in mine },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RunDetailState())

    init {
        load(refresh = false)
        viewModelScope.launch {
            var before = emptySet<String>()
            ActionsWrites.waitingIds(repository).collect { now ->
                if ((before - now).isNotEmpty()) load(refresh = true)
                before = now
            }
        }
    }

    fun load(refresh: Boolean) {
        task?.cancel()
        local.update { it.copy(loading = true, problem = null) }
        task = viewModelScope.launch {
            try {
                val run = ActionsData.run(repository, runId, attempt, refresh)
                local.update { it.copy(run = run) }
                coroutineScope {
                    val jobs = async { ActionsData.jobs(repository, run.value, attempt, refresh).value }
                    val artifacts = async { runCatching { ActionsData.artifacts(repository, run.value, refresh) }.getOrDefault(emptyList()) }
                    val deployments = async {
                        if (run.value.state != RunState.WAITING) emptyList()
                        else runCatching { ActionsData.pendingDeployments(repository, run.value, refresh) }.getOrDefault(emptyList())
                    }
                    val jobList = jobs.await()
                    local.update { it.copy(jobs = jobList, artifacts = artifacts.await(), deployments = deployments.await()) }
                    // annotations cost a request per job: failed first, capped
                    val wanted = jobList.filter { !it.state.isActive && it.state != RunState.SKIPPED }
                        .sortedByDescending { it.state.isFailure }.take(8)
                    val notes = wanted.map { job ->
                        async { job.id to runCatching { ActionsData.annotations(repository, job, refresh) }.getOrDefault(emptyList()) }
                    }.awaitAll().filter { it.second.isNotEmpty() }.toMap()
                    local.update { it.copy(annotations = notes, loading = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    private val base get() = "/repos/$repository/actions/runs/$runId"
    private val label get() = local.value.run?.value?.let { "${it.name} #${it.number}" } ?: "#$runId"

    private fun debugBody(debug: Boolean) = buildJsonObject { put("enable_debug_logging", debug) }.toString()

    fun rerun(failedOnly: Boolean, debug: Boolean) = ActionsWrites.send(
        repository, if (failedOnly) Change.RERUN_FAILED else Change.RERUN, runId, "POST",
        if (failedOnly) "$base/rerun-failed-jobs" else "$base/rerun", debugBody(debug),
        snack = R.string.actions_snack_rerun, snackArgs = listOf(label),
    )

    fun rerunJob(job: Job, debug: Boolean) = ActionsWrites.send(
        repository, Change.RERUN_JOB, job.id, "POST", "/repos/$repository/actions/jobs/${job.id}/rerun", debugBody(debug),
        snack = R.string.actions_snack_rerun, snackArgs = listOf(job.name),
    )

    fun cancel(force: Boolean) = ActionsWrites.send(
        repository, if (force) Change.FORCE_CANCEL else Change.CANCEL, runId, "POST",
        if (force) "$base/force-cancel" else "$base/cancel", snack = R.string.actions_snack_cancel, snackArgs = listOf(label),
    )

    fun approve() = ActionsWrites.send(repository, Change.APPROVE, runId, "POST", "$base/approve", snack = R.string.actions_snack_approve, snackArgs = listOf(label))

    fun reviewDeployments(environmentIds: List<Long>, approve: Boolean, comment: String) {
        val body = buildJsonObject {
            putJsonArray("environment_ids") { environmentIds.forEach { add(it) } }
            put("state", if (approve) "approved" else "rejected")
            put("comment", comment)
        }.toString()
        // GitHub refuses a second approval, so never resent automatically
        ActionsWrites.send(
            repository, Change.DEPLOYMENTS, runId, "POST", "$base/pending_deployments", body, idempotent = false,
            snack = if (approve) R.string.actions_snack_deploy_approved else R.string.actions_snack_deploy_rejected,
        )
    }

    fun deleteLogs() = ActionsWrites.send(repository, Change.DELETE_LOGS, runId, "DELETE", "$base/logs", snack = R.string.actions_snack_logs_deleted, snackArgs = listOf(label))

    fun deleteRun() = ActionsWrites.send(repository, Change.DELETE_RUN, runId, "DELETE", base, snack = R.string.actions_snack_run_deleted, snackArgs = listOf(label))
}
