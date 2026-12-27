package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.core.CheckState
import io.github.professorengineergit.tentako.core.GitHubApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull

data class PullInfo(
    val number: Int,
    val title: String,
    val open: Boolean,
    val draft: Boolean,
    val merged: Boolean,
    /** null while GitHub is still computing it */
    val mergeable: Boolean?,
    /** clean, unstable, dirty, blocked, behind, draft, has_hooks, unknown */
    val mergeableState: String,
    val headRef: String,
    val headSha: String,
    /** null if the fork was deleted */
    val headRepo: String?,
    val headLabel: String,
    val baseRef: String,
    val baseSha: String,
    val baseRepo: String,
    val author: String,
    val nodeId: String,
    val commits: Int,
    val additions: Int,
    val deletions: Int,
    val changedFiles: Int,
    val requestedReviewers: List<String>,
    val requestedTeams: List<String>,
    val autoMerge: Boolean,
    val htmlUrl: String,
    /** one of several pull requests on top of each other; the plain merge call refuses those */
    val stacked: Boolean = false,
) {
    val fromFork: Boolean get() = headRepo != null && headRepo != baseRepo
}

data class RepoInfo(
    val fullName: String,
    val allowMerge: Boolean,
    val allowSquash: Boolean,
    val allowRebase: Boolean,
    val allowAutoMerge: Boolean,
    val deleteBranchOnMerge: Boolean,
    val canPush: Boolean,
    val defaultBranch: String,
    /** may label, close, ask reviewers */
    val canTriage: Boolean = canPush,
    /** torvalds/linux and mirrors switch them off */
    val takesPulls: Boolean = true,
    /** what this is a fork of */
    val parent: String? = null,
    val parentBranch: String? = null,
) {
    val methods: List<MergeMethod>
        get() = buildList {
            if (allowMerge) add(MergeMethod.MERGE)
            if (allowSquash) add(MergeMethod.SQUASH)
            if (allowRebase) add(MergeMethod.REBASE)
        }
}

enum class MergeMethod(val api: String, val graphql: String) {
    MERGE("merge", "MERGE"), SQUASH("squash", "SQUASH"), REBASE("rebase", "REBASE")
}

enum class ReviewState { APPROVED, CHANGES_REQUESTED, COMMENTED, DISMISSED, PENDING }

data class ReviewInfo(val id: Long, val author: String, val state: ReviewState, val submittedAt: Long?, val body: String, val nodeId: String = "", val commitId: String? = null)

/** a commit's headline and the text below it */
data class MergeText(val title: String, val message: String) {
    companion object {
        /** what goes out: null leaves it to GitHub, "" is a text somebody emptied */
        fun sent(typed: String?, usual: String?): String? = typed?.takeIf { it != usual && (it.isNotBlank() || !usual.isNullOrBlank()) }
    }
}

data class ReviewerStatus(val name: String, val state: ReviewState, val isTeam: Boolean = false, val requested: Boolean = false)

/** check run or commit status */
data class CheckItem(
    val name: String,
    val state: CheckState,
    /** raw value like "timed_out", or the status description */
    val detail: String?,
    val startedAt: Long?,
    val completedAt: Long?,
    val url: String?,
    val app: String?,
) {
    val durationMillis: Long? get() = if (startedAt != null && completedAt != null) (completedAt - startedAt).coerceAtLeast(0) else null
    /** Actions runs open natively (if the Actions feature claims the link) */
    val isActions: Boolean get() = url?.contains("/actions/runs/") == true
}

data class CheckCounts(val passing: Int, val failing: Int, val pending: Int, val other: Int, val needsYou: Int = 0) {
    val total: Int get() = passing + failing + pending + other + needsYou
}

enum class FileStatus { ADDED, REMOVED, MODIFIED, RENAMED, COPIED, CHANGED, UNCHANGED }

data class FileChange(
    val filename: String,
    val previousFilename: String?,
    val status: FileStatus,
    val additions: Int,
    val deletions: Int,
    /** null for binary files and diffs too large for the API */
    val patch: String?,
    /** blob SHA of the new version */
    val sha: String?,
    val blobUrl: String?,
)

