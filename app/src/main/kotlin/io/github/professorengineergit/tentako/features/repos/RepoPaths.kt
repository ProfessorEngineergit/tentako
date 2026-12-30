package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.GitHubLinks
import java.net.URLDecoder

enum class CodeKind(val key: String) {
    TREE("tree"), BLOB("blob"), BLAME("blame"), COMMITS("commits"),
    /** path is the file */
    EDIT("edit"),
    /** path is the folder */
    NEW("new");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

private val fullSha = Regex("[0-9a-f]{40}")

/** a branch or tag as it is, a commit as short as GitHub shows it */
internal fun shownRef(ref: String): String = if (fullSha.matches(ref)) ref.take(7) else ref

/** keys = github.com's `type=` values */
enum class SearchScope(val key: String) {
    REPOSITORIES("repositories"), ISSUES("issues"), CODE("code"), COMMITS("commits"), DISCUSSIONS("discussions"), USERS("users");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?: when (key?.lowercase()) {
                "pullrequests", "pulls", "prs" -> ISSUES
                else -> null
            }
    }
}

/** `#L12` or `#L12-L20` */
data class LineRange(val first: Int, val last: Int = first) {
    /** null when all of it lies past the end */
    fun within(count: Int): LineRange? = if (first > count) null else LineRange(first, minOf(last, count))

    val anchor: String get() = if (first == last) "#L$first" else "#L$first-L$last"

    companion object {
        private val pattern = Regex("#?L(\\d+)(?:C\\d+)?(?:-L(\\d+)(?:C\\d+)?)?")

        fun parse(text: String?): LineRange? {
            val match = text?.let { pattern.matchEntire(it.trim()) } ?: return null
            val a = match.groupValues[1].toIntOrNull() ?: return null
            val b = match.groupValues[2].toIntOrNull() ?: a
            if (a < 1 || b < 1) return null
            return LineRange(minOf(a, b), maxOf(a, b))
        }
    }
}

/**
 * Paths, saved with the back stack:
 * - `[]` explore, `["settings"]`, `["search", scope, query]`, `["new"]`, `["new", org]`
 * - `["owner/repo"]`, `["owner/repo", "settings"]`, `["owner/repo", section]`, `["owner/repo", "releases", "tag", tag]`
 * - `["owner/repo", kind, ref, ...path]` for code (tree, blob, commits, edit, new)
 *
 * A ref can contain slashes, so it's always one element. Empty ref = not known yet: from a
 * github.com link ref and path can't be told apart without asking GitHub, see [splitRef].
 * File paths may end with `#L12` / `#L12-L20`.
 */
sealed interface RepoPage {
    data object Explore : RepoPage
    /** [list]: one of the own lists, as links name it */
    data class Stars(val list: String? = null) : RepoPage
    data object Rising : RepoPage
    /** the followed ones with their newest version */
    data object Apps : RepoPage
    /** [owner] is an account, or a repository if there is a slash. null = your own and your organizations' */
    data class Projects(val owner: String? = null, val org: Boolean = false) : RepoPage
    /** all of them, or those in one repository */
    data class Bookmarks(val repo: String? = null) : RepoPage
    data class Project(val id: String) : RepoPage
    data class ProjectLink(val owner: String, val number: Int, val org: Boolean) : RepoPage
    data object Settings : RepoPage
    data class Search(val scope: SearchScope, val query: String) : RepoPage
    data class Repository(val repo: String) : RepoPage
    data class Code(
        val repo: String,
        val kind: CodeKind,
        /** null = unknown, then [segments] hold ref + path. "" = default branch */
        val ref: String?,
        val segments: List<String>,
        val lines: LineRange? = null,
    ) : RepoPage {
        val path: String get() = segments.joinToString("/")
    }
    data class Section(val repo: String, val section: RepoSection) : RepoPage
    /** [draft] is the id, drafts have no tag to ask for yet */
    data class Release(val repo: String, val tag: String?, val draft: Long? = null) : RepoPage
    data class CreateRepo(val owner: String?) : RepoPage
    data class RepoSettings(val repo: String) : RepoPage
    data class Wiki(val repo: String, val page: String?) : RepoPage
    data class Security(val repo: String) : RepoPage
    data class Insights(val repo: String) : RepoPage
    data class NewRelease(val repo: String) : RepoPage
}

