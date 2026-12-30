package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.features.issues.IssuesSettings
import io.github.professorengineergit.tentako.features.issues.OwnChanges
import io.github.professorengineergit.tentako.features.issues.over
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// My work and the pull requests tab: one GitHub search per tab, so results match github.com

interface SearchTab {
    @get:StringRes val label: Int
    val query: String
}

/** what a tab has so far. [end]: GitHub has no more */
data class Found(val loaded: Loaded<List<WorkItem>>, val pages: Int, val end: Boolean)

/** later pages can repeat an entry when something new came in between */
internal fun found(pages: List<Loaded<List<WorkItem>>>): Found = Found(
    Loaded(pages.flatMap { it.value }.distinctBy { it.key }, pages.minOf { it.fetchedAt }, pages.firstNotNullOfOrNull { it.stale }), pages.size,
    // the search gives a thousand at most
    end = pages.last().value.size < GitHubApi.SEARCH_PAGE || pages.size * GitHubApi.SEARCH_PAGE >= 1_000,
)

internal fun Found.with(next: Loaded<List<WorkItem>>): Found = found(listOf(next)).let { page ->
    val all = (loaded.value + next.value).distinctBy { it.key }
    Found(Loaded(all, minOf(loaded.fetchedAt, next.fetchedAt), loaded.stale ?: next.stale), pages + 1, page.end || (pages + 1) * GitHubApi.SEARCH_PAGE >= 1_000)
}

/** what somebody opens in our own repositories concerns us too. Other servers may not know OR */
internal fun withOwnRepos(query: String, login: String?, server: String?): String =
    if (login == null || server != null) query else query.replace("involves:@me", "(involves:@me OR user:$login)")

data class SearchState<T>(
    val tab: T,
    val results: Map<T, Found> = emptyMap(),
    val loading: Boolean = false,
    val problem: Problem? = null,
    /** the next page is on its way */
    val adding: Boolean = false,
    /** the next page did not come */
    val stuck: Problem? = null,
)

open class SearchHubViewModel<T : SearchTab>(private val tabs: List<T>) : ViewModel() {
    private val current = MutableStateFlow(SearchState(tabs.first()))
    val state: StateFlow<SearchState<T>> = current.asStateFlow()
    private var job: Job? = null
    private var background: Job? = null
    private var adding: Job? = null

    init {
        viewModelScope.launch { AppGraph.session.state.collect { adding?.cancel(); current.value = SearchState(current.value.tab) } }
    }

    fun select(tab: T) {
        current.update { it.copy(tab = tab, problem = null, stuck = null) }
        if (tab !in current.value.results) load(false)
    }

