package io.github.professorengineergit.tentako.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** GitHub's `status` + `conclusion` folded into one value */
enum class RunState {
    QUEUED, IN_PROGRESS, WAITING, ACTION_REQUIRED, SUCCESS, FAILURE, CANCELLED, SKIPPED, NEUTRAL, TIMED_OUT, STALE, STARTUP_FAILURE;

    val isActive: Boolean get() = this == QUEUED || this == IN_PROGRESS || this == WAITING
    val isFailure: Boolean get() = this == FAILURE || this == TIMED_OUT || this == STARTUP_FAILURE

    companion object {
        fun of(status: String?, conclusion: String?): RunState = when (status) {
            "queued", "requested", "pending" -> QUEUED
            "in_progress" -> IN_PROGRESS
            "waiting" -> WAITING
            else -> when (conclusion) {
                "success" -> SUCCESS
                "failure" -> FAILURE
                "cancelled" -> CANCELLED
                "skipped" -> SKIPPED
                "action_required" -> ACTION_REQUIRED
                "timed_out" -> TIMED_OUT
                "stale" -> STALE
                "startup_failure" -> STARTUP_FAILURE
                "neutral" -> NEUTRAL
                // completed-without-conclusion happens briefly, treat as running
                null -> if (status == "completed") NEUTRAL else QUEUED
                else -> NEUTRAL
            }
        }
    }
}

data class WorkflowRun(
    val id: Long,
    val repository: String,
    val workflowId: Long,
    /** e.g. "CI" */
    val name: String,
    /** usually the commit message or PR title */
    val title: String,
    val number: Int,
    val attempt: Int,
    val event: String,
    val state: RunState,
    val branch: String?,
    val sha: String,
    val actor: String?,
    val triggeringActor: String?,
    val createdAt: Long,
    val startedAt: Long?,
    val updatedAt: Long,
    val commitMessage: String?,
    val path: String?,
    val pullRequests: List<Int>,
    /** only set for forks */
    val headRepository: String?,
    val webUrl: String,
) {
    /** running ones count up to [now] */
    fun durationMillis(now: Long): Long = ((if (state.isActive) now else updatedAt) - (startedAt ?: createdAt)).coerceAtLeast(0)
    val isFromFork: Boolean get() = headRepository != null && headRepository != repository
}

data class Workflow(
    val id: Long,
    val name: String,
    val path: String,
    /** active, disabled_manually, disabled_inactivity, disabled_fork, deleted */
    val state: String,
    val webUrl: String,
) {
    val active: Boolean get() = state == "active"
    /** as GitHub uses it in links (`/actions/workflows/ci.yml`) */
    val fileName: String get() = path.substringAfterLast('/')
}

data class Step(val number: Int, val name: String, val state: RunState, val startedAt: Long?, val completedAt: Long?)

data class Job(
    val id: Long,
    val runId: Long,
    val name: String,
    val state: RunState,
    val startedAt: Long?,
    val completedAt: Long?,
    val steps: List<Step>,
    val labels: List<String>,
    val runnerName: String?,
    val checkRunId: Long?,
    val webUrl: String,
) {
    fun durationMillis(now: Long): Long? {
        val start = startedAt ?: return null
        return ((completedAt ?: now) - start).coerceAtLeast(0)
    }
}

enum class AnnotationLevel { FAILURE, WARNING, NOTICE }

data class Annotation(
    val path: String,
    val startLine: Int,
    val endLine: Int,
    val level: AnnotationLevel,
    val title: String?,
    val message: String,
    val blobUrl: String?,
)

data class Artifact(
    val id: Long,
    val name: String,
    val sizeBytes: Long,
    val expired: Boolean,
    val expiresAt: Long?,
)

data class Environment(val id: Long, val name: String, val webUrl: String?)

data class PendingDeployment(
    val environment: Environment,
    val canApprove: Boolean,
    val waitTimerMinutes: Int,
    val reviewers: List<String>,
)

data class Branch(val name: String, val protected: Boolean)

/** unknown fields ignored, missing ones defaulted */
object ActionsJson {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private fun time(iso: String?): Long? = iso?.takeIf { it.isNotBlank() }?.let { runCatching { GitHubApi.time(it) }.getOrNull() }

