package io.github.professorengineergit.tentako.features.repos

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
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

/** The Explore tab: search across GitHub, then your repositories, stars, pins and history. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExploreScreen(main: MainViewModel) {
    val settings by ReposSettings.state.collectAsStateWithLifecycle()
    val history by ReposHistory.state.collectAsStateWithLifecycle()
    val session by AppGraph.session.state.collectAsStateWithLifecycle()
    val mine: LoadModel<List<RepoSummary>> = viewModel(key = "repos:mine:$session") { LoadModel { ReposSource.myRepos(it) } }
    val starred: LoadModel<List<RepoSummary>> = viewModel(key = "repos:starred:$session") { LoadModel { ReposSource.starredRepos(it) } }
    val mineState by mine.state.collectAsStateWithLifecycle()
    val starredState by starred.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(settings.defaultScope) }

    fun search(q: String = query, s: SearchScope = scope) {
        val text = q.trim()
        if (text.isEmpty()) return
        ReposHistory.addSearch(s, text)
        main.repos(RepoPaths.search(s, text))
    }

    fun togglePin(name: String) {
        val pinned = name in ReposHistory.state.value.pinned
        ReposHistory.togglePin(name)
        Snacks.show(Snack(if (pinned) R.string.repos_unpinned else R.string.repos_pinned_snack, listOf(name)))
    }

    ScreenScaffold(
        stringResource(R.string.tab_explore), main,
        actions = {
            IconButton(onClick = { main.repos(listOf(RepoPaths.NEW)) }) { Icon(RepoIcons.Plus, stringResource(R.string.repos_new_repo)) }
            IconButton(onClick = { main.repos(listOf("settings")) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.repos_settings)) }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = (mineState.loading && mineState.loaded != null) || (starredState.loading && starredState.loaded != null),
            onRefresh = { mine.load(true); starred.load(true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 16.dp)) {
                        PillField(
                            query, { query = it }, stringResource(R.string.repos_search_hint), Modifier.fillMaxWidth(),
                            trailing = {
                                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) }
                            },
                            onAction = { search() },
                        )
                        LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(SearchScope.entries) { s ->
                                FilterChip(selected = scope == s, onClick = { scope = s; if (query.isNotBlank()) search(s = s) }, label = { Text(stringResource(scopeLabel(s))) })
                            }
                        }
                    }
                }
                if (history.searches.isNotEmpty()) {
                    item {
                        Row(Modifier.widthIn(max = ReadableWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionHeader(stringResource(R.string.repos_recent_searches), Modifier.weight(1f))
                            TextButton(onClick = { ReposHistory.clearSearches() }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.clear)) }
                        }
                    }
                    items(history.searches, key = { "s:${it.scope}:${it.query}" }) { recent ->
                        Row(
                            Modifier.widthIn(max = ReadableWidth).fillMaxWidth().clickable { query = recent.query; scope = recent.scope; search(recent.query, recent.scope) }
                                .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(RepoIcons.History, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(recent.query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(scopeLabel(recent.scope)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { ReposHistory.removeSearch(recent) }) {
                                Icon(Icons.Outlined.Clear, stringResource(R.string.repos_remove_search, recent.query), Modifier.size(18.dp))
                            }
                        }
                    }
                }
                val known = (mineState.loaded?.value.orEmpty() + starredState.loaded?.value.orEmpty()).associateBy { it.fullName }
                if (history.pinned.isNotEmpty()) {
                    header(R.string.repos_pinned)
                    itemsIndexed(history.pinned, key = { _, it -> "p:$it" }) { index, name ->
                        val visited = history.visited.firstOrNull { it.fullName == name }
                        val repo = known[name] ?: RepoSummary(name, visited?.description, visited?.language, 0, 0, 0)
                        Listed(index, history.pinned.size) { RepoRow(repo.copy(stars = known[name]?.stars ?: 0), pinned = true, onLongClick = { togglePin(name) }) { main.repos(RepoPaths.repo(name)) } }
                    }
                }
                if (session != io.github.professorengineergit.tentako.data.Session.Kind.SIGNED_OUT) {
                    repoSection(R.string.repos_your_repositories, mine, mineState, history.pinned, ::togglePin, main)
                    repoSection(R.string.repos_starred, starred, starredState, history.pinned, ::togglePin, main)
                    item(key = "all-stars") {
                        Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                            TextButton(onClick = { main.repos(listOf("stars")) }, modifier = Modifier.padding(horizontal = 12.dp)) { Text(stringResource(R.string.repos_stars_see_all)) }
                        }
                    }
                }
                if (history.visited.isNotEmpty()) {
                    header(R.string.repos_recently_visited)
                    val recent = history.visited.filter { it.fullName !in history.pinned }
                    itemsIndexed(recent, key = { _, it -> "v:${it.fullName}" }) { index, v ->
                        val repo = known[v.fullName] ?: RepoSummary(v.fullName, v.description, v.language, 0, 0, 0)
                        Listed(index, recent.size) { RepoRow(repo, onLongClick = { togglePin(v.fullName) }) { main.repos(RepoPaths.repo(v.fullName)) } }
                    }
                }
                header(R.string.repos_discover)
                item(key = "rising") {
                    Listed(0, 1) {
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
                if (session != io.github.professorengineergit.tentako.data.Session.Kind.SIGNED_OUT) item(key = "feed") {
                    Listed(0, 2) {
                        Row(
                            Modifier.fillMaxWidth().clickable { main.navigate(io.github.professorengineergit.tentako.ui.Route.Feed) }.rowPadding(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(TentakoIcons.Feed, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.repos_feed), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.repos_feed_why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    val signedIn = session != io.github.professorengineergit.tentako.data.Session.Kind.SIGNED_OUT
                    Listed(if (signedIn) 1 else 0, if (signedIn) 2 else 1) {
                        Row(
                            Modifier.fillMaxWidth().clickable { main.webLink = "https://github.com/explore" }.rowPadding(),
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

/** A list row at readable width: row [index] of a rounded group of [count]. */
@Composable
fun Listed(index: Int = 0, count: Int = 1, content: @Composable () -> Unit) {
    Column(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().grouped(index, count)) {
        content()
    }
}

private fun LazyListScope.header(@StringRes text: Int) {
    item(key = "h:$text") { Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) { SectionHeader(stringResource(text)) } }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.repoSection(
    @StringRes title: Int,
    model: LoadModel<List<RepoSummary>>,
    state: LoadModel.State<List<RepoSummary>>,
    pinned: List<String>,
    togglePin: (String) -> Unit,
    main: MainViewModel,
) {
    header(title)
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
            Listed(index, loaded.value.size) { RepoRow(repo, pinned = repo.fullName in pinned, onLongClick = { togglePin(repo.fullName) }) { main.repos(RepoPaths.repo(repo.fullName)) } }
        }
    }
}
