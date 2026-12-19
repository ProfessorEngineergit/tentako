package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.GitHubLinks
import java.net.URLDecoder

enum class CodeKind(val key: String) {
    TREE("tree"), BLOB("blob"), COMMITS("commits"),
    /** path is the file */
    EDIT("edit"),
    /** path is the folder */
    NEW("new");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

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
    data object Stars : RepoPage
    data object Rising : RepoPage
    data object Projects : RepoPage
    data class Project(val id: String) : RepoPage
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
    data class Release(val repo: String, val tag: String?) : RepoPage
    data class CreateRepo(val owner: String?) : RepoPage
    data class RepoSettings(val repo: String) : RepoPage
    data class Wiki(val repo: String, val page: String?) : RepoPage
    data class Security(val repo: String) : RepoPage
    data class Insights(val repo: String) : RepoPage
}

enum class RepoSection(val key: String) {
    PULLS("pulls"), RELEASES("releases"), BRANCHES("branches"), TAGS("tags"),
    CONTRIBUTORS("contributors"), FORKS("forks"), STARGAZERS("stargazers");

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
        if (head == "stars" && path.size == 1) return RepoPage.Stars
        if (head == "rising" && path.size == 1) return RepoPage.Rising
        if (head == "projects" && path.size == 1) return RepoPage.Projects
        if (head == "project" && path.size == 2 && path[1].matches(Regex("[A-Za-z0-9_=-]+"))) return RepoPage.Project(path[1])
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
                "tag" -> path.getOrNull(3)?.let { RepoPage.Release(head, it) }
                else -> null
            }
        }
        return RepoSection.of(path[1])?.let { RepoPage.Section(head, it) }
    }

    fun repo(repo: String) = listOf(repo)
    fun section(repo: String, section: RepoSection) = listOf(repo, section.key)
    fun release(repo: String, tag: String?) = if (tag == null) listOf(repo, "releases", LATEST) else listOf(repo, "releases", "tag", tag)
    fun search(scope: SearchScope, query: String) = listOf("search", scope.key, query)

    /** [path] slash-separated, "" = root */
    fun code(repo: String, kind: CodeKind, ref: String, path: String = "", lines: LineRange? = null): List<String> =
        listOf(repo, kind.key, ref) + path.split('/').filter { it.isNotEmpty() } + listOfNotNull(lines?.anchor)

    // github.com pages, not users
    private val reserved = setOf(
        "about", "account", "apps", "codespaces", "collections", "contact", "customer-stories", "dashboard",
        "enterprise", "events", "explore", "features", "gist", "github", "issues", "join", "login", "marketplace",
        "new", "notifications", "organizations", "orgs", "pricing", "pulls", "readme", "search", "security",
        "settings", "site", "sponsors", "stars", "team", "topics", "trending", "users", "watching",
    )

    fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts.isEmpty()) return null
        if (parts.size == 1 && parts[0] == "search") {
            val q = query["q"]?.let(::decodeQuery)?.takeIf { it.isNotBlank() } ?: return null
            val scope = SearchScope.of(query["type"]) ?: SearchScope.REPOSITORIES
            return search(scope, q)
        }
        if (parts == listOf("new")) return listOf(NEW)
        if (parts == listOf("stars")) return listOf("stars")
        if (parts.firstOrNull() == "trending" && parts.size <= 2) return listOf("rising")
        if (parts.size == 4 && parts[0] == "organizations" && parts[2] == "repositories" && parts[3] == "new" && GitHubLinks.isLogin(parts[1])) return listOf(NEW, parts[1])
        if (parts.size < 2 || parts[0].lowercase() in reserved) return null
        val repo = "${parts[0]}/${parts[1].removeSuffix(".git")}"
        if (!GitHubLinks.isRepository(repo)) return null
        val rest = parts.drop(2)
        val anchor = (query["#"] ?: query["#fragment"])?.let(LineRange::parse)
        return when {
            rest.isEmpty() -> listOf(repo)
            rest[0] in setOf("tree", "blob", "commits", "edit", "new") -> {
                val segments = rest.drop(1)
                if (segments.isEmpty() && rest[0] != "commits" && rest[0] != "new") return listOf(repo)
                if (segments.any { it == "." || it == ".." }) return null
                val lines = if (rest[0] == "blob") anchor else null
                listOf(repo, rest[0], "") + segments + listOfNotNull(lines?.anchor)
            }
            rest[0] == "wiki" && rest.size <= 2 && rest.getOrNull(1) !in setOf("_new", "_history", "_compare", "_pages") -> listOfNotNull(repo, "wiki", rest.getOrNull(1))
            rest.size == 1 && rest[0] == "security" -> listOf(repo, "security")
            rest.size == 1 && rest[0] == "pulse" -> listOf(repo, "insights")
            rest.size == 1 && rest[0] == "pulls" -> section(repo, RepoSection.PULLS)
            rest.size == 1 && rest[0] == "settings" -> listOf(repo, "settings")
            rest[0] == "releases" -> when {
                rest.size == 1 -> section(repo, RepoSection.RELEASES)
                rest.size == 2 && rest[1] == LATEST -> release(repo, null)
                rest.size >= 3 && rest[1] == "tag" -> release(repo, rest.drop(2).joinToString("/"))
                else -> null
            }
            rest.size == 1 && rest[0] == "branches" -> section(repo, RepoSection.BRANCHES)
            rest.size == 2 && rest[0] == "branches" && rest[1] in setOf("all", "active", "stale", "yours") -> section(repo, RepoSection.BRANCHES)
            rest.size == 1 && rest[0] == "tags" -> section(repo, RepoSection.TAGS)
            rest.size == 2 && rest[0] == "graphs" && rest[1] == "contributors" -> section(repo, RepoSection.CONTRIBUTORS)
            rest.size == 1 && rest[0] == "forks" -> section(repo, RepoSection.FORKS)
            rest.size == 2 && rest[0] == "network" && rest[1] == "members" -> section(repo, RepoSection.FORKS)
            rest.size == 1 && rest[0] == "stargazers" -> section(repo, RepoSection.STARGAZERS)
            else -> null
        }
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
        val base = "https://github.com/$repo/${kind.key}/${encodePath(ref)}"
        val tail = if (path.isEmpty()) "" else "/" + encodePath(path)
        return base + tail + (lines?.anchor.orEmpty())
    }

    // per segment, keeps the slashes
    fun encodePath(path: String): String = path.split('/').joinToString("/") { segment ->
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }
}
