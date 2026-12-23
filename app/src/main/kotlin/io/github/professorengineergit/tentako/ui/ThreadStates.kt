package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** notifications don't say whether their issue is open, merged or closed. One small query for all of them does */
internal object ThreadStates {
    private const val MAX = 60
    // thread id -> activity it was asked for, so nothing is asked twice
    private val asked = HashMap<String, Long>()

    suspend fun load(api: GitHubApi, items: List<Notification>, key: String) {
        if (!Background.allowed()) return
        val wanted = items.filter { it.number != null && (it.kind == SubjectKind.ISSUE || it.kind == SubjectKind.PULL_REQUEST) && asked[it.id] != it.updatedAt }.take(MAX)
        if (wanted.isEmpty()) return
        val account = AppGraph.session.active.value
        try {
            val answer = api.query(query(wanted.map { it.repository to it.number!! }), key = key, partial = true).value
            if (AppGraph.session.active.value != account) return
            ThreadSeeds.putAll(parse(answer).map { (thread, seed) -> ThreadSeeds.key(thread.first, thread.second) to seed })
            wanted.forEach { asked[it.id] = it.updatedAt }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // the rows do without
        }
    }

    /** names go into the query as they are, so only real ones */
    internal fun query(threads: List<Pair<String, Int>>): String =
        threads.filter { GitHubLinks.isRepository(it.first) }.distinct().groupBy({ it.first }, { it.second }).entries.withIndex().joinToString("\n", "query {\n", "\n}\n$FIELDS") { (i, entry) ->
            val (owner, name) = entry.key.split('/')
            "r$i: repository(owner: \"$owner\", name: \"$name\") { nameWithOwner " + entry.value.joinToString(" ") { "i$it: issueOrPullRequest(number: $it) { ...I ...P }" } + " }"
        }

    internal fun parse(answer: String): List<Pair<Pair<String, Int>, ThreadSeed>> {
        val data = (Json.parseToJsonElement(answer) as? JsonObject)?.get("data") as? JsonObject ?: return emptyList()
        return data.values.filterIsInstance<JsonObject>().flatMap { repo ->
            val name = repo.text("nameWithOwner") ?: return@flatMap emptyList()
            repo.values.filterIsInstance<JsonObject>().mapNotNull { item ->
                val number = (item["number"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                val pull = item.text("__typename") == "PullRequest"
                val state = when (item.text("state")) {
                    "OPEN" -> if ((item["isDraft"] as? JsonPrimitive)?.booleanOrNull == true) ItemState.DRAFT else ItemState.OPEN
                    "MERGED" -> ItemState.MERGED
                    "CLOSED" -> if (item.text("stateReason") in setOf("NOT_PLANNED", "DUPLICATE")) ItemState.NOT_PLANNED else ItemState.CLOSED
                    else -> null
                }
                (name to number) to ThreadSeed(item.text("title").orEmpty(), state, pull, (item["author"] as? JsonObject)?.text("login"))
            }
        }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private const val FIELDS = """fragment I on Issue { __typename number title state stateReason author { login } }
fragment P on PullRequest { __typename number title state isDraft author { login } }"""
}
