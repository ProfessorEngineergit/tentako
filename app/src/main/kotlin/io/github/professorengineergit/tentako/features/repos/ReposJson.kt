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

/** Reads GitHub's JSON answers for repositories, code, commits, releases and search. */
object ReposJson {
    private val json = GitHubApi.decoder

    private fun time(iso: String?): Long? = iso?.let { runCatching { GitHubApi.time(it) }.getOrNull() }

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

    fun repos(body: String): List<RepoSummary> = json.decodeFromString<List<RepoDto>>(body).map(::summary)

    fun languages(body: String): List<Pair<String, Long>> =
        json.decodeFromString<Map<String, Long>>(body).entries.sortedByDescending { it.value }.map { it.key to it.value }

    /** A folder (array) or a single file (object) from the contents API. */
    fun contents(body: String): Contents {
        val element = json.parseToJsonElement(body)
        if (element is JsonArray) {
            val entries = json.decodeFromJsonElement(ListSerializer(ContentDto.serializer()), element)
                .map { Entry(it.name, it.path, entryType(it.type), it.size, it.sha) }
            return Contents.Folder(sortEntries(entries))
        }
        val d = json.decodeFromJsonElement(ContentDto.serializer(), element)
        if (d.type == "dir") return Contents.Folder(emptyList())
        val bytes = if (d.encoding == "base64" && d.content != null) {
            runCatching { Base64.getMimeDecoder().decode(d.content) }.getOrNull()
        } else null
        return Contents.File(FileBlob(d.name, d.path, d.size, d.sha, bytes, d.downloadUrl, d.htmlUrl))
    }

    /** Folders first, then files, each by name like github.com. */
    fun sortEntries(entries: List<Entry>): List<Entry> =
        entries.sortedWith(compareBy<Entry> { if (it.type == EntryType.DIR || it.type == EntryType.SUBMODULE) 0 else 1 }.thenBy { it.name.lowercase() })

    private fun entryType(type: String) = when (type) {
        "dir" -> EntryType.DIR
        "symlink" -> EntryType.SYMLINK
        "submodule" -> EntryType.SUBMODULE
        else -> EntryType.FILE
    }

    /** The README: its path (for relative links) and Markdown text. */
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
            date = time(d.commit.author?.date) ?: time(d.commit.committer?.date) ?: 0,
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
        assets = d.assets.map { Asset(it.name, it.size, it.downloadCount, it.browserDownloadUrl) },
        webUrl = d.htmlUrl,
    )

    fun releases(body: String): List<Release> = json.decodeFromString<List<ReleaseDto>>(body).map(::release)
    fun release(body: String): Release = release(json.decodeFromString<ReleaseDto>(body))

    fun branches(body: String): List<Branch> = json.decodeFromString<List<BranchDto>>(body).map { Branch(it.name, it.commit.sha, it.protected) }
    fun tags(body: String): List<Tag> = json.decodeFromString<List<BranchDto>>(body).map { Tag(it.name, it.commit.sha) }

    /** Ref names from `git/matching-refs`, without `refs/heads/` or `refs/tags/`. */
    fun refNames(body: String): List<String> = json.decodeFromString<List<RefDto>>(body).map {
        it.ref.removePrefix("refs/heads/").removePrefix("refs/tags/")
    }

    fun people(body: String): List<Person> = json.decodeFromString<List<UserDto>>(body).map(::person)

    /** Forks are repositories; the list shows their owners. */
    fun forks(body: String): List<RepoSummary> = repos(body)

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

    /** Commit results: like a commit list, plus the repository each one is in. */
    fun searchCommits(body: String): SearchPage<SearchHit> = search(body) { element ->
        val o = element.jsonObject
        val d = json.decodeFromJsonElement(CommitDto.serializer(), element)
        val repo = (o["repository"] as? JsonObject)?.get("full_name")?.jsonPrimitive?.contentOrNull ?: error("no repository")
        SearchHit.Commit(
            repo,
            CommitItem(
                sha = d.sha, message = d.commit.message, authorName = d.commit.author?.name ?: d.author?.login ?: "?",
                authorLogin = d.author?.login, authorAvatar = d.author?.avatarUrl,
                date = time(d.commit.author?.date) ?: time(d.commit.committer?.date) ?: 0, verified = d.commit.verification?.verified == true,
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
            d.stateReason == "not_planned" -> ItemState.NOT_PLANNED
            else -> ItemState.CLOSED
        }
        SearchHit.IssueHit(
            WorkItem(
                d.repositoryUrl.substringAfter("/repos/"), d.number, d.title, state, d.pullRequest != null,
                d.user?.login ?: "ghost", time(d.updatedAt) ?: 0, d.comments, d.htmlUrl,
            ),
        )
    }

    /** Code results with `text_matches` (needs the text-match media type). */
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

    /** Open issue and pull request counts from GraphQL. */
    fun counts(body: String): Pair<Int, Int>? = runCatching {
        val repo = json.parseToJsonElement(body).jsonObject["data"]!!.jsonObject["repository"]!!.jsonObject
        val issues = (repo["issues"] as JsonObject)["totalCount"]!!.jsonPrimitive.intOrNull ?: 0
        val pulls = (repo["pullRequests"] as JsonObject)["totalCount"]!!.jsonPrimitive.intOrNull ?: 0
        issues to pulls
    }.getOrNull()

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
    )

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
        val name: String,
        val size: Long = 0,
        @SerialName("download_count") val downloadCount: Int = 0,
        @SerialName("browser_download_url") val browserDownloadUrl: String,
    )
    @Serializable private data class ReleaseDto(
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
