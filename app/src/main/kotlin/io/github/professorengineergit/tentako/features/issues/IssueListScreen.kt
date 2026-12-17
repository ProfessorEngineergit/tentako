package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Selection
import io.github.professorengineergit.tentako.ui.SelectionBar
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.StatePill
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.rememberSelection

/**
 * The issues of a repository: chips for the common filters, a sheet for the rest, a search box
 * that takes GitHub's query syntax, and pages that load while scrolling. On wide screens the
 * chosen issue is previewed beside the list.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IssueListScreen(repository: String, query: String?, main: MainViewModel) {
    val model: IssueSearchModel = viewModel(key = "issues:list:$repository") { IssueSearchModel(listOf("repo:$repository")) }
    var text by rememberSaveable { mutableStateOf(query ?: IssuesSettings.value.defaultList.filter.visibleQuery()) }
    val filter = remember(text) { IssueFilter.parse(text) }
    LaunchedEffect(filter) { model.apply(filter) }
    LaunchedEffect(Unit) { IssuesSettings.remember(repository) }
    val permission by produceState(IssuesStore.knownPermission(repository)) { value = runCatching { IssuesStore.permission(repository) }.getOrDefault(value) }
    val state by model.state.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var preview by rememberSaveable { mutableStateOf<Int?>(null) }
    val set: (IssueFilter) -> Unit = { text = it.visibleQuery() }
    val selection = rememberSelection()
    var handled by remember { mutableStateOf(emptySet<String>()) }
    var bulkPicker by remember { mutableStateOf<Picker?>(null) }
    var closing by remember { mutableStateOf<List<IssueRow>?>(null) }
    val visible = state.rows.filter { it.selectionKey !in handled }
    LaunchedEffect(filter) { selection.clear(); handled = emptySet() }
    val picked = { visible.filter { it.selectionKey in selection } }

    /** Closed or reopened issues leave a list that shows one state; they come back on undo. */
    fun bulk(targets: List<IssueRow>, changes: List<Change>, message: Int, hides: Boolean, args: List<Any> = emptyList()) {
        val keys = targets.map { it.selectionKey }.toSet()
        if (hides) handled = handled + keys
        selection.clear()
        IssuesStore.changeAll(changes, message, args) { handled = handled - keys }
    }

    ScreenScaffold(
        stringResource(R.string.issues_title_list), main, subtitle = repository,
        selectionBar = if (!selection.active) null else ({
            SelectionBar(selection, all = { visible.map { it.selectionKey } }) {
                if (permission.canTriage) {
                    IconButton(onClick = { bulkPicker = Picker.LABELS }) { Icon(IssueIcons.Label, stringResource(R.string.issues_add_labels)) }
                    IconButton(onClick = { bulkPicker = Picker.ASSIGNEES }) { Icon(Icons.Filled.Person, stringResource(R.string.issues_assign)) }
                    val targets = picked()
                    if (targets.any { it.state == ItemState.OPEN }) {
                        IconButton(onClick = { closing = targets.filter { it.state == ItemState.OPEN } }) { Icon(TentakoIcons.IssueClosed, stringResource(R.string.issues_close_short)) }
                    } else {
                        IconButton(onClick = {
                            bulk(targets, targets.map { Change.Reopen(it.repository, it.number) }, R.string.issues_snack_reopened_count, hides = filter.state != StateFilter.ALL, listOf(targets.size))
                        }) { Icon(TentakoIcons.IssueOpen, stringResource(R.string.issues_reopen_short)) }
                    }
                }
            }
        }),
        actions = {
            if (permission.canTriage) {
                IconButton(onClick = { main.navigate(IssuesFeature.screen(repository, "triage")) }) { Icon(IssueIcons.Triage, stringResource(R.string.issues_triage)) }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { main.navigate(IssuesFeature.screen(repository, "new")) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(stringResource(R.string.issues_new)) },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val wide = maxWidth >= 600.dp
            val listWidth = maxWidth * 0.45f
            Row(Modifier.fillMaxSize()) {
                Column(if (wide) Modifier.width(listWidth).fillMaxHeight() else Modifier.fillMaxSize()) {
                    SearchBox(text) { text = it }
                    FilterChips(filter, set, onSheet = { sheet = true }, onPicker = { picker = it })
                    StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    ResultList(state.copy(rows = visible), model, showRepository = false, selected = preview.takeIf { wide }, selection = selection, onOpen = { row ->
                        if (wide) preview = row.number else main.navigate(Route.Thread(row.repository, row.number, row.title))
                    })
                }
                if (wide) {
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val row = state.rows.firstOrNull { it.number == preview }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (row == null) EmptyState(TentakoIcons.IssueOpen, stringResource(R.string.issues_pick_one))
                        else IssuePreview(row, main)
                    }
                }
            }
        }
    }
    if (sheet) FilterSheet(filter, set) { sheet = false }
    when (bulkPicker) {
        Picker.LABELS -> LabelPicker(repository, emptySet(), onDone = { chosen ->
            bulkPicker = null
            val targets = picked()
            if (chosen.isNotEmpty()) bulk(targets, targets.map { Change.AddLabels(it.repository, it.number, chosen.map { l -> l.name }) }, R.string.issues_snack_labels, hides = false)
        }, onDismiss = { bulkPicker = null })
        Picker.ASSIGNEES -> AssigneePicker(repository, emptySet(), onDone = { chosen ->
            bulkPicker = null
            val targets = picked()
            if (chosen.isNotEmpty()) bulk(targets, targets.map { Change.AddAssignees(it.repository, it.number, chosen.map { p -> p.login }) }, R.string.issues_snack_assigned, hides = false)
        }, onDismiss = { bulkPicker = null })
        else -> bulkPicker = null
    }
    closing?.let { targets ->
        CloseManySheet(targets.size, onDismiss = { closing = null }) { reason ->
            closing = null
            bulk(targets, targets.map { Change.Close(it.repository, it.number, reason) }, R.string.issues_snack_closed_many, hides = filter.state != StateFilter.ALL, listOf(targets.size))
        }
    }
    when (picker) {
        Picker.LABELS -> LabelPicker(repository, filter.labels.toSet(), onDone = { picker = null; set(filter.copy(labels = it.map { l -> l.name })) }, onDismiss = { picker = null })
        Picker.MILESTONE -> PickerSheet(
            title = stringResource(R.string.issues_milestone),
            load = { IssuesStore.milestones(repository) }, key = { it.title }, text = { it.title },
            selected = setOfNotNull(filter.milestone), multi = false,
            onDone = { picker = null; set(filter.copy(milestone = it.firstOrNull()?.title)) }, onDismiss = { picker = null },
            none = stringResource(R.string.issues_any_milestone), onNone = { picker = null; set(filter.copy(milestone = null)) },
        )
        else -> {}
    }
}

