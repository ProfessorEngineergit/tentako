package io.github.professorengineergit.tentako.features.repos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.clock
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
import io.github.professorengineergit.tentako.ui.timeText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(page: RepoPage.Search, main: MainViewModel) {
    var scope by rememberSaveable { mutableStateOf(page.scope) }
    var sort by rememberSaveable { mutableStateOf<String?>(null) }
    var language by rememberSaveable { mutableStateOf("") }
    var state by rememberSaveable { mutableStateOf<String?>(null) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    val filters = SearchFilters(sort?.takeIf { it in SearchFilters.sorts(scope) }, language, state, type)
    val query = SearchQuery.build(page.query, scope, filters)
    val model: PagedModel<SearchHit> = viewModel(key = "repos:search:${scope.key}:$query:${filters.sort}") {
        PagedModel { p, refresh ->
            val loaded = ReposSource.search(scope, query, filters.sort, p, refresh)
            // GitHub never returns more than 1000 results for a search.
            val more = loaded.value.items.size >= ReposSource.PAGE && p * ReposSource.PAGE < minOf(loaded.value.total, 1000)
            io.github.professorengineergit.tentako.core.Loaded(Chunk(loaded.value.items, loaded.value.total, more), loaded.fetchedAt, loaded.stale)
        }
    }
    val listState by model.state.collectAsStateWithLifecycle()
    val limits by AppGraph.limits.state.collectAsStateWithLifecycle()
    val searchLimit = limits["search"]
    val context = LocalContext.current

    ScreenScaffold(
        page.query, main, subtitle = stringResource(scopeLabel(scope)),
        actions = {
            IconButton(onClick = { sheet = true }) {
                BadgedBox(badge = { if (filters.count > 0) androidx.compose.material3.Badge { Text("${filters.count}") } }) {
                    Icon(RepoIcons.Filter, stringResource(R.string.repos_filters))
                }
            }
            IconButton(onClick = { main.webLink = SearchQuery.webUrl(query, scope) }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // The chosen kind stays in view, also when it starts further right than the screen is wide.
            val chips = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(scope) { chips.animateScrollToItem((SearchScope.entries.indexOf(scope) - 1).coerceAtLeast(0)) }
            LazyRow(state = chips, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SearchScope.entries) { s ->
                    FilterChip(selected = scope == s, onClick = { scope = s; ReposHistory.addSearch(s, page.query) }, label = { Text(stringResource(scopeLabel(s))) })
                }
            }
            PagedList(
                model, stringResource(R.string.repos_no_results), key = { hitKey(it) },
                header = {
                    item {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                            listState.total?.let { total ->
                                Text(
                                    pluralStringResource(R.plurals.repos_results, total, total), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (searchLimit != null && searchLimit.remaining <= 5) {
                                Text(
                                    pluralStringResource(R.plurals.repos_search_limit, searchLimit.remaining, searchLimit.remaining, clock(context, searchLimit.resetAt)),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (scope == SearchScope.CODE) {
                                Text(stringResource(R.string.repos_code_search_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                },
            ) { hit ->
                when (hit) {
                    is SearchHit.RepoHit -> RepoRow(hit.repo) { main.repos(RepoPaths.repo(hit.repo.fullName)) }
                    is SearchHit.IssueHit -> IssueRow(hit.item) { main.navigate(Route.Thread(hit.item.repository, hit.item.number, hit.item.title)) }
                    is SearchHit.Code -> CodeHitRow(hit.hit) { main.repos(RepoPaths.code(hit.hit.repo, CodeKind.BLOB, hit.hit.ref, hit.hit.path)) }
                    is SearchHit.Commit -> SearchCommitRow(hit) { main.openLink("https://github.com/${hit.repo}/commit/${hit.commit.sha}") }
                    is SearchHit.Discussion -> SearchDiscussionRow(hit.d) {
                        main.navigate(io.github.professorengineergit.tentako.features.people.PeopleFeature.screen(hit.d.repository, "discussions", hit.d.number.toString()))
                    }
                    is SearchHit.User -> PersonRow(hit.person, stringResource(if (hit.person.isOrganization) R.string.repos_organization else R.string.repos_user)) {
                        main.openLink("https://github.com/${hit.person.login}")
                    }
                }
            }
        }
    }

    if (sheet) {
        FiltersSheet(scope, filters, onDismiss = { sheet = false }) { next ->
            sort = next.sort
            language = next.language
            state = next.state
            type = next.type
            sheet = false
        }
    }
}

private fun hitKey(hit: SearchHit): Any = when (hit) {
    is SearchHit.RepoHit -> "r:${hit.repo.fullName}"
    is SearchHit.IssueHit -> "i:${hit.item.repository}#${hit.item.number}"
    is SearchHit.Code -> "c:${hit.hit.repo}:${hit.hit.path}:${hit.hit.sha}"
    is SearchHit.User -> "u:${hit.person.login}"
    is SearchHit.Commit -> "k:${hit.repo}:${hit.commit.sha}"
    is SearchHit.Discussion -> "d:${hit.d.repository}#${hit.d.number}"
}

@Composable
fun IssueRow(item: WorkItem, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding()) {
        Icon(
            stateIcon(item.state, item.isPullRequest), stringResource(stateText(item.state)),
            Modifier.padding(top = 2.dp).size(20.dp), tint = LocalStateColors.current.of(item.state),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("${item.repository} #${item.number}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(item.author, timeText(item.updatedAt), item.comments.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.repos_comments, it, it) }).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CodeHitRow(hit: CodeHit, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding()) {
        Text(hit.repo, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(hit.path, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val mark = SpanStyle(background = colors.tertiaryContainer, color = colors.onTertiaryContainer, fontWeight = FontWeight.SemiBold)
        hit.fragments.take(2).forEach { fragment ->
            Text(
                fragmentText(fragment, mark), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                maxLines = 6, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(8.dp)).padding(8.dp),
            )
        }
    }
}

private fun fragmentText(fragment: Fragment, mark: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(fragment.text)
    fragment.matches.forEach { range ->
        val start = range.first.coerceIn(0, fragment.text.length)
        val end = (range.last + 1).coerceIn(start, fragment.text.length)
        if (end > start) addStyle(mark, start, end)
    }
}

@Composable
private fun sortLabel(sort: String?): String = stringResource(
    when (sort?.substringBefore(':')) {
        null -> R.string.repos_sort_best
        "stars" -> R.string.repos_sort_stars
        "forks" -> R.string.repos_sort_forks
        "updated" -> R.string.repos_sort_updated
        "created" -> R.string.repos_sort_newest
        "comments" -> R.string.repos_sort_comments
        "followers" -> R.string.repos_sort_followers
        "repositories" -> R.string.repos_sort_repositories
        "joined" -> R.string.repos_sort_joined
        "author-date" -> R.string.repos_sort_authored
        "committer-date" -> R.string.repos_sort_committed
        else -> R.string.repos_sort_best
    },
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersSheet(scope: SearchScope, current: SearchFilters, onDismiss: () -> Unit, onApply: (SearchFilters) -> Unit) {
    var draft by remember { mutableStateOf(current) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.repos_filters), style = MaterialTheme.typography.titleLarge)
            val sorts = SearchFilters.sorts(scope)
            if (sorts.size > 1) {
                Text(stringResource(R.string.repos_sort), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sorts.forEach { s -> FilterChip(selected = draft.sort == s, onClick = { draft = draft.copy(sort = s) }, label = { Text(sortLabel(s)) }) }
                }
            }
            if (scope == SearchScope.ISSUES) {
                Text(stringResource(R.string.repos_state), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to R.string.repos_any, "open" to R.string.state_open, "closed" to R.string.state_closed).forEach { (v, label) ->
                        FilterChip(selected = draft.state == v, onClick = { draft = draft.copy(state = v) }, label = { Text(stringResource(label)) })
                    }
                }
                Text(stringResource(R.string.repos_kind), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to R.string.repos_any, "issue" to R.string.repos_kind_issues, "pr" to R.string.repos_kind_pulls).forEach { (v, label) ->
                        FilterChip(selected = draft.type == v, onClick = { draft = draft.copy(type = v) }, label = { Text(stringResource(label)) })
                    }
                }
            } else {
                Text(stringResource(R.string.repos_language), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    draft.language, { draft = draft.copy(language = it) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.repos_language_hint)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onApply(draft) }),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Kotlin", "Java", "Python", "TypeScript", "Rust", "Go", "Swift", "C++").forEach { lang ->
                        FilterChip(selected = draft.language.equals(lang, ignoreCase = true), onClick = {
                            draft = draft.copy(language = if (draft.language.equals(lang, ignoreCase = true)) "" else lang)
                        }, label = { Text(lang) }, leadingIcon = { LanguageDot(lang) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { draft = SearchFilters() }) { Text(stringResource(R.string.repos_reset)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onApply(draft) }) { Text(stringResource(R.string.repos_apply)) }
            }
        }
    }
}

@Composable
private fun SearchCommitRow(hit: SearchHit.Commit, onClick: () -> Unit) {
    val c = hit.commit
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding()) {
        Avatar(c.authorLogin ?: c.authorName, c.authorAvatar, 28.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.repo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${c.authorLogin ?: c.authorName} · ${timeText(c.date)}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(c.sha.take(7), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SearchDiscussionRow(d: io.github.professorengineergit.tentako.features.people.DiscussionSummary, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Text(d.categoryEmoji?.let(io.github.professorengineergit.tentako.features.people.markdown.Emoji::replace) ?: "💬", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("${d.repository} #${d.number}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(d.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(d.author, d.category, timeText(d.updatedAt)).joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                color = if (d.answered) LocalStateColors.current.open else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
