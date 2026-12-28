package io.github.professorengineergit.tentako.features.repos

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// demo answers come from [ReposDemo]. everything goes through the shared client (cache, offline, rate limits)
object ReposSource {
    const val PAGE = 30
    private val api get() = AppGraph.api
    internal val demo get() = AppGraph.session.demo

    private fun <T> now(value: T) = Loaded(value, System.currentTimeMillis(), null)
    private fun q(text: String) = URLEncoder.encode(text, "UTF-8")
    private fun p(path: String) = RepoPaths.encodePath(path)

    /** null if the copy doesn't have it, or can't be read */
    private suspend fun <T> copied(repo: String, read: OfflineRepos.(OfflineRepos.Saved) -> T?): Pair<T, Long>? {
        val saved = AppGraph.offline.find(repo) ?: return null
        return withContext(Dispatchers.IO) { runCatching { AppGraph.offline.read(saved) }.getOrNull() }?.let { it to saved.savedAt }
    }

    private fun about(saved: OfflineRepos.Saved): Repo? = saved.about?.let { runCatching { ReposJson.repo(it) }.getOrNull() }

    suspend fun repo(repo: String, refresh: Boolean): Loaded<Repo> {
        if (demo) return now(ReposDemo.repo(repo))
        return OfflineRepos.orCopy({ copied(repo) { about(it) } }) { api.read("/repos/$repo", refresh, parse = ReposJson::repo) }
    }

    /** (path, markdown), null if no README */
    suspend fun readme(repo: String, refresh: Boolean): Loaded<Pair<String, String>?> {
        if (demo) return now("README.md" to ReposDemo.readme)
        return try {
            // GitHub shows the one of the default branch, another branch may be the saved one
            OfflineRepos.orCopy<Pair<String, String>?>({ copied(repo) { saved -> if ((about(saved)?.defaultBranch ?: saved.ref) == saved.ref) readme(repo) else null } }) {
                api.read("/repos/$repo/readme", refresh) { ReposJson.readme(it) }
            }
        } catch (e: GitHubException) {
            if (e.code == 404) now(null) else throw e
        }
    }

    /** contributing, license and the like. The folders are only asked when there are any */
    suspend fun papers(repo: String, branch: String, refresh: Boolean): Loaded<List<Paper>> {
        fun files(folder: Loaded<Contents>) = (folder.value as? Contents.Folder)?.entries.orEmpty()
        val root = try {
            contents(repo, branch, "", refresh)
        } catch (e: GitHubException) {
            // nothing committed yet
            if (e.code == 404 || e.code == 409) return now(emptyList()) else throw e
        }
        val entries = files(root)
        // guests have 60 requests an hour
        val folders = if (AppGraph.session.guest) emptyList() else RepoPapers.folders.filter { name -> entries.any { it.type == EntryType.DIR && it.path == name } }
        val all = entries + coroutineScope { folders.map { async { files(contents(repo, branch, it, refresh)) } }.awaitAll() }.flatten()
        return Loaded(RepoPapers.find(all.filter { it.type == EntryType.FILE }.map { it.path }), root.fetchedAt, root.stale)
    }

    suspend fun paper(repo: String, branch: String, path: String, refresh: Boolean): Loaded<String> {
        val file = contents(repo, branch, path, refresh)
        return Loaded((file.value as? Contents.File)?.blob?.bytes?.decodeToString().orEmpty(), file.fetchedAt, file.stale)
    }

    suspend fun languages(repo: String, refresh: Boolean): Loaded<List<Pair<String, Long>>> =
        if (demo) now(ReposDemo.languages()) else api.read("/repos/$repo/languages", refresh, parse = ReposJson::languages)

    /** (issues, PRs), throws instead of returning 0 */
    suspend fun counts(repo: String): Loaded<Pair<Int, Int>?> {
        if (demo) return Loaded(23 to 4, System.currentTimeMillis(), null)
        val (owner, name) = repo.split('/')
        val answer = api.query(
            "query(\$o: String!, \$n: String!) { repository(owner: \$o, name: \$n) { issues(states: OPEN) { totalCount } pullRequests(states: OPEN) { totalCount } } }",
            buildJsonObject { put("o", owner); put("n", name) },
            "repo-counts:$repo",
        )
        val counts = ReposJson.counts(answer.value) ?: throw java.io.IOException("No counts for $repo")
        return Loaded(counts, answer.fetchedAt, answer.stale)
    }

    private val repoName = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")

