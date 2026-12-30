package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.ui.PageScaffold
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.threadTitle
import io.github.professorengineergit.tentako.features.issues.IssueActions
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.runtime.rememberCoroutineScope
import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.professorengineergit.tentako.ui.DiscussionRow
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.ViewModel
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.WorkItem
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.DrawerButton
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.clock
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(page: RepoPage.Search, main: MainViewModel) {
    var scope by rememberSaveable { mutableStateOf(page.scope) }
    var sort by rememberSaveable { mutableStateOf<String?>(null) }
    var language by rememberSaveable { mutableStateOf("") }
    var state by rememberSaveable { mutableStateOf<String?>(null) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf(page.query) }
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(page.query, TextRange(page.query.length))) }
    val waiting = SearchQuery.lacksWords(text, scope)
    val filters = SearchFilters(sort?.takeIf { it in SearchFilters.sorts(scope) }, language, state, type)
    val query = SearchQuery.build(text, scope, filters)
    val notes: SearchNotes = viewModel(key = "repos:search-notes:${scope.key}:$query:${filters.sort}") { SearchNotes() }
    val model: PagedModel<SearchHit>? = if (waiting) null else viewModel(key = "repos:search:${scope.key}:$query:${filters.sort}") {
        PagedModel { p, refresh ->
            val loaded = ReposSource.search(scope, query, filters.sort, p, refresh)
            if (p == 1) notes.cut.value = false
            if (loaded.value.incomplete) notes.cut.value = true
            // search caps at 1000 results
            val more = loaded.value.items.size >= ReposSource.PAGE && p * ReposSource.PAGE < minOf(loaded.value.total, 1000)
            io.github.professorengineergit.tentako.core.Loaded(Chunk(loaded.value.items, loaded.value.total, more), loaded.fetchedAt, loaded.stale)
        }
    }
    val cut by notes.cut.collectAsStateWithLifecycle()
    val limits by AppGraph.limits.state.collectAsStateWithLifecycle()
    val searchLimit = limits["search"]
    val context = LocalContext.current

    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (waiting) runCatching { field.requestFocus() } }
    val coroutines = rememberCoroutineScope()
    var jump by remember { mutableStateOf<Job?>(null) }
    fun type(next: String) { typed = TextFieldValue(next, TextRange(next.length)) }
    fun search(kind: SearchScope = scope) {
        val next = typed.text.trim()
        SearchQuery.link(next)?.let { url ->
            focus.clearFocus()
            type(text)
            return main.openLink(url, here = true)
        }
        SearchQuery.reference(next)?.let { (repository, number) ->
            focus.clearFocus()
            jump?.cancel()
            jump = coroutines.launch { if (IssueActions.open(repository, number, main)) type(text) }
            return
        }
        if (next.isNotEmpty()) text = next
        scope = kind
        if (SearchQuery.lacksWords(text, kind)) return
        focus.clearFocus()
        type(text)
        ReposHistory.addSearch(kind, text)
    }

    PageScaffold(
        topBar = {
            // grows with the font, unlike a top bar
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets).padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (main.stack.size > 1) IconButton(onClick = { main.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                else DrawerButton(main)
                PillField(
                    typed, { typed = it }, stringResource(R.string.repos_search_hint), Modifier.weight(1f).focusRequester(field), leading = null,
                    trailing = if (typed.text.isEmpty()) null else { { IconButton(onClick = { type("") }) { Icon(Icons.Outlined.Clear, stringResource(R.string.repos_clear_query)) } } },
                    onAction = { search() },
                )
                IconButton(onClick = { sheet = true }) {
                    BadgedBox(badge = { filters.countFor(scope).let { if (it > 0) androidx.compose.material3.Badge { Text("$it") } } }) {
                        Icon(RepoIcons.Sliders, stringResource(R.string.repos_filters))
                    }
                }
                WebMenu(main, SearchQuery.webUrl(query, scope))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            // keep the chosen kind in view even if it starts off-screen
            val chips = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(scope) { chips.animateScrollToItem((SearchScope.entries.indexOf(scope) - 1).coerceAtLeast(0)) }
            LazyRow(Modifier.readable(), state = chips, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SearchScope.entries) { s ->
                    FilterChip(selected = scope == s, onClick = { search(s) }, label = { Text(stringResource(scopeLabel(s))) })
                }
            }
            if (model == null) {
                Text(
                    stringResource(if (scope == SearchScope.CODE) R.string.repos_search_words else R.string.repos_search_hint), Modifier.readable().padding(horizontal = 20.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }
            val listState by model.state.collectAsStateWithLifecycle()
            PagedList(
                model, stringResource(R.string.repos_no_results), key = { hitKey(it) }, icon = Icons.Outlined.Search,
                header = {
                    item {
                        Column(Modifier.readable().padding(horizontal = 20.dp, vertical = 4.dp)) {
                            // none is said below
                            listState.total?.takeIf { it > 0 }?.let { total ->
                                Text(
                                    pluralStringResource(R.plurals.repos_results, total, total), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (cut) Text(stringResource(R.string.repos_search_cut), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    is SearchHit.Commit -> SearchCommitRow(hit) { main.openLink("${Hosts.web}/${hit.repo}/commit/${hit.commit.sha}") }
                    is SearchHit.Discussion -> DiscussionRow(hit.d, hit.d.repository) {
                        main.navigate(io.github.professorengineergit.tentako.features.people.PeopleFeature.screen(hit.d.repository, "discussions", hit.d.number.toString()))
                    }
                    is SearchHit.User -> PersonRow(hit.person, stringResource(if (hit.person.isOrganization) R.string.repos_organization else R.string.repos_user)) {
                        main.openLink("${Hosts.web}/${hit.person.login}")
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

/** GitHub stopped searching early for one of the pages */
class SearchNotes : ViewModel() {
    val cut = MutableStateFlow(false)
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
fun IssueRow(item: WorkItem, showRepository: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).rowPadding()) {
        Icon(
            stateIcon(item.state, item.isPullRequest), stringResource(stateText(item.state)),
            Modifier.padding(top = 2.dp).size(20.dp), tint = LocalStateColors.current.of(item.state, item.isPullRequest),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(if (showRepository) "${item.repository} #${item.number}" else "#${item.number}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(threadTitle(item.title), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FactRow {
                NameAndDate(item.author, timeText(item.updatedAt))
                if (item.comments > 0) Text(pluralStringResource(R.plurals.repos_comments, item.comments, item.comments), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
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
                fragmentText(fragment, mark), fontFamily = CodeFont, style = MaterialTheme.typography.bodySmall,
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
            }
            if (scope in LANGUAGE_SCOPES) {
                Text(stringResource(R.string.repos_language), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    draft.language, { draft = draft.copy(language = it.oneLine()) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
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
        Avatar(c.authorLogin ?: c.authorName, c.authorAvatar, 28.dp, profile = c.authorLogin != null)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.repo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Emoji.replace(c.title), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (largeText()) ShortSha(c.sha)
            NameAndDate(c.authorLogin ?: c.authorName, timeText(c.date))
        }
        if (!largeText()) ShortSha(c.sha, Modifier.padding(start = 8.dp))
    }
}
