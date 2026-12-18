package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

/** One of your lists of starred repositories, with what is in it. */
data class StarList(val name: String, val repos: List<RepoSummary>)

object StarsSource {
    private val json = Json { ignoreUnknownKeys = true }

    private const val LISTS = "query { viewer { lists(first: 50) { nodes { name items(first: 100) { nodes { " +
        "... on Repository { nameWithOwner description primaryLanguage { name } stargazerCount forkCount isPrivate isArchived } } } } } } }"

    fun parseLists(body: String): List<StarList> {
        fun obj(e: Any?) = e as? JsonObject
        val nodes = obj(obj(obj(obj(json.parseToJsonElement(body))?.get("data"))?.get("viewer"))?.get("lists"))?.get("nodes") as? JsonArray ?: return emptyList()
        return nodes.mapNotNull { n ->
            val o = obj(n) ?: return@mapNotNull null
            val name = (o["name"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val repos = (obj(o["items"])?.get("nodes") as? JsonArray).orEmpty().mapNotNull { r ->
                val ro = obj(r) ?: return@mapNotNull null
                val full = (ro["nameWithOwner"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                RepoSummary(
                    full, (ro["description"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                    (obj(ro["primaryLanguage"])?.get("name") as? JsonPrimitive)?.content,
                    (ro["stargazerCount"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                    (ro["forkCount"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0, 0,
                    isPrivate = (ro["isPrivate"] as? JsonPrimitive)?.content == "true",
                    archived = (ro["isArchived"] as? JsonPrimitive)?.content == "true",
                )
            }
            StarList(name, repos)
        }
    }

    suspend fun lists(): List<StarList> {
        if (AppGraph.session.demo) return listOf(StarList("Compose", ReposDemo.repos.take(2)), StarList("Tools", ReposDemo.repos.drop(2).take(2)))
        return try {
            parseLists(AppGraph.api.query(LISTS, key = "repos:star-lists").value)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun starred(page: Int, refresh: Boolean): Loaded<Chunk<RepoSummary>> {
        if (AppGraph.session.demo) return Loaded(Chunk(if (page == 1) ReposDemo.repos else emptyList(), more = false), System.currentTimeMillis(), null)
        return AppGraph.api.read("/user/starred?per_page=${ReposSource.PAGE}&page=$page", refresh, parse = ReposJson::repos).chunk()
    }

    /** Repositories created in the last [days] days with the most stars: what is new and taking off. */
    fun risingQuery(days: Long, language: String?, today: LocalDate = LocalDate.now()) =
        "created:>${today.minusDays(days)}" + (language?.let { " language:\"$it\"" } ?: "")

    suspend fun rising(days: Long, language: String?, page: Int, refresh: Boolean): Loaded<Chunk<RepoSummary>> {
        val result = ReposSource.search(SearchScope.REPOSITORIES, risingQuery(days, language), "stars:desc", page, refresh)
        val repos = result.value.items.mapNotNull { (it as? SearchHit.RepoHit)?.repo }
        return Loaded(Chunk(repos, result.value.total, more = page < 5 && repos.size >= ReposSource.PAGE), result.fetchedAt, result.stale)
    }
}

/** All your stars, with a chip per star list. */
@Composable
fun StarsScreen(main: MainViewModel) {
    var lists by remember { mutableStateOf<List<StarList>>(emptyList()) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { lists = StarsSource.lists() }
    val model: PagedModel<RepoSummary> = viewModel(key = "repos:stars") { PagedModel { p, r -> StarsSource.starred(p, r) } }
    ScreenScaffold(
        stringResource(R.string.repos_your_stars), main,
        actions = { IconButton(onClick = { main.webLink = "https://github.com/stars" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (lists.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = chosen == null, onClick = { chosen = null }, label = { Text(stringResource(R.string.repos_stars_all)) }) }
                    items(lists, key = { it.name }) { l ->
                        FilterChip(selected = chosen == l.name, onClick = { chosen = l.name }, label = { Text("${l.name} · ${l.repos.size}") })
                    }
                }
            }
            val list = lists.firstOrNull { it.name == chosen }
            if (list == null) {
                PagedList(model, stringResource(R.string.repos_none_yet), Modifier.fillMaxWidth(), key = { it.fullName }) { repo ->
                    RepoRow(repo) { main.repos(RepoPaths.repo(repo.fullName)) }
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
                    items(list.repos, key = { it.fullName }) { repo -> RepoRow(repo) { main.repos(RepoPaths.repo(repo.fullName)) } }
                }
            }
        }
    }
}

/** New repositories with the most stars this week, month or today, optionally in one language. */
@Composable
fun RisingScreen(main: MainViewModel) {
    var days by rememberSaveable { mutableStateOf(7L) }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    val model: PagedModel<RepoSummary> = viewModel(key = "repos:rising:$days:$language") { PagedModel { p, r -> StarsSource.rising(days, language, p, r) } }
    ScreenScaffold(
        stringResource(R.string.repos_rising), main, subtitle = stringResource(R.string.repos_rising_why),
        actions = { IconButton(onClick = { main.webLink = "https://github.com/trending" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(1L to R.string.repos_rising_today, 7L to R.string.repos_rising_week, 30L to R.string.repos_rising_month)) { (d, label) ->
                    FilterChip(selected = days == d, onClick = { days = d }, label = { Text(stringResource(label)) })
                }
                items(listOf("Kotlin", "Rust", "TypeScript", "Python", "Go", "Swift")) { l ->
                    FilterChip(selected = language == l, onClick = { language = if (language == l) null else l }, label = { Text(l) })
                }
            }
            PagedList(model, stringResource(R.string.repos_none_yet), Modifier.fillMaxWidth(), key = { it.fullName }) { repo ->
                RepoRow(repo) { main.repos(RepoPaths.repo(repo.fullName)) }
            }
        }
    }
}