    /** one query for many repos, deleted ones are left out */
    suspend fun summaries(names: List<String>): List<RepoSummary> {
        val valid = names.filter { repoName.matches(it) }.distinct().take(40)
        if (demo || valid.isEmpty()) return emptyList()
        return batch(valid)
    }

    private suspend fun batch(names: List<String>): List<RepoSummary> {
        val fields = "nameWithOwner description stargazerCount forkCount isPrivate isFork isArchived pushedAt primaryLanguage { name } owner { avatarUrl }"
        val body = names.mapIndexed { i, n -> val (o, r) = n.split('/'); "r$i: repository(owner: \"$o\", name: \"$r\") { $fields }" }.joinToString(" ")
        val answer = api.query("query { $body }", key = "repo-summaries:${names.sorted().joinToString(",")}", partial = true)
        return ReposJson.summaries(answer.value)
    }

    // 204 = starred, 404 = not
    suspend fun isStarred(repo: String): Boolean {
        val (account, asked) = Starred.account() to System.currentTimeMillis()
        val starred = if (demo) repo in ReposDemo.starred else try {
            api.read("/user/starred/$repo", refresh = true) { true }.value
        } catch (e: GitHubException) {
            if (e.code == 404) false else throw e
        }
        Starred.learn(account, listOf(repo), starred, asked)
        return starred
    }

