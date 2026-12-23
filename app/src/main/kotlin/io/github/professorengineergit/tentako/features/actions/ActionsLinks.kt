package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.Workflow

/**
 * Routes:
 *
 * - `[repo]` runs of a repository, `[repo, "filter", query]` with GitHub's filter text,
 *   `[repo, "workflow", "ci.yml"]` runs of one workflow
 * - `[repo, "ended", filter, workflow, ms(, outcome)]` the run a notification is about
 * - `[repo, "runs", id]` and `[repo, "runs", id, "attempts", n]` a run
 * - `[repo, "jobs", id, "logs"(, step)]` a job's log, open at a step
 * - `[repo, "workflows"]` the workflows, `[repo, "workflows", id, "run"]` starting one
 * - `["settings"]` settings
 */
object ActionsLinks {
    const val SETTINGS = "settings"

    fun runs(repository: String) = listOf(repository)
    fun run(repository: String, id: Long, attempt: Int? = null) =
        listOf(repository, "runs", id.toString()) + (attempt?.let { listOf("attempts", it.toString()) } ?: emptyList())

    /** [step]: number of the step to open it at */
    fun log(repository: String, jobId: Long, step: Int? = null) = listOf(repository, "jobs", jobId.toString(), "logs") + listOfNotNull(step?.toString())

    fun workflows(repository: String) = listOf(repository, "workflows")
    fun dispatch(repository: String, workflowId: Long) = listOf(repository, "workflows", workflowId.toString(), "run")

    /** pages without a native screen go to the web */
    fun route(parts: List<String>, query: Map<String, String>): List<String>? {
        if (parts.size < 3 || parts[2] != "actions") return null
        val repository = "${parts[0]}/${parts[1]}"
        if (!GitHubLinks.isRepository(repository)) return null
        val rest = parts.drop(3)
        fun id(i: Int): Long? = rest.getOrNull(i)?.takeIf { s -> s.isNotEmpty() && s.length <= 19 && s.all(Char::isDigit) }?.toLongOrNull()
        return when {
            rest.isEmpty() -> {
                val filter = query["query"]?.let(::decodeQuery)?.trim().orEmpty()
                val workflow = query["workflow"]?.let(::decodeQuery)
                val ended = query["ended"]?.toLongOrNull()
                when {
                    filter.isEmpty() -> runs(repository)
                    workflow != null && ended != null -> listOfNotNull(repository, "ended", filter, workflow, ended.toString(), query["outcome"])
                    else -> listOf(repository, "filter", filter)
                }
            }
            rest[0] == "runs" -> {
                val runId = id(1) ?: return null
                when (rest.getOrNull(2)) {
                    null, "workflow", "usage" -> run(repository, runId)
                    "job" -> id(3)?.let { log(repository, it) } ?: run(repository, runId)
                    "attempts" -> id(3)?.takeIf { it in 1..999 }?.let { run(repository, runId, it.toInt()) } ?: run(repository, runId)
                    else -> null
                }
            }
            rest[0] == "workflows" && rest.size == 2 && rest[1].isWorkflowFile() -> listOf(repository, "workflow", rest[1])
            else -> null
        }
    }

    private fun String.isWorkflowFile() = (endsWith(".yml") || endsWith(".yaml")) && length <= 200 && none { it == '/' || it == '\\' }

    /** values arrive decoded but + still means space */
    private fun decodeQuery(value: String) = value.replace('+', ' ')
}

/** "branch:main is:failure actor:me" -> API filters */
data class RunFilter(
    val workflowId: Long? = null,
    /** file or name, resolved to [workflowId] once workflows load */
    val workflowFile: String? = null,
    val branch: String? = null,
    val status: String? = null,
    val event: String? = null,
    val actor: String? = null,
) {
    val isEmpty: Boolean get() = this == RunFilter()

    /** the API knows files, not names */
    val needsWorkflows: Boolean get() = workflowFile != null && !workflowFile.endsWith(".yml") && !workflowFile.endsWith(".yaml")

    /** rows leave these on their own */
    val passing: Boolean get() = status in PASSING

    fun resolve(workflows: List<Workflow>): RunFilter {
        val wanted = workflowFile ?: return this
        val found = workflows.firstOrNull { it.fileName == wanted } ?: workflows.firstOrNull { it.name.equals(wanted, ignoreCase = true) } ?: return this
        return copy(workflowId = found.id, workflowFile = null)
    }

    fun query(page: Int, perPage: Int): String = buildList {
        add("per_page=$perPage")
        add("page=$page")
        branch?.let { add("branch=" + encode(it)) }
        status?.let { add("status=" + encode(it)) }
        event?.let { add("event=" + encode(it)) }
        actor?.let { add("actor=" + encode(it)) }
    }.joinToString("&")

    companion object {
        val STATUSES = listOf("success", "failure", "in_progress", "queued", "waiting", "action_required", "cancelled", "skipped")
        private val PASSING = setOf("in_progress", "queued", "waiting", "action_required")
        val EVENTS = listOf("push", "pull_request", "pull_request_target", "workflow_dispatch", "schedule", "release", "merge_group", "workflow_run")

        fun parse(text: String, me: String?): RunFilter {
            var filter = RunFilter()
            for (token in tokens(text)) {
                val key = token.substringBefore(':', "")
                val value = token.substringAfter(':', "").trim('"')
                if (value.isEmpty()) continue
                filter = when (key) {
                    "branch" -> filter.copy(branch = value)
                    "is", "status" -> filter.copy(status = value.takeIf { it in STATUSES || it == "completed" })
                    "event" -> filter.copy(event = value)
                    "actor" -> filter.copy(actor = if (value == "@me") me ?: value else value)
                    "workflow" -> filter.copy(workflowFile = value)
                    else -> filter
                }
            }
            return filter
        }

        fun needsViewer(text: String) = "@me" in text

        /** spaces inside quotes belong to the value */
        internal fun tokens(text: String): List<String> {
            val out = mutableListOf<String>()
            val token = StringBuilder()
            var quoted = false
            for (c in text) {
                if (c == '"') quoted = !quoted
                if (c.isWhitespace() && !quoted) {
                    if (token.isNotEmpty()) out += token.toString()
                    token.clear()
                } else token.append(c)
            }
            if (token.isNotEmpty()) out += token.toString()
            return out
        }

        private fun encode(value: String) = java.net.URLEncoder.encode(value, "UTF-8")
    }
}
