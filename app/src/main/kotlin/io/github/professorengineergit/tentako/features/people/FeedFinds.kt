package io.github.professorengineergit.tentako.features.people

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Session
import io.github.professorengineergit.tentako.features.repos.ReposSource
import io.github.professorengineergit.tentako.features.repos.SearchHit
import io.github.professorengineergit.tentako.features.repos.SearchScope
import io.github.professorengineergit.tentako.features.repos.Starred
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** a repository somebody may not know, with the topic of their stars that led there */
data class Find(val card: RepoSummary, val topic: String)

/** Few, with a reason that is true, and each only for some days */
object FeedFinds {
    const val MOST = 4
    private const val TOPICS_A_DAY = 3
    /** a topic of one single star says nothing about somebody */
    private const val OFTEN = 3
    /** on every other repository */
    private val GENERIC = setOf(
        "hacktoberfest", "android", "ios", "linux", "windows", "macos", "app", "library", "framework", "tool", "tools", "api", "cli", "awesome", "open-source", "opensource",
        "javascript", "typescript", "python", "java", "kotlin", "rust", "go", "golang", "c", "cpp", "csharp", "swift", "php", "ruby", "nodejs", "react", "web", "github",
    )
    const val QUERY = "query { viewer { starredRepositories(first: 100, orderBy: {field: STARRED_AT, direction: DESC}) { nodes { repositoryTopics(first: 10) { nodes { topic { name } } } } } } }"

    @Serializable private data class Answer(val data: Data? = null)
    @Serializable private data class Data(val viewer: Viewer? = null)
    @Serializable private data class Viewer(val starredRepositories: Stars = Stars())
    @Serializable private data class Stars(val nodes: List<Repo?> = emptyList())
    @Serializable private data class Repo(val repositoryTopics: Topics = Topics())
    @Serializable private data class Topics(val nodes: List<Node?> = emptyList())
    @Serializable private data class Node(val topic: Topic = Topic())
    @Serializable private data class Topic(val name: String = "")

    fun parse(body: String): List<List<String>> =
        GitHubApi.decoder.decodeFromString<Answer>(body).data?.viewer?.starredRepositories?.nodes.orEmpty().filterNotNull().map { r -> r.repositoryTopics.nodes.mapNotNull { it?.topic?.name?.ifEmpty { null } } }

    /** the ones that come up again and again, most often first */
    fun topics(stars: List<List<String>>): List<String> =
        stars.flatMap { it.distinct() }.filter { it !in GENERIC }.groupingBy { it }.eachCount().filter { it.value >= OFTEN }.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }

    /** other ones tomorrow */
    fun today(topics: List<String>, day: Long): List<String> {
        val pool = topics.take(12)
        if (pool.size <= TOPICS_A_DAY) return pool
        return List(TOPICS_A_DAY) { pool[((day * TOPICS_A_DAY + it) % pool.size).toInt()] }.distinct()
    }

    /** young, but others have looked at it already */
    fun search(topic: String, today: LocalDate): String = "topic:$topic created:>${today.minusMonths(9)} pushed:>${today.minusDays(45)} stars:>25 archived:false"

    /** one of each topic in turn. [known]: starred, their own, unwanted or already in the list. Lowercase */
    fun pick(found: List<Pair<String, List<String>>>, known: Set<String>): List<Pair<String, String>> {
        val used = known.toMutableSet()
        val left = found.map { (topic, repos) -> topic to repos.toMutableList() }
        val out = mutableListOf<Pair<String, String>>()
        while (out.size < MOST && left.any { it.second.isNotEmpty() }) for ((topic, repos) in left) {
            while (repos.isNotEmpty()) {
                val repo = repos.removeAt(0)
                if (used.add(repo.lowercase())) { out += repo to topic; break }
            }
        }
        return out.take(MOST)
    }

    internal suspend fun load(taste: Taste): List<Find> = coroutineScope {
        val me = AppGraph.login.orEmpty()
        val answer = AppGraph.api.query(QUERY, JsonObject(emptyMap()), key = "feed:topics", partial = true)
        val day = LocalDate.now()
        val found = today(topics(parse(answer.value)), day.toEpochDay()).map { topic ->
            async { topic to ReposSource.search(SearchScope.REPOSITORIES, search(topic, day), "stars:desc", 1, false).value.items.filterIsInstance<SearchHit.RepoHit>().map { it.repo.fullName } }
        }.awaitAll()
        val unwanted = taste.repos.filterValues { it < 0 }.keys + FeedTaste.shownBefore()
        val names = pick(found.map { (topic, repos) -> topic to repos.filter { !it.substringBefore('/').equals(me, ignoreCase = true) }.take(12) }, unwanted)
        // tells which ones have our star already, too
        val cards = PeopleApi.repoCards(names.map { it.first })
        val starred = Starred.state.value
        names.mapNotNull { (repo, topic) -> cards[repo]?.takeIf { starred[repo]?.starred != true }?.let { Find(it, topic) } }
    }
}

/** asked for once a visit. Without an answer the feed simply has none */
class FindsModel : ViewModel() {
    var finds by mutableStateOf<List<Find>>(emptyList())
        private set
    var done by mutableStateOf(false)
        private set
    private var started = false

    fun load(taste: Taste) {
        if (started) return
        started = true
        if (AppGraph.session.demo) finds = PeopleDemo.finds
        if (AppGraph.session.state.value != Session.Kind.ACCOUNT) { done = true; return }
        viewModelScope.launch {
            try {
                finds = FeedFinds.load(taste)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                started = false
            } finally {
                done = true
            }
        }
    }

    /** gives back a way to undo it */
    fun drop(find: Find): () -> Unit {
        val before = finds
        finds = finds - find
        return { finds = before }
    }
}
