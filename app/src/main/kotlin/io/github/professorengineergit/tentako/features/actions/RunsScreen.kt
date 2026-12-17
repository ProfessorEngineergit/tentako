package io.github.professorengineergit.tentako.features.actions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** Runs of a repository. On wide screens the selected run shows next to the list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunsScreen(repository: String, initialFilter: String?, workflowFile: String?, main: MainViewModel) {
    val model: RunsViewModel = viewModel(key = "actions-runs:$repository:$initialFilter:$workflowFile") {
        RunsViewModel(repository, initialFilter, workflowFile)
    }
    val state by model.state.collectAsStateWithLifecycle()
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var menu by remember { mutableStateOf(false) }

    // Asks again on a timer only while the person turned it on, something runs, and this screen is shown.
    LaunchedEffect(state.autoRefresh, state.anyRunning, settings.autoRefreshSeconds) {
        if (!state.autoRefresh || !state.anyRunning) return@LaunchedEffect
        while (true) {
            delay(settings.autoRefreshSeconds * 1000L)
            model.load(refresh = true, quiet = true)
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.actions_title),
        subtitle = repository,
        main = main,
        actions = {
            IconButton(onClick = { main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.workflows(repository))) }) {
                Icon(ActionsIcons.Workflow, stringResource(R.string.actions_workflows))
            }
            IconButton(onClick = { main.webLink = "https://github.com/$repository/actions" }) {
                Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_settings)) }, onClick = {
                        menu = false
                        main.navigate(Route.Screen(ActionsFeature.id, listOf(ActionsLinks.SETTINGS)))
                    })
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val width = maxWidth
            if (width >= 600.dp) {
                Row(Modifier.fillMaxSize()) {
                    RunsList(state, model, Modifier.width(maxOf(320.dp, width * 0.42f)).fillMaxHeight(), selected) { selected = it.id }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val id = selected
                        if (id == null) EmptyState(ActionsIcons.Workflow, stringResource(R.string.actions_pick_run))
                        else RunDetail(repository, id, null, main, Modifier.fillMaxSize())
                    }
                }
            } else {
                RunsList(state, model, Modifier.fillMaxSize(), null) { run ->
                    main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.run(repository, run.id)))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunsList(state: RunsState, model: RunsViewModel, modifier: Modifier, selected: Long?, onOpen: (WorkflowRun) -> Unit) {
    val list = rememberLazyListState()
    // Load the next page when the end comes into view.
    LaunchedEffect(list, state.canLoadMore) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .filter { it >= list.layoutInfo.totalItemsCount - 4 }
            .collect { if (state.canLoadMore && state.runs.isNotEmpty()) model.loadMore() }
    }
    Column(modifier) {
        RunFilters(state, model)
        StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        FailedChanges(state.failed, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (state.anyRunning) AutoRefreshRow(state.autoRefresh, model::setAutoRefresh)
        PullToRefreshBox(isRefreshing = state.loading && state.loadedOnce, onRefresh = { model.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
            when {
                !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                state.runs.isEmpty() && state.problem != null -> EmptyState(
                    TentakoIcons.CloudOff, state.problem.message(), action = stringResource(R.string.retry),
                ) { model.load(refresh = true) }
                state.runs.isEmpty() -> EmptyState(
                    ActionsIcons.Workflow, stringResource(R.string.actions_no_runs),
                    stringResource(if (state.filter.isEmpty) R.string.actions_no_runs_text else R.string.actions_no_runs_filtered),
                )
                else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    state.problem?.let { problem ->
                        item { Text(problem.message(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
                    }
                    itemsIndexed(state.runs, key = { _, it -> it.id }) { index, run ->
                        Column(Modifier.grouped(index, state.runs.size)) { RunRow(run, state.active, selected == run.id) { onOpen(run) } }
                    }
                    if (state.loadingMore) {
                        item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoRefreshRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val seconds = ActionsSettingsStore.value.autoRefreshSeconds
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.actions_auto_refresh, seconds), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.actions_auto_refresh_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
fun RunRow(run: WorkflowRun, active: Set<String>, selected: Boolean, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val note = pendingNote(run.id, active)
    val stateLabel = stringResource(run.state.label())
    Row(
        Modifier.fillMaxWidth().background(if (selected) colors.secondaryContainer else Color.Transparent).clickable(onClick = onOpen)
            .semantics { stateDescription = stateLabel }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RunStateIcon(run.state, Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(run.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.actions_run_line, run.name, run.number, eventText(run.event)),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                run.branch?.let { BranchLabel(it, Modifier.weight(1f, fill = false)) }
                Text(
                    listOfNotNull(run.actor, timeText(run.createdAt)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1,
                )
            }
            if (note != null) Text(stringResource(note), style = MaterialTheme.typography.labelMedium, color = runColors().attention)
        }
        if (run.startedAt != null || !run.state.isActive) {
            Text(durationText(run.durationMillis(System.currentTimeMillis())), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
        }
    }
}

@Composable
fun BranchLabel(branch: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), contentColor = MaterialTheme.colorScheme.onPrimaryContainer, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ActionsIcons.Branch, null, Modifier.size(12.dp))
            Text(branch, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 3.dp))
        }
    }
}

/** What is happening with a run because of a change of ours. */
fun pendingNote(runId: Long, active: Set<String>): Int? = when {
    ActionsWrites.key(Change.CANCEL, runId) in active || ActionsWrites.key(Change.FORCE_CANCEL, runId) in active -> R.string.actions_note_cancelling
    ActionsWrites.key(Change.RERUN, runId) in active || ActionsWrites.key(Change.RERUN_FAILED, runId) in active -> R.string.actions_note_rerun
    ActionsWrites.key(Change.APPROVE, runId) in active -> R.string.actions_note_approved
    ActionsWrites.key(Change.DEPLOYMENTS, runId) in active -> R.string.actions_note_reviewed
    ActionsWrites.key(Change.DELETE_LOGS, runId) in active -> R.string.actions_note_logs_deleted
    else -> null
}

@Composable
private fun RunFilters(state: RunsState, model: RunsViewModel) {
    val f = state.filter
    var branchDialog by remember { mutableStateOf(false) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            val name = state.workflows.firstOrNull { it.id == f.workflowId }?.name ?: f.workflowFile
            MenuChip(
                label = name ?: stringResource(R.string.actions_filter_workflow), selected = name != null,
                options = listOf<Pair<String, () -> Unit>>(stringResource(R.string.actions_filter_any) to { model.setFilter(f.copy(workflowId = null, workflowFile = null)) }) +
                    state.workflows.map { w -> w.name to { model.setFilter(f.copy(workflowId = w.id, workflowFile = null)) } },
            )
        }
        item {
            MenuChip(
                label = f.branch ?: stringResource(R.string.actions_filter_branch), selected = f.branch != null,
                options = listOf<Pair<String, () -> Unit>>(stringResource(R.string.actions_filter_any) to { model.setFilter(f.copy(branch = null)) }) +
                    model.knownBranches().map { b -> b to { model.setFilter(f.copy(branch = b)) } } +
                    (stringResource(R.string.actions_filter_branch_other) to { branchDialog = true }),
            )
        }
        item {
            MenuChip(
                label = f.status?.let { stringResource(statusLabel(it)) } ?: stringResource(R.string.actions_filter_status), selected = f.status != null,
                options = listOf<Pair<String, () -> Unit>>(stringResource(R.string.actions_filter_any) to { model.setFilter(f.copy(status = null)) }) +
                    RunFilter.STATUSES.map { s -> stringResource(statusLabel(s)) to { model.setFilter(f.copy(status = s)) } },
            )
        }
        item {
            MenuChip(
                label = f.event?.let(::eventText) ?: stringResource(R.string.actions_filter_event), selected = f.event != null,
                options = listOf<Pair<String, () -> Unit>>(stringResource(R.string.actions_filter_any) to { model.setFilter(f.copy(event = null)) }) +
                    RunFilter.EVENTS.map { e -> eventText(e) to { model.setFilter(f.copy(event = e)) } },
            )
        }
        val me = state.me
        if (me != null) {
            item {
                FilterChip(
                    selected = f.actor == me,
                    onClick = { model.setFilter(f.copy(actor = if (f.actor == me) null else me)) },
                    label = { Text(stringResource(R.string.actions_filter_mine)) },
                )
            }
        }
        if (!f.isEmpty) {
            item { TextButton(onClick = { model.setFilter(RunFilter()) }) { Text(stringResource(R.string.actions_filter_clear)) } }
        }
    }
    if (branchDialog) {
        var text by rememberSaveable { mutableStateOf(f.branch.orEmpty()) }
        AlertDialog(
            onDismissRequest = { branchDialog = false },
            title = { Text(stringResource(R.string.actions_filter_branch)) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.actions_branch_name)) }) },
            confirmButton = {
                TextButton(onClick = {
                    branchDialog = false
                    model.setFilter(f.copy(branch = text.trim().ifEmpty { null }))
                }) { Text(stringResource(R.string.actions_apply)) }
            },
            dismissButton = { TextButton(onClick = { branchDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun MenuChip(label: String, selected: Boolean, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected, onClick = { open = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, action) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { open = false; action() })
            }
        }
    }
}

private fun statusLabel(status: String): Int = when (status) {
    "success" -> R.string.actions_state_success
    "failure" -> R.string.actions_state_failure
    "in_progress" -> R.string.actions_state_in_progress
    "queued" -> R.string.actions_state_queued
    "waiting" -> R.string.actions_state_waiting
    "action_required" -> R.string.actions_state_action_required
    "cancelled" -> R.string.actions_state_cancelled
    "skipped" -> R.string.actions_state_skipped
    else -> R.string.actions_state_completed
}