    fun load(refresh: Boolean) {
        val tab = current.value.tab
        job?.cancel()
        adding?.cancel()
        current.update { it.copy(loading = true, problem = null, adding = false, stuck = null) }
        job = viewModelScope.launch {
            try {
                SavedFirst.run(refresh, load = { page(tab, 1, it) }) { first -> current.update { it.copy(results = it.results + (tab to found(listOf(first))), loading = false) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    /** the next page of the shown tab */
    fun more() {
        val tab = current.value.tab
        if (adding?.isActive == true || current.value.results[tab]?.end != false) return
        current.update { it.copy(adding = true, stuck = null) }
        adding = viewModelScope.launch {
            // a reload in between would mix up the pages
            job?.join()
            background?.join()
            try {
                val before = current.value.results[tab]
                if (before != null && !before.end) {
                    val next = page(tab, before.pages + 1, false)
                    current.update { it.copy(results = it.results + (tab to before.with(next))) }
                }
                current.update { it.copy(adding = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(adding = false, stuck = e.problem(AppGraph.context)) }
            }
        }
    }

    private suspend fun page(tab: T, page: Int, refresh: Boolean): Loaded<List<WorkItem>> =
        (if (AppGraph.session.demo) Loaded(Demo.work(tab.query), System.currentTimeMillis(), null) else AppGraph.api.search(withOwnRepos(tab.query, AppGraph.login, AppGraph.session.active.value?.let(AppGraph.session::serverOf)), refresh, page)).also { ThreadSeeds.putWork(it.value) }

    // shown tab first, then the rest
    fun revalidate(refresh: Boolean, all: Boolean = false) {
        if (background?.isActive == true || job?.isActive == true || adding?.isActive == true) return
        val first = current.value.tab
        val order = listOf(first) + tabs.filter { it != first && (all || it in current.value.results) }
        background = viewModelScope.launch {
            for (tab in order) {
                try {
                    // a long list keeps its length, but the search has a small allowance
                    val pages = mutableListOf(page(tab, 1, refresh))
                    val wanted = (current.value.results[tab]?.pages ?: 1).coerceAtMost(KEPT_PAGES)
                    while (pages.size < wanted && !found(pages).end) pages += page(tab, pages.size + 1, refresh)
                    val now = found(pages)
                    current.update { s ->
                        val old = s.results[tab]
                        if (now.loaded.stale != null && old != null && old.loaded.stale == null) s else s.copy(results = s.results + (tab to now))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private companion object {
        const val KEPT_PAGES = 4
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> SearchHubScreen(
    @StringRes title: Int, icon: ImageVector, @StringRes empty: Int, tabs: List<T>, model: SearchHubViewModel<T>, main: MainViewModel,
    actions: @Composable () -> Unit = {},
) where T : Enum<T>, T : SearchTab {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (state.tab !in state.results) model.load(false) }
    val found = state.results[state.tab]
    val result = found?.loaded
    KeepFresh(result?.fetchedAt, failed = result == null && state.problem != null, busy = state.loading) { model.revalidate(it) }
    val scroll = rootScroll()
    val level = LocalSettings.current.motion
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }
    val selection = rememberSelection()
    // closed or merged here a moment ago, the search still lists it
    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    val prefs by IssuesSettings.state.collectAsState()
    val shown = remember(state.results, own, prefs.hideBots) {
        state.results.mapValues { (tab, found) -> own.over(found.loaded.value, found.loaded.fetchedAt, openOnly = "is:open" in tab.query).filterNot { prefs.hideBots && it.byBot } }
    }
    val items = shown[state.tab].orEmpty()
    val bots = remember(state.results) { state.results.values.any { found -> found.loaded.value.any { it.byBot } } }
    val rows = rememberListPlaces().of(state.tab)
    KeepTop(rows, items)
    BarComesBack(rows, scroll.state)
    PreloadRows(rows, remember(items) { items.associate { it.key to PreloadTarget(it.repository, it.number, it.updatedAt) } })
    // a rotation starts this again without a change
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
                stringResource(title), scroll,
                navigationIcon = { DrawerButton(main) },
                actions = { actions(); LayoutButton(main) },
            )
        },
    ) { padding -> BehindBars(padding) {
        Column(Modifier.fillMaxSize().underBars(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bots) item {
                    val text = stringResource(R.string.work_no_bots)
                    FilterChip(
                        selected = prefs.hideBots, onClick = { IssuesSettings.update { it.copy(hideBots = !it.hideBots) } }, shape = CircleShape,
                        label = {
                            Row(Modifier.clearAndSetSemantics { contentDescription = text }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                                Text(stringResource(R.string.work_without))
                                Icon(TentakoIcons.Robot, null, Modifier.size(18.dp))
                            }
                        },
                    )
                }
                items(tabs) { tab ->
                    FilterChip(selected = state.tab == tab, onClick = { model.select(tab) }, label = {
                        Text(stringResource(tab.label) + shown[tab]?.size?.takeIf { it > 0 }?.let { " " + workCount(it, state.results[tab]?.end != false) }.orEmpty())
                    })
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
                    // all hidden so far, but the next page may have some
                    items.isEmpty() && found.end -> EmptyState(icon, stringResource(empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = listEnd()) {
                        itemsIndexed(items, key = { _, it -> it.key }) { index, item ->
                            ThreadRow(
                                item.repository, item.number, item.title, item.state, item.isPullRequest,
                                info = listOf(item.author, timeText(item.updatedAt)), comments = item.comments,
                                selection = selection, key = item.key, onOpen = { main.navigate(Route.Thread(item.repository, item.number, item.title)) },
                                modifier = Modifier.animateItem(Motion.itemFade(level), Motion.itemPlacement(level), Motion.itemFade(level)).grouped(index, items.size),
                                highlighted = open?.repository == item.repository && open.number == item.number,
                            )
                        }
                        if (!found.end) item(key = "more") { NextPage(found.pages, state.adding, state.stuck, model::more) }
                    }
                }
                ToTop(rows, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
            }
        }
    } }
}

/** the last row of a list that goes on: coming into view is enough */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NextPage(pages: Int, busy: Boolean, problem: Problem?, onLoad: () -> Unit) {
    LaunchedEffect(pages, busy, problem) { if (!busy && problem == null) onLoad() }
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        if (problem == null) LoadingIndicator(Modifier.size(32.dp))
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(problem.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onLoad) { Text(stringResource(R.string.retry)) }
        }
    }
}

internal val WorkItem.byBot get() = bot || author.endsWith("[bot]")

/** as many as are loaded, there may be more */
internal fun workCount(shown: Int, end: Boolean): String = if (end) "$shown" else "$shown+"

internal val WorkItem.key get() = "$repository#$number"
