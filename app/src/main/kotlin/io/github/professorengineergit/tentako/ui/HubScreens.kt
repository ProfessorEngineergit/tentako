package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.features.repos.KeepFresh
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.features.repos.RepoSummary
import io.github.professorengineergit.tentako.features.repos.ReposHistory
import io.github.professorengineergit.tentako.features.repos.ReposSource

/** all but the first match github.com/pulls */
enum class PullsTab(@get:StringRes override val label: Int, override val query: String) : SearchTab {
    ALL(R.string.filter_all, "is:open is:pr archived:false involves:@me"),
    REVIEW(R.string.hub_pulls_review, "is:open is:pr archived:false review-requested:@me"),
    CREATED(R.string.hub_pulls_created, "is:open is:pr archived:false author:@me"),
    ASSIGNED(R.string.hub_pulls_assigned, "is:open is:pr archived:false assignee:@me"),
    MENTIONED(R.string.hub_pulls_mentioned, "is:open is:pr archived:false mentions:@me"),
}

class PullsViewModel : SearchHubViewModel<PullsTab>(PullsTab.entries)

// open PRs involving you, across all repos
@Composable
fun PullsScreen(model: PullsViewModel, main: MainViewModel) =
    SearchHubScreen(R.string.tab_pulls, TentakoIcons.PullRequest, R.string.hub_pulls_empty, PullsTab.entries, model, main)

/** where runs may be of interest, none twice */
data class RunPlaces(val failing: List<String>, val involved: List<String>, val own: List<String>, val visited: List<String>) {
    val none get() = failing.isEmpty() && involved.isEmpty() && own.isEmpty() && visited.isEmpty()
}

/** failing checks first, then by activity */
fun actionRepositories(inbox: InboxState, work: List<String> = emptyList(), own: List<String> = emptyList(), visited: List<String> = emptyList()): RunPlaces {
    val seen = HashSet<String>()
    fun fresh(names: List<String>) = names.filter { seen.add(it.lowercase()) }
    return RunPlaces(
        failing = fresh(inbox.active.filter { it.reason == Reason.CI }.map { it.repository }),
        involved = fresh(inbox.active.map { it.repository } + work),
        own = fresh(own), visited = fresh(visited),
    )
}

// GitHub has no cross-repo runs list, so this lists the repositories somebody has to do with and each opens its runs
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionsHubScreen(inbox: InboxViewModel, main: MainViewModel) {
    val state by inbox.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (!state.loadedOnce) inbox.load(refresh = false) }
    KeepFresh(state.fetchedAt, busy = state.loading, scopes = remember { setOf(Freshness.INBOX) }) { inbox.load(it) }
    // the same models as in My work and Explore
    val work: WorkViewModel = viewModel { WorkViewModel() }
    val workState by work.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (workState.results.isEmpty() && (AppGraph.session.demo || Background.allowed())) work.revalidate(false, all = true) }
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val mine: LoadModel<List<RepoSummary>> = viewModel(key = "repos:mine:$session") { LoadModel { ReposSource.myRepos(it) } }
    val mineState by mine.state.collectAsStateWithLifecycle()
    KeepFresh(mine, remember { setOf(Freshness.USER) })
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    val places = remember(state.active, workState.results, mineState.loaded, history.visited) {
        actionRepositories(
            state, workState.results.values.flatMap { it.loaded.value }.sortedByDescending { it.updatedAt }.map { it.repository },
            mineState.loaded?.value.orEmpty().filter { !it.archived }.map { it.fullName }, history.visited.map { it.fullName },
        )
    }
    val waiting = !state.loadedOnce || (mineState.loaded == null && mineState.problem == null)
    val problem = state.problem ?: mineState.problem
    val rows = rememberLazyListState()
    val reload = { inbox.load(refresh = true); mine.load(true) }
    ScreenScaffold(stringResource(R.string.tab_actions), main) { padding ->
        RefreshBox(
            isRefreshing = (state.loading && state.loadedOnce) || (mineState.loading && mineState.loaded != null), onRefresh = reload,
            modifier = Modifier.fillMaxSize().underBars(padding),
        ) {
            when {
                places.none && waiting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                places.none && problem != null -> EmptyState(TentakoIcons.CloudOff, problem.message(), action = stringResource(R.string.retry), onAction = reload)
                places.none -> EmptyState(TentakoIcons.Checks, stringResource(R.string.actions_hub_empty), stringResource(R.string.actions_hub_empty_text))
                else -> LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = listEnd()) {
                    problem?.let { item(key = "problem") { RefreshFailed(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), reload) } }
                    item(key = "note") {
                        Text(
                            stringResource(R.string.actions_hub_note), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    repositories(R.string.actions_hub_failing, places.failing, main, failing = true)
                    repositories(R.string.actions_hub_involved, places.involved, main)
                    repositories(R.string.actions_hub_repos, places.own, main)
                    repositories(R.string.repos_recently_visited, places.visited, main)
                }
            }
            ToTop(rows, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
        }
    }
}

private fun LazyListScope.repositories(@StringRes title: Int, names: List<String>, main: MainViewModel, failing: Boolean = false) {
    if (names.isEmpty()) return
    item(key = title) { SectionHeader(stringResource(title)) }
    itemsIndexed(names, key = { _, it -> it }) { index, name -> RepoRunsRow(name, failing, main, Modifier.grouped(index, names.size)) }
}

@Composable
private fun RepoRunsRow(repository: String, failing: Boolean, main: MainViewModel, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clickable { main.navigate(Route.Screen("actions", listOf(repository))) }.padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TentakoIcons.Checks, null, tint = if (failing) LocalStateColors.current.closed else colors.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        RepoLabel(repository, null, MaterialTheme.typography.bodyLarge, colors.onSurface)
    }
}