data class ReviewComment(
    val id: Long,
    val nodeId: String,
    val path: String,
    /** null when outdated */
    val line: Int?,
    val originalLine: Int?,
    val startLine: Int?,
    val side: Side,
    val startSide: Side?,
    val body: String,
    val author: String,
    val createdAt: Long,
    val inReplyTo: Long?,
    val diffHunk: String,
    val htmlUrl: String,
    /** about the file as a whole, not a line */
    val onFile: Boolean = false,
)

data class ReviewThread(
    val root: ReviewComment,
    val replies: List<ReviewComment>,
    /** node id, needed to resolve. Null if it couldn't be loaded */
    val threadId: String?,
    val resolved: Boolean,
    val outdated: Boolean,
    val canResolve: Boolean,
) {
    val comments: List<ReviewComment> get() = listOf(root) + replies
    val anchor: CommentAnchor? get() = root.line?.let { CommentAnchor(it, root.side, root.startLine, root.startSide) }
}

data class ThreadMeta(val id: String, val resolved: Boolean, val outdated: Boolean, val canResolve: Boolean, val firstCommentId: Long?)

/** GraphQL-only bits: thread resolution, viewed marks */
data class PullMeta(val threads: List<ThreadMeta>, val viewed: Map<String, String>) {
    operator fun plus(more: PullMeta) = PullMeta(threads + more.threads, viewed + more.viewed)
}

/** where the next page starts, null when that list is done */
data class MetaPage(val meta: PullMeta, val nextThreads: String?, val nextFiles: String?)

/** what only GraphQL knows about merging. null fields: GitHub didn't say */
data class PullAccess(val canDeleteHead: Boolean?, val headGone: Boolean, val canAutoMerge: Boolean?, val inQueue: Boolean, val position: Int?, val base: String?)

data class CommitInfo(
    val sha: String,
    val message: String,
    val authorName: String,
    val authorLogin: String?,
    val date: Long,
    val state: CheckState? = null,
    val avatar: String? = null,
    val verified: Boolean = false,
) {
    val headline: String get() = message.substringBefore('\n')
    val shortSha: String get() = sha.take(7)
}

data class CommitDetail(val commit: CommitInfo, val parent: String?, val additions: Int, val deletions: Int, val files: List<FileChange>, val htmlUrl: String)

data class Comparison(val status: String, val aheadBy: Int, val behindBy: Int, val commits: List<CommitInfo>, val files: List<FileChange>)

data class LabelInfo(val name: String, val color: String)

/** no Android here, tested directly */
object PullParse {
    private val json = GitHubApi.decoder

    fun pull(body: String): PullInfo {
        val dto = json.decodeFromString<PullDto>(body)
        return PullInfo(
            number = dto.number, title = dto.title, open = dto.state == "open", draft = dto.draft,
            merged = dto.merged || dto.mergedAt != null, mergeable = dto.mergeable,
            mergeableState = dto.mergeableState ?: "unknown",
            headRef = dto.head.ref, headSha = dto.head.sha, headRepo = dto.head.repo?.fullName, headLabel = dto.head.label ?: dto.head.ref,
            baseRef = dto.base.ref, baseSha = dto.base.sha, baseRepo = dto.base.repo?.fullName.orEmpty(),
            author = dto.user?.login ?: "ghost", nodeId = dto.nodeId,
            commits = dto.commits, additions = dto.additions, deletions = dto.deletions, changedFiles = dto.changedFiles,
            requestedReviewers = dto.requestedReviewers.map { it.login },
            requestedTeams = dto.requestedTeams.map { it.slug },
            autoMerge = dto.autoMerge != null, htmlUrl = dto.htmlUrl, stacked = dto.stack is JsonObject,
        )
    }

    fun repo(body: String): RepoInfo {
        val dto = json.decodeFromString<RepoDto>(body)
        val p = dto.permissions
        return RepoInfo(
            dto.fullName, dto.allowMerge, dto.allowSquash, dto.allowRebase, dto.allowAutoMerge, dto.deleteBranchOnMerge,
            canPush = p != null && (p.push || p.maintain || p.admin), defaultBranch = dto.defaultBranch,
            canTriage = p != null && (p.triage || p.push || p.maintain || p.admin),
            takesPulls = dto.hasPulls, parent = dto.parent?.fullName, parentBranch = dto.parent?.defaultBranch,
        )
    }

