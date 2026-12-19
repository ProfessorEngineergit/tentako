package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.core.GitHubLinks

/**
 * Routes:
 *
 * - `[repo]` runs of a repository, `[repo, "filter", query]` with GitHub's filter text,
 *   `[repo, "workflow", "ci.yml"]` runs of one workflow
 * - `[repo, "runs", id]` and `[repo, "runs", id, "attempts", n]` a run
 * - `[repo, "jobs", id, "logs"]` a job's log
 * - `[repo, "workflows"]` the workflows, `[repo, "workflows", id, "run"]` starting one
 * - `["settings"]` settings
 */
object ActionsLinks {
    const val SETTINGS = "settings"

    fun runs(repository: String) = listOf(repository)
    fun run(repository: String, id: Long, attempt: Int? = null) =
        listOf(repository, "runs", id.toString()) + (attempt?.let { listOf("attempts", it.toString()) } ?: emptyList())
    fun log(repository: String, jobId: Long) = listOf(repository, "jobs", jobId.toString(), "logs")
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
                if (filter.isEmpty()) runs(repository) else listOf(repository, "filter", filter)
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
    /** resolved to [workflowId] once workflows load */
    val workflowFile: String? = null,
    val branch: String? = null,
    val status: String? = null,
    val event: String? = null,
    val actor: String? = null,
) {
    val isEmpty: Boolean get() = this == RunFilter()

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
        val EVENTS = listOf("push", "pull_request", "pull_request_target", "workflow_dispatch", "schedule", "release", "merge_group", "workflow_run")

        fun parse(text: String, me: String?): RunFilter {
            var filter = RunFilter()
            for (token in text.split(' ').filter { it.isNotBlank() }) {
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

        private fun encode(value: String) = java.net.URLEncoder.encode(value, "UTF-8")
    }
}