    fun runs(body: String, repository: String): List<WorkflowRun> =
        json.decodeFromString<RunsDto>(body).runs.map { it.toRun(repository) }

    fun runsTotal(body: String): Int = json.decodeFromString<RunsDto>(body).total

    fun run(body: String, repository: String): WorkflowRun = json.decodeFromString<RunDto>(body).toRun(repository)

    fun workflows(body: String): List<Workflow> = json.decodeFromString<WorkflowsDto>(body).workflows.map {
        Workflow(it.id, it.name, it.path, it.state, it.htmlUrl)
    }

    fun jobs(body: String): List<Job> = json.decodeFromString<JobsDto>(body).jobs.map { it.toJob() }

    fun job(body: String): Job = json.decodeFromString<JobDto>(body).toJob()

    fun annotations(body: String): List<Annotation> = json.decodeFromString<List<AnnotationDto>>(body).map {
        Annotation(
            path = it.path,
            startLine = it.startLine,
            endLine = it.endLine,
            level = when (it.level) {
                "failure" -> AnnotationLevel.FAILURE
                "warning" -> AnnotationLevel.WARNING
                else -> AnnotationLevel.NOTICE
            },
            title = it.title?.takeIf { t -> t.isNotBlank() },
            message = it.message,
            blobUrl = it.blobHref,
        )
    }

    fun artifacts(body: String): List<Artifact> = json.decodeFromString<ArtifactsDto>(body).artifacts.map {
        Artifact(it.id, it.name, it.size, it.expired, time(it.expiresAt))
    }

    fun pendingDeployments(body: String): List<PendingDeployment> = json.decodeFromString<List<PendingDeploymentDto>>(body).map { dto ->
        PendingDeployment(
            environment = Environment(dto.environment.id, dto.environment.name ?: "?", dto.environment.htmlUrl),
            canApprove = dto.canApprove,
            waitTimerMinutes = dto.waitTimer,
            reviewers = dto.reviewers.mapNotNull { r -> r.reviewer?.let { it.login ?: it.slug ?: it.name } },
        )
    }

    fun branches(body: String): List<Branch> = json.decodeFromString<List<BranchDto>>(body).map { Branch(it.name, it.protected) }

    fun defaultBranch(body: String): String? = json.decodeFromString<RepoDto>(body).defaultBranch

    private fun RunDto.toRun(repository: String) = WorkflowRun(
        id = id,
        repository = this.repository?.fullName ?: repository,
        workflowId = workflowId,
        name = name ?: path?.substringAfterLast('/') ?: "?",
        title = displayTitle ?: headCommit?.message?.lineSequence()?.firstOrNull() ?: name ?: "",
        number = runNumber,
        attempt = runAttempt,
        event = event,
        state = RunState.of(status, conclusion),
        branch = headBranch,
        sha = headSha,
        actor = actor?.login,
        triggeringActor = triggeringActor?.login,
        createdAt = time(createdAt) ?: 0,
        startedAt = time(runStartedAt),
        updatedAt = time(updatedAt) ?: time(createdAt) ?: 0,
        commitMessage = headCommit?.message,
        path = path,
        pullRequests = pullRequests.map { it.number },
        headRepository = headRepository?.fullName,
        webUrl = htmlUrl,
    )

    private fun JobDto.toJob() = Job(
        id = id,
        runId = runId,
        name = name,
        state = RunState.of(status, conclusion),
        startedAt = time(startedAt),
        completedAt = time(completedAt),
        steps = steps.map { Step(it.number, it.name, RunState.of(it.status, it.conclusion), time(it.startedAt), time(it.completedAt)) },
        labels = labels,
        runnerName = runnerName?.takeIf { it.isNotBlank() },
        checkRunId = checkRunUrl?.substringAfterLast('/')?.toLongOrNull(),
        webUrl = htmlUrl ?: "",
    )

    @Serializable private data class UserDto(val login: String? = null)
    @Serializable private data class RepoNameDto(@SerialName("full_name") val fullName: String? = null)
    @Serializable private data class CommitDto(val message: String? = null)
    @Serializable private data class PrDto(val number: Int = 0)

