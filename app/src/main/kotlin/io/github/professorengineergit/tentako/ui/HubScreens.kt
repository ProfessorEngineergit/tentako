package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.data.RowDensity
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The pull request searches of the Pulls tab; each matches github.com/pulls. */
enum class PullsTab(@StringRes val label: Int, val query: String) {
    REVIEW(R.string.hub_pulls_review, "is:open is:pr archived:false review-requested:@me"),
    CREATED(R.string.hub_pulls_created, "is:open is:pr archived:false author:@me"),
    ASSIGNED(R.string.hub_pulls_assigned, "is:open is:pr archived:false assignee:@me"),
    MENTIONED(R.string.hub_pulls_mentioned, "is:open is:pr archived:false mentions:@me"),
}

data class PullsState(
    val tab: PullsTab = PullsTab.REVIEW,
    val results: Map<PullsTab, Loaded<List<WorkItem>>> = emptyMap(),
    val loading: Boolean = false,
    val problem: Problem? = null,
)

class PullsViewModel : ViewModel() {
    private val current = MutableStateFlow(PullsState())
    val state: StateFlow<PullsState> = current.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch { AppGraph.session.state.collect { current.value = PullsState(tab = current.value.tab) } }
    }

    fun select(tab: PullsTab) {
        current.update { it.copy(tab = tab, problem = null) }
        if (tab !in current.value.results) load(false)
    }

    fun load(refresh: Boolean) {
        val tab = current.value.tab
        job?.cancel()
        current.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                val loaded = if (AppGraph.session.demo) Loaded(Demo.work(tab.query), System.currentTimeMillis(), null)
                else AppGraph.api.search(tab.query, refresh)
                current.update { it.copy(results = it.results + (tab to loaded), loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }
}

/** The Pulls tab: open pull requests that involve you, in all repositories. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PullsScreen(model: PullsViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val level = LocalSettings.current.motion
    LaunchedEffect(Unit) { if (state.tab !in state.results) model.load(false) }
    val result = state.results[state.tab]
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }
    val selection = rememberSelection()
    val items = result?.value.orEmpty()
    LaunchedEffect(state.tab) { selection.clear() }
    LaunchedEffect(items) { selection.retain(items.map { it.key }.toSet()) }
    ScreenScaffold(
        stringResource(R.string.tab_pulls), main,
        selectionBar = if (!selection.active) null else ({
            SelectionBar(selection, all = { items.map { it.key } }) {
                LinkActions(selection) { items.filter { it.key in selection }.map { it.webUrl } }
            }
        }),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PullsTab.entries) { tab ->
                    FilterChip(selected = state.tab == tab, onClick = { model.select(tab) }, label = { Text(stringResource(tab.label)) })
                }
            }
            StaleBanner(result?.stale, result?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            PullToRefreshBox(isRefreshing = state.loading && result != null, onRefresh = { model.load(true) }, modifier = Modifier.fillMaxSize()) {
                when {
                    result == null && state.problem != null -> EmptyState(
                        TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry),
                    ) { model.load(true) }
                    result == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    result.value.isEmpty() -> EmptyState(TentakoIcons.PullRequest, stringResource(R.string.hub_pulls_empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        itemsIndexed(result.value, key = { _, it -> "${it.repository}#${it.number}" }) { index, item ->
                            PullRow(
                                item, highlighted = open?.repository == item.repository && open.number == item.number,
                                selection = selection,
                                modifier = Modifier.animateItem(Motion.itemFade(level), Motion.itemPlacement(level), Motion.itemFade(level))
                                    .grouped(index, result.value.size),
                            ) { main.navigate(Route.Thread(item.repository, item.number, item.title)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PullRow(item: WorkItem, highlighted: Boolean, selection: Selection, modifier: Modifier, onOpen: () -> Unit) {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    val selected = item.key in selection
    Row(
        modifier.containerTransform(Motion.threadKey(item.repository, item.number)).fillMaxWidth()
            .background(if (highlighted || selected) colors.secondaryContainer else Color.Transparent)
            .selectableRow(selection, item.key, onOpen)
            .padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 14.dp),
    ) {
        if (selected) Icon(TentakoIcons.Done, null, Modifier.padding(top = 2.dp).size(20.dp), tint = colors.primary)
        else Icon(
            stateIcon(item.state, item.isPullRequest), stringResource(stateText(item.state)),
            Modifier.padding(top = 2.dp).size(20.dp), tint = LocalStateColors.current.of(item.state),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${item.repository} #${item.number}", style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(item.author, timeText(item.updatedAt)).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
        }
    }
}

/** Repositories for the Actions tab: those with failing checks first, then the rest by activity. */
fun actionRepositories(inbox: InboxState): Pair<List<String>, List<String>> {
    val failing = inbox.active.filter { it.reason == Reason.CI }.map { it.repository }.distinct()
    val others = inbox.active.map { it.repository }.distinct().filter { it !in failing }
    return failing to others
}

/**
 * The Actions tab. GitHub has no list of workflow runs across repositories, so this lists the
 * repositories from the inbox (failing checks first); each opens its runs.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionsHubScreen(inbox: InboxViewModel, main: MainViewModel) {
    val state by inbox.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { inbox.load(refresh = false) }
    val (failing, others) = actionRepositories(state)
    ScreenScaffold(stringResource(R.string.tab_actions), main) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.loadedOnce, onRefresh = { inbox.load(refresh = true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                failing.isEmpty() && others.isEmpty() -> EmptyState(
                    TentakoIcons.Checks, stringResource(R.string.actions_hub_empty), stringResource(R.string.actions_hub_empty_text),
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Text(
                            stringResource(R.string.actions_hub_note), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    if (failing.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.actions_hub_failing)) }
                        itemsIndexed(failing, key = { _, it -> "f:$it" }) { index, repo -> RepoRunsRow(repo, failing = true, main, Modifier.grouped(index, failing.size)) }
                    }
                    if (others.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.actions_hub_repos)) }
                        itemsIndexed(others, key = { _, it -> "o:$it" }) { index, repo -> RepoRunsRow(repo, failing = false, main, Modifier.grouped(index, others.size)) }
                    }
                }
            }
        }
    }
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
        Text(repository, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
