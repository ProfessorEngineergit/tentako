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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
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

/** Each tab is one GitHub search, so it always matches what github.com shows for it. */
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WorkScreen(model: WorkViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (state.tab !in state.results) model.load(false) }
    val result = state.results[state.tab]
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val selection = rememberSelection()
    val items = result?.value.orEmpty()
    LaunchedEffect(state.tab) { selection.clear() }
    LaunchedEffect(items) { selection.retain(items.map { it.key }.toSet()) }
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
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WorkTab.entries) { tab ->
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
                    result.value.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.work_empty))
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(result.value, key = { _, it -> "${it.repository}#${it.number}" }) { index, item ->
                            Box(Modifier.grouped(index, result.value.size)) {
                                WorkRow(item, selection) { main.navigate(Route.Thread(item.repository, item.number, item.title)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkRow(item: WorkItem, selection: Selection, onOpen: () -> Unit) {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    val selected = item.key in selection
    Row(
        Modifier.fillMaxWidth().background(if (selected) colors.secondaryContainer else Color.Transparent)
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
                listOfNotNull(item.author, timeText(item.updatedAt), item.comments.takeIf { it > 0 }?.let { "💬 $it" }).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
        }
    }
}

/** The key a work item has in a selection. */
internal val WorkItem.key get() = "$repository#$number"
