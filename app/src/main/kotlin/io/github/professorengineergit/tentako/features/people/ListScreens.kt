package io.github.professorengineergit.tentako.features.people

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PageState<T>(
    val items: List<T> = emptyList(),
    val pages: Int = 0,
    val end: Boolean = false,
    val loading: Boolean = false,
    val problem: Problem? = null,
    val forbidden: Boolean = false,
    val stale: Staleness? = null,
    val fetchedAt: Long? = null,
)

/** A REST list read page by page, only as far as it is scrolled. */
class Pager<T>(private val parse: (String) -> List<T>, private val demo: (String) -> List<T>) : ViewModel() {
    private val current = MutableStateFlow(PageState<T>())
    val state: StateFlow<PageState<T>> = current.asStateFlow()
    private var path: String? = null
    private var job: Job? = null

    fun show(path: String) {
        if (path == this.path) return
        this.path = path
        job?.cancel()
        current.value = PageState()
        more(false)
    }

    fun refresh() {
        job?.cancel()
        current.update { it.copy(pages = 0, end = false) }
        more(true)
    }

    fun more(refresh: Boolean = false) {
        val path = path ?: return
        val s = current.value
        if (s.end || (s.loading && !refresh)) return
        val page = s.pages + 1
        current.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                if (PeopleApi.demo) {
                    current.value = PageState(demo(path), 1, true, fetchedAt = System.currentTimeMillis())
                    return@launch
                }
                val loaded = PeopleApi.page(path, page, refresh, parse)
                current.update {
                    PageState(
                        items = if (page == 1) loaded.value else it.items + loaded.value,
                        pages = page, end = loaded.value.size < 50, stale = loaded.stale ?: it.stale.takeIf { page > 1 },
                        fetchedAt = if (page == 1) loaded.fetchedAt else it.fetchedAt,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context), forbidden = (e as? GitHubException)?.code == 403) }
            }
        }
    }
}

@Composable
fun <T> rememberPager(key: String, parse: (String) -> List<T>, demo: (String) -> List<T>): Pager<T> =
    viewModel(key = "people:pager:$key") { Pager(parse, demo) }

/** The list body shared by every paged list: refresh, banner, empty and failure states, more on scroll. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PagedList(
    pager: Pager<T>,
    main: MainViewModel,
    webUrl: String?,
    @StringRes empty: Int,
    key: (T) -> String,
    header: @Composable () -> Unit = {},
    visible: (T) -> Boolean = { true },
    row: @Composable (T) -> Unit,
) {
    val state by pager.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    LoadMoreWhenNearEnd(list, state) { pager.more() }
    PullToRefreshBox(isRefreshing = state.loading && state.items.isNotEmpty(), onRefresh = { pager.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item { header() }
            item { StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            when {
                state.items.isEmpty() && state.problem != null -> item {
                    Box(Modifier.fillMaxWidth().padding(top = 32.dp)) {
                        Column { Failure(state.problem!!, state.forbidden, webUrl, main) { pager.refresh() } }
                    }
                }
                state.items.isEmpty() && (state.loading || state.pages == 0) -> item {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
                state.items.isEmpty() -> item { Box(Modifier.padding(top = 32.dp)) { EmptyState(TentakoIcons.Done, stringResource(empty)) } }
                else -> {
                    val shown = state.items.filter(visible)
                    itemsIndexed(shown, key = { _, it -> key(it) }) { index, item ->
                        Box(Modifier.grouped(index, shown.size)) { row(item) }
                    }
                    if (state.problem != null) item {
                        TextButton(onClick = { pager.more() }, modifier = Modifier.padding(16.dp)) { Text(stringResource(R.string.retry)) }
                    } else if (state.loading) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LoadMoreWhenNearEnd(list: LazyListState, state: PageState<*>, more: () -> Unit) {
    val near by remember(list) {
        derivedStateOf {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= list.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(near, state.pages, state.end) { if (near && state.pages > 0 && !state.end && !state.loading && state.problem == null) more() }
}

enum class RepoList { REPOS, STARRED }

private enum class Affiliation(val query: String, @StringRes val label: Int) {
    ALL("owner,collaborator,organization_member", R.string.people_filter_all),
    OWNER("owner", R.string.people_filter_owner),
    COLLABORATOR("collaborator", R.string.people_filter_collaborator),
    ORGANISATION("organization_member", R.string.people_filter_org),
}

private enum class RepoSort(val query: String, @StringRes val label: Int) {
    UPDATED("updated", R.string.people_sort_updated),
    PUSHED("pushed", R.string.people_sort_pushed),
    NAME("full_name", R.string.people_sort_name),
    CREATED("created", R.string.people_sort_created),
}

/** Your repositories or stars, or someone else's. Each row opens the repository. */
@Composable
fun RepoListScreen(kind: RepoList, owner: String?, main: MainViewModel) {
    val who = owner?.takeIf { it != PeopleDemo.ME || !PeopleApi.demo }
    var affiliation by rememberSaveable { mutableStateOf(Affiliation.ALL) }
    var sort by rememberSaveable { mutableStateOf(RepoSort.UPDATED) }
    var forks by rememberSaveable { mutableStateOf(true) }
    var archived by rememberSaveable { mutableStateOf(true) }
    var sortMenu by remember { mutableStateOf(false) }
    val pager = rememberPager("${kind.name}:${who ?: "@me"}", PeopleParse::repos) { if (kind == RepoList.STARRED) PeopleDemo.starred else PeopleDemo.repos(who) }
    val path = when (kind) {
        RepoList.REPOS -> PeopleApi.reposPath(who, affiliation.query, sort.query)
        RepoList.STARRED -> PeopleApi.starredPath(who)
    }
    LaunchedEffect(path) { pager.show(path) }
    val title = stringResource(if (kind == RepoList.STARRED) R.string.people_starred else R.string.people_repositories)
    val webUrl = when {
        kind == RepoList.STARRED && who == null -> "https://github.com/stars"
        kind == RepoList.STARRED -> "https://github.com/$who?tab=stars"
        who == null -> "https://github.com/settings/repositories"
        else -> "https://github.com/$who?tab=repositories"
    }
    ScreenScaffold(
        title, main, subtitle = who,
        actions = {
            IconButton(onClick = { main.webLink = webUrl }) {
                Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web))
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            PagedList(
                pager, main, webUrl, if (kind == RepoList.STARRED) R.string.people_no_stars else R.string.people_no_repositories,
                key = { it.fullName },
                header = {
                    Column {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (kind == RepoList.REPOS && who == null) {
                                items(Affiliation.entries.size) { i ->
                                    val a = Affiliation.entries[i]
                                    FilterChip(selected = affiliation == a, onClick = { affiliation = a }, label = { Text(stringResource(a.label)) })
                                }
                            }
                            if (kind == RepoList.REPOS) {
                                item {
                                    Box {
                                        FilterChip(selected = false, onClick = { sortMenu = true }, label = { Text(stringResource(sort.label)) })
                                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                            RepoSort.entries.forEach { s ->
                                                DropdownMenuItem(text = { Text(stringResource(s.label)) }, onClick = { sort = s; sortMenu = false })
                                            }
                                        }
                                    }
                                }
                            }
                            item { FilterChip(selected = forks, onClick = { forks = !forks }, label = { Text(stringResource(R.string.people_show_forks)) }) }
                            item { FilterChip(selected = archived, onClick = { archived = !archived }, label = { Text(stringResource(R.string.people_show_archived)) }) }
                        }
                        if (kind == RepoList.STARRED) {
                            // Star lists have no API yet; the web page has them.
                            TextButton(onClick = { main.webLink = webUrl }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(stringResource(R.string.people_star_lists_on_web))
                            }
                        }
                    }
                },
                visible = { (forks || !it.isFork) && (archived || !it.isArchived) },
            ) { repo -> RepoRow(repo, main) }
        }
    }
}

