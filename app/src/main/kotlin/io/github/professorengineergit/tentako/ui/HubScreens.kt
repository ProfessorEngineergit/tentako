package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import io.github.professorengineergit.tentako.features.issues.overOpen
import io.github.professorengineergit.tentako.features.issues.OwnChanges
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.collectAsState
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.data.Freshness
import androidx.compose.runtime.remember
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** each matches github.com/pulls */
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
                SavedFirst.run(refresh, load = { fetch(tab, it) }) { loaded -> current.update { it.copy(results = it.results + (tab to loaded), loading = false) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    private suspend fun fetch(tab: PullsTab, refresh: Boolean) =
        (if (AppGraph.session.demo) Loaded(Demo.work(tab.query), System.currentTimeMillis(), null) else AppGraph.api.search(tab.query, refresh)).also { ThreadSeeds.putWork(it.value) }

    private var background: Job? = null

    // shown tab first, then the rest
    fun revalidate(refresh: Boolean, all: Boolean = false) {
        if (background?.isActive == true || job?.isActive == true) return
        val first = current.value.tab
        val tabs = listOf(first) + PullsTab.entries.filter { it != first && (all || it in current.value.results) }
        background = viewModelScope.launch {
            for (tab in tabs) {
                try {
                    val loaded = fetch(tab, refresh)
                    current.update { s ->
                        val old = s.results[tab]
                        if (loaded.stale != null && old != null && old.stale == null) s else s.copy(results = s.results + (tab to loaded))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    break
                }
            }
        }
    }
}

// open PRs involving you, across all repos
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PullsScreen(model: PullsViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val level = LocalSettings.current.motion
    LaunchedEffect(Unit) { if (state.tab !in state.results) model.load(false) }
    val result = state.results[state.tab]
    KeepFresh(result?.fetchedAt, failed = result == null && state.problem != null, busy = state.loading) { model.revalidate(it) }
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }
    val selection = rememberSelection()
    // closed or merged here a moment ago, the search still lists it
    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    val items = remember(result, own) { result?.let { own.overOpen(it.value, it.fetchedAt) }.orEmpty() }
    val rows = rememberLazyListState()
    PreloadRows(rows, remember(items) { items.associate { it.key to PreloadTarget(it.repository, it.number, it.updatedAt) } })
    // a rotation starts this again without a change
    var shownTab by rememberSaveable { mutableStateOf(state.tab) }
    LaunchedEffect(state.tab) {
        if (shownTab != state.tab) selection.clear()
        shownTab = state.tab
    }
    LaunchedEffect(items) { if (result != null) selection.retain(items.map { it.key }.toSet()) }
    ScreenScaffold(
        stringResource(R.string.tab_pulls), main,
        selectionBar = if (!selection.active) null else ({
            SelectionBar(selection, all = { items.map { it.key } }) {
                LinkActions(selection) { items.filter { it.key in selection }.map { it.webUrl } }
            }
        }),
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PullsTab.entries) { tab ->
                    FilterChip(selected = state.tab == tab, onClick = { model.select(tab) }, label = { Text(stringResource(tab.label)) })
                }
            }
            StaleBanner(result?.stale, result?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (result != null && result.stale == null) state.problem?.let { RefreshFailed(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { model.load(true) } }
            RefreshBox(isRefreshing = state.loading && result != null, onRefresh = { model.load(true) }, modifier = Modifier.fillMaxSize()) {
                when {
                    result == null && state.problem != null -> EmptyState(
                        TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry),
                    ) { model.load(true) }
                    result == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                    items.isEmpty() -> EmptyState(TentakoIcons.PullRequest, stringResource(R.string.hub_pulls_empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), state = rows, contentPadding = listEnd()) {
                        itemsIndexed(items, key = { _, it -> "${it.repository}#${it.number}" }) { index, item ->
                            ThreadRow(
                                repository = item.repository, number = item.number, title = item.title, state = item.state, isPullRequest = item.isPullRequest,
                                info = listOf(item.author, timeText(item.updatedAt)), comments = item.comments,
                                highlighted = open?.repository == item.repository && open.number == item.number,
                                selection = selection, key = item.key, onOpen = { main.navigate(Route.Thread(item.repository, item.number, item.title)) },
                                modifier = Modifier.animateItem(Motion.itemFade(level), Motion.itemPlacement(level), Motion.itemFade(level))
                                    .grouped(index, items.size),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** failing checks first, then by activity */
fun actionRepositories(inbox: InboxState): Pair<List<String>, List<String>> {
    val failing = inbox.active.filter { it.reason == Reason.CI }.map { it.repository }.distinct()
    val others = inbox.active.map { it.repository }.distinct().filter { it !in failing }
    return failing to others
}

// GitHub has no cross-repo runs list, so this lists inbox repos (failing first) and each opens its runs
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionsHubScreen(inbox: InboxViewModel, main: MainViewModel) {
    val state by inbox.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (!state.loadedOnce) inbox.load(refresh = false) }
    KeepFresh(state.fetchedAt, busy = state.loading, scopes = remember { setOf(Freshness.INBOX) }) { inbox.load(it) }
    val (failing, others) = actionRepositories(state)
    ScreenScaffold(stringResource(R.string.tab_actions), main) { padding ->
        RefreshBox(
            isRefreshing = state.loading && state.loadedOnce, onRefresh = { inbox.load(refresh = true) },
            modifier = Modifier.fillMaxSize().underBars(padding),
        ) {
            when {
                !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                failing.isEmpty() && others.isEmpty() && state.problem != null -> EmptyState(
                    TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry),
                ) { inbox.load(refresh = true) }
                failing.isEmpty() && others.isEmpty() -> EmptyState(
                    TentakoIcons.Checks, stringResource(R.string.actions_hub_empty), stringResource(R.string.actions_hub_empty_text),
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = listEnd()) {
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