enum class RepoSection(val key: String) {
    PULLS("pulls"), RELEASES("releases"), BRANCHES("branches"), TAGS("tags"),
    CONTRIBUTORS("contributors"), FORKS("forks"), STARGAZERS("stargazers"), WATCHERS("watchers");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

object RepoPaths {
    const val LATEST = "latest"
    const val NEW = "new"

    fun decode(path: List<String>): RepoPage? {
        if (path.isEmpty()) return RepoPage.Explore
        val head = path[0]
        if (head == "settings" && path.size == 1) return RepoPage.Settings
        if (head == "stars" && path.size <= 2) return RepoPage.Stars(path.getOrNull(1))
        if (head == "rising" && path.size == 1) return RepoPage.Rising
        if (head == "apps" && path.size == 1) return RepoPage.Apps
        if (head == "projects" && path.size == 1) return RepoPage.Projects()
        if (head == "projects" && path.size == 3) return when {
            path[1] == "repo" && GitHubLinks.isRepository(path[2]) -> RepoPage.Projects(path[2])
            path[1] in setOf("org", "user") && GitHubLinks.isLogin(path[2]) -> RepoPage.Projects(path[2], path[1] == "org")
            else -> null
        }
        if (head == "bookmarks" && path.size == 1) return RepoPage.Bookmarks()
        if (head == "bookmarks" && path.size == 2 && GitHubLinks.isRepository(path[1])) return RepoPage.Bookmarks(path[1])
        if (head == "project" && path.size == 2 && path[1].matches(Regex("[A-Za-z0-9_=-]+"))) return RepoPage.Project(path[1])
        if (head == "project" && path.size == 4 && path[1] in setOf("org", "user") && GitHubLinks.isLogin(path[2])) {
            path[3].toIntOrNull()?.takeIf { it > 0 }?.let { return RepoPage.ProjectLink(path[2], it, path[1] == "org") }
        }
        if (head == NEW) return RepoPage.CreateRepo(path.getOrNull(1)?.takeIf(GitHubLinks::isLogin))
        if (head == "search") {
            val scope = SearchScope.of(path.getOrNull(1)) ?: SearchScope.REPOSITORIES
            return RepoPage.Search(scope, path.getOrNull(2).orEmpty())
        }
        if (!GitHubLinks.isRepository(head)) return null
        if (path.size == 1) return RepoPage.Repository(head)
        CodeKind.of(path[1])?.let { kind ->
            val ref = path.getOrNull(2)
            var rest = path.drop(3)
            val lines = rest.lastOrNull()?.takeIf { it.startsWith("#") }?.let(LineRange::parse)
            if (lines != null) rest = rest.dropLast(1)
            if (rest.any { it == ".." || it == "." || it.isEmpty() }) return null
            return RepoPage.Code(head, kind, ref?.takeIf { it.isNotEmpty() }, rest, lines)
        }
        if (path[1] == "settings" && path.size == 2) return RepoPage.RepoSettings(head)
        if (path[1] == "security" && path.size == 2) return RepoPage.Security(head)
        if (path[1] == "insights" && path.size == 2) return RepoPage.Insights(head)
        if (path[1] == "wiki" && path.size <= 3) return RepoPage.Wiki(head, path.getOrNull(2)?.takeIf { it.isNotBlank() && it != "Home" && !it.contains('/') })
        if (path[1] == "releases" && path.size >= 3) {
            return when (path[2]) {
                LATEST -> RepoPage.Release(head, null)
                NEW -> RepoPage.NewRelease(head)
                "tag" -> path.getOrNull(3)?.let { RepoPage.Release(head, it) }
                "draft" -> path.getOrNull(3)?.toLongOrNull()?.let { RepoPage.Release(head, null, it) }
                else -> null
            }
        }
        return RepoSection.of(path[1])?.let { RepoPage.Section(head, it) }
    }

    fun repo(repo: String) = listOf(repo)
    fun section(repo: String, section: RepoSection) = listOf(repo, section.key)
    /** by its id: drafts have no tag yet, and notifications name none */
    fun draft(repo: String, id: Long) = listOf(repo, "releases", "draft", id.toString())

    fun release(repo: String, tag: String?) = if (tag == null) listOf(repo, "releases", LATEST) else listOf(repo, "releases", "tag", tag)
    fun search(scope: SearchScope, query: String) = listOf("search", scope.key, query)