    @Serializable private data class RunDto(
        val id: Long,
        val name: String? = null,
        @SerialName("display_title") val displayTitle: String? = null,
        @SerialName("run_number") val runNumber: Int = 0,
        @SerialName("run_attempt") val runAttempt: Int = 1,
        val event: String = "",
        val status: String? = null,
        val conclusion: String? = null,
        @SerialName("workflow_id") val workflowId: Long = 0,
        @SerialName("head_branch") val headBranch: String? = null,
        @SerialName("head_sha") val headSha: String = "",
        val path: String? = null,
        val actor: UserDto? = null,
        @SerialName("triggering_actor") val triggeringActor: UserDto? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("run_started_at") val runStartedAt: String? = null,
        @SerialName("html_url") val htmlUrl: String = "",
        @SerialName("head_commit") val headCommit: CommitDto? = null,
        @SerialName("pull_requests") val pullRequests: List<PrDto> = emptyList(),
        @SerialName("head_repository") val headRepository: RepoNameDto? = null,
        val repository: RepoNameDto? = null,
    )

    @Serializable private data class RunsDto(
        @SerialName("total_count") val total: Int = 0,
        @SerialName("workflow_runs") val runs: List<RunDto> = emptyList(),
    )

    @Serializable private data class WorkflowDto(
        val id: Long,
        val name: String = "",
        val path: String = "",
        val state: String = "active",
        @SerialName("html_url") val htmlUrl: String = "",
    )

    @Serializable private data class WorkflowsDto(val workflows: List<WorkflowDto> = emptyList())

    @Serializable private data class StepDto(
        val number: Int = 0,
        val name: String = "",
        val status: String? = null,
        val conclusion: String? = null,
        @SerialName("started_at") val startedAt: String? = null,
        @SerialName("completed_at") val completedAt: String? = null,
    )

    @Serializable private data class JobDto(
        val id: Long,
        @SerialName("run_id") val runId: Long = 0,
        val name: String = "",
        val status: String? = null,
        val conclusion: String? = null,
        @SerialName("started_at") val startedAt: String? = null,
        @SerialName("completed_at") val completedAt: String? = null,
        val steps: List<StepDto> = emptyList(),
        val labels: List<String> = emptyList(),
        @SerialName("runner_name") val runnerName: String? = null,
        @SerialName("check_run_url") val checkRunUrl: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
    )

    @Serializable private data class JobsDto(val jobs: List<JobDto> = emptyList())

    @Serializable private data class AnnotationDto(
        val path: String = "",
        @SerialName("start_line") val startLine: Int = 0,
        @SerialName("end_line") val endLine: Int = 0,
        @SerialName("annotation_level") val level: String = "notice",
        val title: String? = null,
        val message: String = "",
        @SerialName("blob_href") val blobHref: String? = null,
    )

    @Serializable private data class ArtifactDto(
        val id: Long,
        val name: String = "",
        @SerialName("size_in_bytes") val size: Long = 0,
        val expired: Boolean = false,
        @SerialName("expires_at") val expiresAt: String? = null,
    )

    @Serializable private data class ArtifactsDto(val artifacts: List<ArtifactDto> = emptyList())

    @Serializable private data class EnvironmentDto(
        val id: Long = 0,
        val name: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
    )

    @Serializable private data class ReviewerDto(val login: String? = null, val slug: String? = null, val name: String? = null)
    @Serializable private data class ReviewerEntryDto(val type: String? = null, val reviewer: ReviewerDto? = null)

    @Serializable private data class PendingDeploymentDto(
        val environment: EnvironmentDto = EnvironmentDto(),
        @SerialName("wait_timer") val waitTimer: Int = 0,
        @SerialName("current_user_can_approve") val canApprove: Boolean = false,
        val reviewers: List<ReviewerEntryDto> = emptyList(),
    )

    @Serializable private data class BranchDto(val name: String, val protected: Boolean = false)
    @Serializable private data class RepoDto(@SerialName("default_branch") val defaultBranch: String? = null)
}