    fun reviews(body: String): List<ReviewInfo> = json.decodeFromString<List<ReviewDto>>(body).map {
        ReviewInfo(it.id, it.user?.login ?: "ghost", reviewState(it.state), it.submittedAt?.let(GitHubApi::time), it.body.orEmpty(), it.nodeId, it.commitId)
    }

    fun files(body: String): List<FileChange> = json.decodeFromString<List<FileDto>>(body).map(::file)

    private fun file(it: FileDto) = FileChange(
        it.filename, it.previousFilename, fileStatus(it.status), it.additions, it.deletions, it.patch, it.sha, it.blobUrl,
    )

    fun comments(body: String): List<ReviewComment> = json.decodeFromString<List<ReviewCommentDto>>(body).map {
        ReviewComment(
            id = it.id, nodeId = it.nodeId.orEmpty(), path = it.path, line = it.line, originalLine = it.originalLine,
            startLine = it.startLine, side = side(it.side) ?: Side.RIGHT, startSide = side(it.startSide),
            body = it.body.orEmpty(), author = it.user?.login ?: "ghost", createdAt = GitHubApi.time(it.createdAt),
            inReplyTo = it.inReplyToId, diffHunk = it.diffHunk.orEmpty(), htmlUrl = it.htmlUrl.orEmpty(),
            onFile = it.subjectType == "file",
        )
    }

    fun checkRuns(body: String): List<CheckItem> = json.decodeFromString<CheckRunsDto>(body).checkRuns.map {
        val state = CheckState.of(it.status, it.conclusion)
        CheckItem(
            it.name, state, it.conclusion ?: it.status, it.startedAt?.let(GitHubApi::time), it.completedAt?.let(GitHubApi::time),
            it.detailsUrl ?: it.htmlUrl, it.app?.name,
        )
    }

    fun statuses(body: String): List<CheckItem> = json.decodeFromString<CombinedStatusDto>(body).statuses.map {
        val state = CheckState.ofStatus(it.state)
        CheckItem(it.context, state, it.description, it.createdAt?.let(GitHubApi::time), it.updatedAt?.let(GitHubApi::time).takeIf { state != CheckState.PENDING }, it.targetUrl, null)
    }

    fun commits(body: String): List<CommitInfo> = json.decodeFromString<List<CommitDto>>(body).map(::commit)

    private fun commit(it: CommitDto) = CommitInfo(
        it.sha, it.commit.message, it.commit.author?.name ?: it.author?.login ?: "?", it.author?.login,
        it.commit.date, avatar = it.author?.avatar, verified = it.commit.verification?.verified == true,
    )

    fun commitDetail(body: String): CommitDetail {
        val dto = json.decodeFromString<CommitDetailDto>(body)
        val info = CommitInfo(
            dto.sha, dto.commit.message, dto.commit.author?.name ?: dto.author?.login ?: "?", dto.author?.login,
            dto.commit.date, avatar = dto.author?.avatar, verified = dto.commit.verification?.verified == true,
        )
        return CommitDetail(info, dto.parents.firstOrNull()?.sha, dto.stats?.additions ?: 0, dto.stats?.deletions ?: 0, dto.files.map(::file), dto.htmlUrl)
    }

    fun compare(body: String): Comparison {
        val dto = json.decodeFromString<CompareDto>(body)
        return Comparison(dto.status, dto.aheadBy, dto.behindBy, dto.commits.map(::commit), dto.files.map(::file))
    }

    fun branches(body: String): List<String> = json.decodeFromString<List<NameDto>>(body).map { it.name }

    fun labels(body: String): List<LabelInfo> = json.decodeFromString<List<LabelDto>>(body).map { LabelInfo(it.name, it.color) }

    fun logins(body: String): List<String> = json.decodeFromString<List<UserDto>>(body).map { it.login }

    fun teams(body: String): List<String> = json.decodeFromString<List<TeamDto>>(body).map { it.slug }

    fun pullStubs(body: String): List<PullStub> = json.decodeFromString<List<StubDto>>(body).map { PullStub(it.number, it.user?.login ?: "ghost", GitHubApi.time(it.createdAt)) }

