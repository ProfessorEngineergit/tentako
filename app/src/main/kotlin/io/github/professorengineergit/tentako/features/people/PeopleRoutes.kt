package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.GitHubLinks

// which github.com / gist links open natively. pure logic, unit tested
object PeopleRoutes {
    /** gist.github.com links arrive with this first segment */
    const val GIST_HOST = "gist"

    /** github.com top-level pages that aren't accounts but look like user names */
    val reserved = setOf(
        "settings", "notifications", "explore", "marketplace", "pulls", "issues", "orgs", "organizations",
        "sponsors", "features", "topics", "trending", "collections", "about", "pricing", "login", "logout",
        "new", "search", "codespaces", "apps", "enterprise", "security", "site", "readme", "stars",
        "dashboard", "account", "customer-stories", "team", "events", "resources", "solutions", "copilot",
        "github-copilot", "home", "nonprofit", "mobile", "join", "signup", "contact", "blog", "careers",
        "watching", "users", "repositories", "discussions", "gist", "codespace", "models", "enterprises",
        "edu", "premium-support", "partners", "status", "password_reset", "sessions", "favicon.ico",
        "robots.txt", "sitemap.xml", "dependabot", "advisories", "marketplace", "spark",
    )

    private val gistId = Regex("[0-9a-fA-F]{20,40}")
    private val discussionComment = Regex("discussioncomment-([0-9]+)")
    private val sha = Regex("[0-9a-fA-F]{7,40}")

    fun isGistId(id: String) = gistId.matches(id)

    fun isLogin(login: String) = GitHubLinks.isLogin(login) && !login.startsWith('-') && !login.endsWith('-')

    /** null = leave it to other features / the web */
    fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts.firstOrNull() == GIST_HOST) return gist(parts.drop(1))
        return when (parts.size) {
            1 -> profile(parts[0], query)
            2 -> when {
                parts[0] == "orgs" && isLogin(parts[1]) -> listOf("org", parts[1])
                parts[0] == "stars" && isLogin(parts[1]) -> listOf("starred", parts[1])
                parts[0] == "settings" && parts[1] == "profile" -> listOf("edit")
                else -> null
            }
            3 -> when {
                parts[0] == "orgs" && isLogin(parts[1]) && parts[2] == "repositories" -> listOf("repos", parts[1])
                parts[0] == "orgs" && isLogin(parts[1]) && parts[2] == "people" -> listOf("members", parts[1])
                parts[0] == "orgs" && isLogin(parts[1]) && parts[2] == "followers" -> listOf("followers", parts[1])
                parts[2] == "discussions" && GitHubLinks.isRepository("${parts[0]}/${parts[1]}") ->
                    listOf("${parts[0]}/${parts[1]}", "discussions") + (query["discussions_q"]?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        // filters from the website are no title
                        when {
                            "is:closed" in it.split(' ') -> listOf("closed")
                            it.startsWith("is:open") -> emptyList()
                            else -> listOf("titled", it)
                        }
                    } ?: emptyList())
                else -> null
            }
            4 -> {
                val repository = "${parts[0]}/${parts[1]}"
                val number = parts[3].toIntOrNull()
                if (parts[2] == "discussions" && number != null && number > 0 && GitHubLinks.isRepository(repository)) {
                    listOf(repository, "discussions", number.toString()) + listOfNotNull(query["#"]?.let(discussionComment::matchEntire)?.groupValues?.get(1))
                } else if (parts[2] == "discussions" && parts[3] == "new" && GitHubLinks.isRepository(repository)) {
                    // values come decoded except "+", the website's space
                    listOf(repository, "discussions", "new") + listOf("category", "title", "body").mapNotNull { key -> query[key]?.let { "$key=${it.replace('+', ' ')}" } }
                } else null
            }
            5 -> {
                val repository = "${parts[0]}/${parts[1]}"
                if (parts[2] == "discussions" && parts[3] == "new" && parts[4] == "choose" && GitHubLinks.isRepository(repository)) listOf(repository, "discussions", "new")
                else if (parts[2] == "discussions" && parts[3] == "categories" && GitHubLinks.isRepository(repository)) listOf(repository, "discussions", "category", parts[4]) else null
            }
            else -> null
        }
    }

    /** includes the ?tab= variants */
    private fun profile(login: String, query: Map<String, String>): List<String>? {
        if (login == "discussions") return listOf("discussions")
        if (login == "dashboard") return listOf("feed")
        if (login.lowercase() in reserved || !isLogin(login)) return null
        return when (query["tab"]) {
            null, "", "overview" -> listOf("user", login)
            "repositories" -> listOf("repos", login)
            "stars" -> listOf("starred", login)
            "followers" -> listOf("followers", login)
            "following" -> listOf("following", login)
            else -> null // projects, packages, sponsoring, achievements: web only
        }
    }

    /** "/", "/<id>", "/<user>/<id>", "/<user>/<id>/<revision>", "/<user>/starred", "/<user>" */
    private fun gist(parts: List<String>): List<String>? = when (parts.size) {
        0 -> listOf("gists")
        1 -> when {
            isGistId(parts[0]) -> listOf("gist", parts[0].lowercase())
            parts[0] == "starred" -> listOf("gists")
            parts[0] in setOf("discover", "search", "login", "auth", "join", "mine") -> null
            isLogin(parts[0]) -> listOf("gists", parts[0])
            else -> null
        }
        2 -> when {
            isLogin(parts[0]) && isGistId(parts[1]) -> listOf("gist", parts[1].lowercase())
            isLogin(parts[0]) && parts[1] == "starred" -> listOf("gists")
            else -> null
        }
        3 -> when {
            isLogin(parts[0]) && isGistId(parts[1]) && parts[2] == "revisions" -> listOf("gist", parts[1].lowercase(), "revisions")
            isLogin(parts[0]) && isGistId(parts[1]) && sha.matches(parts[2]) -> listOf("gist", parts[1].lowercase(), "rev", parts[2].lowercase())
            else -> null
        }
        else -> null
    }
}
