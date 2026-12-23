package io.github.professorengineergit.tentako.features.more

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** to a repository, or to an organization ([id] null) */
data class Invitation(val id: Long?, val name: String, val inviter: String?, val avatar: String?, val permission: String?, val at: Long?, val expired: Boolean = false) {
    val key get() = if (id != null) "repo:$id" else "org:$name"
}

/** what happened to a ref. [before]/[after] are commits, all zeros where there was none */
data class RepoEvent(val id: Long, val type: Type, val ref: String, val before: String, val after: String, val actor: String?, val avatar: String?, val at: Long) {
    enum class Type { PUSH, FORCE_PUSH, BRANCH_CREATED, BRANCH_DELETED, PR_MERGED, QUEUE_MERGED, OTHER }

    val branch get() = ref.removePrefix("refs/heads/").removePrefix("refs/tags/")
}

data class Deployment(
    val id: String, val environment: String, val state: State, val sha: String, val ref: String?, val title: String?,
    val creator: String?, val at: Long, val siteUrl: String?, val logUrl: String?,
) {
    enum class State { ACTIVE, WAITING, RUNNING, FAILED, INACTIVE, UNKNOWN }
}

data class Team(val org: String, val slug: String, val name: String, val description: String?, val secret: Boolean, val parent: String?)
data class TeamMember(val login: String, val avatar: String?)
data class TeamDetail(val team: Team, val members: List<TeamMember>, val repositories: List<String>)

data class ServiceStatus(val worst: Level, val parts: List<Part>, val incidents: List<Incident>) {
    enum class Level { OK, DEGRADED, PARTIAL, MAJOR, MAINTENANCE }
    data class Part(val name: String, val level: Level)
    data class Incident(val name: String, val impact: Level, val url: String, val update: String?, val at: Long)
}

/** answers of the endpoints, pure */
object MoreParse {
    private val json = GitHubApi.decoder

    fun repoInvitations(body: String): List<Invitation> = json.decodeFromString<List<RepoInvitationDto>>(body).map {
        Invitation(it.id, it.repository.fullName, it.inviter?.login, it.repository.owner?.avatarUrl, it.permissions, GitHubApi.time(it.createdAt), it.expired)
    }

    fun orgInvitations(body: String): List<Invitation> = json.decodeFromString<List<MembershipDto>>(body)
        .filter { it.state == "pending" }
        .map { Invitation(null, it.organization.login, null, it.organization.avatarUrl, it.role, null) }

    fun activity(body: String): List<RepoEvent> = json.decodeFromString<List<ActivityDto>>(body).map {
        RepoEvent(it.id, eventType(it.type), it.ref, it.before, it.after, it.actor?.login, it.actor?.avatarUrl, GitHubApi.time(it.timestamp))
    }

    private fun eventType(name: String) = when (name) {
        "push" -> RepoEvent.Type.PUSH
        "force_push" -> RepoEvent.Type.FORCE_PUSH
        "branch_creation" -> RepoEvent.Type.BRANCH_CREATED
        "branch_deletion" -> RepoEvent.Type.BRANCH_DELETED
        "pr_merge" -> RepoEvent.Type.PR_MERGED
        "merge_queue_merge" -> RepoEvent.Type.QUEUE_MERGED
        else -> RepoEvent.Type.OTHER
    }

    /** deleted branches that still don't exist again, newest deletion each */
    fun restorable(events: List<RepoEvent>): Set<Long> {
        val done = HashSet<String>()
        return events.sortedByDescending { it.at }.mapNotNullTo(HashSet()) { e ->
            // the newest event of a branch decides whether it is gone
            if (done.add(e.ref) && e.type == RepoEvent.Type.BRANCH_DELETED && e.ref.startsWith("refs/heads/")) e.id else null
        }
    }

    fun deployments(body: String): List<Deployment> {
        val nodes = json.decodeFromString<DeploymentsDto>(body).data?.repository?.deployments?.nodes ?: throw GitHubException(404, "Not Found")
        return nodes.filterNotNull().map {
            Deployment(
                it.id, it.environment ?: "", deployState(it.state), it.commitOid, it.ref?.name, it.commit?.messageHeadline,
                it.creator?.login, GitHubApi.time(it.createdAt),
                it.latestStatus?.environmentUrl?.takeIf(::isWeb), it.latestStatus?.logUrl?.takeIf(::isWeb),
            )
        }
    }

    private fun isWeb(url: String) = url.startsWith("https://")

