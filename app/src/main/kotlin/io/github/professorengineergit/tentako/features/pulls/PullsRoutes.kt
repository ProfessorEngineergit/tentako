package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.core.GitHubLinks

/**
 * Paths:
 * - `["settings"]`
 * - `["owner/repo", "12", "files" | "commits" | "checks"]`
 * - `["owner/repo", "commit", "<sha>"]`
 * - `["owner/repo", "new", "base=main", "head=user:branch"]` (base and head optional)
 * - `["owner/repo", "compare", "<base>...<head>"]`, with two dots for the branches as they are now
 */
sealed interface PullsPath {
    data object Settings : PullsPath
    data class Files(val repository: String, val number: Int) : PullsPath
    data class Commits(val repository: String, val number: Int) : PullsPath
    data class Checks(val repository: String, val number: Int) : PullsPath
    data class Commit(val repository: String, val sha: String) : PullsPath
    data class New(val repository: String, val base: String?, val head: String?) : PullsPath
    /** [direct]: a link with two dots, which means the difference between both ends and not since they parted */
    data class Compare(val repository: String, val base: String, val head: String, val direct: Boolean = false) : PullsPath {
        val range: String get() = base + (if (direct) ".." else "...") + head
    }

    fun parts(): List<String> = when (this) {
        Settings -> listOf("settings")
        is Files -> listOf(repository, "$number", "files")
        is Commits -> listOf(repository, "$number", "commits")
        is Checks -> listOf(repository, "$number", "checks")
        is Commit -> listOf(repository, "commit", sha)
        is New -> listOfNotNull(repository, "new", base?.let { "base=$it" }, head?.let { "head=$it" })
        is Compare -> listOf(repository, "compare", range)
    }
}

object PullsRoutes {
    private val sha = Regex("[0-9a-fA-F]{7,40}")

    fun isSha(value: String) = sha.matches(value)

    /** git-valid branch names, minus anything that could escape an API path */
    fun isBranch(value: String): Boolean {
        val name = value.substringAfter(':')
        if (value.count { it == ':' } > 1) return false
        if (':' in value && !GitHubLinks.isLogin(value.substringBefore(':'))) return false
        return name.isNotBlank() && name.length <= 250 && !name.startsWith('/') && !name.endsWith('/') &&
            name.split('/').none { it.isEmpty() || it == "." || it == ".." } &&
            name.none { it.isWhitespace() || it in "~^?*[\\" } && ".." !in name
    }

    /** null for unknown or unsafe paths */
    fun parse(path: List<String>): PullsPath? {
        if (path == listOf("settings")) return PullsPath.Settings
        if (path.size < 2) return null
        val repository = path[0]
        if (!GitHubLinks.isRepository(repository)) return null
        path[1].toIntOrNull()?.let { number ->
            if (number <= 0 || path.size != 3) return null
            return when (path[2]) {
                "files" -> PullsPath.Files(repository, number)
                "commits" -> PullsPath.Commits(repository, number)
                "checks" -> PullsPath.Checks(repository, number)
                else -> null
            }
        }
        return when (path[1]) {
            "commit" -> path.getOrNull(2)?.takeIf { path.size == 3 && isSha(it) }?.let { PullsPath.Commit(repository, it) }
            "new" -> {
                val args = path.drop(2).associate { it.substringBefore('=') to it.substringAfter('=', "") }
                val base = args["base"]?.takeIf { it.isNotEmpty() }
                val head = args["head"]?.takeIf { it.isNotEmpty() }
                if (base != null && !isBranch(base)) return null
                if (head != null && !isBranch(head)) return null
                PullsPath.New(repository, base, head)
            }
            "compare" -> path.getOrNull(2)?.takeIf { path.size == 3 }?.let { range ->
                splitRange(range)?.let { (base, head) -> PullsPath.Compare(repository, base, head, isDirect(range)) }
            }
            else -> null
        }
    }

    private fun isDirect(range: String) = "..." !in range

    /** "main...feature" or "main..feature" */
    fun splitRange(range: String): Pair<String, String>? {
        val separator = if ("..." in range) "..." else if (".." in range) ".." else return null
        val base = range.substringBefore(separator)
        val head = range.substringAfter(separator)
        return if (isBranch(base) && isBranch(head)) base to head else null
    }

    /** plain PR page stays with the issue/PR screen */
    fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts.size < 3) return null
        val repository = "${parts[0]}/${parts[1]}"
        if (!GitHubLinks.isRepository(repository)) return null
        val rest = parts.drop(2)
        val target: PullsPath? = when {
            rest[0] == "pull" && rest.size >= 2 && rest[1] == "new" && rest.size > 2 -> {
                val head = rest.drop(2).joinToString("/")
                if (isBranch(head)) PullsPath.New(repository, null, head) else null
            }
            rest[0] == "pull" && rest.size >= 3 -> {
                val number = rest[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
                when {
                    rest.size == 3 && rest[2] == "files" -> PullsPath.Files(repository, number)
                    rest.size == 3 && rest[2] == "commits" -> PullsPath.Commits(repository, number)
                    rest.size == 3 && rest[2] == "checks" -> PullsPath.Checks(repository, number)
                    rest.size == 4 && rest[2] == "commits" && isSha(rest[3]) -> PullsPath.Commit(repository, rest[3])
                    rest.size == 4 && rest[2] == "changes" && isSha(rest[3]) -> PullsPath.Commit(repository, rest[3])
                    else -> null
                }
            }
            rest[0] == "commit" && rest.size == 2 && isSha(rest[1]) -> PullsPath.Commit(repository, rest[1])
            // the page to choose two branches
            rest[0] == "compare" && rest.size == 1 -> PullsPath.New(repository, null, null)
            rest[0] == "compare" && rest.size >= 2 -> {
                val range = rest.drop(1).joinToString("/")
                val pair = splitRange(range)
                when {
                    pair == null && isBranch(range) -> PullsPath.New(repository, null, range)
                    pair == null -> null
                    query["expand"] == "1" -> PullsPath.New(repository, pair.first, pair.second)
                    else -> PullsPath.Compare(repository, pair.first, pair.second, isDirect(range))
                }
            }
            else -> null
        }
        return target?.parts()
    }

    /** slashes stay, anything else unusual gets encoded */
    fun encodeRef(ref: String): String =
        java.net.URLEncoder.encode(ref, "UTF-8").replace("+", "%20").replace("%2F", "/").replace("%3A", ":")

    fun encodePath(path: String): String =
        path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
}
