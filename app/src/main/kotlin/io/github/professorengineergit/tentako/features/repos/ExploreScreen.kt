package io.github.professorengineergit.tentako.features.repos

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.ui.RefreshBox
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped

@StringRes
fun scopeLabel(scope: SearchScope): Int = when (scope) {
    SearchScope.REPOSITORIES -> R.string.repos_scope_repositories
    SearchScope.ISSUES -> R.string.repos_scope_issues
    SearchScope.CODE -> R.string.repos_scope_code
    SearchScope.USERS -> R.string.repos_scope_users
    SearchScope.COMMITS -> R.string.repos_scope_commits
    SearchScope.DISCUSSIONS -> R.string.repos_scope_discussions
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExploreScreen(main: MainViewModel) {
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val bookmarks by CodeBookmarks.state.collectAsStateWithLifecycle()
    val mine: LoadModel<List<RepoSummary>> = viewModel(key = "repos:mine:$session") { LoadModel { ReposSource.myRepos(it) } }
    val starred: LoadModel<List<RepoSummary>> = viewModel(key = "repos:starred:$session") { LoadModel { ReposSource.starredRepos(it) } }
    val mineState by mine.state.collectAsStateWithLifecycle()
    val starredState by starred.state.collectAsStateWithLifecycle()
    KeepFresh(mine, remember { setOf(Freshness.USER) })
    KeepFresh(starred, remember { setOf(Freshness.STARRED) })
    // preload likely repos
    val likely = remember(history.pinned, history.visited) { (history.pinned + history.visited.map { it.fullName }).distinct().take(3) }
    // refresh remembered stats in one request
    val listed = remember(history.pinned, history.visited) { (history.pinned + history.visited.map { it.fullName }).distinct() }
    LaunchedEffect(mineState.loaded, starredState.loaded) {
        ReposHistory.seen(mineState.loaded?.value.orEmpty() + starredState.loaded?.value.orEmpty())
    }
    LaunchedEffect(listed, session) {
        val stale = listed.filter { (history.stats[it]?.seenAt ?: 0) < System.currentTimeMillis() - STATS_STALE_MS }
        if (stale.isEmpty() || session != io.github.professorengineergit.tentako.data.Session.Kind.ACCOUNT) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        if (!io.github.professorengineergit.tentako.ui.Background.allowed()) return@LaunchedEffect
        ReposHistory.seen(runCatching { ReposSource.summaries(stale) }.getOrDefault(emptyList()))
    }
    io.github.professorengineergit.tentako.ui.PrefetchWhenIdle(likely) { owner -> likely.forEach { io.github.professorengineergit.tentako.ui.Prefetch.repo(owner, it) } }
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(settings.defaultScope) }
    var searching by remember { mutableStateOf(false) }

    fun search(q: String = query, s: SearchScope = scope) {
        val text = q.trim()
        if (text.isEmpty()) return
        ReposHistory.addSearch(s, text)
        main.repos(RepoPaths.search(s, text))
    }

    ScreenScaffold(
        stringResource(R.string.tab_explore), main,
        actions = {
            if (!io.github.professorengineergit.tentako.data.AppGraph.session.guest) {
                IconButton(onClick = { main.repos(listOf(RepoPaths.NEW)) }) { Icon(RepoIcons.Plus, stringResource(R.string.repos_new_repo)) }
                IconButton(onClick = { main.repos(listOf("settings")) }) { Icon(RepoIcons.Sliders, stringResource(R.string.repos_settings)) }
            }
        },
    ) { padding ->
        RefreshBox(
            isRefreshing = (mineState.loading && mineState.loaded != null) || (starredState.loading && starredState.loaded != null),
            onRefresh = { mine.load(true); starred.load(true) },
            modifier = Modifier.fillMaxSize().underBars(padding),
        ) {
            val signedIn = session == io.github.professorengineergit.tentako.data.Session.Kind.ACCOUNT || session == io.github.professorengineergit.tentako.data.Session.Kind.DEMO
            LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = listEnd()) {
                item {
                    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                        PillField(
                            query, { query = it }, stringResource(R.string.repos_search_hint),
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp).onFocusChanged { searching = it.hasFocus },
                            trailing = {
                                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) }
                            },
                            onAction = { search() },
                        )
                        LazyRow(Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SearchScope.entries) { s ->
                                FilterChip(selected = scope == s, onClick = { scope = s; if (query.isNotBlank()) search(s = s) }, label = { Text(stringResource(scopeLabel(s))) })
                            }
                        }
                    }
                }
                // chips at rest, full list while typing
                val matches = history.searches.filter { query.isBlank() || it.query.contains(query.trim(), ignoreCase = true) }
                if (searching && matches.isNotEmpty()) {
                    item(key = "s:header") {
                        Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionHeader(stringResource(R.string.repos_recent_searches), Modifier.weight(1f))
                            TextButton(onClick = { ReposHistory.clearSearches() }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.clear)) }
                        }
                    }
                    items(matches, key = { "s:${it.scope}:${it.query}" }) { recent ->
                        RecentSearchRow(
                            recent, Modifier.widthIn(max = ReadableWidth).fillMaxWidth().animateItem(),
                            onOpen = { query = recent.query; scope = recent.scope; search(recent.query, recent.scope) },
                            onRemove = { ReposHistory.removeSearch(recent) },
                        )
                    }
                } else if (!searching && history.searches.isNotEmpty()) {
                    item(key = "s:chips") {
                        LazyRow(
                            Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(top = 4.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(history.searches, key = { "${it.scope}:${it.query}" }) { recent ->
                                androidx.compose.material3.InputChip(
                                    selected = false, onClick = { query = recent.query; scope = recent.scope; search(recent.query, recent.scope) },
                                    label = { Text(recent.query, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) },
                                    leadingIcon = { Icon(RepoIcons.History, null, Modifier.size(16.dp)) },
                                    trailingIcon = {
                                        IconButton(onClick = { ReposHistory.removeSearch(recent) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Outlined.Clear, stringResource(R.string.repos_remove_search, recent.query), Modifier.size(16.dp))
                                        }
                                    },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                            if (history.searches.size > 1) item(key = "clear") { TextButton(onClick = { ReposHistory.clearSearches() }) { Text(stringResource(R.string.clear)) } }
                        }
                    }
                }
                if (signedIn) item(key = "feed") {
                    Box(Modifier.padding(top = 12.dp)) {
                        Listed {
                            Row(Modifier.fillMaxWidth().clickable { main.navigate(io.github.professorengineergit.tentako.ui.Route.Feed) }.rowPadding(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(TentakoIcons.Feed, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.repos_feed), style = MaterialTheme.typography.bodyLarge)
                                    Text(stringResource(R.string.repos_feed_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                val known = (mineState.loaded?.value.orEmpty() + starredState.loaded?.value.orEmpty()).associateBy { it.fullName }
                // stars < 0 = unknown, hidden
                fun shown(name: String): RepoSummary = known[name] ?: history.stats[name]?.summary(name)
                    ?: history.visited.firstOrNull { it.fullName == name }.let { RepoSummary(name, it?.description, it?.language, -1, 0, 0) }
                if (history.pinned.isNotEmpty()) {
                    header(R.string.repos_pinned)
                    itemsIndexed(history.pinned, key = { _, it -> "p:$it" }) { index, name ->
                        val repo = shown(name)
                        Listed(index, history.pinned.size) { RepoRow(repo, pinned = true) { main.repos(RepoPaths.repo(name)) } }
                    }
                }
                if (bookmarks.isNotEmpty()) {
                    val few = bookmarks.take(3)
                    header(R.string.repos_bookmarks, stringAll = R.string.repos_bookmarks_all.takeIf { bookmarks.size > few.size }, count = bookmarks.size) { main.repos(listOf("bookmarks")) }
                    itemsIndexed(few, key = { _, it -> "b:${it.repo}:${it.ref}:${it.path}" }) { index, item -> Listed(index, few.size) { BookmarkRow(item, main) } }
                }
                if (signedIn) {
                    repoSection(R.string.repos_starred, starred, starredState, history.pinned, main, R.string.repos_stars_see_all) { main.repos(listOf("stars")) }
                    repoSection(R.string.repos_your_repositories, mine, mineState, history.pinned, main)
                }
                if (history.visited.isNotEmpty()) {
                    header(R.string.repos_recently_visited)
                    val recent = history.visited.filter { it.fullName !in history.pinned }
                    itemsIndexed(recent, key = { _, it -> "v:${it.fullName}" }) { index, v ->
                        val repo = shown(v.fullName)
                        Listed(index, recent.size) { RepoRow(repo) { main.repos(RepoPaths.repo(v.fullName)) } }
                    }
                }
                header(R.string.repos_discover)
                item(key = "rising") {
                    Listed(0, 2) {
                        Row(
                            Modifier.fillMaxWidth().clickable { main.repos(listOf("rising")) }.rowPadding(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(RepoIcons.Star, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.repos_rising), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.repos_rising_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item(key = "web") {
                    Listed(1, 2) {
                        Row(
                            Modifier.fillMaxWidth().clickable { main.webLink = "${Hosts.web}/explore" }.rowPadding(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(TentakoIcons.OpenInNew, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.repos_explore_web), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.repos_explore_web_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Text(
                        stringResource(R.string.repos_pin_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/** row [index] of a rounded group of [count] */
@Composable
fun Listed(index: Int = 0, count: Int = 1, content: @Composable () -> Unit) {
    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(index, count)) {
        content()
    }
}

/** [stringAll] says aloud what the short "All" at the end opens */
private fun LazyListScope.header(@StringRes text: Int, @StringRes stringAll: Int? = null, count: Int = 0, onAll: () -> Unit = {}) {
    item(key = "h:$text") {
        Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(text), Modifier.weight(1f))
            if (stringAll != null) {
                val spoken = stringResource(stringAll, count)
                TextButton(onClick = onAll, modifier = Modifier.padding(top = 8.dp, end = 8.dp).semantics { contentDescription = spoken }) { Text(stringResource(R.string.filter_all)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.repoSection(
    @StringRes title: Int,
    model: LoadModel<List<RepoSummary>>,
    state: LoadModel.State<List<RepoSummary>>,
    pinned: List<String>,
    main: MainViewModel,
    @StringRes all: Int? = null,
    onAll: () -> Unit = {},
) {
    header(title, all, onAll = onAll)
    val loaded: Loaded<List<RepoSummary>>? = state.loaded
    when {
        loaded == null && state.problem != null -> item(key = "e:$title") {
            Listed {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.problem.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { model.load(true) }) { Text(stringResource(R.string.retry)) }
                }
            }
        }
        loaded == null -> item(key = "l:$title") { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) } }
        loaded.value.isEmpty() -> item(key = "n:$title") {
            Listed { Text(stringResource(R.string.repos_none_yet), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        }
        else -> itemsIndexed(loaded.value, key = { _, it -> "$title:${it.fullName}" }) { index, repo ->
            Listed(index, loaded.value.size) { RepoRow(repo, pinned = repo.fullName in pinned) { main.repos(RepoPaths.repo(repo.fullName)) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentSearchRow(recent: RecentSearch, modifier: Modifier, onOpen: () -> Unit, onRemove: () -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue != androidx.compose.material3.SwipeToDismissBoxValue.Settled) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.GestureThresholdActivate)
            onRemove()
        }
    }
    androidx.compose.material3.SwipeToDismissBox(
        state = state, modifier = modifier,
        backgroundContent = {
            Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Icon(Icons.Outlined.Clear, null, tint = MaterialTheme.colorScheme.error)
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(onClick = onOpen)
                .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(RepoIcons.History, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(recent.query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(scopeLabel(recent.scope)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Clear, stringResource(R.string.repos_remove_search, recent.query), Modifier.size(18.dp))
            }
        }
    }
}

private const val STATS_STALE_MS = 10 * 60_000L