    private fun pullNode(body: String): JsonObject? =
        ((json.parseToJsonElement(body).jsonObject["data"] as? JsonObject)?.get("repository") as? JsonObject)?.get("pullRequest") as? JsonObject

    /** [PullsQueries.META] */
    fun metaPage(body: String): MetaPage {
        val pull = pullNode(body) ?: return MetaPage(PullMeta(emptyList(), emptyMap()), null, null)
        fun next(name: String) = ((pull[name] as? JsonObject)?.get("pageInfo") as? JsonObject)
            ?.takeIf { it["hasNextPage"]?.jsonPrimitive?.booleanOrNull == true }?.string("endCursor")
        return MetaPage(meta(body), next("reviewThreads"), next("files"))
    }

    /** [PullsQueries.ACCESS] */
    fun access(body: String): PullAccess? {
        val pull = pullNode(body) ?: return null
        fun flag(name: String) = pull[name]?.jsonPrimitive?.booleanOrNull
        return PullAccess(
            canDeleteHead = flag("viewerCanDeleteHeadRef"), headGone = "headRef" in pull && pull["headRef"] !is JsonObject,
            canAutoMerge = flag("viewerCanEnableAutoMerge"), inQueue = flag("isInMergeQueue") == true,
            position = (pull["mergeQueueEntry"] as? JsonObject)?.string("position")?.toIntOrNull(), base = (pull["baseRef"] as? JsonObject)?.string("name"),
        )
    }

    /** [PullsQueries.MERGE_TEXTS] */
    fun mergeTexts(body: String): Map<MergeMethod, MergeText> {
        val pull = pullNode(body) ?: return emptyMap()
        fun of(name: String) = pull.string("${name}Title")?.let { MergeText(it, pull.string("${name}Text").orEmpty()) }
        return listOf(MergeMethod.MERGE to of("merge"), MergeMethod.SQUASH to of("squash")).mapNotNull { (method, text) -> text?.let { method to it } }.toMap()
    }

    /** [PullsQueries.TEMPLATES], the default one first */
    fun template(body: String): String? {
        val repo = (json.parseToJsonElement(body).jsonObject["data"] as? JsonObject)?.get("repository") as? JsonObject
        val all = repo?.get("pullRequestTemplates")?.let { it as? kotlinx.serialization.json.JsonArray }?.mapNotNull { it as? JsonObject }.orEmpty()
        return (all.firstOrNull { it.string("filename")?.substringAfterLast('/').equals("pull_request_template.md", ignoreCase = true) } ?: all.firstOrNull())
            ?.string("body")?.takeIf { it.isNotBlank() }
    }

    fun meta(body: String): PullMeta {
        val pull = pullNode(body) ?: return PullMeta(emptyList(), emptyMap())
        val threads = pull.nodes("reviewThreads").map { t ->
            val first = (t["comments"] as? JsonObject)?.let { c -> c["nodes"]?.jsonArray?.firstOrNull()?.jsonObject }
            ThreadMeta(
                id = t.string("id").orEmpty(),
                resolved = t["isResolved"]?.jsonPrimitive?.booleanOrNull ?: false,
                outdated = t["isOutdated"]?.jsonPrimitive?.booleanOrNull ?: false,
                canResolve = (t["viewerCanResolve"]?.jsonPrimitive?.booleanOrNull ?: false) ||
                    (t["viewerCanUnresolve"]?.jsonPrimitive?.booleanOrNull ?: false),
                firstCommentId = first?.get("databaseId")?.jsonPrimitive?.longOrNull,
            )
        }
        val viewed = pull.nodes("files").associate { f -> f.string("path").orEmpty() to (f.string("viewerViewedState") ?: "UNVIEWED") }
        return PullMeta(threads, viewed)
    }

    /** SHA -> combined check state, from [PullsQueries.ROLLUP] */
    fun rollup(body: String): Map<String, CheckState> {
        val pull = pullNode(body) ?: return emptyMap()
        return pull.nodes("commits").mapNotNull { node ->
            val commit = node["commit"]?.jsonObject ?: return@mapNotNull null
            val sha = commit.string("oid") ?: return@mapNotNull null
            val state = (commit["statusCheckRollup"] as? JsonObject)?.string("state") ?: return@mapNotNull null
            sha to CheckState.ofStatus(state)
        }.toMap()
    }