    private fun deployState(name: String?) = when (name) {
        "ACTIVE", "SUCCESS" -> Deployment.State.ACTIVE
        "WAITING", "QUEUED", "PENDING" -> Deployment.State.WAITING
        "IN_PROGRESS" -> Deployment.State.RUNNING
        "ERROR", "FAILURE" -> Deployment.State.FAILED
        "INACTIVE", "ABANDONED", "DESTROYED" -> Deployment.State.INACTIVE
        else -> Deployment.State.UNKNOWN
    }

    fun teams(org: String, body: String): List<Team> = json.decodeFromString<List<TeamDto>>(body).map { it.team(org) }

    fun team(org: String, body: String): Team = json.decodeFromString<TeamDto>(body).team(org)

    private fun TeamDto.team(org: String) = Team(org, slug, name, description?.takeIf { it.isNotBlank() }, privacy == "secret", parent?.name)

    fun people(body: String): List<TeamMember> = json.decodeFromString<List<UserDto>>(body).map { TeamMember(it.login, it.avatarUrl) }

    fun repositories(body: String): List<String> = json.decodeFromString<List<RepoDto>>(body).map { it.fullName }

    fun status(body: String): ServiceStatus {
        val dto = json.decodeFromString<StatusDto>(body)
        val parts = dto.components.filter { !it.group && !it.name.startsWith("Visit ") }.map { ServiceStatus.Part(it.name, level(it.status)) }
        val incidents = dto.incidents.map {
            ServiceStatus.Incident(it.name, impact(it.impact), it.shortlink?.takeIf(::isWeb) ?: STATUS_PAGE, it.updates.firstOrNull()?.body, GitHubApi.time(it.createdAt))
        }
        return ServiceStatus((parts.map { it.level } + incidents.map { it.impact }).maxByOrNull { SEVERITY.indexOf(it) } ?: ServiceStatus.Level.OK, parts, incidents)
    }

    private val SEVERITY = listOf(ServiceStatus.Level.OK, ServiceStatus.Level.MAINTENANCE, ServiceStatus.Level.DEGRADED, ServiceStatus.Level.PARTIAL, ServiceStatus.Level.MAJOR)

    private fun level(name: String) = when (name) {
        "operational" -> ServiceStatus.Level.OK
        "under_maintenance" -> ServiceStatus.Level.MAINTENANCE
        "partial_outage" -> ServiceStatus.Level.PARTIAL
        "major_outage" -> ServiceStatus.Level.MAJOR
        else -> ServiceStatus.Level.DEGRADED
    }

    private fun impact(name: String) = when (name) {
        "none" -> ServiceStatus.Level.OK
        "maintenance" -> ServiceStatus.Level.MAINTENANCE
        "major" -> ServiceStatus.Level.PARTIAL
        "critical" -> ServiceStatus.Level.MAJOR
        else -> ServiceStatus.Level.DEGRADED
    }

    const val STATUS_PAGE = "https://www.githubstatus.com"

    @Serializable private data class UserDto(val login: String, @SerialName("avatar_url") val avatarUrl: String? = null)
    @Serializable private data class RepoDto(@SerialName("full_name") val fullName: String, val owner: UserDto? = null)

    @Serializable private data class RepoInvitationDto(
        val id: Long, val repository: RepoDto, val inviter: UserDto? = null, val permissions: String? = null,
        @SerialName("created_at") val createdAt: String, val expired: Boolean = false,
    )

    @Serializable private data class MembershipDto(val state: String, val role: String? = null, val organization: UserDto)

    @Serializable private data class ActivityDto(
        val id: Long, val before: String, val after: String, val ref: String, val timestamp: String,
        @SerialName("activity_type") val type: String, val actor: UserDto? = null,
    )

    @Serializable private data class TeamDto(
        val slug: String, val name: String, val description: String? = null, val privacy: String? = null, val parent: ParentDto? = null,
    )
    @Serializable private data class ParentDto(val name: String)

    @Serializable private data class DeploymentsDto(val data: DataDto? = null)
    @Serializable private data class DataDto(val repository: DeployRepoDto? = null)
    @Serializable private data class DeployRepoDto(val deployments: NodesDto)
    @Serializable private data class NodesDto(val nodes: List<DeploymentDto?>)
    @Serializable private data class DeploymentDto(
        val id: String, val environment: String? = null, val state: String? = null, val createdAt: String, val commitOid: String,
        val ref: ParentDto? = null, val commit: CommitDto? = null, val creator: UserDto? = null, val latestStatus: LatestDto? = null,
    )
    @Serializable private data class CommitDto(val messageHeadline: String)
    @Serializable private data class LatestDto(val environmentUrl: String? = null, val logUrl: String? = null)

