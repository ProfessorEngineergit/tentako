package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.ItemState
import java.net.URLEncoder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** colour as hex without '#' */
@Serializable
data class RowLabel(val name: String, val color: String)

@Serializable
enum class RowKind { ISSUE, PULL, REPO }

@Serializable
data class ListRow(
    val kind: RowKind,
    val repository: String,
    val title: String,
    val url: String,
    val number: Int? = null,
    val state: ItemState? = null,
    val author: String? = null,
    val updatedAt: Long = 0,
    val labels: List<RowLabel> = emptyList(),
    val comments: Int = 0,
    /** repos only */
    val description: String? = null,
    val stars: Int = 0,
    val language: String? = null,
)

@Serializable
enum class LoadProblem { NOT_FOUND, SIGN_IN, INVALID, UNAVAILABLE, NO_ACCESS }

// shared by every widget asking the same
@Serializable
data class ListEntry(
    val total: Int = 0,
    val items: List<ListRow> = emptyList(),
    val fetchedAt: Long = 0,
    val stale: Boolean = false,
    val problem: LoadProblem? = null,
    val attemptedAt: Long = 0,
)

@Serializable
enum class CiState { SUCCESS, FAILURE, RUNNING, QUEUED, CANCELLED, SKIPPED, NEUTRAL, APPROVAL }

@Serializable
data class RunInfo(
    val id: Long,
    val name: String,
    val branch: String? = null,
    val state: CiState,
    val number: Int = 0,
    val event: String? = null,
    val actor: String? = null,
    val updatedAt: Long = 0,
    val url: String,
)

@Serializable
data class RunsEntry(
    val run: RunInfo? = null,
    val fetchedAt: Long = 0,
    val stale: Boolean = false,
    val problem: LoadProblem? = null,
    val attemptedAt: Long = 0,
)

// no Android, just parsing and query building
object WidgetApi {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    const val REVIEWS_QUERY = "is:open is:pr archived:false review-requested:@me"
    const val PAGE = 30

    fun pullsQuery(scope: PullsScope): String = when (scope) {
        PullsScope.REVIEW_REQUESTED -> REVIEWS_QUERY
        PullsScope.CREATED -> "is:open is:pr archived:false author:@me"
        PullsScope.ASSIGNED -> "is:open is:pr archived:false assignee:@me"
    }

    // widgets asking the same share one answer
    fun key(type: SearchType, query: String): String = "${type.name.lowercase()}:${query.trim()}"

    fun typeOf(key: String): SearchType = if (key.startsWith("repositories:")) SearchType.REPOSITORIES else SearchType.ISSUES
    fun queryOf(key: String): String = key.substringAfter(':')

