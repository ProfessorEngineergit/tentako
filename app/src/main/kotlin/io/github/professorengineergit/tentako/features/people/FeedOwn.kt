package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant

/**
 * who starred or forked your repos. github's feeds leave that out, so it's built
 * from the newest stargazers and forks of your most starred repos
 */
object FeedOwn {
    const val PREFIX = "own:"
    private const val REPOS = 8
    /** GitHub refuses pages after this one */
    private const val LAST_PAGE = 400
    private const val STAR_JSON = "application/vnd.github.star+json"

    suspend fun load(path: String, refresh: Boolean): List<FeedEvent>? {
        if (!path.startsWith(PREFIX)) return null
        val login = path.removePrefix(PREFIX)
        val api = AppGraph.api
        val repos = api.read("/users/$login/repos?type=owner&sort=pushed&per_page=100", refresh) { body ->
            (GitHubApi.decoder.parseToJsonElement(body) as JsonArray).map { it.jsonObject }
                .filter { it.int("stargazers_count") + it.int("forks_count") > 0 && it["fork"]?.jsonPrimitive?.contentOrNull != "true" }
                .sortedByDescending { it.int("stargazers_count") + it.int("forks_count") }
                .take(REPOS)
                .mapNotNull { r -> r.str("full_name")?.let { it to r } }
        }.value
        return coroutineScope {
            repos.map { (name, r) ->
                async {
                    val stars = if (r.int("stargazers_count") == 0) emptyList() else runCatching { stars(name, r.int("stargazers_count"), refresh) }.getOrDefault(emptyList())
                    val forks = if (r.int("forks_count") == 0) emptyList() else runCatching { forks(name, refresh) }.getOrDefault(emptyList())
                    stars + forks
                }
            }.flatMap { it.await() }
        }.sortedByDescending { it.createdAt }.take(150)
    }

    private suspend fun stars(repo: String, total: Int, refresh: Boolean): List<FeedEvent> {
        // stargazers come oldest first, the newest are on the last page
        val last = ((total - 1) / 30 + 1).coerceAtMost(LAST_PAGE)
        return AppGraph.api.read("/repos/$repo/stargazers?per_page=30&page=$last", refresh, STAR_JSON) { body ->
            (GitHubApi.decoder.parseToJsonElement(body) as JsonArray).mapNotNull { el ->
                val o = el.jsonObject
                val user = o["user"]?.jsonObject ?: return@mapNotNull null
                val who = user.str("login") ?: return@mapNotNull null
                FeedEvent(
                    id = "star:$repo:$who", kind = FeedKind.STARRED, actor = who, actorAvatar = user.str("avatar_url"),
                    repo = repo, createdAt = o.time("starred_at"), url = "${Hosts.web}/$repo",
                )
            }
        }.value
    }

    private suspend fun forks(repo: String, refresh: Boolean): List<FeedEvent> =
        AppGraph.api.read("/repos/$repo/forks?sort=newest&per_page=20", refresh) { body ->
            (GitHubApi.decoder.parseToJsonElement(body) as JsonArray).mapNotNull { el ->
                val o = el.jsonObject
                val name = o.str("full_name") ?: return@mapNotNull null
                val owner = o["owner"]?.jsonObject
                FeedEvent(
                    id = "fork:$name", kind = FeedKind.FORKED, actor = owner?.str("login") ?: name.substringBefore('/'),
                    actorAvatar = owner?.str("avatar_url"), repo = repo, createdAt = o.time("created_at"),
                    url = "${Hosts.web}/$name", target = name,
                )
            }
        }.value

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.intOrNull ?: 0
    private fun JsonObject.time(key: String) = str(key)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
}