    private fun JsonObject.nodes(name: String): List<JsonObject> =
        (this[name] as? JsonObject)?.get("nodes")?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()

    private fun JsonObject.string(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull

    private fun reviewState(s: String) = when (s) {
        "APPROVED" -> ReviewState.APPROVED
        "CHANGES_REQUESTED" -> ReviewState.CHANGES_REQUESTED
        "DISMISSED" -> ReviewState.DISMISSED
        "PENDING" -> ReviewState.PENDING
        else -> ReviewState.COMMENTED
    }

    private fun fileStatus(s: String) = when (s) {
        "added" -> FileStatus.ADDED
        "removed" -> FileStatus.REMOVED
        "renamed" -> FileStatus.RENAMED
        "copied" -> FileStatus.COPIED
        "changed" -> FileStatus.CHANGED
        "unchanged" -> FileStatus.UNCHANGED
        else -> FileStatus.MODIFIED
    }

    private fun side(s: String?) = when (s) {
        "LEFT" -> Side.LEFT
        "RIGHT" -> Side.RIGHT
        else -> null
    }

    @Serializable private class UserDto(val login: String, @SerialName("avatar_url") val avatar: String? = null)
    @Serializable private class TeamDto(val slug: String)
    @Serializable private class NameDto(val name: String)
    @Serializable private class StubDto(val number: Int, val user: UserDto? = null, @SerialName("created_at") val createdAt: String)
    @Serializable private class LabelDto(val name: String, val color: String = "888888")
    @Serializable private class RepoRefDto(@SerialName("full_name") val fullName: String, @SerialName("default_branch") val defaultBranch: String? = null)
    @Serializable private class BranchDto(val ref: String, val sha: String, val label: String? = null, val repo: RepoRefDto? = null)
    @Serializable private class SlugDto(val slug: String)
    @Serializable private class AutoMergeDto(@SerialName("merge_method") val mergeMethod: String? = null)

    @Serializable private class PullDto(
        val number: Int,
        val title: String,
        val state: String,
        val draft: Boolean = false,
        val merged: Boolean = false,
        @SerialName("merged_at") val mergedAt: String? = null,
        val mergeable: Boolean? = null,
        @SerialName("mergeable_state") val mergeableState: String? = null,
        val head: BranchDto,
        val base: BranchDto,
        val user: UserDto? = null,
        @SerialName("node_id") val nodeId: String = "",
        val commits: Int = 0,
        val additions: Int = 0,
        val deletions: Int = 0,
        @SerialName("changed_files") val changedFiles: Int = 0,
        @SerialName("requested_reviewers") val requestedReviewers: List<UserDto> = emptyList(),
        @SerialName("requested_teams") val requestedTeams: List<SlugDto> = emptyList(),
        @SerialName("auto_merge") val autoMerge: AutoMergeDto? = null,
        val stack: kotlinx.serialization.json.JsonElement? = null,
        @SerialName("html_url") val htmlUrl: String = "",
    )

    @Serializable private class PermissionsDto(val admin: Boolean = false, val maintain: Boolean = false, val push: Boolean = false, val triage: Boolean = false)

    @Serializable private class RepoDto(
        @SerialName("full_name") val fullName: String,
        @SerialName("allow_merge_commit") val allowMerge: Boolean = true,
        @SerialName("allow_squash_merge") val allowSquash: Boolean = true,
        @SerialName("allow_rebase_merge") val allowRebase: Boolean = true,
        @SerialName("allow_auto_merge") val allowAutoMerge: Boolean = false,
        @SerialName("delete_branch_on_merge") val deleteBranchOnMerge: Boolean = false,
        @SerialName("default_branch") val defaultBranch: String = "main",
        val permissions: PermissionsDto? = null,
        @SerialName("has_pull_requests") val hasPulls: Boolean = true,
        val parent: RepoRefDto? = null,
    )

    @Serializable private class ReviewDto(
        val id: Long,
        val user: UserDto? = null,
        val state: String,
        val body: String? = null,
        @SerialName("submitted_at") val submittedAt: String? = null,
        @SerialName("node_id") val nodeId: String = "",
        @SerialName("commit_id") val commitId: String? = null,
    )

    @Serializable private class FileDto(
        val filename: String,
        val status: String = "modified",
        val additions: Int = 0,
        val deletions: Int = 0,
        val patch: String? = null,
        val sha: String? = null,
        @SerialName("previous_filename") val previousFilename: String? = null,
        @SerialName("blob_url") val blobUrl: String? = null,
    )

    @Serializable private class ReviewCommentDto(
        val id: Long,
        @SerialName("node_id") val nodeId: String? = null,
        val path: String,
        val line: Int? = null,
        @SerialName("original_line") val originalLine: Int? = null,
        @SerialName("start_line") val startLine: Int? = null,
        val side: String? = null,
        @SerialName("start_side") val startSide: String? = null,
        val body: String? = null,
        val user: UserDto? = null,
        @SerialName("created_at") val createdAt: String,
        @SerialName("in_reply_to_id") val inReplyToId: Long? = null,
        @SerialName("diff_hunk") val diffHunk: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
        @SerialName("subject_type") val subjectType: String? = null,
    )

    @Serializable private class AppDto(val name: String? = null)

    @Serializable private class CheckRunDto(
        val name: String,
        val status: String,
        val conclusion: String? = null,
        @SerialName("started_at") val startedAt: String? = null,
        @SerialName("completed_at") val completedAt: String? = null,
        @SerialName("details_url") val detailsUrl: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
        val app: AppDto? = null,
    )

    @Serializable private class CheckRunsDto(@SerialName("check_runs") val checkRuns: List<CheckRunDto> = emptyList())

    @Serializable private class StatusDto(
        val context: String,
        val state: String,
        val description: String? = null,
        @SerialName("target_url") val targetUrl: String? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
    )

    @Serializable private class CombinedStatusDto(val statuses: List<StatusDto> = emptyList())

    @Serializable private class GitPersonDto(val name: String? = null, val date: String? = null)
    @Serializable private class VerificationDto(val verified: Boolean = false)
    @Serializable private class GitCommitDto(
        val message: String = "", val author: GitPersonDto? = null, val committer: GitPersonDto? = null, val verification: VerificationDto? = null,
    ) {
        /** like github.com: when it landed, a rebased commit can be written long before */
        val date get() = (committer?.date ?: author?.date)?.let(GitHubApi::time) ?: 0
    }
    @Serializable private class ShaDto(val sha: String)
    @Serializable private class CommitDto(val sha: String, val commit: GitCommitDto, val author: UserDto? = null)
    @Serializable private class StatsDto(val additions: Int = 0, val deletions: Int = 0)

    @Serializable private class CommitDetailDto(
        val sha: String,
        val commit: GitCommitDto,
        val author: UserDto? = null,
        val parents: List<ShaDto> = emptyList(),
        val stats: StatsDto? = null,
        val files: List<FileDto> = emptyList(),
        @SerialName("html_url") val htmlUrl: String = "",
    )

    @Serializable private class CompareDto(
        val status: String = "identical",
        @SerialName("ahead_by") val aheadBy: Int = 0,
        @SerialName("behind_by") val behindBy: Int = 0,
        val commits: List<CommitDto> = emptyList(),
        val files: List<FileDto> = emptyList(),
    )
}

/** screen logic, kept here so it's tested */
object PullLogic {
    /** latest decisive review per reviewer, else latest comment. Re-requested = pending, like GitHub */
    fun reviewers(reviews: List<ReviewInfo>, pull: PullInfo): List<ReviewerStatus> {
        val byUser = linkedMapOf<String, ReviewState>()
        for (review in reviews.filter { it.author != pull.author && it.state != ReviewState.PENDING }) {
            if (review.state != ReviewState.COMMENTED || review.author !in byUser) byUser[review.author] = review.state
        }
        val requested = pull.requestedReviewers.toSet()
        val people = byUser.map { (name, state) -> ReviewerStatus(name, if (name in requested) ReviewState.PENDING else state, requested = name in requested) }
        val waiting = pull.requestedReviewers.filter { it !in byUser }.map { ReviewerStatus(it, ReviewState.PENDING, requested = true) }
        val teams = pull.requestedTeams.map { ReviewerStatus(it, ReviewState.PENDING, isTeam = true, requested = true) }
        return people + waiting + teams
    }

