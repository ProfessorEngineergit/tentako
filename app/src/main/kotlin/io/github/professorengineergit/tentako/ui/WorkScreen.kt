package io.github.professorengineergit.tentako.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.features.issues.IssuesSettings
import io.github.professorengineergit.tentako.features.issues.OwnChanges
import io.github.professorengineergit.tentako.features.issues.overOpen
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** one GitHub search per tab, so results match github.com */
enum class WorkTab(@StringRes val label: Int, val query: String) {
    REVIEWS(R.string.work_reviews, "is:open is:pr archived:false review-requested:@me"),
    MINE(R.string.work_mine, "is:open is:pr archived:false author:@me"),
    ASSIGNED(R.string.work_assigned, "is:open archived:false assignee:@me"),
    MENTIONED(R.string.work_mentioned, "is:open archived:false mentions:@me"),
}

data class WorkState(
    val tab: WorkTab = WorkTab.REVIEWS,
    val results: Map<WorkTab, Loaded<List<WorkItem>>> = emptyMap(),
    val loading: Boolean = false,
    val problem: Problem? = null,
)

class WorkViewModel : ViewModel() {
    private val current = MutableStateFlow(WorkState())
    val state: StateFlow<WorkState> = current.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch { AppGraph.session.state.collect { current.value = WorkState(tab = current.value.tab) } }
    }

    fun select(tab: WorkTab) {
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

    private suspend fun fetch(tab: WorkTab, refresh: Boolean): Loaded<List<WorkItem>> {
        val loaded = if (AppGraph.session.demo) Loaded(Demo.work(tab.query), System.currentTimeMillis(), null) else AppGraph.api.search(tab.query, refresh)
        ThreadSeeds.putWork(loaded.value)
        return loaded
    }

    private var background: Job? = null

    // shown tab first, then the rest
    fun revalidate(refresh: Boolean, all: Boolean = false) {
        if (background?.isActive == true || job?.isActive == true) return
        val first = current.value.tab
        val tabs = listOf(first) + WorkTab.entries.filter { it != first && (all || it in current.value.results) }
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WorkScreen(model: WorkViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (state.tab !in state.results) model.load(false) }
    val result = state.results[state.tab]
    KeepFresh(result?.fetchedAt, failed = result == null && state.problem != null, busy = state.loading) { model.revalidate(it) }
    val scroll = rootScroll()
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }
    val selection = rememberSelection()
    // closed or merged here a moment ago, the search still lists it
    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    val prefs by IssuesSettings.state.collectAsState()
    val shown = remember(state.results, own, prefs.hideBots) {
        state.results.mapValues { (_, loaded) -> own.overOpen(loaded.value, loaded.fetchedAt).filterNot { prefs.hideBots && it.byBot } }
    }
    val items = shown[state.tab].orEmpty()
    val bots = remember(state.results) { state.results.values.any { loaded -> loaded.value.any { it.byBot } } }
    // every tab keeps its own place
    val rows = rememberSaveable(state.tab, saver = LazyListState.Saver) { LazyListState() }
    BarComesBack(rows, scroll.state)
    PreloadRows(rows, remember(items) { items.associate { it.key to PreloadTarget(it.repository, it.number, it.updatedAt) } })
    var shownTab by rememberSaveable { mutableStateOf(state.tab) }
    LaunchedEffect(state.tab) {
        if (shownTab != state.tab) selection.clear()
        shownTab = state.tab
    }
    LaunchedEffect(items) { if (result != null) selection.retain(items.map { it.key }.toSet()) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (selection.active) SelectionBar(selection, all = { items.map { it.key } }) {
                LinkActions(selection) { items.filter { it.key in selection }.map { it.webUrl } }
            } else RootTopBar(
                stringResource(R.string.tab_work), scroll,
                navigationIcon = { DrawerButton(main) },
                actions = { LayoutButton(main) },
            )
        },
    ) { padding -> BehindBars(padding) {
        Column(Modifier.fillMaxSize().underBars(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WorkTab.entries) { tab ->
                    FilterChip(selected = state.tab == tab, onClick = { model.select(tab) }, label = {
                        Text(stringResource(tab.label) + shown[tab]?.size?.takeIf { it > 0 }?.let { " " + workCount(it, state.results[tab]?.value?.size ?: 0) }.orEmpty())
                    })
                }
                if (bots) item {
                    FilterChip(
                        selected = prefs.hideBots, onClick = { IssuesSettings.update { it.copy(hideBots = !it.hideBots) } },
                        label = { Text(stringResource(R.string.work_no_bots)) },
                    )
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
                    items.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.work_empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = listEnd()) {
                        itemsIndexed(items, key = { _, it -> it.key }) { index, item ->
                            ThreadRow(
                                item.repository, item.number, item.title, item.state, item.isPullRequest,
                                info = listOf(item.author, timeText(item.updatedAt)), comments = item.comments,
                                selection = selection, key = item.key, onOpen = { main.navigate(Route.Thread(item.repository, item.number, item.title)) },
                                modifier = Modifier.grouped(index, items.size), highlighted = open?.repository == item.repository && open.number == item.number,
                            )
                        }
                    }
                }
                ToTop(rows, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
            }
        }
    } }
}

internal val WorkItem.byBot get() = author.endsWith("[bot]")

/** the search gives 50 at once, there may be more */
internal fun workCount(shown: Int, loaded: Int): String = if (loaded >= 50) "$shown+" else "$shown"

internal val WorkItem.key get() = "$repository#$number"
