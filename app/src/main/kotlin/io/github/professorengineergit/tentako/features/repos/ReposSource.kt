package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import java.net.URLEncoder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Every read of this feature. In demo mode the answers come from [ReposDemo]. All reads go
 * through the shared API client, so they are cached, served offline and respect rate limits.
 */
object ReposSource {
    const val PAGE = 30
    private val api get() = AppGraph.api
    private val demo get() = AppGraph.session.demo

    private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)
    private fun q(text: String) = URLEncoder.encode(text, "UTF-8")
    private fun p(path: String) = RepoPaths.encodePath(path)

    suspend fun repo(repo: String, refresh: Boolean): Loaded<Repo> =
        if (demo) now(ReposDemo.repo(repo)) else api.read("/repos/$repo", refresh, parse = ReposJson::repo)

    /** Path and Markdown of the README, or null when there is none. */
    suspend fun readme(repo: String, refresh: Boolean): Loaded<Pair<String, String>?> {
        if (demo) return now("README.md" to ReposDemo.readme)
        return try {
            api.read("/repos/$repo/readme", refresh) { ReposJson.readme(it) }
        } catch (e: GitHubException) {
            if (e.code == 404) now(null) else throw e
        }
    }

    suspend fun languages(repo: String, refresh: Boolean): Loaded<List<Pair<String, Long>>> =
        if (demo) now(ReposDemo.languages()) else api.read("/repos/$repo/languages", refresh, parse = ReposJson::languages)

    /** Open issues and pull requests, counted separately. Null when unknown (best effort). */
    suspend fun counts(repo: String): Pair<Int, Int>? {
        if (demo) return 23 to 4
        val (owner, name) = repo.split('/')
        return runCatching {
            val answer = api.query(
                "query(\$o: String!, \$n: String!) { repository(owner: \$o, name: \$n) { issues(states: OPEN) { totalCount } pullRequests(states: OPEN) { totalCount } } }",
                buildJsonObject { put("o", owner); put("n", name) },
                "repo-counts:$repo",
            )
            ReposJson.counts(answer.value)
        }.getOrNull()
    }

    /** GitHub answers 204 when starred and 404 when not. */
    suspend fun isStarred(repo: String): Boolean {
        if (demo) return repo in ReposDemo.starred
        return try {
            api.read("/user/starred/$repo", refresh = true) { true }.value
        } catch (e: GitHubException) {
            if (e.code == 404) false else throw e
        }
    }

    /** Not watching (404) means "participating and @mentions". */
    suspend fun watchState(repo: String): WatchState {
        if (demo) return ReposDemo.watching[repo] ?: WatchState.PARTICIPATING
        return try {
            api.read("/repos/$repo/subscription", refresh = true, parse = ReposJson::watchState).value
        } catch (e: GitHubException) {
            if (e.code == 404) WatchState.PARTICIPATING else throw e
        }
    }

    suspend fun contents(repo: String, ref: String, path: String, refresh: Boolean): Loaded<Contents> {
        if (demo) return now(ReposDemo.contents(path) ?: throw GitHubException(404, "Not Found"))
        val at = if (path.isEmpty()) "" else "/${p(path)}"
        return api.read("/repos/$repo/contents$at?ref=${q(ref)}", refresh, parse = ReposJson::contents)
    }

    /** A large text file as it is (the contents API leaves out files over 1 MB). */
    suspend fun rawText(repo: String, ref: String, path: String): Loaded<String> {
        if (demo) return now("")
        return api.read("/repos/$repo/contents/${p(path)}?ref=${q(ref)}", accept = GitHubApi.RAW) { it }
    }

    /** The commit a branch or tag points at, for links that keep working when the branch moves. */
    suspend fun commitSha(repo: String, ref: String): String? {
        if (RepoPaths.looksLikeSha(ref) && ref.length == 40) return ref
        if (demo) return ReposDemo.commits().first().sha
        return runCatching { api.read("/repos/$repo/commits/${q(ref)}", accept = "application/vnd.github.sha") { it.trim() }.value }
            .getOrNull()?.takeIf { RepoPaths.looksLikeSha(it) }
    }

    /**
     * Ref and path from a link's segments. An empty list means the default branch. Branch and tag
     * names may contain slashes, so GitHub is asked which names start like the link.
     */
    suspend fun resolve(repo: String, segments: List<String>): Pair<String, List<String>> {
        if (segments.isEmpty()) return repo(repo, false).value.defaultBranch to emptyList()
        if (segments.size == 1 || RepoPaths.looksLikeSha(segments[0])) return segments[0] to segments.drop(1)
        val candidates = if (demo) ReposDemo.branches(repo).map { it.name } + ReposDemo.tags().map { it.name }
        else listOf("heads", "tags").flatMap { kind ->
            runCatching { api.read("/repos/$repo/git/matching-refs/$kind/${p(segments[0])}", parse = ReposJson::refNames).value }.getOrDefault(emptyList())
        }
        return RepoPaths.splitRef(segments, candidates)
    }

    suspend fun branches(repo: String, page: Int, refresh: Boolean): Loaded<List<Branch>> =
        if (demo) now(if (page == 1) ReposDemo.branches(repo) else emptyList())
        else api.read("/repos/$repo/branches?per_page=$PAGE&page=$page", refresh, parse = ReposJson::branches)

    suspend fun tags(repo: String, page: Int, refresh: Boolean): Loaded<List<Tag>> =
        if (demo) now(if (page == 1) ReposDemo.tags() else emptyList())
        else api.read("/repos/$repo/tags?per_page=$PAGE&page=$page", refresh, parse = ReposJson::tags)

    suspend fun commits(repo: String, ref: String, path: String, page: Int, refresh: Boolean): Loaded<List<CommitItem>> {
        if (demo) return now(if (page == 1) ReposDemo.commits() else emptyList())
        val pathPart = if (path.isEmpty()) "" else "&path=${q(path)}"
        return api.read("/repos/$repo/commits?sha=${q(ref)}$pathPart&per_page=$PAGE&page=$page", refresh, parse = ReposJson::commits)
    }

    suspend fun releases(repo: String, page: Int, refresh: Boolean): Loaded<List<Release>> =
        if (demo) now(if (page == 1) ReposDemo.releases() else emptyList())
        else api.read("/repos/$repo/releases?per_page=$PAGE&page=$page", refresh, parse = ReposJson::releases)

    /** A release by tag, or the latest one when [tag] is null. */
    suspend fun release(repo: String, tag: String?, refresh: Boolean): Loaded<Release> {
        if (demo) return now(ReposDemo.releases().firstOrNull { it.tag == tag } ?: ReposDemo.releases().first())
        val path = if (tag == null) "/repos/$repo/releases/latest" else "/repos/$repo/releases/tags/${p(tag)}"
        return api.read(path, refresh, parse = ReposJson::release)
    }

    suspend fun people(repo: String, section: RepoSection, page: Int, refresh: Boolean): Loaded<List<Person>> {
        if (demo) return now(if (page == 1) ReposDemo.people() else emptyList())
        return when (section) {
            RepoSection.FORKS -> api.read("/repos/$repo/forks?sort=stargazers&per_page=$PAGE&page=$page", refresh) { body ->
                ReposJson.forks(body).map { Person(it.fullName, it.ownerAvatar, contributions = it.stars) }
            }
            RepoSection.STARGAZERS -> api.read("/repos/$repo/stargazers?per_page=$PAGE&page=$page", refresh, parse = ReposJson::people)
            else -> api.read("/repos/$repo/contributors?per_page=$PAGE&page=$page", refresh, parse = ReposJson::people)
        }
    }

    suspend fun pulls(repo: String, state: String, sort: String, page: Int, refresh: Boolean): Loaded<List<PullItem>> {
        if (demo) return now(if (page == 1) ReposDemo.pulls(state) else emptyList())
        val direction = if (sort == "created-asc") "asc" else "desc"
        val by = if (sort == "created-asc") "created" else sort
        return api.read("/repos/$repo/pulls?state=$state&sort=$by&direction=$direction&per_page=$PAGE&page=$page", refresh, parse = ReposJson::pulls)
    }

    suspend fun myRepos(refresh: Boolean): Loaded<List<RepoSummary>> =
        if (demo) now(ReposDemo.repos.take(4)) else api.read("/user/repos?sort=pushed&per_page=10", refresh, parse = ReposJson::repos)

    suspend fun starredRepos(refresh: Boolean): Loaded<List<RepoSummary>> =
        if (demo) now(ReposDemo.repos.filter { it.fullName in ReposDemo.starred || it.stars > 1000 })
        else api.read("/user/starred?per_page=10", refresh, parse = ReposJson::repos)

    /** Organisations of the signed-in user, where a repository could be created. */
    suspend fun orgs(refresh: Boolean): Loaded<List<Person>> =
        if (demo) now(listOf(Person("example", null, isOrganization = true)))
        else api.read("/user/orgs?per_page=100", refresh) { body -> ReposJson.people(body).map { it.copy(isOrganization = true) } }

    suspend fun gitignoreTemplates(): Loaded<List<String>> =
        if (demo) now(listOf("Android", "Gradle", "Java", "Kotlin", "Node", "Python", "Rust"))
        else api.read("/gitignore/templates") { GitHubApi.decoder.decodeFromString<List<String>>(it) }

    /** Licences as (key, name). */
    suspend fun licenses(): Loaded<List<Pair<String, String>>> =
        if (demo) now(listOf("mit" to "MIT License", "apache-2.0" to "Apache License 2.0", "gpl-3.0" to "GNU General Public License v3.0"))
        else api.read("/licenses?per_page=100", parse = ReposJson::licenses)

    /** Whether [repo] exists (and is visible to the signed-in user). */
    suspend fun exists(repo: String): Boolean {
        if (demo) return ReposDemo.repos.any { it.fullName.equals(repo, ignoreCase = true) }
        return try {
            api.read("/repos/$repo", refresh = true) { true }.value
        } catch (e: GitHubException) {
            if (e.code == 404) false else throw e
        }
    }

    /** The repository's JSON as it is, for the settings page. */
    suspend fun repoJson(repo: String, refresh: Boolean): Loaded<kotlinx.serialization.json.JsonObject> =
        if (demo) now(ReposDemo.settingsJson(repo))
        else api.read("/repos/$repo", refresh) { GitHubApi.decoder.parseToJsonElement(it) as kotlinx.serialization.json.JsonObject }

    suspend fun collaborators(repo: String, page: Int, refresh: Boolean): Loaded<List<Person>> =
        if (demo) now(if (page == 1) ReposDemo.people().take(2) else emptyList())
        else api.read("/repos/$repo/collaborators?per_page=$PAGE&page=$page", refresh, parse = ReposJson::people)

    suspend fun viewer(): String? = if (demo) "you" else runCatching { api.viewer() }.getOrNull()

    /** One page of a search. [query] is GitHub's search syntax, filters included. */
    suspend fun search(scope: SearchScope, query: String, sort: String?, page: Int, refresh: Boolean): Loaded<SearchPage<SearchHit>> {
        if (demo) return now(if (page == 1) ReposDemo.search(scope, query) else SearchPage(0, false, emptyList()))
        val order = sort?.substringAfter(':', "desc")
        val sortPart = sort?.substringBefore(':')?.takeIf { it.isNotEmpty() }?.let { "&sort=$it&order=$order" }.orEmpty()
        val path = "/search/${scope.key}?q=${q(query)}$sortPart&per_page=$PAGE&page=$page"
        return when (scope) {
            SearchScope.REPOSITORIES -> api.read(path, refresh, parse = ReposJson::searchRepos)
            SearchScope.ISSUES -> api.read(path, refresh, parse = ReposJson::searchIssues)
            SearchScope.USERS -> api.read(path, refresh, parse = ReposJson::searchUsers)
            SearchScope.CODE -> api.read(path, refresh, accept = TEXT_MATCH, parse = ReposJson::searchCode)
            SearchScope.COMMITS -> api.read(path, refresh, parse = ReposJson::searchCommits)
            SearchScope.DISCUSSIONS -> searchDiscussions(query, sort, page)
        }
    }

    /** Discussions are only searchable with GraphQL. Pages go by cursor, kept per query. */
    private val discussionCursors = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun searchDiscussions(query: String, sort: String?, page: Int): Loaded<SearchPage<SearchHit>> {
        val text = query + (sort?.substringBefore(':')?.let { " sort:$it" } ?: "")
        val after = if (page == 1) null else discussionCursors["$text#$page"] ?: return now(SearchPage(0, false, emptyList()))
        val answer = api.query(
            "query(\$q: String!, \$after: String) { search(type: DISCUSSION, query: \$q, first: $PAGE, after: \$after) { discussionCount " +
                "pageInfo { hasNextPage endCursor } nodes { ... on Discussion { number title updatedAt upvoteCount isAnswered author { login } " +
                "comments { totalCount } category { name emoji } repository { nameWithOwner } } } } }",
            buildJsonObject { put("q", text); put("after", after) },
            "repos:search:discussions:$text:$page",
        )
        val root = kotlinx.serialization.json.Json.parseToJsonElement(answer.value).jsonObject["data"]?.jsonObject?.get("search")?.jsonObject
        val info = root?.get("pageInfo")?.jsonObject
        if (info?.get("hasNextPage")?.jsonPrimitive?.booleanOrNull == true) info["endCursor"]?.jsonPrimitive?.contentOrNull?.let { discussionCursors["$text#${page + 1}"] = it }
        val total = root?.get("discussionCount")?.jsonPrimitive?.intOrNull ?: 0
        val items = io.github.professorengineergit.tentako.features.people.PeopleParse.discussions(answer.value, null).map { SearchHit.Discussion(it) }
        return Loaded(SearchPage(total, false, items), answer.fetchedAt, answer.stale)
    }

    /** Asks GitHub to include the matched fragments in code search results. */
    const val TEXT_MATCH = "application/vnd.github.text-match+json"
}
