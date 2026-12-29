package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.layout.size
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.outlined.MoreVert
import io.github.professorengineergit.tentako.features.pulls.PullsPath
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.KeepFresh
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.PreloadRows
import io.github.professorengineergit.tentako.ui.PreloadTarget
import io.github.professorengineergit.tentako.ui.RefreshBox
import io.github.professorengineergit.tentako.ui.RefreshFailed
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.ScrollAway
import io.github.professorengineergit.tentako.ui.SelectionBar
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.lowWindow
import io.github.professorengineergit.tentako.ui.rememberSelection

/** The box searches in title and text, everything else is a chip. Also lists pull requests (`is:pr`), e.g. those with a label */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IssueListScreen(repository: String, query: String?, main: MainViewModel) {
    val model: IssueSearchModel = viewModel(key = "issues:list:$repository:${query.orEmpty()}") { IssueSearchModel(listOf("repo:$repository")) }
    var filter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(query?.let(IssueFilter::parse) ?: IssuesSettings.value.defaultList.filter) }
    LaunchedEffect(filter) { model.apply(filter) }
    LaunchedEffect(Unit) { IssuesSettings.remember(repository) }
    val permission by produceState(IssuesStore.knownPermission(repository)) { value = runCatching { IssuesStore.permission(repository) }.getOrDefault(value) }
    val state by model.state.collectAsStateWithLifecycle()
    KeepFresh(state.fetchedAt, busy = state.loading, scopes = remember(repository) { setOf(Freshness.repo(repository)) }) { model.revalidate(it) }
    val loadedPins by produceState(emptySet<Int>(), repository, filter.pulls) { if (!filter.pulls) value = runCatching { IssuesStore.pinned(repository) }.getOrDefault(value) }

    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    val pinned = remember(loadedPins, own) { own.pins(repository, loadedPins) }

    val me by IssuesStore.viewer.collectAsState()
    val rows = rememberRows(state) { _, now -> filter.keeps(now, me) }
    val total = (state.total - (state.rows.size - rows.size)).coerceAtLeast(rows.size)
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane && it.repository == repository }?.number
    var sheet by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable(filter.text) { mutableStateOf(filter.text) }
    val scope = rememberCoroutineScope()
    var jump by remember { mutableStateOf<Job?>(null) }
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var bulkPicker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var closing by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSelection()
    // only when it really changes, a rotation starts this effect again
    var selectedIn by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(filter) }
    LaunchedEffect(filter) {
        if (selectedIn != filter) selection.clear()
        selectedIn = filter
    }
    LaunchedEffect(rows) { if (state.loaded) selection.retain(rows.map { it.key }.toSet()) }
    val picked = { rows.filter { it.key in selection } }

    fun bulk(changes: List<Change>, message: Int, args: List<Any> = emptyList()) {
        selection.clear()
        IssuesStore.changeAll(changes, message, args)
    }

    fun close(targets: List<IssueRow>, reason: String) =
        bulk(targets.map { Change.Close(it.repository, it.number, reason) }, R.string.issues_snack_closed_many, listOf(targets.size))

    val list = rememberLazyListState()
    PreloadRows(list, remember(state.rows) { state.rows.associate { it.key to PreloadTarget(it.repository, it.number, it.updatedAt) } })
    var scrolledIn by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(filter) }
    LaunchedEffect(state.filter) {
        val shown = state.filter ?: return@LaunchedEffect
        if (scrolledIn != shown) list.scrollToItem(0)
        scrolledIn = shown
    }
    // the button steps aside while reading on
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 || list.lastScrolledBackward } }
    val low = lowWindow()
    val guest = AppGraph.session.guest

    ScreenScaffold(
        stringResource(if (filter.pulls) R.string.issues_pulls_title else R.string.issues_title_list), main, subtitle = repository,
        selectionBar = if (!selection.active) null else ({
            SelectionBar(selection, all = { rows.map { it.key } }, total = total) {
                if (permission.canTriage) {
                    IconButton(onClick = { bulkPicker = Picker.LABELS }) { Icon(IssueIcons.Label, stringResource(R.string.issues_add_labels)) }
                    IconButton(onClick = { bulkPicker = Picker.ASSIGNEES }) { Icon(IssueIcons.People, stringResource(R.string.issues_assign)) }
                    val targets = picked()
                    val opened = targets.filter { it.state == ItemState.OPEN || it.state == ItemState.DRAFT }
                    val closed = targets.filter { it.state == ItemState.CLOSED || it.state == ItemState.NOT_PLANNED }
                    if (opened.isNotEmpty()) {
                        IconButton(onClick = { if (filter.pulls) close(opened, "") else closing = true }) {
                            Icon(if (filter.pulls) TentakoIcons.PullClosed else TentakoIcons.IssueClosed, stringResource(R.string.issues_close_short))
                        }
                    } else if (closed.isNotEmpty()) {
                        IconButton(onClick = { bulk(closed.map { Change.Reopen(it.repository, it.number) }, R.string.issues_snack_reopened_count, listOf(closed.size)) }) {
                            Icon(if (filter.pulls) TentakoIcons.PullRequest else TentakoIcons.IssueOpen, stringResource(R.string.issues_reopen_short))
                        }
                    }
                }
            }
        }),
        actions = {
            if (permission.canTriage && !filter.pulls) {
                IconButton(onClick = { main.navigate(IssuesFeature.screen(repository, "triage")) }) { Icon(IssueIcons.Triage, stringResource(R.string.issues_triage)) }
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.issues_labels)) }, onClick = { menu = false; main.navigate(IssuesFeature.screen(repository, "labels")) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.issues_milestones)) }, onClick = { menu = false; main.navigate(IssuesFeature.screen(repository, "milestones")) })
                    val link = "${Hosts.web}/$repository/${if (filter.pulls) "pulls" else "issues"}"
                    DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = { menu = false; copyText(link, "link") })
                    DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; main.webLink = link })
                }
            }
        },
        floatingActionButton = {
            val new = stringResource(if (filter.pulls) R.string.repos_new_pull else R.string.issues_new)
            if (!guest && !selection.active) ExtendedFloatingActionButton(
                onClick = { main.navigate(if (filter.pulls) Route.Screen("pulls", PullsPath.New(repository, null, null).parts()) else IssuesFeature.screen(repository, "new")) },
                expanded = atTop && !low, icon = { Icon(Icons.Filled.Add, new) }, text = { Text(new) },
            )
        },
    ) { padding ->
        val search = @Composable {
            SearchBox(typed, { typed = it }, filtered = filter.copy(text = "") != IssueFilter(pulls = filter.pulls), jumping = jump?.isActive == true, onSheet = { sheet = true }) { text ->
                jump?.cancel()
                val number = IssueReference.number(text)
                if (number == null) filter = filter.typed(text)
                else jump = scope.launch {
                    try {
                        // a number that leads nowhere stays there to be corrected
                        if (IssueActions.open(repository, number, main)) typed = filter.text
                    } finally {
                        jump = null
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize().underBars(padding)) {
            // always there, unless the window is too low to give a line away
            if (!low) search()
            ScrollAway(
                reset = listOf(filter, rows.isEmpty()), list = list, modifier = Modifier.weight(1f).fillMaxWidth(),
                header = {
                    Column {
                        if (low) search()
                        FilterChips(filter, { filter = it }, onPicker = { picker = it })
                        StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        if (state.failedPage == 1 && state.loaded && state.stale == null) state.problem?.let { RefreshFailed(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { model.refresh() } }
                    }
                },
            ) {
                LoadMore(list, state, rows.size, model)
                RefreshBox(isRefreshing = state.loading && state.loaded, onRefresh = { model.refresh() }, modifier = Modifier.fillMaxSize()) {
                    when {
                        !state.loaded && state.problem != null -> EmptyState(TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry)) { model.refresh() }
                        !state.loaded || rows.isEmpty() && !state.end && state.problem == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                        rows.isEmpty() -> EmptyState(
                            TentakoIcons.Done, stringResource(if (filter.pulls) R.string.issues_pulls_empty else R.string.issues_list_empty),
                            action = stringResource(R.string.issues_reset).takeIf { filter != IssueFilter(pulls = filter.pulls) },
                        ) { filter = IssueFilter(pulls = filter.pulls) }
                        else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = listEnd(88.dp)) {
                            item {
                                ListCount(pluralStringResource(if (filter.pulls) R.plurals.issues_pull_results else R.plurals.issues_results, total, total))
                            }
                            itemsIndexed(rows, key = { _, it -> it.key }) { index, row ->
                                IssueRowItem(
                                    row, showRepository = false, selection = selection, modifier = Modifier.grouped(index, rows.size),
                                    highlighted = row.number == open, pinned = row.number in pinned, updated = filter.sort.byUpdate,
                                    onOpen = { main.navigate(Route.Thread(row.repository, row.number, row.title)) },
                                )
                            }
                            listFooter(state, model)
                        }
                    }
                    // beside the button for a new one
                    ToTop(list, Modifier.align(Alignment.BottomEnd).padding(end = if (guest || selection.active) 0.dp else 72.dp, bottom = LocalCoveredEnd.current))
                }
            }
        }
    }
    if (sheet) FilterSheet(filter, { filter = it }) { sheet = false }
    when (bulkPicker) {
        Picker.LABELS -> LabelPicker(repository, emptySet(), onDone = { chosen ->
            bulkPicker = null
            if (chosen.isNotEmpty()) bulk(picked().map { Change.AddLabels(it.repository, it.number, chosen.map { l -> l.name }, chosen.map { l -> l.color }) }, R.string.issues_snack_labels)
        }, onDismiss = { bulkPicker = null })
        Picker.ASSIGNEES -> AssigneePicker(repository, emptySet(), onDone = { chosen ->
            bulkPicker = null
            if (chosen.isNotEmpty()) bulk(picked().map { Change.AddAssignees(it.repository, it.number, chosen.map { p -> p.login }) }, R.string.issues_snack_assigned)
        }, onDismiss = { bulkPicker = null })
        else -> {}
    }
    if (closing) {
        val targets = picked().filter { it.state == ItemState.OPEN }
        CloseSheet(targets.size, onDismiss = { closing = false }) { reason -> closing = false; close(targets, reason) }
    }
    when (picker) {
        Picker.LABELS -> LabelPicker(repository, filter.labels.toSet(), onDone = { picker = null; filter = filter.copy(labels = it.map { l -> l.name }, noLabel = filter.noLabel && it.isEmpty()) }, onDismiss = { picker = null })
        Picker.AUTHOR -> PersonPicker(
            repository, stringResource(R.string.issues_author), filter.author, first = rows.map { it.author }.distinct(),
            any = stringResource(R.string.issues_anyone), onDismiss = { picker = null },
        ) { picker = null; filter = filter.copy(author = it, createdByMe = filter.createdByMe && it == null) }
        Picker.ASSIGNEES -> PersonPicker(
            repository, stringResource(R.string.issues_assignee), filter.assignee, first = emptyList(),
            any = stringResource(R.string.issues_anyone), onDismiss = { picker = null },
        ) { picker = null; filter = filter.copy(assignee = it, assignedToMe = filter.assignedToMe && it == null, noAssignee = filter.noAssignee && it == null) }
        Picker.MILESTONE -> PickerSheet(
            title = stringResource(R.string.issues_milestone),
            load = { IssuesStore.milestones(repository) }, key = { it.title }, text = { it.title },
            selected = setOfNotNull(filter.milestone), multi = false,
            onDone = { picker = null; filter = filter.copy(milestone = it.firstOrNull()?.title) }, onDismiss = { picker = null },
            none = stringResource(R.string.issues_any_milestone), onNone = { picker = null; filter = filter.copy(milestone = null) },
        )
        else -> {}
    }
}

private val FilterSaver = Saver<IssueFilter, String>({ it.visibleQuery() }, { IssueFilter.parse(it) })

/** loaded rows with our own changes in them. What [keep] turns down has left the list, undo and a refusal bring it back */
@Composable
internal fun rememberRows(state: SearchState, keep: (before: IssueRow, now: IssueRow) -> Boolean): List<IssueRow> {
    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    val kept by rememberUpdatedState(keep)
    return remember(state.rows, state.fetchedAt, own, state.filter) { own.over(state.rows, state.fetchedAt ?: 0L) { before, now -> kept(before, now) } }
}

/** the next page near the end, also when everything loaded so far was dealt with */
@Composable
internal fun LoadMore(list: LazyListState, state: SearchState, shown: Int, model: IssueSearchModel) {
    val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= list.layoutInfo.totalItemsCount - 5 } == true } }
    LaunchedEffect(nearEnd, state.page, state.loading, shown) { if ((nearEnd || shown < 5) && state.problem == null) model.more() }
}