    // 404 = not watching, i.e. "participating and @mentions"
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
        return OfflineRepos.orCopy({ copied(repo) { contents(repo, ref, path) } }) {
            api.read("/repos/$repo/contents$at?ref=${q(ref)}", refresh, parse = ReposJson::contents)
        }
    }

    suspend fun tree(repo: String, ref: String, refresh: Boolean): Loaded<FileTree> {
        if (demo) return now(FileTree(ReposDemo.paths(), false))
        return OfflineRepos.orCopy({ copied(repo) { saved -> if (saved.ref == ref) FileTree(paths(repo), false) else null } }) {
            api.read("/repos/$repo/git/trees/${q(ref)}?recursive=1", refresh, parse = ReposJson::tree)
        }
    }

    // contents API leaves out files > 1 MB
    suspend fun rawText(repo: String, ref: String, path: String): Loaded<String> {
        if (demo) return now("")
        return OfflineRepos.orCopy({ copied(repo) { text(repo, ref, path) } }) {
            api.read("/repos/$repo/contents/${p(path)}?ref=${q(ref)}", accept = GitHubApi.RAW) { it }
        }
    }

    // for links that survive the branch moving
    suspend fun commitSha(repo: String, ref: String): String? {
        if (RepoPaths.looksLikeSha(ref) && ref.length == 40) return ref
        if (demo) return ReposDemo.commits().first().sha
        return try {
            api.read("/repos/$repo/commits/${q(ref)}", accept = "application/vnd.github.sha") { it.trim() }.value.takeIf { RepoPaths.looksLikeSha(it) }
        } catch (_: java.io.IOException) {
            null
        }
    }

    /** where a commit would land, asked fresh in one go. [source] = file it starts from, [target] = path that must be free */
    suspend fun commitTarget(repo: String, ref: String, source: String? = null, target: String? = null, newBranch: String? = null): CommitTarget {
        val (owner, name) = repo.split('/')
        val vars = mutableMapOf("o" to owner, "n" to name, "head" to "refs/heads/$ref", "ref" to ref)
        val parts = mutableListOf(
            "id", "branch: ref(qualifiedName: \$head) { target { oid } }",
            "any: object(expression: \$ref) { ... on Commit { oid } ... on Tag { target { oid } } }",
        )
        newBranch?.let { vars["fresh"] = "refs/heads/$it"; parts += "fresh: ref(qualifiedName: \$fresh) { name }" }
        source?.let { vars["folder"] = "$ref:" + it.substringBeforeLast('/', ""); parts += "folder: object(expression: \$folder) { ... on Tree { entries { name oid mode size } } }" }
        target?.let {
            vars["taken"] = "$ref:$it"
            parts += "taken: object(expression: \$taken) { oid }"
            CommitTarget.parents(it, source).forEachIndexed { i, folder ->
                vars["parent$i"] = "$ref:$folder"
                parts += "parent$i: object(expression: \$parent$i) { __typename }"
            }
        }
        val declared = vars.keys.joinToString(", ") { "\$$it: String!" }
        val answer = api.query(
            "query($declared) { repository(owner: \$o, name: \$n) { ${parts.joinToString(" ")} } }",
            buildJsonObject { vars.forEach { (k, v) -> put(k, v) } }, key = null,
        )
        return CommitTarget.parse(answer.value, source)
    }

    suspend fun blob(repo: String, oid: String): ByteArray =
        api.read("/repos/$repo/git/blobs/$oid") { ReposJson.blob(it) }.value ?: throw java.io.IOException("Empty blob")

    /** commits only go to branches, not to tags or single commits */
    suspend fun isBranch(repo: String, ref: String): Boolean {
        if (demo) return true
        if (RepoPaths.looksLikeSha(ref) && ref.length == 40) return false
        return try {
            api.read("/repos/$repo/git/ref/heads/${p(ref)}") { true }.value
        } catch (e: GitHubException) {
            if (e.code == 404) false else throw e
        }
    }

    /** branch/tag names can contain slashes, so ask GitHub which names match. empty = default branch */
    suspend fun resolve(repo: String, segments: List<String>): Pair<String, List<String>> {
        if (segments.isEmpty()) return repo(repo, false).value.defaultBranch to emptyList()
        if (segments.size == 1 || RepoPaths.looksLikeSha(segments[0])) return segments[0] to segments.drop(1)
        val candidates = if (demo) ReposDemo.branches(repo).map { it.name } + ReposDemo.tags().map { it.name }
        else listOf("heads", "tags").flatMap { kind ->
            runCatching { api.read("/repos/$repo/git/matching-refs/$kind/${p(segments[0])}", parse = ReposJson::refNames).value }.getOrDefault(emptyList())
        }
        return RepoPaths.splitRef(segments, candidates.ifEmpty { listOfNotNull(AppGraph.offline.find(repo)?.ref) })
    }

    suspend fun branches(repo: String, page: Int, refresh: Boolean): Loaded<List<Branch>> =
        if (demo) now(if (page == 1) ReposDemo.branches(repo) else emptyList())
        else api.read("/repos/$repo/branches?per_page=$PAGE&page=$page", refresh, parse = ReposJson::branches)

    suspend fun tags(repo: String, page: Int, refresh: Boolean): Loaded<List<Tag>> =
        if (demo) now(if (page == 1) ReposDemo.tags() else emptyList())
        else api.read("/repos/$repo/tags?per_page=$PAGE&page=$page", refresh, parse = ReposJson::tags)

    /** the default branch first, wherever GitHub sorts it. with [details] also who touched them last, and when */
    suspend fun branchList(repo: String, page: Int, refresh: Boolean, details: Boolean): Loaded<List<Branch>> {
        val loaded = branches(repo, page, refresh)
        var list = loaded.value
        if (page == 1) quietly { repo(repo, false).value.defaultBranch }?.let { default ->
            val first = list.firstOrNull { it.name == default }
                ?: if (demo || list.size < PAGE) null else quietly { api.read("/repos/$repo/branches/${p(default)}", refresh) { ReposJson.branches("[$it]").first() }.value }
            if (first != null) list = listOf(first) + list.filter { it.name != default }
        }
        if (!details) return Loaded(list, loaded.fetchedAt, loaded.stale)
        val more = refDetails(repo, "refs/heads/", list.map { it.name })
        return Loaded(list.map { it.copy(detail = more[it.name]) }, loaded.fetchedAt, loaded.stale)
    }

    suspend fun tagList(repo: String, page: Int, refresh: Boolean): Loaded<List<Tag>> {
        val loaded = tags(repo, page, refresh)
        val more = refDetails(repo, "refs/tags/", loaded.value.map { it.name })
        return Loaded(loaded.value.map { it.copy(detail = more[it.name]) }, loaded.fetchedAt, loaded.stale)
    }

    /** empty without an account or when GitHub refuses, the names are enough then */
    private suspend fun refDetails(repo: String, prefix: String, names: List<String>): Map<String, RefDetail> {
        if (demo) return ReposDemo.refDetails(names)
        if (names.isEmpty() || AppGraph.session.guest) return emptyMap()
        val (owner, name) = repo.split('/')
        val pull = if (prefix == "refs/heads/") "associatedPullRequests(first: 1, states: OPEN) { nodes { number } }" else ""
        val commit = "... on Commit { committedDate author { name user { login } } }"
        val fields = names.indices.joinToString(" ") { "r$it: ref(qualifiedName: \$r$it) { target { $commit ... on Tag { target { $commit } } } $pull }" }
        return quietly {
            val answer = api.query(
                "query(\$o: String!, \$n: String!, ${names.indices.joinToString(", ") { "\$r$it: String!" }}) { repository(owner: \$o, name: \$n) { $fields } }",
                buildJsonObject { put("o", owner); put("n", name); names.forEachIndexed { i, ref -> put("r$i", prefix + ref) } },
                "repos:ref-details:$repo:$prefix:${names.hashCode()}", partial = true,
            )
            ReposJson.refDetails(answer.value, names)
        }.orEmpty()
    }

    /** branch or tag names with [text] in them, on whatever page they are. without an account only those that start with it */
    suspend fun findRefs(repo: String, tags: Boolean, text: String): List<String> {
        if (demo) return (if (tags) ReposDemo.tags().map { it.name } else ReposDemo.branches(repo).map { it.name }).filter { it.contains(text, ignoreCase = true) }
        val kind = if (tags) "tags" else "heads"
        if (AppGraph.session.guest) return api.read("/repos/$repo/git/matching-refs/$kind/${p(text)}", parse = ReposJson::refNames).value.take(100)
        val (owner, name) = repo.split('/')
        val answer = api.query(
            "query(\$o: String!, \$n: String!, \$p: String!, \$q: String!) { repository(owner: \$o, name: \$n) { refs(refPrefix: \$p, query: \$q, first: 50) { nodes { name } } } }",
            buildJsonObject { put("o", owner); put("n", name); put("p", "refs/$kind/"); put("q", text) }, key = null,
        )
        return ReposJson.foundRefs(answer.value)
    }

    /** what GitHub calls latest, not always the newest. null if there is none */
    suspend fun latestTag(repo: String, refresh: Boolean): Loaded<String?> = try {
        val r = release(repo, null, refresh)
        Loaded(r.value.tag, r.fetchedAt, r.stale)
    } catch (e: GitHubException) {
        if (e.code == 404) now(null) else throw e
    }

    /** extras a screen can do without */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun commits(repo: String, ref: String, path: String, page: Int, refresh: Boolean): Loaded<List<CommitItem>> {
        if (demo) return now(if (page == 1) ReposDemo.commits() else emptyList())
        val pathPart = if (path.isEmpty()) "" else "&path=${q(path)}"
        return api.read("/repos/$repo/commits?sha=${q(ref)}$pathPart&per_page=$PAGE&page=$page", refresh, parse = ReposJson::commits)
    }

    suspend fun releases(repo: String, page: Int, refresh: Boolean): Loaded<List<Release>> =
        if (demo) now(if (page == 1) ReposDemo.releases() else emptyList())
        else api.read("/repos/$repo/releases?per_page=$PAGE&page=$page", refresh, parse = ReposJson::releases)

    suspend fun licensePath(repo: String): String =
        api.read("/repos/$repo/license", false) { Json.parseToJsonElement(it).jsonObject["path"]!!.jsonPrimitive.content }.value

    /** null tag = latest */
    suspend fun release(repo: String, tag: String?, refresh: Boolean): Loaded<Release> {
        if (demo) return now(ReposDemo.releases().firstOrNull { it.tag == tag } ?: ReposDemo.releases().first())
        val path = if (tag == null) "/repos/$repo/releases/latest" else "/repos/$repo/releases/tags/${p(tag)}"
        return api.read(path, refresh, parse = ReposJson::release)
    }

    /** drafts have no tag to ask for yet */
    suspend fun release(repo: String, id: Long, refresh: Boolean): Loaded<Release> =
        if (demo) now(ReposDemo.releases().first { it.id == id }) else api.read("/repos/$repo/releases/$id", refresh, parse = ReposJson::release)

    suspend fun people(repo: String, section: RepoSection, page: Int, refresh: Boolean): Loaded<List<Person>> {
        if (demo) return now(if (page > 1) emptyList() else if (section == RepoSection.STARGAZERS) ReposDemo.stargazers() else ReposDemo.people())
        return when (section) {
            RepoSection.FORKS -> api.read("/repos/$repo/forks?sort=stargazers&per_page=$PAGE&page=$page", refresh) { body ->
                ReposJson.forks(body).map { Person(it.fullName, it.ownerAvatar, contributions = it.stars) }
            }
            RepoSection.WATCHERS -> api.read("/repos/$repo/subscribers?per_page=$PAGE&page=$page", refresh, parse = ReposJson::people)
            RepoSection.STARGAZERS -> api.read("/repos/$repo/stargazers?per_page=$PAGE&page=$page", refresh, "application/vnd.github.star+json", ReposJson::stargazers)
            else -> api.read("/repos/$repo/contributors?per_page=$PAGE&page=$page", refresh, parse = ReposJson::people)
        }
    }

    private const val STARGAZERS = "query(\$owner: String!, \$name: String!, \$after: String) { repository(owner: \$owner, name: \$name) { " +
        "stargazers(first: $PAGE, after: \$after, orderBy: {field: STARRED_AT, direction: DESC}) { pageInfo { hasNextPage endCursor } edges { starredAt node { login avatarUrl } } } } }"

    /** newest first, which the plain list can't do. the second value is where the next page starts */
    suspend fun newestStargazers(repo: String, after: String?): Pair<Loaded<Chunk<Person>>, String?> {
        val (owner, name) = repo.split('/')
        val variables = buildJsonObject { put("owner", owner); put("name", name); put("after", after) }
        val loaded = api.query(STARGAZERS, variables, key = "repos:stargazers:$repo:${after.orEmpty()}")
        val (people, next) = ReposJson.newestStargazers(loaded.value)
        return Loaded(Chunk(people, more = next != null), loaded.fetchedAt, loaded.stale) to next
    }

    /** with everybody named in a commit at the end of the last page. Whoever is on an earlier one is left out by the list */
    suspend fun contributors(repo: String, page: Int, refresh: Boolean): Loaded<Chunk<Person>> {
        val loaded = people(repo, RepoSection.CONTRIBUTORS, page, refresh)
        val more = loaded.value.size >= PAGE
        return Loaded(Chunk(if (more || demo) loaded.value else withCoAuthors(loaded.value, coAuthors(repo)), more = more), loaded.fetchedAt, loaded.stale)
    }

    private const val AUTHORS = "query(\$owner: String!, \$name: String!, \$after: String) { repository(owner: \$owner, name: \$name) { defaultBranchRef { target { ... on Commit { " +
        "history(first: 100, after: \$after) { pageInfo { hasNextPage endCursor } nodes { authors(first: 10) { nodes { user { login avatarUrl } } } } } } } } } }"
    private const val AUTHOR_PAGES = 5

    /** GitHub's own list only knows who committed, not who is named in a commit. From the newest commits, a list without them is better than none */
    private suspend fun coAuthors(repo: String): List<Person> {
        if (AppGraph.session.guest) return emptyList()
        val (owner, name) = repo.split('/')
        val pages = mutableListOf<List<Person>>()
        var after: String? = null
        try {
            do {
                val variables = buildJsonObject { put("owner", owner); put("name", name); put("after", after) }
                val (people, next) = ReposJson.commitAuthors(api.query(AUTHORS, variables, key = "repos:authors:$repo:${after.orEmpty()}", partial = true).value)
                pages += people
                after = next
            } while (after != null && pages.size < AUTHOR_PAGES)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        // a number from only some of the commits would be wrong
        return pages.flatten().groupBy { it.login.lowercase() }.values.map { same -> same.first().copy(contributions = same.size.takeIf { after == null }) }
    }

    internal fun withCoAuthors(people: List<Person>, authors: List<Person>): List<Person> {
        val known = people.mapTo(HashSet()) { it.login.lowercase() }
        return people + authors.filter { it.login.lowercase() !in known }.sortedByDescending { it.contributions ?: 0 }
    }

    suspend fun pulls(repo: String, state: String, sort: String, page: Int, refresh: Boolean): Loaded<List<PullItem>> {
        if (demo) return now(if (page == 1) ReposDemo.pulls(state) else emptyList())
        val direction = if (sort == "created-asc") "asc" else "desc"
        val by = if (sort == "created-asc") "created" else sort
        return api.read("/repos/$repo/pulls?state=$state&sort=$by&direction=$direction&per_page=$PAGE&page=$page", refresh, parse = ReposJson::pulls)
    }

    suspend fun myRepos(refresh: Boolean): Loaded<List<RepoSummary>> =
        if (demo) now(ReposDemo.repos.take(4)) else if (AppGraph.session.guest) now(emptyList()) else api.read("/user/repos?sort=pushed&per_page=$EXPLORE_ROWS", refresh, parse = ReposJson::repos)

    suspend fun starredRepos(refresh: Boolean): Loaded<List<RepoSummary>> {
        if (demo) return now(ReposDemo.repos.filter { it.fullName in ReposDemo.starred })
        if (AppGraph.session.guest) return now(emptyList())
        val account = Starred.account()
        val loaded = api.read("/user/starred?per_page=$EXPLORE_ROWS", refresh, parse = ReposJson::repos)
        Starred.learn(account, loaded.value.map { it.fullName }, true, loaded.fetchedAt)
        return loaded
    }

    /** rows of a section on Explore */
    const val EXPLORE_ROWS = 10

    /** how many (starred, own) there are in all, the lists on Explore show only the first few */
    suspend fun totals(): Loaded<Pair<Int, Int>?> {
        if (demo) return now(ReposDemo.repos.count { it.fullName in ReposDemo.starred } to 4)
        if (AppGraph.session.guest) return now(null)
        val answer = api.query("{ viewer { starredRepositories { totalCount } repositories(ownerAffiliations: [OWNER, COLLABORATOR, ORGANIZATION_MEMBER]) { totalCount } } }", key = "repos:totals")
        return Loaded(ReposJson.totals(answer.value), answer.fetchedAt, answer.stale)
    }

    suspend fun orgs(refresh: Boolean): Loaded<List<Person>> =
        if (demo) now(listOf(Person("example", null, isOrganization = true)))
        else api.read("/user/orgs?per_page=100", refresh) { body -> ReposJson.people(body).map { it.copy(isOrganization = true) } }

    suspend fun gitignoreTemplates(): Loaded<List<String>> =
        if (demo) now(listOf("Android", "Gradle", "Java", "Kotlin", "Node", "Python", "Rust"))
        else api.read("/gitignore/templates") { GitHubApi.decoder.decodeFromString<List<String>>(it) }

    /** (key, name) */
    suspend fun licenses(): Loaded<List<Pair<String, String>>> =
        if (demo) now(listOf("mit" to "MIT License", "apache-2.0" to "Apache License 2.0", "gpl-3.0" to "GNU General Public License v3.0"))
        else api.read("/licenses?per_page=100", parse = ReposJson::licenses)

    /** commits the fork is behind its parent on the same branch, null if unknown */
    suspend fun behindParent(repo: String, parent: String, branch: String, refresh: Boolean): Int? {
        if (demo) return if (repo.startsWith("you/")) 3 else 0
        return runCatching {
            val base = parent.substringBefore('/') + ":" + branch
            api.read("/repos/$repo/compare/${java.net.URLEncoder.encode(base, "UTF-8")}...${java.net.URLEncoder.encode(branch, "UTF-8")}?per_page=1&page=2", refresh) {
                (GitHubApi.decoder.parseToJsonElement(it) as kotlinx.serialization.json.JsonObject)["behind_by"]?.toString()?.toIntOrNull()
            }.value
        }.getOrNull()
    }

    suspend fun exists(repo: String): Boolean {
        if (demo) return ReposDemo.repos.any { it.fullName.equals(repo, ignoreCase = true) }
        return try {
            api.read("/repos/$repo", refresh = true) { true }.value
        } catch (e: GitHubException) {
            if (e.code == 404) false else throw e
        }
    }

    suspend fun repoJson(repo: String, refresh: Boolean): Loaded<kotlinx.serialization.json.JsonObject> =
        if (demo) now(ReposDemo.settingsJson(repo))
        else api.read("/repos/$repo", refresh) { GitHubApi.decoder.parseToJsonElement(it) as kotlinx.serialization.json.JsonObject }

    suspend fun collaborators(repo: String, page: Int, refresh: Boolean): Loaded<List<Person>> =
        if (demo) now(if (page == 1) ReposDemo.people().take(2) else emptyList())
        else api.read("/repos/$repo/collaborators?per_page=$PAGE&page=$page", refresh, parse = ReposJson::people)

    suspend fun invitations(repo: String, refresh: Boolean): Loaded<List<Invited>> =
        if (demo) now(emptyList()) else api.readAll("/repos/$repo/invitations?per_page=100", refresh, maxPages = 2, parse = ReposJson::invitations)

    suspend fun viewer(): String? = if (demo) "you" else runCatching { api.viewer() }.getOrNull()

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
            SearchScope.COMMITS -> api.read(path, refresh, parse = { ReposJson.searchCommits(it, written = sort == "author-date:desc") })
            SearchScope.DISCUSSIONS -> searchDiscussions(query, sort, page)
        }
    }

    // discussions only searchable via GraphQL; cursor per query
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

    // adds matched fragments to code search results
    const val TEXT_MATCH = "application/vnd.github.text-match+json"
}