    /** [path] slash-separated, "" = root */
    fun code(repo: String, kind: CodeKind, ref: String, path: String = "", lines: LineRange? = null): List<String> =
        listOf(repo, kind.key, ref) + path.split('/').filter { it.isNotEmpty() } + listOfNotNull(lines?.anchor)

    /** file -> folder -> root folder -> repository */
    fun parent(repo: String, ref: String, path: String): List<String> =
        if (path.isEmpty()) repo(repo) else code(repo, CodeKind.TREE, ref, path.substringBeforeLast('/', ""))

    // github.com pages, not users
    private val reserved = setOf(
        "about", "account", "advisories", "apps", "codespaces", "collections", "contact", "customer-stories", "dashboard",
        "enterprise", "events", "explore", "features", "gist", "issues", "join", "login", "marketplace",
        "new", "notifications", "organizations", "orgs", "pricing", "pulls", "readme", "search", "security",
        "settings", "site", "sponsors", "stars", "team", "topics", "trending", "users", "watching",
    )

    fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts.isEmpty()) return null
        if (parts.size == 1 && parts[0] == "search") {
            val q = searchText(query)?.takeIf { it.isNotBlank() } ?: return null
            val scope = SearchScope.of(query["type"]) ?: SearchScope.REPOSITORIES
            return search(scope, q)
        }
        if (parts == listOf("new")) return listOf(NEW)
        if (parts == listOf("stars")) return listOf("stars")
        if (parts.size == 1 && query["tab"] == "projects" && parts[0].lowercase() !in reserved && GitHubLinks.isLogin(parts[0])) return listOf("projects", "user", parts[0])
        if (parts.size == 3 && parts[0] in setOf("orgs", "users") && parts[2] == "projects" && GitHubLinks.isLogin(parts[1])) return listOf("projects", if (parts[0] == "orgs") "org" else "user", parts[1])
        if (parts.firstOrNull() == "trending" && parts.size <= 2) return listOf("rising")
        // /orgs/x/projects/3, /users/x/projects/3
        if (parts.size >= 4 && parts[0] in setOf("orgs", "users") && parts[2] == "projects" && GitHubLinks.isLogin(parts[1])) {
            val n = parts[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return listOf("project", if (parts[0] == "orgs") "org" else "user", parts[1], n.toString())
        }
        if (parts.size == 2 && parts[0] == "topics" && parts[1].matches(Regex("[a-z0-9][a-z0-9-]{0,49}"))) return search(SearchScope.REPOSITORIES, "topic:${parts[1]}")
        if (parts.size == 4 && parts[0] == "organizations" && parts[2] == "repositories" && parts[3] == "new" && GitHubLinks.isLogin(parts[1])) return listOf(NEW, parts[1])
        if (parts.size < 2 || parts[0].lowercase() in reserved) return null
        val repo = "${parts[0]}/${parts[1].removeSuffix(".git")}"
        if (!GitHubLinks.isRepository(repo)) return null
        val rest = parts.drop(2)
        val anchor = (query["#"] ?: query["#fragment"])?.let(LineRange::parse)
        return when {
            rest.isEmpty() -> listOf(repo)
            rest[0] in setOf("tree", "blob", "blame", "commits", "edit", "new") -> {
                val segments = rest.drop(1)
                if (segments.isEmpty() && rest[0] != "commits" && rest[0] != "new") return listOf(repo)
                if (segments.any { it == "." || it == ".." }) return null
                val lines = if (rest[0] == "blob" || rest[0] == "blame") anchor else null
                listOf(repo, rest[0], "") + segments + listOfNotNull(lines?.anchor)
            }
            rest[0] == "wiki" && rest.size <= 2 && rest.getOrNull(1) !in setOf("_new", "_history", "_compare", "_pages") -> listOfNotNull(repo, "wiki", rest.getOrNull(1))
            rest.size == 1 && rest[0] == "projects" -> listOf("projects", "repo", repo)
            rest.size == 1 && rest[0] == "security" -> listOf(repo, "security")
            rest.size == 2 && rest[0] == "security" && rest[1] in setOf("dependabot", "code-scanning", "secret-scanning") -> listOf(repo, "security")
            rest.size == 1 && rest[0] == "pulse" -> listOf(repo, "insights")
            rest.size == 2 && rest[0] == "graphs" && rest[1] in setOf("traffic", "commit-activity") -> listOf(repo, "insights")
            rest.size == 1 && rest[0] == "search" -> searchText(query)?.takeIf { it.isNotBlank() }?.let { search(SearchScope.of(query["type"]) ?: SearchScope.CODE, "repo:$repo $it") }
            rest.size == 1 && rest[0] == "pulls" -> section(repo, RepoSection.PULLS)
            rest.size == 1 && rest[0] == "settings" -> listOf(repo, "settings")
            rest[0] == "releases" -> when {
                rest.size == 1 -> query["release"]?.toLongOrNull()?.let { draft(repo, it) } ?: section(repo, RepoSection.RELEASES)
                rest.size == 2 && rest[1] == LATEST -> release(repo, null)
                // filled in by the link: only the website can do that
                rest.size == 2 && rest[1] == NEW && query.keys.none { it in setOf("tag", "target", "title", "body", "prerelease") } -> listOf(repo, "releases", NEW)
                rest.size >= 3 && rest[1] == "tag" -> release(repo, rest.drop(2).joinToString("/"))
                else -> null
            }
            rest.size == 1 && rest[0] == "branches" -> section(repo, RepoSection.BRANCHES)
            rest.size == 2 && rest[0] == "branches" && rest[1] in setOf("all", "active", "stale", "yours") -> section(repo, RepoSection.BRANCHES)
            rest.size == 1 && rest[0] == "tags" -> section(repo, RepoSection.TAGS)
            rest.size == 2 && rest[0] == "graphs" && rest[1] == "contributors" -> section(repo, RepoSection.CONTRIBUTORS)
            rest.size == 1 && rest[0] == "contributors" -> section(repo, RepoSection.CONTRIBUTORS)
            rest.size == 1 && rest[0] == "forks" -> section(repo, RepoSection.FORKS)
            rest.size == 1 && rest[0] == "network" || rest.size == 2 && rest[0] == "network" && rest[1] == "members" -> section(repo, RepoSection.FORKS)
            rest.size == 2 && rest[0] == "labels" -> search(SearchScope.ISSUES, "repo:$repo label:\"${rest[1]}\"")
            rest.size == 1 && rest[0] == "stargazers" -> section(repo, RepoSection.STARGAZERS)
            rest.size == 1 && rest[0] == "watchers" -> section(repo, RepoSection.WATCHERS)
            else -> null
        }
    }

