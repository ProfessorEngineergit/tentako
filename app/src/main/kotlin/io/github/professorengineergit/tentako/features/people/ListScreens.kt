package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.KeepTop
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.Icons
import io.github.professorengineergit.tentako.features.repos.rememberListStateOf
import io.github.professorengineergit.tentako.features.repos.readable
import io.github.professorengineergit.tentako.features.repos.PillField
import io.github.professorengineergit.tentako.features.repos.ReposSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Stable
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.features.repos.ReposDemo
import io.github.professorengineergit.tentako.features.repos.Starred
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.RefreshBox
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.core.GitHubException
import io.github.professorengineergit.tentako.core.Staleness
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.GroupCard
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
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

// loads pages only as far as scrolled
class Pager<T>(
    private val parse: (String) -> List<T>,
    private val demo: (String) -> List<T>,
    /** another path to try when GitHub refuses the first one */
    private val fallback: (path: String) -> String? = { null },
    /** loads a whole list for paths the api can't page, null for normal paths */
    private val whole: suspend (path: String, refresh: Boolean) -> List<T>? = { _, _ -> null },
) : ViewModel() {
    private val current = MutableStateFlow(PageState<T>())
    val state: StateFlow<PageState<T>> = current.asStateFlow()
    private var path: String? = null
    private var job: Job? = null
    /** a saved first page is on screen, GitHub's is on its way */
    private var checking = false
    private var wantsMore = false

    init {
        // another account sees other things on the same path
        viewModelScope.launch {
            combine(AppGraph.session.state, AppGraph.session.active) { kind, login -> kind to login }.distinctUntilChanged().drop(1).collect {
                val shown = path ?: return@collect
                path = null
                show(shown)
            }
        }
    }

    fun show(path: String) {
        if (path == this.path) return
        this.path = path
        job?.cancel()
        checking = false
        wantsMore = false
        current.value = PageState()
        more(false)
    }

    fun refresh() {
        job?.cancel()
        checking = false
        wantsMore = false
        current.update { it.copy(pages = 0, end = false) }
        more(true)
    }

    fun more(refresh: Boolean = false) {
        val path = path ?: return
        val s = current.value
        if (s.end || (s.loading && !refresh)) return
        // pages of two ages would not fit together
        if (checking && !refresh) { wantsMore = true; return }
        val page = s.pages + 1
        current.update { it.copy(loading = true, problem = null) }
        job = viewModelScope.launch {
            try {
                if (PeopleApi.demo) {
                    current.value = PageState(demo(path), 1, true, fetchedAt = System.currentTimeMillis())
                    return@launch
                }
                whole(path, refresh)?.let { all ->
                    current.value = PageState(all, 1, true, fetchedAt = System.currentTimeMillis())
                    return@launch
                }
                if (page == 1 && !refresh) {
                    SavedFirst.saved { PeopleApi.page(path, 1, it, parse) }?.let { saved ->
                        checking = true
                        current.value = PageState(saved.value.items, 1, saved.value.last, fetchedAt = saved.fetchedAt)
                    }
                }
                val loaded = try {
                    PeopleApi.page(path, page, refresh, parse)
                } catch (e: GitHubException) {
                    // GitHub stops very long lists at some page and refuses the next one
                    if (page > 1 && e.code == 422) {
                        current.update { it.copy(loading = false, end = true) }
                        return@launch
                    }
                    val other = fallback(path)?.takeIf { page == 1 && (e.code == 403 || e.code == 404) } ?: throw e
                    this@Pager.path = other
                    PeopleApi.page(other, page, refresh, parse)
                }
                current.update {
                    PageState(
                        items = if (page == 1) loaded.value.items else it.items + loaded.value.items,
                        pages = page, end = loaded.value.last, stale = loaded.stale ?: it.stale.takeIf { page > 1 },
                        fetchedAt = if (page == 1) loaded.fetchedAt else it.fetchedAt,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current.update { it.copy(loading = false, problem = e.problem(AppGraph.context), forbidden = (e as? GitHubException)?.code == 403) }
            }
            if (checking) {
                checking = false
                if (wantsMore) { wantsMore = false; if (current.value.problem == null) more() }
            }
        }
    }
}

@Composable
fun <T> rememberPager(
    key: String, parse: (String) -> List<T>, demo: (String) -> List<T>,
    fallback: (String) -> String? = { null },
    whole: suspend (String, Boolean) -> List<T>? = { _, _ -> null },
): Pager<T> = viewModel(key = "people:pager:$key") { Pager(parse, demo, fallback, whole) }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PagedList(
    pager: Pager<T>,
    main: MainViewModel,
    webUrl: String?,
    @StringRes empty: Int,
    key: (T) -> String,
    header: @Composable () -> Unit = {},
    /** under the list, also when it is empty */
    footer: (@Composable () -> Unit)? = null,
    emptyText: String? = null,
    visible: (T) -> Boolean = { true },
    list: LazyListState = rememberLazyListState(),
    /** where loading more stops, a filter that hides nearly everything would otherwise fetch it all */
    maxPages: Int = Int.MAX_VALUE,
    row: @Composable (T) -> Unit,
) {
    val state by pager.state.collectAsStateWithLifecycle()
    KeepTop(list, state.items)
    LoadMoreWhenNearEnd(list, state.copy(end = state.end || state.pages >= maxPages)) { pager.more() }
    io.github.professorengineergit.tentako.ui.KeepFresh(state.fetchedAt, busy = state.loading) { if (it) pager.refresh() }
    RefreshBox(isRefreshing = state.loading && state.items.isNotEmpty(), onRefresh = { pager.refresh() }, modifier = Modifier.fillMaxSize()) {
        val readable = Modifier.widthIn(max = ReadableWidth).fillMaxWidth()
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = listEnd(), horizontalAlignment = Alignment.CenterHorizontally) {
            // never without height, an empty first row would count as scrolled past
            item { Box(readable.heightIn(min = 1.dp)) { header() } }
            if (state.stale != null) item { StaleBanner(state.stale, state.fetchedAt, readable.padding(horizontal = 16.dp, vertical = 4.dp)) }
            when {
                state.items.isEmpty() && state.problem != null -> item {
                    Failure(state.problem!!, state.forbidden, webUrl, main) { pager.refresh() }
                }
                state.items.isEmpty() && (state.loading || state.pages == 0) -> item {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
                state.items.isEmpty() -> item { EmptyState(TentakoIcons.Done, stringResource(empty), emptyText) }
                else -> {
                    // entries move between pages while scrolling, a key must not come twice
                    val shown = state.items.distinctBy(key).filter(visible)
                    if (shown.isEmpty() && (state.end || state.pages >= maxPages)) item { EmptyState(RepoIcons.Filter, stringResource(R.string.people_nothing_matches)) }
                    itemsIndexed(shown, key = { _, it -> key(it) }) { index, item ->
                        Box(readable.grouped(index, shown.size)) { row(item) }
                    }
                    if (state.problem != null) item {
                        TextButton(onClick = { pager.more() }, modifier = Modifier.padding(16.dp)) { Text(stringResource(R.string.retry)) }
                    } else if (state.loading) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                }
            }
            if (footer != null && (state.pages > 0 || state.problem != null)) item { Box(readable) { footer() } }
        }
        ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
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

@Composable
fun RepoListScreen(kind: RepoList, owner: String?, main: MainViewModel) {
    // your own list goes through /user, the public path leaves private repositories out
    val mine = owner == null || PeopleApi.isMe(owner) || (PeopleApi.demo && owner == PeopleDemo.ME)
    val who = owner?.takeIf { !mine }
    val own = mine && kind == RepoList.REPOS
    // your own list looks the way you left it
    val last = remember { ReposSettings.value }
    var affiliation by rememberSaveable { mutableStateOf(if (owner == null) Affiliation.entries.firstOrNull { it.name == last.ownAffiliation } ?: Affiliation.ALL else Affiliation.OWNER) }
    var sort by rememberSaveable { mutableStateOf(RepoSort.entries.firstOrNull { own && it.name == last.ownSort } ?: RepoSort.UPDATED) }
    var forks by rememberSaveable { mutableStateOf(!(own && last.ownHideForks)) }
    var archived by rememberSaveable { mutableStateOf(!(own && last.ownHideArchived)) }
    if (own) LaunchedEffect(affiliation, sort, forks, archived) {
        ReposSettings.update {
            it.copy(ownSort = sort.name, ownAffiliation = if (owner == null) affiliation.name else it.ownAffiliation, ownHideForks = !forks, ownHideArchived = !archived)
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.trim().lowercase()
    var sortMenu by remember { mutableStateOf(false) }
    val pager = rememberPager("${kind.name}:${who ?: "@me"}", PeopleParse::repos, demo = { if (kind == RepoList.STARRED) PeopleDemo.starred.filter { !mine || it.fullName in ReposDemo.starred } else PeopleDemo.repos(who) })
    // looks through all of them, not only what was scrolled to
    val everything = rememberPager(
        "${kind.name}:@me:all", PeopleParse::repos, demo = { PeopleDemo.repos(null) },
        whole = { path, refresh -> AppGraph.api.readAll("$path&per_page=100", refresh, maxPages = 20, parse = PeopleParse::repos).value },
    )
    val searching = own && words.isNotEmpty()
    LaunchedEffect(searching, affiliation, sort) { if (searching) everything.show(PeopleApi.reposPath(null, affiliation.query, sort.query)) }
    // what is in your own list has your star, everywhere else too
    if (kind == RepoList.STARRED && mine) LaunchedEffect(pager) {
        val account = Starred.account()
        pager.state.collect { s -> if (s.items.isNotEmpty()) Starred.learn(account, s.items.map { it.fullName }, true, s.fetchedAt ?: return@collect) }
    }
    LaunchedEffect(kind, who, affiliation, sort) {
        pager.show(
            when {
                kind == RepoList.STARRED -> PeopleApi.starredPath(who)
                who != null && PeopleApi.isOrganizationOrFalse(who) -> PeopleApi.orgReposPath(who, sort.query)
                else -> PeopleApi.reposPath(who, affiliation.query, sort.query)
            },
        )
    }
    val title = stringResource(if (kind == RepoList.STARRED) R.string.people_starred else R.string.people_repositories)
    val webUrl = when {
        kind == RepoList.STARRED -> if (who == null) "${Hosts.web}/stars" else "${Hosts.web}/$who?tab=stars"
        who == null -> "${Hosts.web}/settings/repositories"
        else -> "${Hosts.web}/$who?tab=repositories"
    }
    ScreenScaffold(
        title, main, subtitle = who,
        actions = {
            IconButton(onClick = { main.webLink = webUrl }) {
                Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web))
            }
        },
    ) { padding ->
        Column(Modifier.underBars(padding)) {
            if (own) PillField(
                query, { query = it }, stringResource(R.string.repos_search_own), Modifier.align(Alignment.CenterHorizontally).readable().padding(horizontal = 16.dp, vertical = 4.dp),
                trailing = if (query.isEmpty()) null else ({ IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) } }),
                imeAction = ImeAction.Done,
            )
            PagedList(
                if (searching) everything else pager, main, webUrl, if (kind == RepoList.STARRED) R.string.people_no_stars else R.string.people_no_repositories,
                key = { it.fullName },
                header = {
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
                                        FilterChip(
                                            selected = false, onClick = { sortMenu = true }, label = { Text(stringResource(sort.label)) },
                                            trailingIcon = { Icon(RepoIcons.Down, stringResource(R.string.people_sort), Modifier.size(18.dp)) },
                                        )
                                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                            RepoSort.entries.forEach { s ->
                                                DropdownMenuItem(text = { Text(stringResource(s.label)) }, onClick = { sort = s; sortMenu = false })
                                            }
                                        }
                                    }
                                }
                            }
                            item { ToggleChip(!forks, R.string.people_hide_forks) { forks = !forks } }
                            item { ToggleChip(!archived, R.string.people_hide_archived) { archived = !archived } }
                    }
                },
                visible = { (forks || !it.isFork) && (archived || !it.isArchived) && (!searching || matches(it, words)) },
                list = rememberListStateOf(affiliation, sort, words),
            ) { repo -> RepoRow(repo, main, owner = who ?: owner) }
        }
    }
}

