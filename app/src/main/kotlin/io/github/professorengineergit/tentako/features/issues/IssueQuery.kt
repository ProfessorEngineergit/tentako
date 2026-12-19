package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.GitHubLinks

enum class StateFilter { OPEN, CLOSED, ALL }

/** API values + the website's `sort:` qualifier */
enum class IssueSort(val field: String, val order: String, val qualifier: String) {
    NEWEST("created", "desc", "created-desc"),
    OLDEST("created", "asc", "created-asc"),
    UPDATED("updated", "desc", "updated-desc"),
    COMMENTS("comments", "desc", "comments-desc"),
    REACTIONS("reactions", "desc", "reactions-desc"),
}

/** round-trips with a search query; unknown qualifiers stay in [text] */
data class IssueFilter(
    val state: StateFilter = StateFilter.OPEN,
    val assignedToMe: Boolean = false,
    val createdByMe: Boolean = false,
    val mentionsMe: Boolean = false,
    val labels: List<String> = emptyList(),
    val milestone: String? = null,
    val noLabel: Boolean = false,
    val noAssignee: Boolean = false,
    val sort: IssueSort = IssueSort.NEWEST,
    val text: String = "",
) {
    /** without `repo:` and `is:issue`, as shown in the search box */
    fun visibleQuery(): String = buildList {
        when (state) {
            StateFilter.OPEN -> add("is:open")
            StateFilter.CLOSED -> add("is:closed")
            StateFilter.ALL -> {}
        }
        if (assignedToMe) add("assignee:@me")
        if (createdByMe) add("author:@me")
        if (mentionsMe) add("mentions:@me")
        labels.forEach { add("label:" + quoted(it)) }
        milestone?.let { add("milestone:" + quoted(it)) }
        if (noLabel) add("no:label")
        if (noAssignee) add("no:assignee")
        if (sort != IssueSort.NEWEST) add("sort:${sort.qualifier}")
        if (text.isNotBlank()) add(text.trim())
    }.joinToString(" ")

    fun query(repository: String): String = queryIn(listOf("repo:$repository"))

    /** [scope] like `repo:a/b`, several repos, `user:octocat`, `org:github` */
    fun queryIn(scope: List<String>): String = buildList {
        addAll(scope)
        add("is:issue")
        val visible = visibleQuery().split(' ').filterNot { it.startsWith("sort:") }.joinToString(" ")
        if (visible.isNotBlank()) add(visible)
    }.joinToString(" ")

    val activeCount: Int
        get() = listOf(assignedToMe, createdByMe, mentionsMe, noLabel, noAssignee, milestone != null).count { it } + labels.size

    companion object {
        private fun quoted(value: String) = if (value.any { it == ' ' }) "\"$value\"" else value

        /** keeps quoted parts ("good first issue") together */
        fun tokens(query: String): List<String> {
            val out = mutableListOf<String>()
            val current = StringBuilder()
            var quoted = false
            for (c in query) {
                when {
                    c == '"' -> {
                        quoted = !quoted
                        current.append(c)
                    }
                    c.isWhitespace() && !quoted -> {
                        if (current.isNotEmpty()) out += current.toString()
                        current.clear()
                    }
                    else -> current.append(c)
                }
            }
            if (current.isNotEmpty()) out += current.toString()
            return out
        }

        private fun unquote(value: String) = value.removeSurrounding("\"")

        /** no `is:open`/`is:closed` means all states */
        fun parse(query: String): IssueFilter {
            var filter = IssueFilter(state = StateFilter.ALL)
            val rest = mutableListOf<String>()
            for (token in tokens(query.replace('+', ' '))) {
                val lower = token.lowercase()
                val value = token.substringAfter(':', "")
                filter = when {
                    lower == "is:open" || lower == "state:open" -> filter.copy(state = StateFilter.OPEN)
                    lower == "is:closed" || lower == "state:closed" -> filter.copy(state = StateFilter.CLOSED)
                    lower == "is:issue" || lower == "type:issue" || lower.startsWith("repo:") -> filter
                    lower == "assignee:@me" -> filter.copy(assignedToMe = true)
                    lower == "author:@me" -> filter.copy(createdByMe = true)
                    lower == "mentions:@me" -> filter.copy(mentionsMe = true)
                    lower == "no:label" -> filter.copy(noLabel = true)
                    lower == "no:assignee" -> filter.copy(noAssignee = true)
                    lower.startsWith("label:") && value.isNotEmpty() -> filter.copy(labels = filter.labels + unquote(value))
                    lower.startsWith("milestone:") && value.isNotEmpty() -> filter.copy(milestone = unquote(value))
                    lower.startsWith("sort:") -> filter.copy(sort = IssueSort.entries.firstOrNull { it.qualifier == value.lowercase() } ?: filter.sort)
                    else -> {
                        rest += token
                        filter
                    }
                }
            }
            return filter.copy(text = rest.joinToString(" "))
        }

        /** open issues nobody looked at yet, oldest first */
        fun triage(unlabeled: Boolean, unassigned: Boolean, label: String?): IssueFilter = IssueFilter(
            state = StateFilter.OPEN,
            noLabel = unlabeled && label.isNullOrBlank(),
            noAssignee = unassigned,
            labels = listOfNotNull(label?.takeIf { it.isNotBlank() }),
            sort = IssueSort.OLDEST,
        )
    }
}

object IssueLinks {
    fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts.size < 3 || parts[2] != "issues") return null
        val repository = "${parts[0]}/${parts[1]}"
        if (!GitHubLinks.isRepository(repository)) return null
        return when {
            parts.size == 3 -> listOfNotNull(repository, "issues", query["q"]?.let(::decode))
            parts[3] == "new" && (parts.size == 4 || (parts.size == 5 && parts[4] == "choose")) ->
                listOf(repository, "new") + listOf("template", "title", "body", "labels")
                    .mapNotNull { key -> query[key]?.let { "$key=${decode(it)}" } }
            else -> null
        }
    }

    /** values come decoded except "+", the website's space */
    private fun decode(value: String) = value.replace('+', ' ')

    fun newIssueParams(path: List<String>): Map<String, String> =
        path.drop(2).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
}