    fun counts(checks: List<CheckItem>) = CheckCounts(
        passing = checks.count { it.state.group == CheckState.Group.PASSED },
        failing = checks.count { it.state.group == CheckState.Group.FAILED },
        pending = checks.count { it.state.group == CheckState.Group.RUNNING },
        other = checks.count { it.state.group == CheckState.Group.OTHER },
        needsYou = checks.count { it.state.group == CheckState.Group.NEEDS_YOU },
    )

    /** failing, running, rest; by name within each */
    fun sorted(checks: List<CheckItem>): List<CheckItem> = checks.sortedWith(
        compareBy<CheckItem> {
            when (it.state) {
                CheckState.FAILURE -> 0
                CheckState.ACTION_REQUIRED -> 1
                CheckState.PENDING, CheckState.QUEUED -> 2
                CheckState.CANCELLED -> 3
                CheckState.SUCCESS -> 4
                else -> 5
            }
        }.thenBy { it.name.lowercase() },
    )

    enum class Status { MERGED, CLOSED, DRAFT, CONFLICTS, BEHIND, BLOCKED, CHECKS_FAILING, CHECKS_WAITING, CHECKS_PENDING, READY, CHECKING }

    fun status(pull: PullInfo, counts: CheckCounts?): Status = when {
        pull.merged -> Status.MERGED
        !pull.open -> Status.CLOSED
        pull.draft -> Status.DRAFT
        pull.mergeable == false || pull.mergeableState == "dirty" -> Status.CONFLICTS
        counts != null && counts.failing > 0 -> Status.CHECKS_FAILING
        counts != null && counts.needsYou > 0 -> Status.CHECKS_WAITING
        pull.mergeableState == "behind" -> Status.BEHIND
        pull.mergeableState == "blocked" -> Status.BLOCKED
        counts != null && counts.pending > 0 -> Status.CHECKS_PENDING
        pull.mergeableState == "unknown" || pull.mergeable == null -> Status.CHECKING
        else -> Status.READY
    }

