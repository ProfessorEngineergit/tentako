package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.core.Hosts
/** become search qualifiers, so github.com shows the same */
data class SearchFilters(
    /** "field:order"; null = best match */
    val sort: String? = null,
    val language: String = "",
    /** "open", "closed" or null (issues/PRs only) */
    val state: String? = null,
    /** "issue", "pr" or null */
    val type: String? = null,
) {
    /** only what a search for [scope] uses */
    fun countFor(scope: SearchScope): Int = listOf(
        sort != null && sort in sorts(scope), language.isNotBlank() && scope in LANGUAGE_SCOPES,
        state != null && scope == SearchScope.ISSUES, type != null && scope == SearchScope.ISSUES,
    ).count { it }

    companion object {
        fun sorts(scope: SearchScope): List<String?> = when (scope) {
            SearchScope.REPOSITORIES -> listOf(null, "stars:desc", "forks:desc", "updated:desc")
            SearchScope.ISSUES -> listOf(null, "created:desc", "updated:desc", "comments:desc")
            SearchScope.USERS -> listOf(null, "followers:desc", "repositories:desc", "joined:desc")
            SearchScope.CODE -> listOf(null)
            SearchScope.COMMITS -> listOf(null, "author-date:desc", "committer-date:desc")
            SearchScope.DISCUSSIONS -> listOf(null, "updated:desc", "created:desc", "comments:desc")
        }
    }
}

object SearchQuery {
    /** typed text plus filters, unless the text already has that qualifier */
    fun build(text: String, scope: SearchScope, filters: SearchFilters): String {
        val parts = mutableListOf(text.trim())
        fun has(qualifier: String) = Regex("(^|\\s)-?$qualifier:", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val language = filters.language.trim()
        if (language.isNotEmpty() && scope in LANGUAGE_SCOPES && !has("language")) {
            parts += "language:" + if (language.any { it.isWhitespace() }) "\"$language\"" else language
        }
        if (scope == SearchScope.ISSUES) {
            if (filters.state != null && !has("state") && !Regex("(^|\\s)is:(open|closed|merged)", RegexOption.IGNORE_CASE).containsMatchIn(text)) parts += "state:${filters.state}"
            if (filters.type != null && !Regex("(^|\\s)(is|type):(pr|issue|pull-request)", RegexOption.IGNORE_CASE).containsMatchIn(text)) parts += "is:${filters.type}"
        }
        return parts.filter { it.isNotEmpty() }.joinToString(" ")
    }

    private val place = Regex("(^|\\s)-?(repo|org|user|language|path|extension|filename|size|in|fork|is):(\"[^\"]*\"|\\S*)", RegexOption.IGNORE_CASE)

    /** GitHub looks through code only for words, a place alone is refused */
    fun lacksWords(text: String, scope: SearchScope): Boolean = text.isBlank() || (scope == SearchScope.CODE && text.replace(place, " ").isBlank())

    /** a pasted link is opened, not searched for */
    fun link(text: String): String? {
        val typed = text.trim()
        val address = Regex("(https?://)?((www\\.|gist\\.)?github\\.com|${Regex.escape(Hosts.webHost)})/\\S+", RegexOption.IGNORE_CASE)
        return if (address.matches(typed)) "https://" + typed.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "") else null
    }

    /** "owner/name#12", also the way a search in one repository looks: "repo:owner/name #12" */
    fun reference(text: String): Pair<String, Int>? =
        Regex("(?:repo:)?([A-Za-z0-9-]+/[A-Za-z0-9._-]+)\\s*#(\\d+)").matchEntire(text.trim())?.let { m -> m.groupValues[2].toIntOrNull()?.let { m.groupValues[1] to it } }

    /** for "open on the web" */
    fun webUrl(query: String, scope: SearchScope): String {
        val type = when (scope) {
            SearchScope.REPOSITORIES -> "repositories"
            SearchScope.ISSUES -> "issues"
            SearchScope.CODE -> "code"
            SearchScope.USERS -> "users"
            SearchScope.COMMITS -> "commits"
            SearchScope.DISCUSSIONS -> "discussions"
        }
        return "${Hosts.web}/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}&type=$type"
    }
}

internal val LANGUAGE_SCOPES = setOf(SearchScope.REPOSITORIES, SearchScope.CODE, SearchScope.USERS)