/** loading more, or why that did not work */
internal fun LazyListScope.listFooter(state: SearchState, model: IssueSearchModel) {
    if (!state.end) item(key = "footer") {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { Footer(state, model) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Footer(state: SearchState, model: IssueSearchModel) {
    val problem = state.problem ?: return LoadingIndicator()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(problem.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        TextButton(onClick = { model.more() }) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
internal fun ListCount(text: String) = Text(
    text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchBox(typed: String, onType: (String) -> Unit, filtered: Boolean, jumping: Boolean, onSheet: () -> Unit, onSearch: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PillField(
            value = typed, onValueChange = onType,
            placeholder = stringResource(R.string.issues_search_hint),
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (jumping) LoadingIndicator(Modifier.size(32.dp))
                else if (typed.isNotEmpty()) IconButton(onClick = { onType(""); onSearch("") }) { Icon(Icons.Filled.Clear, stringResource(R.string.issues_clear)) }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                onSearch(typed)
                // qualifiers are chips now
                if (IssueReference.number(typed) == null) onType(IssueFilter().typed(typed).text)
            }),
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onSheet, modifier = Modifier.padding(start = 4.dp).semantics { selected = filtered },
            colors = if (filtered) IconButtonDefaults.filledTonalIconButtonColors() else IconButtonDefaults.iconButtonColors(),
        ) { Icon(RepoIcons.Filter, stringResource(R.string.issues_all_filters)) }
    }
}

@Composable
private fun FilterChips(filter: IssueFilter, set: (IssueFilter) -> Unit, onPicker: (Picker) -> Unit) {
    var sortMenu by remember { mutableStateOf(false) }
    // the list was opened for one of these, that must be in sight
    val first = rememberSaveable { filter.labels.isNotEmpty() || filter.milestone != null }
    val milestoneFirst = rememberSaveable { filter.labels.isEmpty() }
    fun LazyListScope.labelChip() {
        item {
            FilterChip(
                filter.labels.isNotEmpty(), { onPicker(Picker.LABELS) },
                label = { Text(if (filter.labels.isEmpty()) stringResource(R.string.issues_labels) else filter.labels.joinToString(", ")) },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
        }
    }
    fun LazyListScope.milestoneChip() {
        item {
            FilterChip(
                filter.milestone != null, { onPicker(Picker.MILESTONE) },
                label = { Text(filter.milestone ?: stringResource(R.string.issues_milestone)) },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
        }
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(selected = filter.state == StateFilter.OPEN, onClick = {
                set(filter.copy(state = if (filter.state == StateFilter.OPEN) StateFilter.ALL else StateFilter.OPEN))
            }, label = { Text(stringResource(R.string.state_open)) })
        }
        item {
            FilterChip(selected = filter.state == StateFilter.CLOSED, onClick = {
                set(filter.copy(state = if (filter.state == StateFilter.CLOSED) StateFilter.ALL else StateFilter.CLOSED))
            }, label = { Text(stringResource(R.string.state_closed)) })
        }
        if (first && milestoneFirst) { milestoneChip(); labelChip() } else if (first) { labelChip(); milestoneChip() }
        // nobody to look for without an account
        if (!AppGraph.session.guest) {
            item { FilterChip(filter.assignedToMe, { set(filter.copy(assignedToMe = !filter.assignedToMe)) }, label = { Text(stringResource(R.string.issues_filter_assigned)) }) }
            item { FilterChip(filter.createdByMe, { set(filter.copy(createdByMe = !filter.createdByMe)) }, label = { Text(stringResource(R.string.issues_filter_created)) }) }
            item { FilterChip(filter.mentionsMe, { set(filter.copy(mentionsMe = !filter.mentionsMe)) }, label = { Text(stringResource(R.string.issues_filter_mentioned)) }) }
        }
        if (!first) labelChip()
        item {
            FilterChip(
                filter.author != null, { onPicker(Picker.AUTHOR) },
                label = { Text(filter.author ?: stringResource(R.string.issues_author)) },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
        }
        item {
            FilterChip(
                filter.assignee != null, { onPicker(Picker.ASSIGNEES) },
                label = { Text(filter.assignee ?: stringResource(R.string.issues_assignee)) },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
        }
        if (!first) milestoneChip()
        item {
            Box {
                FilterChip(
                    filter.sort != IssueSort.NEWEST, { sortMenu = true },
                    label = { Text(stringResource(sortText(filter.sort))) }, trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
                )
                DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                    IssueSort.entries.forEach { s ->
                        DropdownMenuItem(text = { Text(stringResource(sortText(s))) }, onClick = { sortMenu = false; set(filter.copy(sort = s)) })
                    }
                }
            }
        }
    }
}

fun sortText(sort: IssueSort): Int = when (sort) {
    IssueSort.NEWEST -> R.string.issues_sort_newest
    IssueSort.OLDEST -> R.string.issues_sort_oldest
    IssueSort.UPDATED -> R.string.issues_sort_updated
    IssueSort.STALE -> R.string.issues_sort_stale
    IssueSort.COMMENTS -> R.string.issues_sort_comments
    IssueSort.REACTIONS -> R.string.issues_sort_reactions
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(filter: IssueFilter, set: (IssueFilter) -> Unit, onDismiss: () -> Unit) {
    var draft by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(filter) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.issues_all_filters), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { draft = IssueFilter(pulls = filter.pulls) }) { Text(stringResource(R.string.issues_reset)) }
            Button(onClick = { set(draft); onDismiss() }) { Text(stringResource(R.string.issues_apply)) }
        }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionTitle(stringResource(R.string.issues_state))
            listOf(StateFilter.OPEN to R.string.state_open, StateFilter.CLOSED to R.string.state_closed, StateFilter.ALL to R.string.issues_state_all).forEach { (s, label) ->
                Choice(stringResource(label), draft.state == s) { draft = draft.copy(state = s) }
            }
            SectionTitle(stringResource(R.string.issues_people))
            if (!AppGraph.session.guest) {
                Toggle(stringResource(R.string.issues_filter_assigned), draft.assignedToMe) { draft = draft.copy(assignedToMe = it) }
                Toggle(stringResource(R.string.issues_filter_created), draft.createdByMe) { draft = draft.copy(createdByMe = it) }
                Toggle(stringResource(R.string.issues_filter_mentioned), draft.mentionsMe) { draft = draft.copy(mentionsMe = it) }
            }
            Toggle(stringResource(R.string.issues_filter_no_assignee), draft.noAssignee) { draft = draft.copy(noAssignee = it) }
            Toggle(stringResource(R.string.issues_filter_no_label), draft.noLabel) { draft = draft.copy(noLabel = it) }
            SectionTitle(stringResource(R.string.issues_sort))
            IssueSort.entries.forEach { s -> Choice(stringResource(sortText(s)), draft.sort == s) { draft = draft.copy(sort = s) } }
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Text(text, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Toggle(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.Switch) { onChange(!on) }.heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(on, onCheckedChange = null)
    }
}

/** done or not planned */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloseSheet(count: Int, onDismiss: () -> Unit, onClose: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(pluralStringResource(R.plurals.issues_close_many_title, count, count), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_close_completed)) },
                leadingContent = { Icon(TentakoIcons.IssueClosed, null, tint = LocalStateColors.current.of(ItemState.CLOSED, false)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onClose("completed") },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_close_not_planned)) },
                leadingContent = { Icon(TentakoIcons.NotPlanned, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onClose("not_planned") },
            )
        }
    }
}
