package io.github.professorengineergit.tentako.features.actions

import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.core.SavedFirst
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.repos.ProblemState
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Workflow
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WorkflowsState(
    val loaded: Loaded<List<Workflow>>? = null,
    val loading: Boolean = false,
    val problem: Problem? = null,
    val active: Set<String> = emptySet(),
    val failed: List<Outbox.Pending> = emptyList(),
) {
    /** counts pending changes */
    fun isActive(w: Workflow): Boolean = when {
        ActionsWrites.key(Change.ENABLE, w.id) in active -> true
        ActionsWrites.key(Change.DISABLE, w.id) in active -> false
        else -> w.active
    }
}

class WorkflowsViewModel(val repository: String) : ViewModel() {
    private data class Local(val loaded: Loaded<List<Workflow>>? = null, val loading: Boolean = false, val problem: Problem? = null)
    private val local = MutableStateFlow(Local())

    val state: StateFlow<WorkflowsState> = combine(local, ActionsWrites.active(repository), ActionsWrites.failed(repository)) { l, active, failed ->
        WorkflowsState(l.loaded, l.loading, l.problem, active, failed.filter { it.tag?.contains(":enable:") == true || it.tag?.contains(":disable:") == true || it.tag?.contains(":dispatch:") == true })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, WorkflowsState())

    init {
        load(false)
        viewModelScope.launch {
            var before = emptySet<String>()
            ActionsWrites.waitingIds(repository).collect { now ->
                if ((before - now).isNotEmpty()) load(true)
                before = now
            }
        }
    }

    fun load(refresh: Boolean) {
        local.update { it.copy(loading = true, problem = null) }
        viewModelScope.launch {
            try {
                SavedFirst.run(refresh, load = { ActionsData.workflows(repository, it) }) { loaded -> local.update { it.copy(loaded = loaded, loading = false) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(loading = false, problem = e.problem(AppGraph.context)) }
            }
        }
    }

    fun setEnabled(workflow: Workflow, enable: Boolean) = ActionsWrites.send(
        repository, if (enable) Change.ENABLE else Change.DISABLE, workflow.id, "PUT",
        "/repos/$repository/actions/workflows/${workflow.id}/${if (enable) "enable" else "disable"}",
        snack = if (enable) R.string.actions_snack_enabled else R.string.actions_snack_disabled, snackArgs = listOf(workflow.name),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WorkflowsScreen(repository: String, main: MainViewModel) {
    val model: WorkflowsViewModel = viewModel(key = "actions-workflows:$repository") { WorkflowsViewModel(repository) }
    val state by model.state.collectAsStateWithLifecycle()
    var disabling by remember { mutableStateOf<Workflow?>(null) }
    val workflows = state.loaded?.value

    ScreenScaffold(
        title = stringResource(R.string.actions_workflows), subtitle = repository, main = main,
        actions = {
            IconButton(onClick = { main.webLink = "${Hosts.web}/$repository/actions" }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            StaleBanner(state.loaded?.stale, state.loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            FailedChanges(state.failed, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            RefreshBox(isRefreshing = state.loading && workflows != null, onRefresh = { model.load(true) }, modifier = Modifier.fillMaxSize()) {
                when {
                    workflows == null && state.problem != null -> ProblemState(state.problem!!, { main.webLink = "${Hosts.web}/$repository/actions" }) { model.load(true) }
                    workflows == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                    workflows.isEmpty() -> EmptyState(ActionsIcons.Workflow, stringResource(R.string.actions_no_workflows), stringResource(R.string.actions_no_workflows_text))
                    else -> {
                        val list = rememberLazyListState()
                        Box(Modifier.fillMaxSize()) {
                            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = listEnd()) {
                                itemsIndexed(workflows, key = { _, it -> it.id }) { index, w ->
                                    Column(Modifier.grouped(index, workflows.size)) { WorkflowRow(
                                        workflow = w, active = state.isActive(w),
                                        onOpen = { main.navigate(Route.Screen(ActionsFeature.id, listOf(repository, "workflow", w.fileName))) },
                                        onRun = { main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.dispatch(repository, w.id))) },
                                        onToggle = { if (state.isActive(w)) disabling = w else model.setEnabled(w, true) },
                                        onWeb = { main.webLink = w.webUrl },
                                    ) }
                                }
                            }
                            ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
                        }
                    }
                }
            }
        }
    }
    disabling?.let { w ->
        ConfirmDialog(
            title = stringResource(R.string.actions_confirm_disable),
            text = stringResource(R.string.actions_confirm_disable_text, w.name),
            action = stringResource(R.string.actions_disable_workflow),
            onDismiss = { disabling = null },
        ) { disabling = null; model.setEnabled(w, false) }
    }
}

@Composable
private fun WorkflowRow(workflow: Workflow, active: Boolean, onOpen: () -> Unit, onRun: () -> Unit, onToggle: () -> Unit, onWeb: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(ActionsIcons.Workflow, null, Modifier.size(20.dp), tint = if (active) colors.onSurface else colors.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(workflow.name, style = MaterialTheme.typography.bodyLarge, color = if (active) colors.onSurface else colors.onSurfaceVariant)
            Text(workflow.path, fontFamily = CodeFont, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!active) {
                Text(
                    stringResource(if (workflow.state == "disabled_inactivity" && !active) R.string.actions_disabled_inactivity else R.string.actions_disabled),
                    style = MaterialTheme.typography.labelMedium, color = runColors().attention,
                )
            }
        }
        if (active) IconButton(onClick = onRun) { Icon(ActionsIcons.Play, stringResource(R.string.actions_run_workflow)) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.actions_show_runs)) }, onClick = { menu = false; onOpen() })
                if (active) DropdownMenuItem(text = { Text(stringResource(R.string.actions_run_workflow)) }, onClick = { menu = false; onRun() })
                DropdownMenuItem(
                    text = { Text(stringResource(if (active) R.string.actions_disable_workflow else R.string.actions_enable_workflow)) },
                    onClick = { menu = false; onToggle() },
                )
                DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; onWeb() })
            }
        }
    }
}