    @Serializable private data class StatusDto(val components: List<ComponentDto> = emptyList(), val incidents: List<IncidentDto> = emptyList())
    @Serializable private data class ComponentDto(val name: String, val status: String, val group: Boolean = false)
    @Serializable private data class IncidentDto(
        val name: String, val impact: String = "minor", val shortlink: String? = null, @SerialName("created_at") val createdAt: String,
        @SerialName("incident_updates") val updates: List<UpdateDto> = emptyList(),
    )
    @Serializable private data class UpdateDto(val body: String)
}

object MoreSource {
    private val api get() = AppGraph.api
    private val demo get() = AppGraph.session.demo
    private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)

    suspend fun invitations(refresh: Boolean): Loaded<List<Invitation>> {
        if (demo) return now(MoreDemo.invitations())
        return coroutineScope {
            val repos = async { api.readAll("/user/repository_invitations?per_page=100", refresh, parse = MoreParse::repoInvitations) }
            // needs a scope of its own, repositories are worth showing without it
            val orgs = async { orNull { api.readAll("/user/memberships/orgs?state=pending&per_page=100", refresh, parse = MoreParse::orgInvitations) } }
            val r = repos.await()
            Loaded(orgs.await()?.value.orEmpty() + r.value, r.fetchedAt, r.stale)
        }
    }

    suspend fun activity(repo: String, refresh: Boolean): Loaded<List<RepoEvent>> =
        if (demo) now(MoreDemo.activity()) else api.read("/repos/$repo/activity?per_page=100", refresh, parse = MoreParse::activity)

    suspend fun deployments(repo: String): Loaded<List<Deployment>> {
        if (demo) return now(MoreDemo.deployments())
        val (owner, name) = repo.split('/')
        val loaded = api.query(DEPLOYMENTS, buildJsonObject { put("owner", owner); put("name", name) }, "deployments:$repo", partial = true)
        return Loaded(withContext(Dispatchers.Default) { MoreParse.deployments(loaded.value) }, loaded.fetchedAt, loaded.stale)
    }

    suspend fun teams(org: String, refresh: Boolean): Loaded<List<Team>> =
        if (demo) now(MoreDemo.teams(org)) else api.readAll("/orgs/$org/teams?per_page=100", refresh) { MoreParse.teams(org, it) }

    suspend fun team(org: String, slug: String, refresh: Boolean): Loaded<TeamDetail> {
        if (demo) return now(MoreDemo.team(org, slug))
        return coroutineScope {
            val base = "/orgs/$org/teams/$slug"
            val people = async { api.readAll("$base/members?per_page=100", refresh, parse = MoreParse::people) }
            val repos = async { api.readAll("$base/repos?per_page=100", refresh, parse = MoreParse::repositories) }
            val team = api.read(base, refresh) { MoreParse.team(org, it) }
            Loaded(TeamDetail(team.value, people.await().value, repos.await().value), team.fetchedAt, team.stale)
        }
    }

    suspend fun blocked(refresh: Boolean): Loaded<List<TeamMember>> =
        if (demo) now(emptyList()) else api.readAll("/user/blocks?per_page=100", refresh, parse = MoreParse::people)

    /** githubstatus.com, without the token and only when asked for */
    suspend fun status(): Loaded<ServiceStatus> = withContext(Dispatchers.IO) {
        val client = okhttp3.OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
        val request = okhttp3.Request.Builder().url("${MoreParse.STATUS_PAGE}/api/v2/summary.json").header("User-Agent", "Tentako").build()
        client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw GitHubException(r.code, "HTTP ${r.code}")
            now(MoreParse.status(r.body.string()))
        }
    }

    private suspend fun <T> orNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: GitHubException) {
        if (e.code == 403 || e.code == 404) null else throw e
    }

    private const val DEPLOYMENTS = "query(\$owner: String!, \$name: String!) { repository(owner: \$owner, name: \$name) { " +
        "deployments(last: 60, orderBy: {field: CREATED_AT, direction: ASC}) { nodes { id environment state createdAt commitOid ref { name } " +
        "commit { messageHeadline } creator { login } latestStatus { environmentUrl logUrl } } } } }"
}

