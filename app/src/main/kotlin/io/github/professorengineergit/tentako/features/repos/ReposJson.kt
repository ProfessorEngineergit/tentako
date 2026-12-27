package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.WorkItem
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object ReposJson {
    private val json = GitHubApi.decoder

    internal fun time(iso: String?): Long? = iso?.let { runCatching { GitHubApi.time(it) }.getOrNull() }

    fun repo(body: String): Repo = json.decodeFromString<RepoDto>(body).let { d ->
        Repo(
            fullName = d.fullName,
            owner = d.owner?.login ?: d.fullName.substringBefore('/'),
            ownerAvatar = d.owner?.avatarUrl,
            description = d.description?.takeIf { it.isNotBlank() },
            homepage = d.homepage?.takeIf { it.isNotBlank() },
            topics = d.topics,
            license = d.license?.let { it.spdxId?.takeIf { id -> id != "NOASSERTION" } ?: it.name },
            stars = d.stars,
            forks = d.forks,
            watchers = d.subscribers ?: d.watchers,
            openIssues = d.openIssues,
            defaultBranch = d.defaultBranch ?: "main",
            language = d.language,
            isPrivate = d.private,
            isFork = d.fork,
            parent = d.parent?.fullName,
            archived = d.archived,
            hasIssues = d.hasIssues,
            hasPulls = d.hasPulls,
            hasWiki = d.hasWiki,
            hasDiscussions = d.hasDiscussions,
            canPush = d.permissions?.push == true || d.permissions?.admin == true,
            isAdmin = d.permissions?.admin == true,
            pushedAt = time(d.pushedAt),
        )
    }

    private fun summary(d: RepoDto) = RepoSummary(
        d.fullName, d.description?.takeIf { it.isNotBlank() }, d.language, d.stars, d.forks,
        time(d.pushedAt) ?: time(d.updatedAt) ?: 0, d.private, d.fork, d.archived, d.owner?.avatarUrl,
    )

    fun repos(body: String): List<RepoSummary> = json.decodeFromString<List<RepoDto>>(list(body)).map(::summary)

    // an empty repository answers with nothing at all
    private fun list(body: String) = body.ifBlank { "[]" }

    fun languages(body: String): List<Pair<String, Long>> =
        json.decodeFromString<Map<String, Long>>(body).entries.sortedByDescending { it.value }.map { it.key to it.value }

    /** array = folder, object = single file */
    /** every file below, without the folders */
    fun tree(body: String): FileTree = json.decodeFromString<TreeDto>(body).let { d -> FileTree(d.tree.filter { it.type == "blob" }.map { it.path }, d.truncated) }

    @Serializable private class TreeDto(val tree: List<Node> = emptyList(), val truncated: Boolean = false) {
        @Serializable class Node(val path: String, val type: String = "")
    }

    fun contents(body: String): Contents {
        val element = json.parseToJsonElement(body)
        if (element is JsonArray) {
            val entries = json.decodeFromJsonElement(ListSerializer(ContentDto.serializer()), element)
                .map { Entry(it.name, it.path, it.entryType(), it.size, it.sha) }
            return Contents.Folder(sortEntries(entries))
        }
        val d = json.decodeFromJsonElement(ContentDto.serializer(), element)
        if (d.type == "dir") return Contents.Folder(emptyList())
        val bytes = if (d.encoding == "base64" && d.content != null) {
            runCatching { Base64.getMimeDecoder().decode(d.content) }.getOrNull()
        } else null
        return Contents.File(FileBlob(d.name, d.path, d.size, d.sha, bytes, d.downloadUrl, d.htmlUrl, d.entryType(), d.target))
    }

    fun blob(body: String): ByteArray? {
        val o = json.parseToJsonElement(body) as? JsonObject ?: return null
        val content = (o["content"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return null
        return Base64.getMimeDecoder().decode(content)
    }

    /** folders first, like github.com */
    fun sortEntries(entries: List<Entry>): List<Entry> =
        entries.sortedWith(compareBy<Entry> { if (it.type == EntryType.DIR || it.type == EntryType.SUBMODULE) 0 else 1 }.thenBy { it.name.lowercase() })

    /** path (for relative links) and text */
    fun readme(body: String): Pair<String, String> {
        val d = json.decodeFromString<ContentDto>(body)
        val text = d.content?.let { runCatching { String(Base64.getMimeDecoder().decode(it), Charsets.UTF_8) }.getOrNull() }.orEmpty()
        return d.path to text
    }

    fun commits(body: String): List<CommitItem> = json.decodeFromString<List<CommitDto>>(body).map { d ->
        CommitItem(
            sha = d.sha,
            message = d.commit.message,
            authorName = d.commit.author?.name ?: d.author?.login ?: "?",
            authorLogin = d.author?.login,
            authorAvatar = d.author?.avatarUrl,
            date = time(d.commit.committer?.date) ?: time(d.commit.author?.date) ?: 0,
            verified = d.commit.verification?.verified == true,
        )
    }

    private fun release(d: ReleaseDto) = Release(
        tag = d.tagName,
        name = d.name,
        body = d.body.orEmpty(),
        draft = d.draft,
        prerelease = d.prerelease,
        publishedAt = time(d.publishedAt) ?: time(d.createdAt),
        author = d.author?.login,
        assets = d.assets.map { Asset(it.name, it.size, it.downloadCount, it.browserDownloadUrl, it.url) },
        webUrl = d.htmlUrl,
        id = d.id,
    )

    fun releases(body: String): List<Release> = json.decodeFromString<List<ReleaseDto>>(body).map(::release)
    fun release(body: String): Release = release(json.decodeFromString<ReleaseDto>(body))

    fun branches(body: String): List<Branch> = json.decodeFromString<List<BranchDto>>(body).map { Branch(it.name, it.commit.sha, it.protected) }
    fun tags(body: String): List<Tag> = json.decodeFromString<List<BranchDto>>(body).map { Tag(it.name, it.commit.sha) }

    /** aliased ref() results r0, r1 ... in the order of [names] */
    fun refDetails(body: String, names: List<String>): Map<String, RefDetail> {
        val repo = json.parseToJsonElement(body).jsonObject["data"].obj()?.get("repository").obj() ?: return emptyMap()
        return names.withIndex().mapNotNull { (i, name) ->
            val ref = repo["r$i"].obj() ?: return@mapNotNull null
            val target = ref["target"].obj()
            // an annotated tag stands in front of its commit
            val commit = target?.get("target").obj() ?: target
            val author = commit?.get("author").obj()
            name to RefDetail(
                date = time(commit?.get("committedDate")?.jsonPrimitive?.contentOrNull) ?: return@mapNotNull null,
                author = author?.get("user").obj()?.get("login")?.jsonPrimitive?.contentOrNull ?: author?.get("name")?.jsonPrimitive?.contentOrNull,
                pull = (ref["associatedPullRequests"].obj()?.get("nodes") as? JsonArray)?.firstOrNull().obj()?.get("number")?.jsonPrimitive?.intOrNull,
            )
        }.toMap()
    }

    /** names from refs(query:) */
    fun foundRefs(body: String): List<String> =
        (json.parseToJsonElement(body).jsonObject["data"].obj()?.get("repository").obj()?.get("refs").obj()?.get("nodes") as? JsonArray)
            .orEmpty().mapNotNull { it.obj()?.get("name")?.jsonPrimitive?.contentOrNull }

    private fun JsonElement?.obj() = this as? JsonObject

    /** `git/matching-refs`, prefixes stripped */
    fun refNames(body: String): List<String> = json.decodeFromString<List<RefDto>>(body).map {
        it.ref.removePrefix("refs/heads/").removePrefix("refs/tags/")
    }

    fun people(body: String): List<Person> = json.decodeFromString<List<UserDto>>(list(body)).map(::person)

    /** everybody named in a commit, once per commit, and where the next page starts */
    fun commitAuthors(body: String): Pair<List<Person>, String?> {
        val history = json.decodeFromString<AuthorsDto>(body).data?.repository?.branch?.target?.history ?: return emptyList<Person>() to null
        val people = history.nodes.flatMap { commit -> commit.authors.nodes.mapNotNull { it.user }.distinctBy { it.login }.map { Person(it.login, it.avatarUrl) } }
        return people to history.pageInfo.endCursor.takeIf { history.pageInfo.hasNextPage }
    }

    @Serializable private data class AuthorsDto(val data: AuthorsData? = null)
    @Serializable private data class AuthorsData(val repository: AuthorsRepo? = null)
    @Serializable private data class AuthorsRepo(@SerialName("defaultBranchRef") val branch: AuthorsBranch? = null)
    @Serializable private data class AuthorsBranch(val target: AuthorsTarget? = null)
    @Serializable private data class AuthorsTarget(val history: AuthorsHistory? = null)
    @Serializable private data class AuthorsHistory(val pageInfo: AuthorsPage = AuthorsPage(), val nodes: List<AuthorsCommit> = emptyList())
    @Serializable private data class AuthorsPage(val hasNextPage: Boolean = false, val endCursor: String? = null)
    @Serializable private data class AuthorsCommit(val authors: AuthorsList = AuthorsList())
    @Serializable private data class AuthorsList(val nodes: List<AuthorsActor> = emptyList())
    @Serializable private data class AuthorsActor(val user: AuthorsUser? = null)
    @Serializable private data class AuthorsUser(val login: String, val avatarUrl: String? = null)

    fun invitations(body: String): List<Invited> = json.decodeFromString<List<InvitationDto>>(list(body)).mapNotNull { d -> d.invitee?.let { Invited(d.id, person(it)) } }

    /** list shows the owners */
    fun forks(body: String): List<RepoSummary> = repos(body)

    fun stargazers(body: String): List<Person> = json.decodeFromString<List<StarDto>>(list(body)).mapNotNull { s -> s.user?.let { person(it).copy(since = time(s.at)) } }

    /** and where the next page starts */
    fun newestStargazers(body: String): Pair<List<Person>, String?> {
        val stars = json.decodeFromString<StarsDto>(body).data?.repository?.stargazers ?: return emptyList<Person>() to null
        return stars.edges.map { Person(it.node.login, it.node.avatarUrl, since = time(it.at)) } to stars.pageInfo.endCursor.takeIf { stars.pageInfo.hasNextPage }
    }

    @Serializable private data class StarDto(@SerialName("starred_at") val at: String? = null, val user: UserDto? = null)
    @Serializable private data class StarsDto(val data: StarsData? = null)
    @Serializable private data class StarsData(val repository: StarsRepo? = null)
    @Serializable private data class StarsRepo(val stargazers: StarsPage)
    @Serializable private data class StarsPage(val pageInfo: StarsInfo, val edges: List<StarEdge> = emptyList())
    @Serializable private data class StarsInfo(val hasNextPage: Boolean = false, val endCursor: String? = null)
    @Serializable private data class StarEdge(@SerialName("starredAt") val at: String? = null, val node: StarUser)
    @Serializable private data class StarUser(val login: String, val avatarUrl: String? = null)

    private fun person(d: UserDto) = Person(d.login, d.avatarUrl, d.type == "Organization", d.contributions)

    fun pulls(body: String): List<PullItem> = json.decodeFromString<List<PullDto>>(body).map { d ->
        val state = when {
            d.mergedAt != null -> ItemState.MERGED
            d.state == "open" && d.draft -> ItemState.DRAFT
            d.state == "open" -> ItemState.OPEN
            else -> ItemState.CLOSED
        }
        PullItem(d.number, d.title, state, d.user?.login ?: "ghost", time(d.updatedAt) ?: 0, d.draft)
    }

    fun watchState(body: String): WatchState = json.decodeFromString<SubscriptionDto>(body).let {
        when {
            it.ignored -> WatchState.IGNORING
            it.subscribed -> WatchState.ALL
            else -> WatchState.PARTICIPATING
        }
    }

    fun searchRepos(body: String): SearchPage<SearchHit> = search(body) { SearchHit.RepoHit(summary(json.decodeFromJsonElement(RepoDto.serializer(), it))) }

    /** [written]: sorted by that date, so show it too */
    fun searchCommits(body: String, written: Boolean = false): SearchPage<SearchHit> = search(body) { element ->
        val o = element.jsonObject
        val d = json.decodeFromJsonElement(CommitDto.serializer(), element)
        val repo = (o["repository"] as? JsonObject)?.get("full_name")?.jsonPrimitive?.contentOrNull ?: error("no repository")
        SearchHit.Commit(
            repo,
            CommitItem(
                sha = d.sha, message = d.commit.message, authorName = d.commit.author?.name ?: d.author?.login ?: "?",
                authorLogin = d.author?.login, authorAvatar = d.author?.avatarUrl,
                date = time(d.commit.author?.date.takeIf { written }) ?: time(d.commit.committer?.date) ?: time(d.commit.author?.date) ?: 0, verified = d.commit.verification?.verified == true,
            ),
        )
    }

    fun searchUsers(body: String): SearchPage<SearchHit> = search(body) { SearchHit.User(person(json.decodeFromJsonElement(UserDto.serializer(), it))) }

    fun searchIssues(body: String): SearchPage<SearchHit> = search(body) { element ->
        val d = json.decodeFromJsonElement(IssueDto.serializer(), element)
        val state = when {
            d.pullRequest?.mergedAt != null -> ItemState.MERGED
            d.state == "open" && d.draft -> ItemState.DRAFT
            d.state == "open" -> ItemState.OPEN
            d.stateReason in setOf("not_planned", "duplicate") -> ItemState.NOT_PLANNED
            else -> ItemState.CLOSED
        }
        SearchHit.IssueHit(
            WorkItem(
                d.repositoryUrl.substringAfter("/repos/"), d.number, d.title, state, d.pullRequest != null,
                d.user?.login ?: "ghost", time(d.updatedAt) ?: 0, d.comments, d.htmlUrl,
            ),
        )
    }

    /** needs the text-match media type */
    fun searchCode(body: String): SearchPage<SearchHit> = search(body) { element ->
        val d = json.decodeFromJsonElement(CodeDto.serializer(), element)
        SearchHit.Code(
            CodeHit(
                d.repository.fullName, d.path, d.sha,
                d.textMatches.filter { it.property == "content" }.map { m ->
                    Fragment(m.fragment, m.matches.mapNotNull { it.indices.takeIf { r -> r.size == 2 }?.let { r -> r[0] until r[1] } })
                },
                ref = d.htmlUrl?.substringAfter("/blob/", "")?.substringBefore('/')?.takeIf { it.isNotEmpty() } ?: "HEAD",
            ),
        )
    }

    private fun search(body: String, item: (JsonElement) -> SearchHit): SearchPage<SearchHit> {
        val root = json.parseToJsonElement(body).jsonObject
        val total = root["total_count"]?.jsonPrimitive?.intOrNull ?: 0
        val incomplete = root["incomplete_results"]?.jsonPrimitive?.contentOrNull == "true"
        val items = (root["items"] as? JsonArray).orEmpty().mapNotNull { runCatching { item(it) }.getOrNull() }
        return SearchPage(total, incomplete, items)
    }

    fun licenses(body: String): List<Pair<String, String>> = json.decodeFromString<List<LicenseKeyDto>>(body).map { it.key to it.name }

    /** open issues and PRs, from GraphQL */
    fun counts(body: String): Pair<Int, Int>? = runCatching {
        val repo = json.parseToJsonElement(body).jsonObject["data"]!!.jsonObject["repository"]!!.jsonObject
        val issues = (repo["issues"] as JsonObject)["totalCount"]!!.jsonPrimitive.intOrNull ?: 0
        val pulls = (repo["pullRequests"] as JsonObject)["totalCount"]!!.jsonPrimitive.intOrNull ?: 0
        issues to pulls
    }.getOrNull()

    fun totals(body: String): Pair<Int, Int>? = runCatching {
        val viewer = json.parseToJsonElement(body).jsonObject["data"]!!.jsonObject["viewer"]!!.jsonObject
        fun count(name: String) = viewer[name]!!.jsonObject["totalCount"]!!.jsonPrimitive.intOrNull!!
        count("starredRepositories") to count("repositories")
    }.getOrNull()

    // aliased repository() results, nulls skipped
    fun summaries(body: String): List<RepoSummary> = runCatching {
        val data = json.parseToJsonElement(body).jsonObject["data"] as? JsonObject ?: return emptyList()
        data.values.mapNotNull { node ->
            val r = node as? JsonObject ?: return@mapNotNull null
            fun str(k: String) = r[k]?.jsonPrimitive?.contentOrNull
            fun flag(k: String) = str(k) == "true"
            RepoSummary(
                fullName = str("nameWithOwner") ?: return@mapNotNull null,
                description = str("description"),
                language = (r["primaryLanguage"] as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull,
                stars = r["stargazerCount"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
                forks = r["forkCount"]?.jsonPrimitive?.intOrNull ?: 0,
                updatedAt = time(str("pushedAt")) ?: 0,
                isPrivate = flag("isPrivate"),
                isFork = flag("isFork"),
                archived = flag("isArchived"),
                ownerAvatar = (r["owner"] as? JsonObject)?.get("avatarUrl")?.jsonPrimitive?.contentOrNull,
            )
        }
    }.getOrDefault(emptyList())

    @Serializable private data class OwnerDto(val login: String, @SerialName("avatar_url") val avatarUrl: String? = null)
    @Serializable private data class LicenseDto(val name: String? = null, @SerialName("spdx_id") val spdxId: String? = null)
    @Serializable private data class LicenseKeyDto(val key: String, val name: String)
    @Serializable private data class PermissionsDto(val admin: Boolean = false, val push: Boolean = false)
    @Serializable private data class ParentDto(@SerialName("full_name") val fullName: String)

    @Serializable private data class RepoDto(
        @SerialName("full_name") val fullName: String,
        val owner: OwnerDto? = null,
        val description: String? = null,
        val homepage: String? = null,
        val topics: List<String> = emptyList(),
        val license: LicenseDto? = null,
        @SerialName("stargazers_count") val stars: Int = 0,
        @SerialName("forks_count") val forks: Int = 0,
        @SerialName("watchers_count") val watchers: Int = 0,
        @SerialName("subscribers_count") val subscribers: Int? = null,
        @SerialName("open_issues_count") val openIssues: Int = 0,
        @SerialName("default_branch") val defaultBranch: String? = null,
        val language: String? = null,
        val private: Boolean = false,
        val fork: Boolean = false,
        val parent: ParentDto? = null,
        val archived: Boolean = false,
        @SerialName("has_issues") val hasIssues: Boolean = true,
        @SerialName("has_pull_requests") val hasPulls: Boolean = true,
        @SerialName("has_wiki") val hasWiki: Boolean = false,
        @SerialName("has_discussions") val hasDiscussions: Boolean = false,
        val permissions: PermissionsDto? = null,
        @SerialName("pushed_at") val pushedAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
    )

    @Serializable private data class ContentDto(
        val name: String,
        val path: String,
        val type: String = "file",
        val size: Long = 0,
        val sha: String = "",
        val content: String? = null,
        val encoding: String? = null,
        @SerialName("download_url") val downloadUrl: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
        @SerialName("git_url") val gitUrl: String? = null,
        val target: String? = null,
    ) {
        /** folder listings call a submodule a file */
        fun entryType() = when {
            type == "dir" -> EntryType.DIR
            type == "symlink" -> EntryType.SYMLINK
            type == "submodule" || (downloadUrl == null && size == 0L && (gitUrl == null || "/git/trees/" in gitUrl)) -> EntryType.SUBMODULE
            else -> EntryType.FILE
        }
    }

    @Serializable private data class GitPersonDto(val name: String? = null, val date: String? = null)
    @Serializable private data class VerificationDto(val verified: Boolean = false)
    @Serializable private data class GitCommitDto(
        val message: String = "",
        val author: GitPersonDto? = null,
        val committer: GitPersonDto? = null,
        val verification: VerificationDto? = null,
    )
    @Serializable private data class CommitDto(val sha: String, val commit: GitCommitDto, val author: OwnerDto? = null)

    @Serializable private data class AssetDto(
        val url: String? = null,
        val name: String,
        val size: Long = 0,
        @SerialName("download_count") val downloadCount: Int = 0,
        @SerialName("browser_download_url") val browserDownloadUrl: String,
    )
    @Serializable private data class ReleaseDto(
        val id: Long = 0,
        @SerialName("tag_name") val tagName: String,
        val name: String? = null,
        val body: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        @SerialName("published_at") val publishedAt: String? = null,
        @SerialName("created_at") val createdAt: String? = null,
        val author: OwnerDto? = null,
        val assets: List<AssetDto> = emptyList(),
        @SerialName("html_url") val htmlUrl: String,
    )

    @Serializable private data class ShaDto(val sha: String)
    @Serializable private data class BranchDto(val name: String, val commit: ShaDto, val protected: Boolean = false)
    @Serializable private data class RefDto(val ref: String)

    @Serializable private data class UserDto(
        val login: String,
        @SerialName("avatar_url") val avatarUrl: String? = null,
        val type: String? = null,
        val contributions: Int? = null,
    )

    @Serializable private data class InvitationDto(val id: Long, val invitee: UserDto? = null)

    @Serializable private data class PullDto(
        val number: Int,
        val title: String,
        val state: String,
        val draft: Boolean = false,
        @SerialName("merged_at") val mergedAt: String? = null,
        val user: OwnerDto? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
    )

    @Serializable private data class SubscriptionDto(val subscribed: Boolean = false, val ignored: Boolean = false)

    @Serializable private data class PullRef(@SerialName("merged_at") val mergedAt: String? = null)
    @Serializable private data class IssueDto(
        val number: Int,
        val title: String,
        val state: String,
        @SerialName("state_reason") val stateReason: String? = null,
        val draft: Boolean = false,
        @SerialName("pull_request") val pullRequest: PullRef? = null,
        val user: OwnerDto? = null,
        val comments: Int = 0,
        @SerialName("repository_url") val repositoryUrl: String,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("html_url") val htmlUrl: String,
    )

    @Serializable private data class MatchDto(val indices: List<Int> = emptyList())
    @Serializable private data class TextMatchDto(val property: String? = null, val fragment: String = "", val matches: List<MatchDto> = emptyList())
    @Serializable private data class CodeRepoDto(@SerialName("full_name") val fullName: String)
    @Serializable private data class CodeDto(
        val path: String,
        val sha: String = "",
        val repository: CodeRepoDto,
        @SerialName("html_url") val htmlUrl: String? = null,
        @SerialName("text_matches") val textMatches: List<TextMatchDto> = emptyList(),
    )
}