enum class AccountList { FOLLOWERS, FOLLOWING, ORGS, MEMBERS }

/** Followers, following, organisations or an organisation's public members. */
@Composable
fun AccountListScreen(kind: AccountList, owner: String?, main: MainViewModel) {
    val who = owner?.takeIf { it != PeopleDemo.ME || !PeopleApi.demo }
    val pager = rememberPager("${kind.name}:${who ?: "@me"}", PeopleParse::accounts) {
        if (kind == AccountList.ORGS) PeopleDemo.orgs else PeopleDemo.people
    }
    val path = when (kind) {
        AccountList.FOLLOWERS -> PeopleApi.followersPath(who)
        AccountList.FOLLOWING -> PeopleApi.followingPath(who)
        AccountList.ORGS -> PeopleApi.orgsPath(who)
        AccountList.MEMBERS -> PeopleApi.membersPath(owner ?: "")
    }
    LaunchedEffect(path) { pager.show(path) }
    val title = stringResource(
        when (kind) {
            AccountList.FOLLOWERS -> R.string.people_followers_title
            AccountList.FOLLOWING -> R.string.people_following_title
            AccountList.ORGS -> R.string.people_organisations
            AccountList.MEMBERS -> R.string.people_people
        },
    )
    val webUrl = when (kind) {
        AccountList.MEMBERS -> "https://github.com/orgs/$owner/people"
        AccountList.ORGS -> if (who == null) "https://github.com/settings/organizations" else "https://github.com/$who"
        AccountList.FOLLOWERS -> if (who == null) "https://github.com/" else "https://github.com/$who?tab=followers"
        AccountList.FOLLOWING -> if (who == null) "https://github.com/" else "https://github.com/$who?tab=following"
    }
    ScreenScaffold(title, main, subtitle = owner) { padding ->
        Box(Modifier.padding(padding)) {
            PagedList(
                pager, main, webUrl, R.string.people_nobody, key = { it.login },
                header = {
                    if (kind == AccountList.MEMBERS) {
                        Text(
                            stringResource(R.string.people_public_members_note), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                },
            ) { account ->
                AccountRow(account) {
                    main.navigate(PeopleFeature.screen(if (kind == AccountList.ORGS) "org" else "user", account.login))
                }
            }
        }
    }
}