/** everything through the outbox, so it works offline and with undo */
object MoreActions {
    const val PREFIX = "more:"
    private val outbox get() = AppGraph.outbox
    private val undo get() = AppGraph.settings.value.undoSeconds * 1000L

    fun tag(invitation: Invitation) = PREFIX + "invite:" + invitation.key
    fun restoreTag(repo: String, branch: String) = PREFIX + "restore:$repo:$branch"
    fun blockTag(login: String) = PREFIX + "block:$login"

    fun answer(invitation: Invitation, accept: Boolean): Outbox.Pending? {
        if (AppGraph.session.demo) return null
        val tag = tag(invitation)
        return when {
            invitation.id != null -> request(if (accept) "PATCH" else "DELETE", "/user/repository_invitations/${invitation.id}", null, tag)
            accept -> request("PATCH", "/user/memberships/orgs/${invitation.name}", """{"state":"active"}""", tag)
            else -> AppGraph.login?.let { request("DELETE", "/orgs/${invitation.name}/memberships/$it", null, tag) }
        }
    }

    /** a deleted branch comes back at the commit it was on */
    fun restore(repo: String, event: RepoEvent): Outbox.Pending? {
        if (AppGraph.session.demo) return null
        val body = buildJsonObject { put("ref", event.ref); put("sha", event.before) }.toString()
        return outbox.add(Outbox.Kind.REQUEST, undo, method = "POST", path = "/repos/$repo/git/refs", body = body, idempotent = false, tag = restoreTag(repo, event.branch))
    }

    fun block(login: String, on: Boolean): Outbox.Pending? {
        if (AppGraph.session.demo || !GitHubLinks.isLogin(login)) return null
        return request(if (on) "PUT" else "DELETE", "/user/blocks/$login", null, blockTag(login))
    }

    private fun request(method: String, path: String, body: String?, tag: String) =
        outbox.add(Outbox.Kind.REQUEST, undo, method = method, path = path, body = body, tag = tag)
}

object MoreDemo {
    private val now get() = System.currentTimeMillis()
    private const val HOUR = 3_600_000L

    fun invitations() = listOf(
        Invitation(null, "tidepool", null, null, "member", null),
        Invitation(7, "octo/kelp", "coral", null, "write", now - 5 * HOUR),
    )

    fun activity() = listOf(
        RepoEvent(1, RepoEvent.Type.PR_MERGED, "refs/heads/main", "a".repeat(40), "b1c2d3e4f5".repeat(4), "coral", null, now - HOUR),
        RepoEvent(2, RepoEvent.Type.BRANCH_DELETED, "refs/heads/fix-waves", "c3d4e5f6a7".repeat(4), "0".repeat(40), "coral", null, now - 2 * HOUR),
        RepoEvent(3, RepoEvent.Type.FORCE_PUSH, "refs/heads/deep-water", "d".repeat(40), "e5f6a7b8c9".repeat(4), "drift", null, now - 9 * HOUR),
        RepoEvent(4, RepoEvent.Type.PUSH, "refs/heads/deep-water", "e".repeat(40), "f6a7b8c9d0".repeat(4), "drift", null, now - 30 * HOUR),
        RepoEvent(5, RepoEvent.Type.BRANCH_CREATED, "refs/heads/deep-water", "0".repeat(40), "a7b8c9d0e1".repeat(4), "drift", null, now - 50 * HOUR),
    )

    fun deployments() = listOf(
        Deployment("1", "production", Deployment.State.ACTIVE, "b1c2d3e4f5".repeat(4), "main", "Render waves faster", "coral", now - 3 * HOUR, "https://github.com", null),
        Deployment("2", "preview", Deployment.State.FAILED, "c3d4e5f6a7".repeat(4), "deep-water", "Try a deeper blue", "drift", now - 8 * HOUR, null, "https://github.com"),
        Deployment("3", "production", Deployment.State.INACTIVE, "d4e5f6a7b8".repeat(4), "main", "Release 2.0", "coral", now - 80 * HOUR, null, null),
    )

    fun teams(org: String) = listOf(
        Team(org, "divers", "Divers", "They go down and look", false, null),
        Team(org, "night-shift", "Night shift", null, true, "Divers"),
    )

    fun team(org: String, slug: String) = TeamDetail(
        teams(org).firstOrNull { it.slug == slug } ?: teams(org).first(),
        listOf("coral", "drift", "tide").map { TeamMember(it, null) }, listOf("$org/ink", "$org/kelp"),
    )
}