    fun searchPath(type: SearchType, query: String): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        return when (type) {
            SearchType.ISSUES -> "/search/issues?q=$q&sort=updated&order=desc&per_page=$PAGE"
            SearchType.REPOSITORIES -> "/search/repositories?q=$q&sort=updated&order=desc&per_page=$PAGE"
        }
    }

    /** [branch] null: of every branch */
    fun runsPath(repository: String, branch: String?): String =
        "/repos/$repository/actions/runs?" + (branch?.let { "branch=${URLEncoder.encode(it, "UTF-8")}&" } ?: "") + "per_page=50&exclude_pull_requests=true"

    fun parseDefaultBranch(body: String): String? = json.decodeFromString<RepoHead>(body).defaultBranch

    fun parseIssues(body: String): ListEntry {
        val dto = json.decodeFromString<IssueSearch>(body)
        return ListEntry(total = dto.totalCount, items = dto.items.map { it.row() })
    }

    fun parseRepositories(body: String): ListEntry {
        val dto = json.decodeFromString<RepoSearch>(body)
        return ListEntry(
            total = dto.totalCount,
            items = dto.items.map {
                ListRow(
                    kind = RowKind.REPO, repository = it.fullName, title = it.fullName, url = it.htmlUrl,
                    updatedAt = it.updatedAt?.let(::time) ?: 0, description = it.description,
                    stars = it.stars, language = it.language, author = it.owner?.login,
                )
            },
        )
    }

    /** how the repository is doing: the newest run of every workflow, of those the worst. Null without runs */
    fun parseWorstRun(body: String): RunInfo? {
        // runs of pull requests say nothing about the repository
        val newest = json.decodeFromString<Runs>(body).runs.filterNot { it.event.orEmpty().startsWith("pull_request") }.distinctBy { it.workflowId ?: it.name }.map(::info)
        val worst = worstState(newest.map { it.state })
        return newest.firstOrNull { it.state == worst }
    }

    private fun info(it: RunDto) =
        RunInfo(
            id = it.id, name = it.displayTitle ?: it.name ?: "", branch = it.headBranch,
            state = ciState(it.status, it.conclusion), number = it.runNumber, event = it.event,
            actor = it.actor?.login, updatedAt = it.updatedAt?.let(::time) ?: 0, url = it.htmlUrl,
        )

    /** saved under its own names, what they stand for is decided in one place for the whole app */
    fun ciState(status: String?, conclusion: String?): CiState = when (CheckState.of(status, conclusion)) {
        CheckState.SUCCESS -> CiState.SUCCESS
        CheckState.FAILURE -> CiState.FAILURE
        CheckState.ACTION_REQUIRED -> CiState.APPROVAL
        CheckState.PENDING -> CiState.RUNNING
        CheckState.QUEUED -> CiState.QUEUED
        CheckState.CANCELLED -> CiState.CANCELLED
        CheckState.SKIPPED -> CiState.SKIPPED
        CheckState.NEUTRAL -> CiState.NEUTRAL
    }

    private fun time(iso: String): Long = runCatching { GitHubApi.time(iso) }.getOrDefault(0)

    @Serializable
    private class IssueSearch(@SerialName("total_count") val totalCount: Int = 0, val items: List<IssueDto> = emptyList())

    @Serializable
    private class User(val login: String = "ghost")

    @Serializable
    private class LabelDto(val name: String = "", val color: String = "888888")

    @Serializable
    private class PullRef(@SerialName("merged_at") val mergedAt: String? = null)

    @Serializable
    private class IssueDto(
        val number: Int,
        val title: String = "",
        val state: String = "open",
        @SerialName("state_reason") val stateReason: String? = null,
        val draft: Boolean = false,
        val user: User? = null,
        val labels: List<LabelDto> = emptyList(),
        val comments: Int = 0,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("html_url") val htmlUrl: String = "",
        @SerialName("repository_url") val repositoryUrl: String = "",
        @SerialName("pull_request") val pullRequest: PullRef? = null,
    ) {
        fun row(): ListRow {
            val pull = pullRequest != null
            val repository = repositoryUrl.substringAfter("/repos/", "")
            val state = when {
                pull && pullRequest?.mergedAt != null -> ItemState.MERGED
                state == "open" && draft -> ItemState.DRAFT
                state == "open" -> ItemState.OPEN
                stateReason in setOf("not_planned", "duplicate") -> ItemState.NOT_PLANNED
                else -> ItemState.CLOSED
            }
            // /pull/ path so PRs open in the native screen
            val url = if (pull && repository.isNotEmpty()) "${Hosts.web}/$repository/pull/$number" else htmlUrl
            return ListRow(
                kind = if (pull) RowKind.PULL else RowKind.ISSUE, repository = repository, title = title, url = url,
                number = number, state = state, author = user?.login, updatedAt = updatedAt?.let(::time) ?: 0,
                labels = labels.take(MAX_LABELS).map { RowLabel(it.name, it.color) }, comments = comments,
            )
        }
    }

    @Serializable
    private class RepoSearch(@SerialName("total_count") val totalCount: Int = 0, val items: List<RepoDto> = emptyList())

    @Serializable
    private class RepoDto(
        @SerialName("full_name") val fullName: String,
        @SerialName("html_url") val htmlUrl: String = "",
        val description: String? = null,
        @SerialName("stargazers_count") val stars: Int = 0,
        val language: String? = null,
        @SerialName("pushed_at") val updatedAt: String? = null,
        val owner: User? = null,
    )

    @Serializable
    private class RepoHead(@SerialName("default_branch") val defaultBranch: String? = null)

    @Serializable
    private class Runs(@SerialName("workflow_runs") val runs: List<RunDto> = emptyList())

    @Serializable
    private class RunDto(
        val id: Long,
        @SerialName("workflow_id") val workflowId: Long? = null,
        val name: String? = null,
        @SerialName("display_title") val displayTitle: String? = null,
        @SerialName("head_branch") val headBranch: String? = null,
        val status: String? = null,
        val conclusion: String? = null,
        @SerialName("run_number") val runNumber: Int = 0,
        val event: String? = null,
        val actor: User? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("html_url") val htmlUrl: String = "",
    )

    private const val MAX_LABELS = 3
}
