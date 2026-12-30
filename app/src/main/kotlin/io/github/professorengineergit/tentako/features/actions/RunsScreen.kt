package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.ui.threadTitle
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.features.issues.copyText
import io.github.professorengineergit.tentako.ui.KeepTop
import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Checkbox
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.repos.ProblemLine
import io.github.professorengineergit.tentako.features.repos.ProblemState
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** wide screens show the selected run next to the list */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunsScreen(repository: String, initialFilter: String?, workflowFile: String?, main: MainViewModel) {
    val model: RunsViewModel = viewModel(key = "actions-runs:$repository:$initialFilter:$workflowFile") {
        RunsViewModel(repository, initialFilter, workflowFile)
    }
    val state by model.state.collectAsStateWithLifecycle()
    io.github.professorengineergit.tentako.ui.KeepFresh(state.fetchedAt, busy = state.loading) { model.load(it, quiet = true) }
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var menu by remember { mutableStateOf(false) }

    WhileActive(state.autoRefresh && state.anyRunning, settings.autoRefreshSeconds) { model.load(refresh = true, quiet = true) }

    ScreenScaffold(
        title = stringResource(R.string.actions_title),
        subtitle = repository,
        main = main,
        actions = {
            IconButton(onClick = { main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.workflows(repository))) }) {
                Icon(ActionsIcons.Workflow, stringResource(R.string.actions_workflows))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.actions_auto_refresh, settings.autoRefreshSeconds)) },
                        trailingIcon = { Checkbox(checked = state.autoRefresh, onCheckedChange = null) },
                        onClick = { menu = false; model.setAutoRefresh(!state.autoRefresh) },
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = {
                        menu = false
                        copyText("${Hosts.web}/$repository/actions", "link")
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = {
                        menu = false
                        main.webLink = "${Hosts.web}/$repository/actions"
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_settings)) }, onClick = {
                        menu = false
                        main.navigate(Route.Screen(ActionsFeature.id, listOf(ActionsLinks.SETTINGS)))
                    })
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().underBars(padding)) {
            val width = maxWidth
            if (width >= 720.dp) {
                Row(Modifier.fillMaxSize()) {
                    RunsList(state, model, Modifier.width(maxOf(320.dp, width * 0.42f)).fillMaxHeight(), selected) { selected = it.id }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val id = selected
                        if (id == null) EmptyState(ActionsIcons.Workflow, stringResource(R.string.actions_pick_run))
                        else RunDetail(repository, id, null, main, Modifier.fillMaxSize()) { selected = null }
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
    KeepTop(list, state.runs)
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
        RefreshBox(isRefreshing = state.loading && state.loadedOnce, onRefresh = { model.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
            when {
                !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                state.runs.isEmpty() && state.problem != null -> ProblemState(state.problem) { model.load(refresh = true) }
                state.runs.isEmpty() -> EmptyState(
                    ActionsIcons.Workflow, stringResource(R.string.actions_no_runs),
                    stringResource(if (state.filter.isEmpty) R.string.actions_no_runs_text else R.string.actions_no_runs_filtered),
                )
                else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = listEnd()) {
                    state.problem?.let { problem ->
                        item { ProblemLine(problem) { model.load(refresh = true) } }
                    }
                    itemsIndexed(state.runs, key = { _, it -> it.id }) { index, run ->
                        Column(Modifier.grouped(index, state.runs.size)) { RunRow(run, state.active, selected == run.id) { onOpen(run) } }
                    }
                    state.moreProblem?.let { problem ->
                        item { ProblemLine(problem) { model.loadMore() } }
                    }
                    if (state.loadingMore) {
                        item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                    }
                }
            }
            if (state.runs.isNotEmpty()) ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
        }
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
            Text(threadTitle(run.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.actions_run_line, run.name, run.number, eventText(run.event)),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // the branch takes a line of its own when it gets tight
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp),
            ) {
                run.branch?.let { BranchLabel(it) }
                Text(
                    listOfNotNull(run.actor, timeText(run.createdAt)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                run.runTime(clock(run.state.isActive))?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(ActionsIcons.Timer, null, Modifier.size(12.dp), tint = colors.onSurfaceVariant)
                        Text(durationText(it), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 3.dp))
                    }
                }
            }
            if (note != null) Text(stringResource(note), style = MaterialTheme.typography.labelMedium, color = runColors().attention)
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

/** what our pending change is doing to this run */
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
                    state.branches.map { b -> b to { model.setFilter(f.copy(branch = b)) } } +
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
            text = { OutlinedTextField(text, { text = it.oneLine() }, singleLine = true, label = { Text(stringResource(R.string.actions_branch_name)) }) },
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
internal fun MenuChip(label: String, selected: Boolean, options: List<Pair<String, () -> Unit>>) {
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
