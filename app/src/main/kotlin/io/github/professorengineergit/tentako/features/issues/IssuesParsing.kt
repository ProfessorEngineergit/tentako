package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.ItemState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Pure, so it's tested against real-shaped fixtures. */
object IssuesParsing {
    private val json = GitHubApi.decoder

    private fun millis(iso: String?): Long? = iso?.let { runCatching { GitHubApi.time(it) }.getOrNull() }

    private fun state(state: String?, reason: String? = null, merged: Boolean = false, isPull: Boolean = false): ItemState =
        when (state?.uppercase()) {
            "OPEN" -> ItemState.OPEN
            "MERGED" -> ItemState.MERGED
            "CLOSED" -> when {
                isPull && merged -> ItemState.MERGED
                reason?.lowercase() in setOf("not_planned", "duplicate") -> ItemState.NOT_PLANNED
                else -> ItemState.CLOSED
            }
            else -> ItemState.UNKNOWN
        }

    // Thread details (GraphQL)

    private const val COMMENT_FIELDS = "pageInfo { hasPreviousPage startCursor } nodes { id databaseId isMinimized minimizedReason viewerCanMinimize " +
        "reactionGroups { content viewerHasReacted reactors { totalCount } } }"

    const val META_FIELDS = "assignees(first: 20) { nodes { login avatarUrl } } " +
        "labels(first: 50) { nodes { name color description } } " +
        "milestone { number title dueOn state } " +
        "participants(first: 30) { totalCount nodes { login avatarUrl } } " +
        "reactionGroups { content viewerHasReacted reactors { totalCount } } " +
        "comments(last: 100) { $COMMENT_FIELDS }"

    const val META_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
        "id viewerPermission issueOrPullRequest(number: \$number) { __typename " +
        "... on Issue { id locked activeLockReason viewerSubscription isPinned $META_FIELDS " +
        "closedByPullRequestsReferences(first: 10, includeClosedPrs: true) { nodes { number title state merged repository { nameWithOwner } } } } " +
        "... on PullRequest { id locked activeLockReason viewerSubscription $META_FIELDS " +
        "closingIssuesReferences(first: 10) { nodes { number title state stateReason repository { nameWithOwner } } } } } } }"

