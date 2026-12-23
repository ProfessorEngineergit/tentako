package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.ItemState

enum class StateFilter { OPEN, CLOSED, ALL }

/** API values + the website's `sort:` qualifier */
enum class IssueSort(val field: String, val order: String, val qualifier: String) {
    NEWEST("created", "desc", "created-desc"),
    OLDEST("created", "asc", "created-asc"),
    UPDATED("updated", "desc", "updated-desc"),
    STALE("updated", "asc", "updated-asc"),
    COMMENTS("comments", "desc", "comments-desc"),
    REACTIONS("reactions", "desc", "reactions-desc");

    /** the list then says when something last happened, not when it was opened */
    val byUpdate get() = field == "updated"

    companion object {
        /** `updated` alone means the newest first, like on the website */
        fun of(value: String): IssueSort? = value.lowercase().let { v -> entries.firstOrNull { it.qualifier == v || it.qualifier == "$v-desc" } }
    }
}

/** round-trips with a search query; unknown qualifiers stay in [text] */
data class IssueFilter(
    val state: StateFilter = StateFilter.OPEN,
    val assignedToMe: Boolean = false,
    val createdByMe: Boolean = false,
    val mentionsMe: Boolean = false,
    /** somebody else than me */
    val author: String? = null,
    val assignee: String? = null,
    val labels: List<String> = emptyList(),
    val milestone: String? = null,
    val noLabel: Boolean = false,
    val noAssignee: Boolean = false,
    val sort: IssueSort = IssueSort.NEWEST,
    val text: String = "",
    /** pull requests instead of issues */
    val pulls: Boolean = false,
) {
    /** everything but `repo:` and `is:issue`, [parse] reads it back */
    fun visibleQuery(): String = buildList {
        if (pulls) add("is:pr")
        when (state) {
            StateFilter.OPEN -> add("is:open")
            StateFilter.CLOSED -> add("is:closed")
            StateFilter.ALL -> {}
        }
        if (assignedToMe) add("assignee:@me")
        if (createdByMe) add("author:@me")
        if (mentionsMe) add("mentions:@me")
        author?.let { add("author:" + account(it)) }
        assignee?.let { add("assignee:$it") }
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
        if (!pulls) add("is:issue")
        // the known ones travel beside the query, see [ownSort]
        val visible = tokens(visibleQuery()).filterNot { it.startsWith("sort:") && IssueSort.of(it.substringAfter(':')) != null }.joinToString(" ")
        if (visible.isNotBlank()) add(visible)
    }.joinToString(" ")

    /** an order only GitHub knows was typed, [sort] must not contradict it */
    val ownSort: Boolean get() = tokens(text).any { it.startsWith("sort:", ignoreCase = true) }

    /** the search box holds free text, but qualifiers typed there work too and turn into chips */
    fun typed(query: String): IssueFilter = read(query, copy(text = ""))

    /** whether [row] still belongs here after one of our own changes. [me] null = not known */
    fun keeps(row: IssueRow, me: String?): Boolean {
        val open = row.state == ItemState.OPEN || row.state == ItemState.DRAFT
        return when (state) {
            StateFilter.OPEN -> open
            StateFilter.CLOSED -> !open
            StateFilter.ALL -> true
        } && (!noLabel || row.labels.isEmpty()) && (!noAssignee || row.assignees.isEmpty()) &&
            labels.all { wanted -> row.labels.any { it.name.equals(wanted, true) } } &&
            (milestone == null || milestone.equals(row.milestone, true)) &&
            (!assignedToMe || me == null || row.assignees.any { it.login == me }) &&
            (assignee == null || row.assignees.any { it.login.equals(assignee, true) })
    }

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

        // the search knows bots by the name of their app
        private fun account(login: String) = if (login.endsWith("[bot]")) "app/" + login.removeSuffix("[bot]") else login

        private fun login(account: String) = if (account.startsWith("app/")) account.removePrefix("app/") + "[bot]" else account

        private fun unquote(value: String) = value.removeSurrounding("\"")

        /** no `is:open`/`is:closed` means all states */
        fun parse(query: String): IssueFilter = read(query, IssueFilter(state = StateFilter.ALL))

        private fun read(query: String, base: IssueFilter): IssueFilter {
            var filter = base
            val rest = mutableListOf<String>()
            for (token in tokens(query)) {
                val lower = token.lowercase()
                val value = token.substringAfter(':', "")
                filter = when {
                    lower == "is:open" || lower == "state:open" -> filter.copy(state = StateFilter.OPEN)
                    lower == "is:closed" || lower == "state:closed" -> filter.copy(state = StateFilter.CLOSED)
                    lower == "is:issue" || lower == "type:issue" -> filter.copy(pulls = false)
                    lower == "is:pr" || lower == "type:pr" -> filter.copy(pulls = true)
                    lower.startsWith("repo:") -> filter
                    lower == "assignee:@me" -> filter.copy(assignedToMe = true)
                    lower == "author:@me" -> filter.copy(createdByMe = true)
                    lower.startsWith("author:") && value.isNotEmpty() -> filter.copy(author = login(unquote(value)))
                    lower.startsWith("assignee:") && value.isNotEmpty() && value != "*" -> filter.copy(assignee = unquote(value))
                    lower == "mentions:@me" -> filter.copy(mentionsMe = true)
                    lower == "no:label" -> filter.copy(noLabel = true)
                    lower == "no:assignee" -> filter.copy(noAssignee = true)
                    lower.startsWith("label:") && value.isNotEmpty() -> filter.copy(labels = (filter.labels + unquote(value)).distinct())
                    lower.startsWith("milestone:") && value.isNotEmpty() -> filter.copy(milestone = unquote(value))
                    lower.startsWith("sort:") && IssueSort.of(value) != null -> filter.copy(sort = IssueSort.of(value) ?: filter.sort)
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
        if (parts.size == 4 && parts[2] == "labels" && GitHubLinks.isRepository("${parts[0]}/${parts[1]}") && parts[3].isNotBlank()) {
            val name = parts[3].replace("\"", "")
            return listOf("${parts[0]}/${parts[1]}", "issues", "is:open label:\"$name\"")
        }
        if (parts.size < 3) return null
        val repository = "${parts[0]}/${parts[1]}"
        if (!GitHubLinks.isRepository(repository)) return null
        if (parts.size == 3 && parts[2] in setOf("labels", "milestones")) return listOf(repository, parts[2])
        if (parts.size == 4 && parts[2] == "milestone" && parts[3].toIntOrNull() != null) return listOf(repository, "milestones", parts[3])
        if (parts[2] != "issues") return null
        return when {
            parts.size == 3 -> listOfNotNull(repository, "issues", query["q"]?.let(::decode))
            parts[3] == "new" && (parts.size == 4 || (parts.size == 5 && parts[4] == "choose")) ->
                listOf(repository, "new") + query.filterKeys { '=' !in it }.map { (key, value) -> "$key=${decode(value)}" }
            else -> null
        }
    }

    /** values come decoded except "+", the website's space */
    private fun decode(value: String) = value.replace('+', ' ')

    fun newIssueParams(path: List<String>): Map<String, String> =
        path.drop(2).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
}
