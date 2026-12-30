package io.github.professorengineergit.tentako.features.people

import kotlinx.serialization.json.JsonObjectBuilder
import io.github.professorengineergit.tentako.features.repos.Chunk
import io.github.professorengineergit.tentako.features.repos.Starred
import io.github.professorengineergit.tentako.core.ContributionCalendar
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.ReadmeLinks
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** demo mode answers with sample data */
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
        "followers { totalCount } following { totalCount } socialAccounts(first: 10) { nodes { provider url displayName } } " +
        "status { emoji message indicatesLimitedAvailability expiresAt } " +
        "organizations(first: 100) { nodes { login name avatarUrl } } $PINNED " +
        "popular: repositories(first: 6, ownerAffiliations: OWNER, isFork: false, " +
        "orderBy: { field: STARGAZERS, direction: DESC }) { nodes { ...R } } " +
        "repositories(ownerAffiliations: OWNER) { totalCount } starredRepositories { totalCount } gists(privacy: ALL) { totalCount } }"
    private const val ORG = "fragment O on Organization { __typename id viewerIsFollowing login name avatarUrl description location websiteUrl " +
        "twitterUsername email createdAt viewerIsAMember pinnedItems(first: 6, types: [REPOSITORY]) { nodes { __typename " +
        "... on Repository { nameWithOwner description url stargazerCount primaryLanguage { name color } } } } " +
        "repositories(first: 6, orderBy: { field: STARGAZERS, direction: DESC }) { totalCount nodes { ...R } } }"

    suspend fun me(refresh: Boolean): Loaded<Profile> {
        if (demo) return now(PeopleDemo.me())
        // partial: one organization that blocks the app must not take the whole profile down
        val page = api.query("query { viewer { ...P } } $USER $REPO", key = "people:viewer", partial = true)
        val me = PeopleParse.profile(page.value) ?: throw GitHubException(404, "No profile")
        return Loaded(withOwnOrganizations(me, refresh), page.fetchedAt, page.stale)
    }

    suspend fun profile(login: String, refresh: Boolean): Loaded<Profile> {
        if (demo) return now(PeopleDemo.profile(login))
        if (AppGraph.session.guest) return publicProfile(login, refresh)
        val page = api.query(
            "query(\$login: String!) { repositoryOwner(login: \$login) { ...P ...O } } $USER $ORG $REPO",
            buildJsonObject { put("login", login(login)) }, "people:profile:${login.lowercase()}", partial = true,
        )
        val profile = PeopleParse.profile(page.value) ?: throw GitHubException(404, "Not found: $login")
        kinds[profile.login.lowercase()] = profile.isOrganization
        return Loaded(if (profile.isViewer) withOwnOrganizations(profile, refresh) else profile, page.fetchedAt, page.stale)
    }

    /** without an account: what REST tells everybody. The extras may be missing, requests are few */
    private suspend fun publicProfile(login: String, refresh: Boolean): Loaded<Profile> {
        val page = api.read("/users/${login(login)}", refresh) { PeopleParse.publicProfile(it) }
        val p = page.value ?: throw GitHubException(404, "Not found: $login")
        kinds[p.login.lowercase()] = p.isOrganization
        suspend fun <T> extra(load: suspend () -> List<T>): List<T> = try {
            load()
        } catch (e: GitHubException) {
            emptyList()
        } catch (e: IOException) {
            emptyList()
        }
        val popular = extra { api.read("/search/repositories?q=user:${p.login}&sort=stars&per_page=6", refresh, parse = PeopleParse::foundRepos).value }
        val organizations = if (p.isOrganization) emptyList() else extra { api.read("/users/${p.login}/orgs?per_page=100", refresh, parse = PeopleParse::accounts).value }
        return Loaded(p.copy(popular = popular, organizations = organizations), page.fetchedAt, page.stale)
    }

    /** /user/orgs knows private memberships too, the profile query adds the names */
    private suspend fun withOwnOrganizations(p: Profile, refresh: Boolean): Profile {
        val own = try {
            api.readAll("/user/orgs?per_page=100", refresh, parse = PeopleParse::accounts).value
        } catch (e: GitHubException) {
            return p
        } catch (e: IOException) {
            return p
        }
        return p.copy(organizations = PeopleParse.mergeAccounts(own, p.organizations))
    }

    // login -> is an organization, so lists opened from a profile need no extra request
    private val kinds = ConcurrentHashMap<String, Boolean>()

    /** user and organization names look the same, their repository lists live on different paths */
    suspend fun isOrganization(login: String): Boolean {
        if (demo) return PeopleDemo.orgs.any { it.login.equals(login, ignoreCase = true) }
        kinds[login.lowercase()]?.let { return it }
        return api.read("/users/${login(login)}") { PeopleParse.isOrganization(it) }.value.also { kinds[login.lowercase()] = it }
    }

    /** for lists: when it cannot be found out, the user path still shows the public part */
    suspend fun isOrganizationOrFalse(login: String): Boolean = try {
        isOrganization(login)
    } catch (e: GitHubException) {
        false
    } catch (e: IOException) {
        false
    }

    fun isMe(login: String): Boolean = login.equals(AppGraph.login, ignoreCase = true)

    /** `login/login`, for an organization the profile folder of `login/.github`. null if missing */
    suspend fun readme(login: String, refresh: Boolean, organization: Boolean = false): String? {
        if (demo) return PeopleDemo.readme(login)
        val repo = readmeRepo(login(login), organization)
        return try {
            api.read("/repos/$repo/readme" + if (organization) "/profile" else "", refresh) { PeopleParse.readme(it) }.value
                ?.let { ReadmeLinks.rewrite(it.text, repo, "HEAD", it.dir, dark = false) }
        } catch (e: GitHubException) {
            if (e.code == 404) null else throw e
        }
    }

    fun readmeRepo(login: String, organization: Boolean) = if (organization) "$login/.github" else "$login/$login"

    internal fun demoContributions(login: String?) = io.github.professorengineergit.tentako.data.Demo.contributions(login)

    suspend fun contributions(login: String?): Loaded<ContributionCalendar> =
        if (demo) now(demoContributions(login)) else api.contributions(login)

    /** "owner/name#7" -> title, for issues and pull requests alike. names are checked, so they can stand in the query */
    suspend fun titles(refs: List<String>): Map<String, String> {
        val known = refs.filter { GitHubLinks.isRepository(it.substringBefore('#')) && it.substringAfter('#').toIntOrNull() != null }
        if (demo || known.isEmpty()) return emptyMap()
        val fields = known.mapIndexed { i, ref ->
            val (owner, name) = ref.substringBefore('#').split('/')
            "t$i: repository(owner: \"$owner\", name: \"$name\") { issueOrPullRequest(number: ${ref.substringAfter('#')}) { " +
                "... on Issue { title } ... on PullRequest { title } } }"
        }
        val page = api.query("query { ${fields.joinToString(" ")} }", key = "people:titles:${known.joinToString(",")}", partial = true)
        return PeopleParse.titles(page.value, known)
    }

    /** what a repository is about, for the feed. The answer also tells which of them we starred */
    suspend fun repoCards(repos: List<String>): Map<String, RepoSummary> {
        val known = repos.filter(GitHubLinks::isRepository)
        if (demo) return known.mapNotNull { name -> PeopleDemo.card(name)?.let { name to it } }.toMap()
        if (known.isEmpty() || AppGraph.session.guest) return emptyMap()
        val account = Starred.account()
        val fields = known.mapIndexed { i, repo ->
            val (owner, name) = repo.split('/')
            "r$i: repository(owner: \"$owner\", name: \"$name\") { nameWithOwner description stargazerCount forkCount " +
                "isPrivate isFork isArchived viewerHasStarred primaryLanguage { name color } }"
        }
        val page = api.query("query { ${fields.joinToString(" ")} }", key = "people:cards:${known.joinToString(",")}", partial = true)
        val (cards, starred) = PeopleParse.repoCards(page.value, known)
        Starred.learn(account, starred, true, page.fetchedAt)
        Starred.learn(account, cards.keys - starred, false, page.fetchedAt)
        return cards
    }

    /** login -> do we follow them. Without those nobody can follow, like ourselves */
    suspend fun followed(logins: List<String>): Loaded<Map<String, Boolean>> {
        val known = logins.filter(PeopleRoutes::isLogin)
        if (demo) return now(known.associateWith { it in PeopleDemo.followed })
        if (known.isEmpty()) return now(emptyMap())
        val fields = known.mapIndexed { i, login -> "u$i: user(login: \"$login\") { viewerIsFollowing viewerCanFollow }" }
        val page = api.query("query { ${fields.joinToString(" ")} }", key = "people:followed:${known.joinToString(",")}", partial = true)
        return Loaded(PeopleParse.followed(page.value, known), page.fetchedAt, page.stale)
    }

    const val PAGE_SIZE = 50

    /** 1-based */
    suspend fun <T> page(path: String, page: Int, refresh: Boolean, parse: (String) -> List<T>): Loaded<ListPage<T>> {
        val sep = if ('?' in path) '&' else '?'
        return api.read("$path${sep}per_page=$PAGE_SIZE&page=$page", refresh) { ListPage(parse(it), PeopleParse.count(it) < PAGE_SIZE) }
    }

    fun reposPath(owner: String?, affiliation: String, sort: String): String = when {
        owner == null -> "/user/repos?affiliation=$affiliation&sort=$sort"
        // /users/{me}/repos hides the private ones
        isMe(owner) -> "/user/repos?affiliation=owner&sort=$sort"
        else -> "/users/${login(owner)}/repos?sort=$sort&type=owner"
    }

    fun orgReposPath(org: String, sort: String) = "/orgs/${login(org)}/repos?sort=$sort&type=all"
    fun starredPath(owner: String?) = if (owner == null) "/user/starred?sort=created" else "/users/${login(owner)}/starred?sort=created"
    fun followersPath(owner: String?) = if (owner == null) "/user/followers" else "/users/${login(owner)}/followers"
    fun followingPath(owner: String?) = if (owner == null) "/user/following" else "/users/${login(owner)}/following"
    fun orgsPath(owner: String?) = if (owner == null || isMe(owner)) "/user/orgs" else "/users/${login(owner)}/orgs"
    fun membersPath(org: String) = "/orgs/${login(org)}/members"
    fun publicMembersPath(org: String) = "/orgs/${login(org)}/public_members"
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

    /** 204 = starred, 404 = not */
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
                "discussionCategories(first: 25) { nodes { id name slug emoji isAnswerable } } } }",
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

    private const val SUMMARY = "number title updatedAt upvoteCount isAnswered author { __typename login } comments { totalCount } " +
        "category { name emoji } labels(first: 10) { nodes { name color } }"

    // where the next page of a list starts, by list and page
    private val cursors = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** [query] takes \$after, [vars] is everything else */
    private suspend fun discussionPage(key: String, page: Int, query: String, repository: String?, vars: JsonObjectBuilder.() -> Unit): Loaded<Chunk<DiscussionSummary>> {
        val account = AppGraph.session.account
        val after = if (page == 1) null else cursors["$account:$key#$page"] ?: return now(Chunk(emptyList(), more = false))
        val answer = api.query(query, buildJsonObject { vars(); put("after", after) }, if (page == 1) key else "$key:$page")
        val next = PeopleParse.nextDiscussions(answer.value)
        if (next != null) cursors["$account:$key#${page + 1}"] = next
        return Loaded(Chunk(PeopleParse.discussions(answer.value, repository), more = next != null), answer.fetchedAt, answer.stale)
    }

    suspend fun discussions(repository: String, categoryId: String?, page: Int, closed: Boolean = false): Loaded<Chunk<DiscussionSummary>> {
        if (demo) return now(Chunk(PeopleDemo.discussions(repository, categoryId).filter { (it.number in PeopleDemo.closedDiscussions) == closed }, more = false))
        val (owner, name) = repo(repository).split('/')
        return discussionPage(
            "people:discussions:$repository:${categoryId.orEmpty()}:${if (closed) "closed" else "open"}", page,
            "query(\$owner: String!, \$name: String!, \$category: ID, \$states: [DiscussionState!], \$after: String) { repository(owner: \$owner, name: \$name) { " +
                "discussions(first: 40, after: \$after, categoryId: \$category, states: \$states, orderBy: { field: UPDATED_AT, direction: DESC }) { pageInfo { hasNextPage endCursor } nodes { $SUMMARY } } } }",
            repository,
        ) { put("owner", owner); put("name", name); put("category", categoryId); put("states", if (closed) "CLOSED" else "OPEN") }
    }

    /** what the maintainers keep on top, up to four */
    suspend fun pinnedDiscussions(repository: String, refresh: Boolean): Loaded<List<DiscussionSummary>> {
        if (demo) return now(PeopleDemo.discussions(repository, null).filter { it.number in PeopleDemo.pinnedDiscussions })
        if (AppGraph.session.guest) return now(emptyList())
        val (owner, name) = repo(repository).split('/')
        val page = api.query(
            "query(\$owner: String!, \$name: String!) { repository(owner: \$owner, name: \$name) { pinnedDiscussions(first: 4) { nodes { gradientStopColors discussion { $SUMMARY } } } } }",
            buildJsonObject { put("owner", owner); put("name", name) }, "people:pinned-discussions:$repository",
        )
        return Loaded(PeopleParse.pinnedDiscussions(page.value, repository), page.fetchedAt, page.stale)
    }

    /** started, commented on or mentioned in */
    suspend fun myDiscussions(page: Int): Loaded<Chunk<DiscussionSummary>> {
        if (demo) return now(Chunk(PeopleDemo.discussions("example/reef", null), more = false))
        return discussionPage(
            "people:discussions:@me", page,
            "query(\$after: String) { search(query: \"involves:@me sort:updated-desc\", type: DISCUSSION, first: 40, after: \$after) { pageInfo { hasNextPage endCursor } nodes { " +
                "... on Discussion { $SUMMARY repository { nameWithOwner } } } } }",
            null,
        ) {}
    }

    /** notifications name a discussion only by its title. null if none is called exactly that */
    suspend fun discussionTitled(repository: String, title: String): Loaded<Int?> {
        if (demo) return now(PeopleDemo.discussions(repository, null).firstOrNull { it.title == title }?.number)
        // words only, a colon or a quote would mean something else to the search
        val words = title.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val answer = api.query(
            "query(\$q: String!) { search(query: \$q, type: DISCUSSION, first: 20) { nodes { ... on Discussion { $SUMMARY repository { nameWithOwner } } } } }",
            buildJsonObject { put("q", "repo:${repo(repository)} in:title sort:updated-desc $words") }, "people:discussion-titled:$repository#0:$title",
        )
        return Loaded(PeopleParse.discussions(answer.value, null).firstOrNull { it.title.trim() == title.trim() }?.number, answer.fetchedAt, answer.stale)
    }

    private const val REACTIONS = "viewerCanReact lastEditedAt reactionGroups { content viewerHasReacted reactors { totalCount } }"
    private const val COMMENT = "id body createdAt isAnswer upvoteCount viewerHasUpvoted viewerCanUpvote viewerCanMarkAsAnswer " +
        "viewerCanUnmarkAsAnswer viewerCanUpdate viewerCanDelete url isMinimized minimizedReason authorAssociation author { __typename login } $REACTIONS"
    private const val WITH_REPLIES = "nodes { $COMMENT replies(first: 50) { totalCount nodes { $COMMENT } } }"

    suspend fun discussion(repository: String, number: Int, refresh: Boolean): Loaded<Discussion> {
        if (demo) return now(PeopleDemo.discussion(repository, number))
        val (owner, name) = repo(repository).split('/')
        val page = api.query(
            "query(\$owner: String!, \$name: String!, \$number: Int!) { repository(owner: \$owner, name: \$name) { viewerPermission " +
                "discussion(number: \$number) { id number title body createdAt upvoteCount viewerHasUpvoted viewerCanUpvote " +
                "isAnswered locked closed stateReason viewerCanUpdate viewerCanClose viewerCanReopen viewerCanDelete author { __typename login } category { name emoji isAnswerable } labels(first: 20) { nodes { name color } } $REACTIONS " +
                "poll { question totalVoteCount options(first: 20) { nodes { option totalVoteCount } } } " +
                // the newest too, otherwise an own comment never shows up in a long one
                "comments(first: 60) { totalCount $WITH_REPLIES } newest: comments(last: 15) { $WITH_REPLIES } } } }",
            buildJsonObject { put("owner", owner); put("name", name); put("number", number) },
            "people:discussion:$repository#$number",
        )
        return Loaded(PeopleParse.discussion(page.value, repository) ?: throw GitHubException(404, "Not found"), page.fetchedAt, page.stale)
    }

    fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

    /** for things without an API */
    fun web(path: String) = "https://github.com$path"
}