    /** what [META_QUERY] has no room for in long threads */
    const val OLDER_COMMENTS_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!, \$before: String!) { repository(owner: \$owner, name: \$name) { " +
        "issueOrPullRequest(number: \$number) { __typename " +
        "... on Issue { comments(last: 100, before: \$before) { $COMMENT_FIELDS } } " +
        "... on PullRequest { comments(last: 100, before: \$before) { $COMMENT_FIELDS } } } } }"

    /** separate: needs newer GitHub or extra token scopes, may fail on its own */
    const val TYPES_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
        "issueTypes(first: 25) { nodes { name color description } } " +
        "issueOrPullRequest(number: \$number) { ... on Issue { issueType { name color description } } } } }"

    const val PROJECTS_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
        "issueOrPullRequest(number: \$number) { " +
        "... on Issue { projectItems(first: 10) { nodes { project { title url } fieldValueByName(name: \"Status\") { ... on ProjectV2ItemFieldSingleSelectValue { name } } } } } " +
        "... on PullRequest { projectItems(first: 10) { nodes { project { title url } fieldValueByName(name: \"Status\") { ... on ProjectV2ItemFieldSingleSelectValue { name } } } } } } } }"

    /** separate, not every GitHub server has it */
    const val STATUS_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
        "planningStatuses(first: 30) { nodes { id name category { key state } } } " +
        "issueOrPullRequest(number: \$number) { ... on Issue { status { id name category { key state } } } } } }"

    fun parseStatus(body: String): Pair<IssueStatus?, List<IssueStatus>> {
        val repo = json.decodeFromString<GqlResponse>(body).data?.repository
        fun GqlStatus.read() = IssueStatus(id, name, open = category?.state != "CLOSED", plain = name.equals("Backlog", ignoreCase = true))
        return repo?.issueOrPullRequest?.status?.read() to repo?.planningStatuses?.nodes.orEmpty().map { it.read() }
    }

    fun parseMeta(body: String, repository: String): ThreadMeta {
        val repo = json.decodeFromString<GqlResponse>(body).data?.repository ?: error("No repository in answer")
        val item = repo.issueOrPullRequest ?: error("No issue in answer")
        val isPull = item.typename == "PullRequest"
        val linked = (item.closedByPullRequestsReferences ?: item.closingIssuesReferences)?.nodes.orEmpty().map {
            LinkedItem(
                repository = it.repository?.nameWithOwner ?: repository,
                number = it.number,
                title = it.title,
                state = state(it.state, it.stateReason, it.merged, isPull = !isPull),
                isPullRequest = !isPull,
            )
        }
        return ThreadMeta(
            nodeId = item.id,
            repositoryId = repo.id,
            isPullRequest = isPull,
            permission = Permission.of(repo.viewerPermission),
            assignees = item.assignees?.nodes.orEmpty().map { Person(it.login, it.avatarUrl.orEmpty()) },
            labels = item.labels?.nodes.orEmpty().map { LabelInfo(it.name, it.color, it.description.orEmpty()) },
            milestone = item.milestone?.let { MilestoneInfo(it.number, it.title, millis(it.dueOn), it.state != "CLOSED") },
            linked = linked,
            participants = item.participants?.nodes.orEmpty().map { Person(it.login, it.avatarUrl.orEmpty()) },
            participantCount = item.participants?.totalCount ?: 0,
            subscription = Subscription.entries.firstOrNull { it.name == item.viewerSubscription } ?: Subscription.UNSUBSCRIBED,
            locked = item.locked,
            lockReason = item.activeLockReason?.lowercase()?.replace('_', ' '),
            pinned = item.isPinned,
            reactions = reactions(item.reactionGroups),
            comments = extras(item),
        )
    }

    private fun extras(item: GqlItem) = item.comments?.nodes.orEmpty().filter { it.databaseId != null }.associate {
        it.databaseId!! to CommentExtra(it.id, reactions(it.reactionGroups), it.isMinimized, it.minimizedReason, it.viewerCanMinimize)
    }

    fun parseComments(body: String): Map<Long, CommentExtra> =
        json.decodeFromString<GqlResponse>(body).data?.repository?.issueOrPullRequest?.let(::extras).orEmpty()

    /** where the comments before the ones in [body] start, null = there are none */
    fun olderComments(body: String): String? =
        json.decodeFromString<GqlResponse>(body).data?.repository?.issueOrPullRequest?.comments?.pageInfo?.takeIf { it.hasPreviousPage }?.startCursor

    private fun reactions(groups: List<GqlReactionGroup>?): Reactions {
        val counts = mutableMapOf<Reaction, Int>()
        val mine = mutableSetOf<Reaction>()
        groups.orEmpty().forEach { group ->
            val reaction = Reaction.entries.firstOrNull { it.name == group.content } ?: return@forEach
            val count = group.reactors?.totalCount ?: 0
            if (count > 0) counts[reaction] = count
            if (group.viewerHasReacted) mine += reaction
        }
        return Reactions(counts, mine)
    }

    fun parseTypes(body: String): Pair<List<IssueTypeInfo>, IssueTypeInfo?> {
        val repo = json.decodeFromString<GqlResponse>(body).data?.repository
        val types = repo?.issueTypes?.nodes.orEmpty().map { IssueTypeInfo(it.name, it.color.orEmpty(), it.description.orEmpty()) }
        val own = repo?.issueOrPullRequest?.issueType?.let { IssueTypeInfo(it.name, it.color.orEmpty(), it.description.orEmpty()) }
        return types to own
    }

    private const val RELATED = "id number title state stateReason repository { nameWithOwner }"

    /** separate, older GitHub servers don't have these */
    const val RELATIONS_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
        "issue(number: \$number) { parent { $RELATED } subIssuesSummary { total completed } " +
        "subIssues(first: 50) { nodes { $RELATED } } blockedBy(first: 20) { nodes { $RELATED } } blocking(first: 20) { nodes { $RELATED } } } } }"

    /** node id, title, state: for relating it to another issue */
    const val FIND_ISSUE_QUERY = "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
        "issue(number: \$number) { $RELATED } } }"

    fun parseRelations(body: String): Relations {
        val issue = json.decodeFromString<RelResponse>(body).data?.repository?.issue ?: return Relations()
        return Relations(
            parent = issue.parent?.let(::related),
            subIssues = issue.subIssues?.nodes.orEmpty().map(::related),
            subTotal = issue.subIssuesSummary?.total ?: 0,
            subCompleted = issue.subIssuesSummary?.completed ?: 0,
            blockedBy = issue.blockedBy?.nodes.orEmpty().map(::related),
            blocking = issue.blocking?.nodes.orEmpty().map(::related),
        )
    }

    fun parseFoundIssue(body: String): RelatedIssue? =
        json.decodeFromString<FoundResponse>(body).data?.repository?.issue?.let(::related)

    private fun related(r: RelIssue) = RelatedIssue(r.id, r.repository?.nameWithOwner.orEmpty(), r.number, r.title, state(r.state, r.stateReason, false, isPull = false))

    @Serializable private data class RelIssue(
        val id: String = "", val number: Int = 0, val title: String = "", val state: String? = null, val stateReason: String? = null,
        val repository: GqlRepoName? = null,
    )
    @Serializable private data class RelSummary(val total: Int = 0, val completed: Int = 0)
    @Serializable private data class RelNodes(val nodes: List<RelIssue> = emptyList())
    @Serializable private data class RelThread(
        val parent: RelIssue? = null, val subIssuesSummary: RelSummary? = null, val subIssues: RelNodes? = null,
        val blockedBy: RelNodes? = null, val blocking: RelNodes? = null,
    )
    @Serializable private data class RelRepo(val issue: RelThread? = null)
    @Serializable private data class RelData(val repository: RelRepo? = null)
    @Serializable private data class RelResponse(val data: RelData? = null)
    @Serializable private data class FoundRepo(val issue: RelIssue? = null)
    @Serializable private data class FoundData(val repository: FoundRepo? = null)
    @Serializable private data class FoundResponse(val data: FoundData? = null)

    fun parseProjects(body: String): List<ProjectStatus> =
        json.decodeFromString<GqlResponse>(body).data?.repository?.issueOrPullRequest?.projectItems?.nodes.orEmpty().mapNotNull { node ->
            node.project?.let { ProjectStatus(it.title, node.fieldValueByName?.name, it.url) }
        }

    // REST lists

    fun parseLabels(body: String): List<LabelInfo> =
        json.decodeFromString<List<LabelDto>>(body).map { LabelInfo(it.name, it.color, it.description.orEmpty()) }

    fun parseUsers(body: String): List<Person> = json.decodeFromString<List<UserDto>>(body).map { Person(it.login, it.avatarUrl.orEmpty()) }

    fun parseMilestones(body: String): List<MilestoneInfo> =
        json.decodeFromString<List<MilestoneDto>>(body).map { it.info() }

    fun parseMilestone(body: String): MilestoneInfo = json.decodeFromString<MilestoneDto>(body).info()

    private fun MilestoneDto.info() = MilestoneInfo(number, title, millis(dueOn), state == "open", description.orEmpty(), openIssues, closedIssues)

    /** from `GET /repos/{o}/{r}` */
    fun parseRepositoryId(body: String): String? = json.decodeFromString<RepoDto>(body).nodeId.ifEmpty { null }

    fun parsePermission(body: String): Permission {
        val p = json.decodeFromString<RepoDto>(body).permissions ?: return Permission.NONE
        return when {
            p.admin -> Permission.ADMIN
            p.maintain -> Permission.MAINTAIN
            p.push -> Permission.WRITE
            p.triage -> Permission.TRIAGE
            p.pull -> Permission.READ
            else -> Permission.NONE
        }
    }

    fun parseFullName(body: String): String = json.decodeFromString<RepoDto>(body).fullName

    fun parseRepos(body: String): List<RepoChoice> =
        json.decodeFromString<List<RepoDto>>(body).filter { it.hasIssues && !it.archived && it.permissions?.push != false }.map { RepoChoice(it.fullName, it.nodeId, it.private) }

    data class RawIssue(val title: String, val body: String, val nodeId: String, val author: String)

    fun parseIssue(body: String): RawIssue = json.decodeFromString<IssueDto>(body).let {
        RawIssue(it.title, it.body.orEmpty(), it.nodeId, it.user?.login ?: "ghost")
    }

    data class RawComment(val id: Long, val author: String, val body: String, val createdAt: Long, val url: String, val nodeId: String)

    fun parseComment(body: String): RawComment = json.decodeFromString<CommentDto>(body).let {
        RawComment(it.id, it.user?.login ?: "ghost", it.body.orEmpty(), millis(it.createdAt) ?: 0, it.htmlUrl, it.nodeId)
    }

    /** viewer's issues, newest first. Used to find the one we just created */
    fun parseIssueNumbers(body: String): List<Pair<Int, String>> =
        json.decodeFromString<List<IssueDto>>(body).filter { it.pullRequest == null }.map { it.number to it.title }

    /** number of the issue GitHub just made */
    /** [body] from REST or from GraphQL */
    fun parseCreated(body: String): Int? = (json.decodeFromString<CreatedDto>(body).data?.createIssue?.issue ?: json.decodeFromString<IssueDto>(body)).number.takeIf { it > 0 }

    @Serializable private data class CreatedIssue(val issue: IssueDto? = null)
    @Serializable private data class CreatedData(val createIssue: CreatedIssue? = null)
    @Serializable private data class CreatedDto(val data: CreatedData? = null)

    fun parseSearch(body: String): SearchPage {
        val dto = json.decodeFromString<SearchDto>(body)
        return SearchPage(dto.totalCount, dto.items.map { it.row() })
    }

    fun parseRow(body: String): IssueRow = json.decodeFromString<IssueDto>(body).row()

    private fun IssueDto.row() = IssueRow(
        repository = repositoryUrl?.substringAfter("/repos/").orEmpty(),
        number = number,
        title = title,
        state = if (draft && state == "open") ItemState.DRAFT else state(state, stateReason, pullRequest?.mergedAt != null, pullRequest != null),
        author = user?.login ?: "ghost",
        labels = labels.map { LabelInfo(it.name, it.color, it.description.orEmpty()) },
        assignees = assignees.map { Person(it.login, it.avatarUrl.orEmpty()) },
        milestone = milestone?.title,
        comments = comments,
        createdAt = millis(createdAt) ?: 0,
        updatedAt = millis(updatedAt) ?: 0,
        body = body.orEmpty(),
        isPullRequest = pullRequest != null,
        locked = locked,
    )

    /** `.github/ISSUE_TEMPLATE` via the contents API */
    fun parseDirectory(body: String): List<String> =
        json.decodeFromString<List<ContentDto>>(body).filter { it.type == "file" }.map { it.name }.sorted()

    fun parsePinned(body: String): Set<Int> =
        json.decodeFromString<GqlResponse>(body).data?.repository?.pinnedIssues?.nodes.orEmpty().mapNotNull { it.issue?.number }.toSet()

    fun parseNodeId(body: String): Pair<String, String>? =
        json.decodeFromString<GqlResponse>(body).data?.repository?.issue?.let { it.id to it.title }

    // Timeline (REST)

    fun parseTimeline(body: String): List<TimelineEvent> = json.decodeFromString<List<TimelineDto>>(body).mapNotNull { e ->
        val kind = e.event ?: return@mapNotNull null
        val actor = e.actor?.login ?: e.user?.login ?: e.author?.name ?: "ghost"
        val at = millis(e.createdAt ?: e.submittedAt ?: e.committer?.date ?: e.author?.date) ?: return@mapNotNull null
        when (kind) {
            "labeled", "unlabeled" -> TimelineEvent(kind, actor, at, e.label?.name.orEmpty(), e.label?.color.orEmpty())
            "assigned", "unassigned" -> TimelineEvent(kind, actor, at, e.assignee?.login.orEmpty())
            "milestoned", "demilestoned" -> TimelineEvent(kind, actor, at, e.milestone?.title.orEmpty())
            "renamed" -> TimelineEvent(kind, actor, at, e.rename?.to.orEmpty(), e.rename?.from.orEmpty())
            "closed" -> TimelineEvent(kind, actor, at, e.stateReason.orEmpty(), e.commitId?.take(7).orEmpty())
            "reopened", "locked", "unlocked", "pinned", "unpinned", "merged", "head_ref_deleted", "head_ref_restored",
            "convert_to_draft", "ready_for_review", "transferred", "marked_as_duplicate", "unmarked_as_duplicate",
            "connected", "disconnected", "mentioned", "subscribed", "unsubscribed", "base_ref_force_pushed",
            "head_ref_force_pushed", "comment_deleted",
            -> TimelineEvent(kind, actor, at, e.lockReason.orEmpty(), e.commitId?.take(7).orEmpty())
            "referenced" -> TimelineEvent(kind, actor, at, e.commitId?.take(7).orEmpty(), url = e.commitUrl?.replace("api.github.com/repos", "github.com")?.replace("/commits/", "/commit/"))
            "cross-referenced" -> {
                val issue = e.source?.issue ?: return@mapNotNull null
                val repo = issue.repository?.fullName ?: issue.repositoryUrl?.substringAfter("/repos/").orEmpty()
                TimelineEvent(kind, actor, at, "$repo#${issue.number}", issue.title, issue.htmlUrl)
            }
            "review_requested", "review_request_removed" ->
                TimelineEvent(kind, actor, at, e.requestedReviewer?.login ?: e.requestedTeam?.name.orEmpty())
            "reviewed" -> TimelineEvent(kind, actor, at, e.state?.lowercase().orEmpty(), e.body.orEmpty(), e.htmlUrl)
            "commented" -> TimelineEvent(kind, actor, at, "", e.body.orEmpty(), e.htmlUrl)
            "committed" -> TimelineEvent(kind, actor, at, e.sha?.take(7).orEmpty(), e.message?.lineSequence()?.firstOrNull().orEmpty(), e.htmlUrl)
            "issue_type_added", "issue_type_changed", "issue_type_removed" ->
                TimelineEvent(kind, actor, at, e.issueType?.name.orEmpty(), e.prevIssueType?.name.orEmpty())
            else -> TimelineEvent(kind, actor, at)
        }
    }

    // GraphQL answers

    @Serializable private data class GqlResponse(val data: GqlData? = null)
    @Serializable private data class GqlData(val repository: GqlRepository? = null)
    @Serializable private data class GqlPinned(val issue: GqlPinnedIssue? = null)
    @Serializable private data class GqlPinnedIssue(val number: Int = 0)
    @Serializable private data class GqlRepository(
        val pinnedIssues: GqlNodes<GqlPinned>? = null,
        val id: String = "",
        val viewerPermission: String? = null,
        val issueOrPullRequest: GqlItem? = null,
        val issueTypes: GqlNodes<GqlType>? = null,
        val issue: GqlIssueRef? = null,
        val planningStatuses: GqlNodes<GqlStatus>? = null,
    )
    @Serializable private data class GqlStatusCategory(val key: String = "", val state: String? = null)
    @Serializable private data class GqlStatus(val id: String, val name: String, val category: GqlStatusCategory? = null)
    @Serializable private data class GqlIssueRef(val id: String, val title: String = "")
    @Serializable private data class GqlNodes<T>(val nodes: List<T> = emptyList(), val totalCount: Int = 0, val pageInfo: GqlPageInfo? = null)
    @Serializable private data class GqlPageInfo(val hasPreviousPage: Boolean = false, val startCursor: String? = null)
    @Serializable private data class GqlUser(val login: String, val avatarUrl: String? = null)
    @Serializable private data class GqlLabel(val name: String, val color: String = "888888", val description: String? = null)
    @Serializable private data class GqlMilestone(val number: Int, val title: String, val dueOn: String? = null, val state: String? = null)
    @Serializable private data class GqlCount(val totalCount: Int = 0)
    @Serializable private data class GqlReactionGroup(val content: String, val viewerHasReacted: Boolean = false, val reactors: GqlCount? = null)
    @Serializable private data class GqlComment(
        val id: String,
        val databaseId: Long? = null,
        val isMinimized: Boolean = false,
        val minimizedReason: String? = null,
        val viewerCanMinimize: Boolean = false,
        val reactionGroups: List<GqlReactionGroup>? = null,
    )
    @Serializable private data class GqlRepoName(val nameWithOwner: String)
    @Serializable private data class GqlLinked(
        val number: Int,
        val title: String,
        val state: String? = null,
        val stateReason: String? = null,
        val merged: Boolean = false,
        val repository: GqlRepoName? = null,
    )
    @Serializable private data class GqlType(val name: String, val color: String? = null, val description: String? = null)
    @Serializable private data class GqlProject(val title: String, val url: String = "")
    @Serializable private data class GqlFieldValue(val name: String? = null)
    @Serializable private data class GqlProjectItem(val project: GqlProject? = null, val fieldValueByName: GqlFieldValue? = null)
    @Serializable private data class GqlItem(
        @SerialName("__typename") val typename: String = "Issue",
        val id: String = "",
        val locked: Boolean = false,
        val activeLockReason: String? = null,
        val viewerSubscription: String? = null,
        val isPinned: Boolean = false,
        val assignees: GqlNodes<GqlUser>? = null,
        val labels: GqlNodes<GqlLabel>? = null,
        val milestone: GqlMilestone? = null,
        val participants: GqlNodes<GqlUser>? = null,
        val reactionGroups: List<GqlReactionGroup>? = null,
        val comments: GqlNodes<GqlComment>? = null,
        val closedByPullRequestsReferences: GqlNodes<GqlLinked>? = null,
        val closingIssuesReferences: GqlNodes<GqlLinked>? = null,
        val issueType: GqlType? = null,
        val projectItems: GqlNodes<GqlProjectItem>? = null,
        val status: GqlStatus? = null,
    )

    // REST answers

    @Serializable private data class UserDto(val login: String, @SerialName("avatar_url") val avatarUrl: String? = null)
    @Serializable private data class LabelDto(val name: String, val color: String = "888888", val description: String? = null)
    @Serializable private data class MilestoneDto(
        val number: Int, val title: String, val state: String = "open", @SerialName("due_on") val dueOn: String? = null,
        val description: String? = null, @SerialName("open_issues") val openIssues: Int = 0, @SerialName("closed_issues") val closedIssues: Int = 0,
    )
    @Serializable private data class PermissionsDto(
        val admin: Boolean = false, val maintain: Boolean = false, val push: Boolean = false, val triage: Boolean = false, val pull: Boolean = false,
    )
    @Serializable private data class RepoDto(
        @SerialName("full_name") val fullName: String = "",
        @SerialName("node_id") val nodeId: String = "",
        val private: Boolean = false,
        @SerialName("has_issues") val hasIssues: Boolean = true,
        val permissions: PermissionsDto? = null,
        val archived: Boolean = false,
    )
    @Serializable private data class PullRef(@SerialName("merged_at") val mergedAt: String? = null)
    @Serializable private data class IssueDto(
        val number: Int = 0,
        val title: String = "",
        val state: String? = null,
        @SerialName("state_reason") val stateReason: String? = null,
        val body: String? = null,
        val user: UserDto? = null,
        val labels: List<LabelDto> = emptyList(),
        val assignees: List<UserDto> = emptyList(),
        val milestone: MilestoneDto? = null,
        val comments: Int = 0,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("repository_url") val repositoryUrl: String? = null,
        @SerialName("pull_request") val pullRequest: PullRef? = null,
        @SerialName("node_id") val nodeId: String = "",
        val draft: Boolean = false,
        val locked: Boolean = false,
    )
    @Serializable private data class SearchDto(@SerialName("total_count") val totalCount: Int = 0, val items: List<IssueDto> = emptyList())
    @Serializable private data class CommentDto(
        val id: Long,
        val body: String? = null,
        val user: UserDto? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("html_url") val htmlUrl: String = "",
        @SerialName("node_id") val nodeId: String = "",
    )
    @Serializable private data class ContentDto(val name: String, val type: String = "file")

    @Serializable private data class GitAuthor(val name: String? = null, val date: String? = null)
    @Serializable private data class Rename(val from: String? = null, val to: String? = null)
    @Serializable private data class TeamDto(val name: String? = null)
    @Serializable private data class TypeRef(val name: String? = null)
    @Serializable private data class SourceRepo(@SerialName("full_name") val fullName: String? = null)
    @Serializable private data class SourceIssue(
        val number: Int = 0,
        val title: String = "",
        @SerialName("html_url") val htmlUrl: String? = null,
        val repository: SourceRepo? = null,
        @SerialName("repository_url") val repositoryUrl: String? = null,
    )
    @Serializable private data class Source(val issue: SourceIssue? = null)
    @Serializable private data class TimelineDto(
        val event: String? = null,
        val actor: UserDto? = null,
        val user: UserDto? = null,
        val author: GitAuthor? = null,
        val committer: GitAuthor? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("submitted_at") val submittedAt: String? = null,
        val label: LabelDto? = null,
        val assignee: UserDto? = null,
        val milestone: MilestoneTitle? = null,
        val rename: Rename? = null,
        @SerialName("state_reason") val stateReason: String? = null,
        @SerialName("commit_id") val commitId: String? = null,
        @SerialName("commit_url") val commitUrl: String? = null,
        val source: Source? = null,
        @SerialName("requested_reviewer") val requestedReviewer: UserDto? = null,
        @SerialName("requested_team") val requestedTeam: TeamDto? = null,
        @SerialName("lock_reason") val lockReason: String? = null,
        val state: String? = null,
        val body: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
        val sha: String? = null,
        val message: String? = null,
        @SerialName("issue_type") val issueType: TypeRef? = null,
        @SerialName("prev_issue_type") val prevIssueType: TypeRef? = null,
    )
    @Serializable private data class MilestoneTitle(val title: String? = null)
}