internal fun matches(repo: RepoSummary, query: String): Boolean {
    val text = listOfNotNull(repo.fullName, repo.description, repo.language).joinToString(" ").lowercase()
    return query.lowercase().split(Regex("\\s+")).all { it in text }
}

/** a filter that is on says so with a tick, not with colour alone */
@Composable
private fun ToggleChip(on: Boolean, @StringRes label: Int, onClick: () -> Unit) {
    FilterChip(
        selected = on, onClick = onClick, label = { Text(stringResource(label)) },
        leadingIcon = if (on) ({ Icon(TentakoIcons.Done, null, Modifier.size(18.dp)) }) else null,
    )
}

enum class AccountList { FOLLOWERS, FOLLOWING, ORGS, MEMBERS }

@Composable
fun AccountListScreen(kind: AccountList, owner: String?, main: MainViewModel) {
    val who = owner?.takeIf { !PeopleApi.isMe(it) && (it != PeopleDemo.ME || !PeopleApi.demo) }
    val pager = rememberPager("${kind.name}:${who ?: "@me"}", PeopleParse::accounts, demo = {
        when {
            kind == AccountList.ORGS -> PeopleDemo.orgs
            kind == AccountList.FOLLOWING && who == null -> PeopleDemo.people.filter { it.login in PeopleDemo.followed }
            else -> PeopleDemo.people
        }
    }, fallback = {
        // not a member, or the organization blocks the app: the public part is still there
        if (kind == AccountList.MEMBERS && owner != null) PeopleApi.publicMembersPath(owner) else null
    })
    val path = when (kind) {
        AccountList.FOLLOWERS -> PeopleApi.followersPath(who)
        AccountList.FOLLOWING -> PeopleApi.followingPath(who)
        AccountList.ORGS -> PeopleApi.orgsPath(who)
        AccountList.MEMBERS -> PeopleApi.membersPath(owner ?: "")
    }
    LaunchedEffect(path) { pager.show(path) }
    val state by pager.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val words = query.trim()
    val follows = if (who == null && !AppGraph.session.guest && (kind == AccountList.FOLLOWERS || kind == AccountList.FOLLOWING)) rememberFollows(state) else null
    val cut = words.isNotEmpty() && !state.end && state.pages >= SEARCH_PAGES
    val title = stringResource(
        when (kind) {
            AccountList.FOLLOWERS -> R.string.people_followers_title
            AccountList.FOLLOWING -> R.string.people_following_title
            AccountList.ORGS -> R.string.people_organisations
            AccountList.MEMBERS -> R.string.people_people
        },
    )
    val webUrl = when (kind) {
        AccountList.MEMBERS -> "${Hosts.web}/orgs/$owner/people"
        AccountList.ORGS -> if (who == null) "${Hosts.web}/settings/organizations" else "${Hosts.web}/$who"
        AccountList.FOLLOWERS -> if (who == null) "${Hosts.web}/" else "${Hosts.web}/$who?tab=followers"
        AccountList.FOLLOWING -> if (who == null) "${Hosts.web}/" else "${Hosts.web}/$who?tab=following"
    }
    ScreenScaffold(title, main, subtitle = owner) { padding ->
        Box(Modifier.underBars(padding)) {
            PagedList(
                pager, main, webUrl,
                when (kind) {
                    AccountList.ORGS -> if (who == null) R.string.people_no_organisations_own else R.string.people_no_organisations
                    AccountList.FOLLOWERS -> R.string.people_no_followers
                    AccountList.FOLLOWING -> R.string.people_no_following
                    AccountList.MEMBERS -> R.string.people_no_members
                },
                key = { it.login },
                footer = if (kind == AccountList.ORGS && who == null && !PeopleApi.demo && !AppGraph.session.guest) ({
                    GroupCard(Modifier.padding(top = 8.dp)) { MissingOrganizationRow(main) }
                }) else if (cut) ({
                    val searched = SEARCH_PAGES * PeopleApi.PAGE_SIZE
                    Text(
                        pluralStringResource(R.plurals.people_searched_first, searched, searched), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }) else null,
                visible = { a -> words.isEmpty() || a.login.contains(words, ignoreCase = true) || a.name?.contains(words, ignoreCase = true) == true },
                maxPages = if (words.isEmpty()) Int.MAX_VALUE else SEARCH_PAGES,
                header = { Column {
                    if (query.isNotEmpty() || state.items.size >= MANY) PillField(
                        query, { query = it }, stringResource(R.string.people_find), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        trailing = if (query.isEmpty()) null else ({ IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.people_clear)) } }),
                    )
                    if (follows != null) FailedChanges("follow:", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    if (kind == AccountList.MEMBERS) {
                        Text(
                            stringResource(R.string.people_public_members_note), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                } },
            ) { account ->
                AccountRow(account, square = kind == AccountList.ORGS || account.isOrganization, trailing = follows?.let { { it.Button(account.login) } }) {
                    main.navigate(PeopleFeature.screen(if (kind == AccountList.ORGS) "org" else "user", account.login))
                }
            }
        }
    }
}

/** from here on a list is worth searching */
private const val MANY = 15

/** 1000 people. Those with far more are searched only that far */
private const val SEARCH_PAGES = 20

/** whom we follow among those on screen, one question per loaded page */
@Stable
private class Follows {
    var known by mutableStateOf(emptyMap<String, Pair<Boolean, Long>>())

    @Composable
    fun Button(login: String) {
        val (loaded, at) = known[login] ?: return
        val following = ownChanges("follow:$login", at).lastOrNull()?.let { it.method == "PUT" } ?: loaded
        fun toggle() {
            if (PeopleApi.demo) known = known + (login to (!following to at))
            sendFollow(login, !following)
        }
        // says what is, as on the profile
        if (following) FilledTonalButton(onClick = ::toggle, contentPadding = PaddingValues(horizontal = 16.dp)) { Text(stringResource(R.string.people_following_state)) }
        else Button(onClick = ::toggle, contentPadding = PaddingValues(horizontal = 16.dp)) { Text(stringResource(R.string.people_follow)) }
    }
}

@Composable
private fun rememberFollows(state: PageState<AccountRef>): Follows {
    val follows = remember { Follows() }
    // a refresh asks again, somebody may have been followed elsewhere
    LaunchedEffect(state.items, state.fetchedAt) {
        val since = state.fetchedAt ?: 0
        state.items.map { it.login }.filter { (follows.known[it]?.second ?: -1) < since }.chunked(PeopleApi.PAGE_SIZE).forEach { logins ->
            runCatching { PeopleApi.followed(logins) }
                .onSuccess { answer -> follows.known += answer.value.mapValues { (_, on) -> on to maxOf(answer.fetchedAt, since) } }
                .onFailure { if (it is CancellationException) throw it }
        }
    }
    return follows
}