    /** oldest first */
    fun threads(comments: List<ReviewComment>, meta: PullMeta?): List<ReviewThread> {
        val byId = comments.associateBy { it.id }
        fun rootOf(c: ReviewComment): ReviewComment {
            var current = c
            var guard = 0
            while (current.inReplyTo != null && guard++ < 100) current = byId[current.inReplyTo] ?: break
            return current
        }
        val metaByComment = meta?.threads?.filter { it.firstCommentId != null }?.associateBy { it.firstCommentId!! }.orEmpty()
        return comments.groupBy { rootOf(it).id }.mapNotNull { (rootId, group) ->
            val root = byId[rootId] ?: return@mapNotNull null
            val m = metaByComment[rootId]
            ReviewThread(
                root = root,
                replies = group.filter { it.id != rootId }.sortedBy { it.createdAt },
                threadId = m?.id,
                resolved = m?.resolved ?: false,
                outdated = m?.outdated ?: (root.line == null && !root.onFile),
                canResolve = m?.canResolve ?: false,
            )
        }.sortedBy { it.root.createdAt }
    }

    private val blob = Regex("/blob/([0-9a-f]{40})/")

    /** the head a list of files belongs to. it and the pull request are two answers and one can be older */
    fun headOf(files: List<FileChange>): String? =
        files.firstOrNull { it.status != FileStatus.REMOVED && it.blobUrl != null }?.blobUrl?.let { blob.find(it)?.groupValues?.get(1) }

    /** the viewer's own review, started on another device or the web and not submitted. Only the viewer gets to see it */
    fun startedElsewhere(reviews: List<ReviewInfo>): ReviewInfo? = reviews.firstOrNull { it.state == ReviewState.PENDING && it.nodeId.isNotEmpty() }

    fun canDeleteBranch(pull: PullInfo, repo: RepoInfo?, access: PullAccess?): Boolean =
        pull.headRepo != null && access?.headGone != true && (access?.canDeleteHead ?: (!pull.fromFork && repo?.canPush == true && pull.headRef != repo.defaultBranch))

    /** only commit's headline, else the branch name */
    fun defaultTitle(head: String, commits: List<CommitInfo>): String {
        if (commits.size == 1) return commits.first().headline
        val branch = head.substringAfter(':').substringAfterLast('/')
        return branch.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