    /** "?" holds the query as it was written. without it `c%2B%2B` and `c++` (two spaces) look the same */
    private fun searchText(query: Map<String, String>): String? {
        val raw = query["?"] ?: return query["q"]?.let(::decodeQuery)
        return raw.split('&').firstOrNull { it.startsWith("q=") }?.removePrefix("q=")?.let(::decodeQuery)
    }

    private fun decodeQuery(value: String): String = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private val sha = Regex("[0-9a-fA-F]{7,40}")

    fun looksLikeSha(text: String) = sha.matches(text)

    /** Longest matching ref in [refs] wins, same as github.com. No match: first segment. */
    fun splitRef(segments: List<String>, refs: Collection<String>): Pair<String, List<String>> {
        if (segments.isEmpty()) return "" to emptyList()
        val best = refs
            .filter { ref ->
                val parts = ref.split('/')
                parts.size <= segments.size && segments.subList(0, parts.size) == parts
            }
            .maxByOrNull { it.split('/').size }
        if (best != null) {
            val size = best.split('/').size
            return best to segments.drop(size)
        }
        return segments[0] to segments.drop(1)
    }

    fun webUrl(repo: String, kind: CodeKind, ref: String, path: String, lines: LineRange? = null): String {
        val base = "${Hosts.web}/$repo/${kind.key}/${encodePath(ref)}"
        val tail = if (path.isEmpty()) "" else "/" + encodePath(path)
        return base + tail + (lines?.anchor.orEmpty())
    }

    /** where a symlink in the repository leads, null when it leaves it */
    fun follow(path: String, target: String): String? {
        if (target.isBlank() || target.startsWith("/")) return null
        val out = ArrayDeque(path.split('/').dropLast(1).filter { it.isNotEmpty() })
        for (part in target.split('/')) when (part) {
            "", "." -> Unit
            ".." -> out.removeLastOrNull() ?: return null
            else -> out.addLast(part)
        }
        return out.joinToString("/").ifEmpty { null }
    }

    // per segment, keeps the slashes
    fun encodePath(path: String): String = path.split('/').joinToString("/") { segment ->
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
}
