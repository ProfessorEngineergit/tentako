package io.github.professorengineergit.tentako.features.repos

/** Filters of the search sheet. They become GitHub search qualifiers, so github.com shows the same. */
data class SearchFilters(
    /** "field:order" as the search API takes it, or null for best match. */
    val sort: String? = null,
    val language: String = "",
    /** "open", "closed" or null for both (issues and pull requests only). */
    val state: String? = null,
    /** "issue", "pr" or null for both. */
    val type: String? = null,
) {
    val count: Int get() = listOf(sort != null, language.isNotBlank(), state != null, type != null).count { it }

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
    /**
     * The query sent to GitHub: what was typed plus the filters, unless the typed text already
     * has that qualifier.
     */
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

    /** github.com's search page for the same query, for "open on the web". */
    fun webUrl(query: String, scope: SearchScope): String {
        val type = when (scope) {
            SearchScope.REPOSITORIES -> "repositories"
            SearchScope.ISSUES -> "issues"
            SearchScope.CODE -> "code"
            SearchScope.USERS -> "users"
            SearchScope.COMMITS -> "commits"
            SearchScope.DISCUSSIONS -> "discussions"
        }
        return "https://github.com/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}&type=$type"
    }
}

/** Searches that take a `language:` qualifier. */
private val LANGUAGE_SCOPES = setOf(SearchScope.REPOSITORIES, SearchScope.CODE, SearchScope.USERS)
