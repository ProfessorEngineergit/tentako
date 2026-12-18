package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.ContributionCalendar
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import java.net.URLEncoder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Every read of this feature. In demo mode the sample data answers instead of GitHub. */
object PeopleApi {
    private val api get() = AppGraph.api
    val demo get() = AppGraph.session.demo
    private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)

    private fun login(login: String) = login.also { require(PeopleRoutes.isLogin(it)) { "Not a user name: $it" } }
    private fun repo(repository: String) = repository.also { require(GitHubLinks.isRepository(it)) { "Not a repository: $it" } }
    private fun gistId(id: String) = id.also { require(PeopleRoutes.isGistId(it)) { "Not a gist: $it" } }

    private const val REPO = "fragment R on Repository { nameWithOwner description url stargazerCount forkCount isPrivate isFork " +
        "isArchived updatedAt primaryLanguage { name color } }"
    private const val PINNED = "pinnedItems(first: 6, types: [REPOSITORY, GIST]) { nodes { __typename " +
        "... on Repository { nameWithOwner description url stargazerCount primaryLanguage { name color } } " +
        "... on Gist { name description url stargazerCount files(limit: 1) { name language { name color } } } } }"
    private const val USER = "fragment P on User { __typename login name avatarUrl bio pronouns company location websiteUrl " +
        "twitterUsername isHireable createdAt isViewer viewerIsFollowing viewerCanFollow " +
        "followers { totalCount } following { totalCount } " +
        "status { emoji message indicatesLimitedAvailability expiresAt } " +
        "organizations(first: 20) { nodes { login name avatarUrl } } $PINNED " +
        "repositories(first: 6, ownerAffiliations: OWNER, privacy: PUBLIC, isFork: false, " +
        "orderBy: { field: STARGAZERS, direction: DESC }) { totalCount nodes { ...R } } }"
    private const val ORG = "fragment O on Organization { __typename login name avatarUrl description location websiteUrl " +
        "twitterUsername createdAt pinnedItems(first: 6, types: [REPOSITORY]) { nodes { __typename " +
        "... on Repository { nameWithOwner description url stargazerCount primaryLanguage { name color } } } } " +
        "repositories(first: 6, privacy: PUBLIC, orderBy: { field: STARGAZERS, direction: DESC }) { totalCount nodes { ...R } } }"

    suspend fun me(refresh: Boolean): Loaded<Profile> {
        if (demo) return now(PeopleDemo.me())
        val page = api.query("query { viewer { ...P } } $USER $REPO", key = "people:viewer")
        return Loaded(PeopleParse.profile(page.value) ?: throw GitHubException(404, "No profile"), page.fetchedAt, page.stale)
    }

    suspend fun profile(login: String, refresh: Boolean): Loaded<Profile> {
        if (demo) return now(PeopleDemo.profile(login))
        val page = api.query(
            "query(\$login: String!) { repositoryOwner(login: \$login) { ...P ...O } } $USER $ORG $REPO",
            buildJsonObject { put("login", login(login)) }, "people:profile:${login.lowercase()}",
        )
        return Loaded(PeopleParse.profile(page.value) ?: throw GitHubException(404, "Not found: $login"), page.fetchedAt, page.stale)
    }

    /** The profile README of `login/login`, or null when there is none. */
    suspend fun readme(login: String, refresh: Boolean): String? {
        if (demo) return PeopleDemo.readme(login)
        return try {
            api.read("/repos/${login(login)}/${login}/readme", refresh) { PeopleParse.readme(it) }.value
                ?.let { io.github.professorengineergit.tentako.features.people.markdown.RichMarkdown.absolute(it, "$login/$login") }
        } catch (e: GitHubException) {
            if (e.code == 404) null else throw e
        }
    }

    suspend fun contributions(login: String?): Loaded<ContributionCalendar> =
        if (demo) now(io.github.professorengineergit.tentako.data.Demo.contributions(login)) else api.contributions(login)

    /** One page (1-based) of a REST list. Pages are asked for only when the list is scrolled to them. */
    suspend fun <T> page(path: String, page: Int, refresh: Boolean, parse: (String) -> List<T>): Loaded<List<T>> {
        val sep = if ('?' in path) '&' else '?'
        return api.read("$path${sep}per_page=50&page=$page", refresh) { parse(it) }
    }

    fun reposPath(owner: String?, affiliation: String, sort: String): String = when {
        owner == null -> "/user/repos?affiliation=$affiliation&sort=$sort"
        else -> "/users/${login(owner)}/repos?sort=$sort&type=owner"
    }

    fun orgReposPath(org: String, sort: String) = "/orgs/${login(org)}/repos?sort=$sort&type=all"
    fun starredPath(owner: String?) = if (owner == null) "/user/starred?sort=created" else "/users/${login(owner)}/starred?sort=created"
    fun followersPath(owner: String?) = if (owner == null) "/user/followers" else "/users/${login(owner)}/followers"
    fun followingPath(owner: String?) = if (owner == null) "/user/following" else "/users/${login(owner)}/following"
    fun orgsPath(owner: String?) = if (owner == null) "/user/orgs" else "/users/${login(owner)}/orgs"
    fun membersPath(org: String) = "/orgs/${login(org)}/public_members"
    fun gistsPath(owner: String?) = if (owner == null) "/gists" else "/users/${login(owner)}/gists"
    const val STARRED_GISTS = "/gists/starred"

    suspend fun gist(id: String, revision: String?, refresh: Boolean): Loaded<Gist> {
        if (demo) return now(PeopleDemo.gist(id) ?: throw GitHubException(404, "Not found"))
        val path = "/gists/${gistId(id)}" + (revision?.let { "/" + it.also { r -> require(r.all(Char::isLetterOrDigit)) } } ?: "")
        return api.read(path, refresh) { PeopleParse.gist(it) ?: throw GitHubException(404, "Not found") }
    }

    suspend fun revisions(id: String, refresh: Boolean): Loaded<List<GistRevision>> {
        if (demo) return now(PeopleDemo.revisions(id))
        return api.readAll("/gists/${gistId(id)}/commits?per_page=100", refresh, 3, parse = PeopleParse::revisions)
    }

    suspend fun gistComments(id: String, refresh: Boolean): Loaded<List<GistComment>> {
        if (demo) return now(PeopleDemo.gistComments(id))
        return api.readAll("/gists/${gistId(id)}/comments?per_page=100", refresh, 5, parse = PeopleParse::gistComments)
    }

    /** GitHub answers 204 for a starred gist and 404 otherwise. */
    suspend fun gistStarred(id: String): Boolean {
        if (demo) return PeopleDemo.starredGists.contains(id)
        return try {
            api.read("/gists/${gistId(id)}/star", true) { true }.value
        } catch (e: GitHubException) {
            if (e.code == 404) false else throw e
        }
    }

    suspend fun categories(repository: String, refresh: Boolean): Loaded<List<DiscussionCategory>> {
        if (demo) return now(PeopleDemo.categories)
        val (owner, name) = repo(repository).split('/')
        val page = api.query(
            "query(\$owner: String!, \$name: String!) { repository(owner: \$owner, name: \$name) { id " +
                "discussionCategories(first: 25) { nodes { id name emoji isAnswerable } } } }",
            buildJsonObject { put("owner", owner); put("name", name) }, "people:categories:$repository",
        )
        return Loaded(PeopleParse.categories(page.value), page.fetchedAt, page.stale)
    }

    suspend fun repositoryId(repository: String): String {
        if (demo) return "R_demo"
        val (owner, name) = repo(repository).split('/')
        val page = api.query(
            "query(\$owner: String!, \$name: String!) { repository(owner: \$owner, name: \$name) { id } }",
            buildJsonObject { put("owner", owner); put("name", name) }, "people:repoid:$repository",
        )
        return PeopleParse.repositoryId(page.value) ?: throw GitHubException(404, "Not found: $repository")
    }

    private const val SUMMARY = "number title updatedAt upvoteCount isAnswered author { login } comments { totalCount } " +
        "category { name emoji } labels(first: 10) { nodes { name color } }"

    suspend fun discussions(repository: String, categoryId: String?, refresh: Boolean): Loaded<List<DiscussionSummary>> {
        if (demo) return now(PeopleDemo.discussions(repository, categoryId))
        val (owner, name) = repo(repository).split('/')
        val page = api.query(
            "query(\$owner: String!, \$name: String!, \$category: ID) { repository(owner: \$owner, name: \$name) { " +
                "discussions(first: 40, categoryId: \$category, orderBy: { field: UPDATED_AT, direction: DESC }) { nodes { $SUMMARY } } } }",
            buildJsonObject { put("owner", owner); put("name", name); put("category", categoryId) },
            "people:discussions:$repository:${categoryId.orEmpty()}",
        )
        return Loaded(PeopleParse.discussions(page.value, repository), page.fetchedAt, page.stale)
    }

    /** Discussions you started, commented on or were mentioned in, across GitHub. */
    suspend fun myDiscussions(refresh: Boolean): Loaded<List<DiscussionSummary>> {
        if (demo) return now(PeopleDemo.discussions("example/reef", null))
        val page = api.query(
            "query { search(query: \"involves:@me sort:updated-desc\", type: DISCUSSION, first: 40) { nodes { " +
                "... on Discussion { $SUMMARY repository { nameWithOwner } } } } }",
            key = "people:discussions:@me",
        )
        return Loaded(PeopleParse.discussions(page.value, null), page.fetchedAt, page.stale)
    }

    private const val REACTIONS = "reactionGroups { content reactors { totalCount } }"
    private const val COMMENT = "id body createdAt isAnswer upvoteCount viewerHasUpvoted viewerCanUpvote viewerCanMarkAsAnswer " +
        "viewerCanUnmarkAsAnswer author { login } $REACTIONS"

    suspend fun discussion(repository: String, number: Int, refresh: Boolean): Loaded<Discussion> {
        if (demo) return now(PeopleDemo.discussion(repository, number))
        val (owner, name) = repo(repository).split('/')
        val page = api.query(
            "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { " +
                "discussion(number: \$number) { id number title body createdAt upvoteCount viewerHasUpvoted viewerCanUpvote " +
                "isAnswered locked author { login } category { name emoji isAnswerable } labels(first: 20) { nodes { name color } } $REACTIONS " +
                "poll { question totalVoteCount options(first: 20) { nodes { option totalVoteCount } } } " +
                "comments(first: 60) { nodes { $COMMENT replies(first: 50) { nodes { $COMMENT } } } } } } }",
            buildJsonObject { put("owner", owner); put("name", name); put("number", number) },
            "people:discussion:$repository#$number",
        )
        return Loaded(PeopleParse.discussion(page.value, repository) ?: throw GitHubException(404, "Not found"), page.fetchedAt, page.stale)
    }

    fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    /** A GitHub web page for things without an API. */
    fun web(path: String) = "https://github.com$path"
}