@Composable
fun SearchBox(text: String, onSearch: (String) -> Unit) {
    var typed by remember(text) { mutableStateOf(text) }
    PillField(
        value = typed, onValueChange = { typed = it },
        placeholder = stringResource(R.string.issues_search_hint),
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            if (typed.isNotEmpty()) IconButton(onClick = { typed = ""; onSearch("") }) { Icon(Icons.Filled.Clear, stringResource(R.string.issues_clear)) }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(typed) }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun FilterChips(filter: IssueFilter, set: (IssueFilter) -> Unit, onSheet: () -> Unit, onPicker: (Picker) -> Unit) {
    var sortMenu by remember { mutableStateOf(false) }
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
        item { FilterChip(filter.assignedToMe, { set(filter.copy(assignedToMe = !filter.assignedToMe)) }, label = { Text(stringResource(R.string.issues_filter_assigned)) }) }
        item { FilterChip(filter.createdByMe, { set(filter.copy(createdByMe = !filter.createdByMe)) }, label = { Text(stringResource(R.string.issues_filter_created)) }) }
        item { FilterChip(filter.mentionsMe, { set(filter.copy(mentionsMe = !filter.mentionsMe)) }, label = { Text(stringResource(R.string.issues_filter_mentioned)) }) }
        item {
            FilterChip(
                filter.labels.isNotEmpty(), { onPicker(Picker.LABELS) },
                label = { Text(if (filter.labels.isEmpty()) stringResource(R.string.issues_labels) else filter.labels.joinToString(", ")) },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
        }
        item {
            FilterChip(
                filter.milestone != null, { onPicker(Picker.MILESTONE) },
                label = { Text(filter.milestone ?: stringResource(R.string.issues_milestone)) },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            )
        }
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
        item { FilterChip(false, onSheet, label = { Text(stringResource(R.string.issues_all_filters)) }) }
    }
}

fun sortText(sort: IssueSort): Int = when (sort) {
    IssueSort.NEWEST -> R.string.issues_sort_newest
    IssueSort.OLDEST -> R.string.issues_sort_oldest
    IssueSort.UPDATED -> R.string.issues_sort_updated
    IssueSort.COMMENTS -> R.string.issues_sort_comments
    IssueSort.REACTIONS -> R.string.issues_sort_reactions
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(filter: IssueFilter, set: (IssueFilter) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(filter) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.issues_all_filters), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { draft = IssueFilter() }) { Text(stringResource(R.string.issues_reset)) }
                Button(onClick = { set(draft); onDismiss() }) { Text(stringResource(R.string.issues_apply)) }
            }
            SectionTitle(stringResource(R.string.issues_state))
            listOf(StateFilter.OPEN to R.string.state_open, StateFilter.CLOSED to R.string.state_closed, StateFilter.ALL to R.string.issues_state_all).forEach { (s, label) ->
                Choice(stringResource(label), draft.state == s) { draft = draft.copy(state = s) }
            }
            SectionTitle(stringResource(R.string.issues_people))
            Toggle(stringResource(R.string.issues_filter_assigned), draft.assignedToMe) { draft = draft.copy(assignedToMe = it) }
            Toggle(stringResource(R.string.issues_filter_created), draft.createdByMe) { draft = draft.copy(createdByMe = it) }
            Toggle(stringResource(R.string.issues_filter_mentioned), draft.mentionsMe) { draft = draft.copy(mentionsMe = it) }
            Toggle(stringResource(R.string.issues_filter_no_assignee), draft.noAssignee) { draft = draft.copy(noAssignee = it) }
            Toggle(stringResource(R.string.issues_filter_no_label), draft.noLabel) { draft = draft.copy(noLabel = it) }
            SectionTitle(stringResource(R.string.issues_sort))
            IssueSort.entries.forEach { s -> Choice(stringResource(sortText(s)), draft.sort == s) { draft = draft.copy(sort = s) } }
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Text(text, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Toggle(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.Switch) { onChange(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(on, onCheckedChange = null)
    }
}

/** The list with paging, pull to refresh, and empty and error states. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ResultList(
    state: SearchState,
    model: IssueSearchModel,
    showRepository: Boolean,
    selected: Int? = null,
    selection: Selection? = null,
    onOpen: (IssueRow) -> Unit,
) {
    val list = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= list.layoutInfo.totalItemsCount - 5 } == true } }
    LaunchedEffect(nearEnd) { if (nearEnd) model.more() }
    PullToRefreshBox(isRefreshing = state.loading && state.loaded, onRefresh = { model.refresh() }, modifier = Modifier.fillMaxSize()) {
        when {
            !state.loaded && state.problem != null -> EmptyState(TentakoIcons.CloudOff, state.problem.message(), action = stringResource(R.string.retry)) { model.refresh() }
            !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            state.rows.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.issues_list_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 88.dp)) {
                item {
                    Text(
                        pluralStringResource(R.plurals.issues_results, state.total, state.total),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                itemsIndexed(state.rows, key = { _, it -> "${it.repository}#${it.number}" }) { index, row ->
                  Box(Modifier.grouped(index, state.rows.size)) {
                    if (selection == null) IssueRowItem(row, showRepository, highlighted = row.number == selected, onClick = { onOpen(row) })
                    else {
                        val haptics = LocalHapticFeedback.current
                        val key = row.selectionKey
                        IssueRowItem(
                            row, showRepository, selected = key in selection, selecting = selection.active, highlighted = row.number == selected,
                            onClick = {
                                if (selection.active) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); selection.toggle(key) } else onOpen(row)
                            },
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); selection.toggle(key) },
                        )
                    }
                  }
                }
                if (!state.end) item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        if (state.problem != null) TextButton(onClick = { model.more() }) { Text(stringResource(R.string.retry)) } else LoadingIndicator()
                    }
                }
            }
        }
    }
}

/** The chosen issue beside the list on wide screens. */
@Composable
private fun IssuePreview(row: IssueRow, main: MainViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("${row.repository} #${row.number}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(row.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatePill(row.state, false)
            Text(row.author, Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (row.labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            row.labels.forEach { LabelChip(it.name, it.color) }
        }
        Button(onClick = { main.navigate(Route.Thread(row.repository, row.number, row.title)) }) { Text(stringResource(R.string.issues_open_issue)) }
        if (row.body.isNotBlank()) MarkdownText(row.body) else Text(stringResource(R.string.no_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The key a row has in a selection. */
val IssueRow.selectionKey get() = "$repository#$number"

/** How to close several issues at once: done or not planned. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloseManySheet(count: Int, onDismiss: () -> Unit, onClose: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(pluralStringResource(R.plurals.issues_close_many_title, count, count), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_close_completed)) },
                leadingContent = { Icon(TentakoIcons.IssueClosed, null, tint = LocalStateColors.current.of(ItemState.CLOSED)) },
                modifier = Modifier.clickable { onClose("completed") },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.issues_close_not_planned)) },
                leadingContent = { Icon(TentakoIcons.NotPlanned, null) },
                modifier = Modifier.clickable { onClose("not_planned") },
            )
        }
    }
}
