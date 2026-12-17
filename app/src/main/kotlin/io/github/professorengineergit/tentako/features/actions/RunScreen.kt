package io.github.professorengineergit.tentako.features.actions

import android.content.Intent
import android.text.format.Formatter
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Annotation
import io.github.professorengineergit.tentako.core.AnnotationLevel
import io.github.professorengineergit.tentako.core.Artifact
import io.github.professorengineergit.tentako.core.Job
import io.github.professorengineergit.tentako.core.RunState
import io.github.professorengineergit.tentako.core.WorkflowRun
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

/** A run on its own screen. */
@Composable
fun RunScreen(repository: String, runId: Long, attempt: Int?, main: MainViewModel) {
    val context = LocalContext.current
    val webUrl = "https://github.com/$repository/actions/runs/$runId" + (attempt?.let { "/attempts/$it" } ?: "")
    ScreenScaffold(
        title = stringResource(R.string.actions_run_title),
        subtitle = repository,
        main = main,
        actions = {
            IconButton(onClick = { main.webLink = webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, webUrl)
                context.startActivity(Intent.createChooser(send, null))
            }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
        },
    ) { padding ->
        RunDetail(repository, runId, attempt, main, Modifier.fillMaxSize().padding(padding)) { main.back() }
    }
}

private sealed interface Confirm {
    data class Rerun(val failedOnly: Boolean, val job: Job? = null) : Confirm
    data class Cancel(val force: Boolean) : Confirm
    data object DeleteLogs : Confirm
    data object DeleteRun : Confirm
    data object Approve : Confirm
    data object Deployments : Confirm
}

/** The run's content, used on its own screen and next to the list on wide screens. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunDetail(repository: String, runId: Long, attempt: Int?, main: MainViewModel, modifier: Modifier = Modifier, onDeleted: () -> Unit = {}) {
    val model: RunViewModel = viewModel(key = "actions-run:$repository:$runId:$attempt") { RunViewModel(repository, runId, attempt) }
    val state by model.state.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var expanded by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var autoExpanded by rememberSaveable { mutableStateOf(false) }
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val run = state.run?.value
    // Failed jobs start opened, once, like on the website.
    LaunchedEffect(state.jobs) {
        if (!autoExpanded && state.jobs.isNotEmpty()) {
            expanded = expanded + state.jobs.filter { it.state.isFailure }.map { it.id }
            autoExpanded = true
        }
    }

    PullToRefreshBox(isRefreshing = state.loading && run != null, onRefresh = { model.load(refresh = true) }, modifier = modifier) {
        when {
            run == null && state.problem != null -> EmptyState(
                TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry),
            ) { model.load(refresh = true) }
            run == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
                item { StaleBanner(state.run?.stale, state.run?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                state.problem?.let { p -> item { Text(p.message(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) } }
                item { Summary(run, attempt, main) }
                item { FailedChanges(state.failed, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                item { RunActions(run, state, attempt, onRerunNow = { model.rerun(it, debug = false) }) { confirm = it } }
                if (run.state == RunState.ACTION_REQUIRED && ActionsWrites.key(Change.APPROVE, run.id) !in state.active) {
                    item { ApprovalCard(run) { confirm = Confirm.Approve } }
                }
                if (state.deployments.isNotEmpty() && ActionsWrites.key(Change.DEPLOYMENTS, run.id) !in state.active) {
                    item { DeploymentsCard(state) { confirm = Confirm.Deployments } }
                }
                if (attempt == null && run.attempt > 1) item { Attempts(run, main) }
                val notes = state.annotations.values.flatten()
                if (notes.isNotEmpty()) {
                    item { SectionHeader(pluralStringResource(R.plurals.actions_annotations_count, notes.size, notes.size)) }
                    items(notes) { AnnotationRow(it, main) }
                }
                item { SectionHeader(pluralStringResource(R.plurals.actions_jobs_count, state.jobs.size, state.jobs.size)) }
                if (state.jobs.isEmpty() && !state.loading) {
                    item {
                        Text(
                            stringResource(if (run.state == RunState.ACTION_REQUIRED) R.string.actions_no_jobs_approval else R.string.actions_no_jobs),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
                itemsIndexed(state.jobs, key = { _, it -> "job:${it.id}" }) { index, job ->
                    Column(Modifier.grouped(index, state.jobs.size)) { JobRow(
                        job = job,
                        open = job.id in expanded,
                        rerunPending = ActionsWrites.key(Change.RERUN_JOB, job.id) in state.active,
                        canRerun = !run.state.isActive && attempt == null,
                        onToggle = { expanded = if (job.id in expanded) expanded - job.id else expanded + job.id },
                        onLog = { main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.log(repository, job.id))) },
                        onRerun = { if (settings.confirmRerun) confirm = Confirm.Rerun(failedOnly = false, job = job) else model.rerunJob(job, debug = false) },
                        onWeb = { main.webLink = job.webUrl },
                    ) }
                }
                if (state.artifacts.isNotEmpty()) {
                    item { SectionHeader(pluralStringResource(R.plurals.actions_artifacts_count, state.artifacts.size, state.artifacts.size)) }
                    item {
                        Text(
                            stringResource(R.string.actions_artifacts_note), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                    items(state.artifacts, key = { "artifact:${it.id}" }) { artifact ->
                        ArtifactRow(artifact) { main.webLink = "https://github.com/$repository/actions/runs/${run.id}/artifacts/${artifact.id}" }
                    }
                }
            }
        }
    }

    val current = confirm
    if (run != null && current != null) {
        val done = { confirm = null }
        val name = "${run.name} #${run.number}"
        when (current) {
            is Confirm.Rerun -> RerunDialog(current.job?.name ?: name, current.failedOnly, onDismiss = done) { debug ->
                done()
                if (current.job != null) model.rerunJob(current.job, debug) else model.rerun(current.failedOnly, debug)
            }
            is Confirm.Cancel -> ConfirmDialog(
                title = stringResource(if (current.force) R.string.actions_confirm_force_cancel else R.string.actions_confirm_cancel),
                text = stringResource(if (current.force) R.string.actions_confirm_force_cancel_text else R.string.actions_confirm_cancel_text, name),
                action = stringResource(if (current.force) R.string.actions_force_cancel else R.string.actions_cancel_run),
                onDismiss = done,
            ) { done(); model.cancel(current.force) }
            Confirm.Approve -> ConfirmDialog(
                title = stringResource(R.string.actions_confirm_approve),
                text = stringResource(R.string.actions_confirm_approve_text, run.actor ?: "?", run.headRepository ?: run.repository),
                action = stringResource(R.string.actions_approve_run),
                onDismiss = done,
            ) { done(); model.approve() }
            Confirm.DeleteLogs -> ConfirmDialog(
                title = stringResource(R.string.actions_confirm_delete_logs),
                text = stringResource(R.string.actions_confirm_delete_logs_text, name),
                action = stringResource(R.string.actions_delete),
                strong = true,
                onDismiss = done,
            ) { done(); model.deleteLogs() }
            Confirm.DeleteRun -> ConfirmDialog(
                title = stringResource(R.string.actions_confirm_delete_run),
                text = stringResource(R.string.actions_confirm_delete_run_text, name),
                action = stringResource(R.string.actions_delete),
                strong = true,
                onDismiss = done,
            ) { done(); model.deleteRun(); onDeleted() }
            Confirm.Deployments -> DeploymentsDialog(state.deployments, onDismiss = done) { ids, approve, comment ->
                done()
                model.reviewDeployments(ids, approve, comment)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Summary(run: WorkflowRun, attempt: Int?, main: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = run.state.color(), contentColor = Color.White, shape = RoundedCornerShape(50)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(run.state.icon(), null, Modifier.size(16.dp))
                    Text(stringResource(run.state.label()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.actions_run_number, run.name, run.number) +
                    if (run.attempt > 1 || attempt != null) " · " + stringResource(R.string.actions_attempt, attempt ?: run.attempt) else "",
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(run.title, style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            run.branch?.let { BranchLabel(it) }
            Text(
                stringResource(R.string.actions_triggered, eventText(run.event), run.triggeringActor ?: run.actor ?: "?", timeText(run.createdAt)),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            )
        }
        // The commit: its sha opens the commit, the message gives context.
        Row(
            Modifier.fillMaxWidth().clickable { main.openLink("https://github.com/${run.repository}/commit/${run.sha}") }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(TentakoIcons.Commit, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(run.sha.take(7), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge, color = colors.primary, modifier = Modifier.padding(start = 6.dp))
            Text(
                run.commitMessage?.lineSequence()?.firstOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ActionsIcons.Timer, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(
                stringResource(R.string.actions_total_duration, durationText(run.durationMillis(System.currentTimeMillis()))),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp),
            )
        }
        if (run.pullRequests.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                run.pullRequests.forEach { number ->
                    TextButton(onClick = { main.openLink("https://github.com/${run.repository}/pull/$number") }) {
                        Icon(TentakoIcons.PullRequest, null, Modifier.size(16.dp))
                        Text("#$number", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
        if (run.isFromFork) {
            Text(stringResource(R.string.actions_from_fork, run.headRepository.orEmpty()), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** Re-run and cancel as buttons, the rest in a menu. */
@Composable
private fun RunActions(run: WorkflowRun, state: RunDetailState, attempt: Int?, onRerunNow: (Boolean) -> Unit, onConfirm: (Confirm) -> Unit) {
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val note = pendingNote(run.id, state.active)
    val deleting = ActionsWrites.key(Change.DELETE_RUN, run.id) in state.active
    var rerunMenu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val anyFailed = state.jobs.any { it.state.isFailure || it.state == RunState.CANCELLED } || run.state.isFailure
    // Without confirmation a re-run is sent right away, without debug logging; the last menu entry asks.
    fun rerun(failedOnly: Boolean) {
        rerunMenu = false
        if (settings.confirmRerun) onConfirm(Confirm.Rerun(failedOnly)) else onRerunNow(failedOnly)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        if (note != null || deleting) {
            Text(stringResource(if (deleting) R.string.actions_note_deleting else note!!), style = MaterialTheme.typography.labelLarge, color = runColors().attention)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (run.state.isActive) {
                OutlinedButton(onClick = { onConfirm(Confirm.Cancel(force = false)) }) {
                    Icon(Icons.Filled.Close, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.actions_cancel_run), modifier = Modifier.padding(start = 6.dp))
                }
            } else if (attempt == null && run.state != RunState.ACTION_REQUIRED) {
                Box {
                    Button(onClick = { rerunMenu = true }) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.actions_rerun), modifier = Modifier.padding(start = 6.dp))
                        Icon(Icons.Filled.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded = rerunMenu, onDismissRequest = { rerunMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_rerun_all)) }, onClick = { rerun(false) })
                        if (anyFailed) DropdownMenuItem(text = { Text(stringResource(R.string.actions_rerun_failed)) }, onClick = { rerun(true) })
                        if (!settings.confirmRerun) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.actions_rerun_debug)) }, onClick = {
                                rerunMenu = false
                                onConfirm(Confirm.Rerun(failedOnly = false))
                            })
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    if (run.state.isActive) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_force_cancel)) }, onClick = { more = false; onConfirm(Confirm.Cancel(force = true)) })
                    } else {
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_delete_logs)) }, onClick = { more = false; onConfirm(Confirm.DeleteLogs) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.actions_delete_run)) }, onClick = { more = false; onConfirm(Confirm.DeleteRun) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalCard(run: WorkflowRun, onApprove: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ActionsIcons.ActionRequired, null)
                Text(stringResource(R.string.actions_approval_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
            Text(stringResource(R.string.actions_approval_text, run.actor ?: "?"), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onApprove) { Text(stringResource(R.string.actions_approve_run)) }
        }
    }
}

@Composable
private fun DeploymentsCard(state: RunDetailState, onReview: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ActionsIcons.Deploy, null)
                Text(stringResource(R.string.actions_deployments_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
            state.deployments.forEach { d ->
                Text(
                    d.environment.name + if (d.reviewers.isNotEmpty()) " · " + stringResource(R.string.actions_reviewers, d.reviewers.joinToString(", ")) else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (state.deployments.any { it.canApprove }) Button(onClick = onReview) { Text(stringResource(R.string.actions_review_deployments)) }
            else Text(stringResource(R.string.actions_deployments_cannot), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Attempts(run: WorkflowRun, main: MainViewModel) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(stringResource(R.string.actions_earlier_attempts), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1 until run.attempt).forEach { n ->
                TextButton(onClick = { main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.run(run.repository, run.id, n))) }) {
                    Text(stringResource(R.string.actions_attempt, n))
                }
            }
        }
    }
}

@Composable
private fun AnnotationRow(note: Annotation, main: MainViewModel) {
    val colors = runColors()
    val (icon, tint) = when (note.level) {
        AnnotationLevel.FAILURE -> ActionsIcons.Failure to colors.failure
        AnnotationLevel.WARNING -> ActionsIcons.ActionRequired to colors.attention
        AnnotationLevel.NOTICE -> ActionsIcons.Annotation to colors.neutral
    }
    val target = note.blobUrl?.takeIf { note.startLine > 0 }?.let { "$it#L${note.startLine}" + if (note.endLine > note.startLine) "-L${note.endLine}" else "" }
    Row(
        Modifier.fillMaxWidth().then(if (target != null) Modifier.clickable { main.openLink(target) } else Modifier).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Icon(icon, stringResource(levelLabel(note.level)), Modifier.size(20.dp), tint = tint)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            note.title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
            Text(note.message, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis)
            if (note.startLine > 0) {
                Text(
                    "${note.path}:${note.startLine}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall,
                    color = if (target != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun levelLabel(level: AnnotationLevel) = when (level) {
    AnnotationLevel.FAILURE -> R.string.actions_level_error
    AnnotationLevel.WARNING -> R.string.actions_level_warning
    AnnotationLevel.NOTICE -> R.string.actions_level_notice
}

@Composable
private fun JobRow(
    job: Job, open: Boolean, rerunPending: Boolean, canRerun: Boolean,
    onToggle: () -> Unit, onLog: () -> Unit, onRerun: () -> Unit, onWeb: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val now = System.currentTimeMillis()
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RunStateIcon(job.state)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(job.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val details = listOfNotNull(job.durationMillis(now)?.let { durationText(it) }, job.labels.firstOrNull())
                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                if (rerunPending) Text(stringResource(R.string.actions_note_rerun), style = MaterialTheme.typography.labelMedium, color = runColors().attention)
            }
            Icon(
                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                stringResource(if (open) R.string.actions_collapse else R.string.actions_expand), tint = colors.onSurfaceVariant,
            )
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_view_log)) }, onClick = { menu = false; onLog() })
                    if (canRerun && !job.state.isActive) DropdownMenuItem(text = { Text(stringResource(R.string.actions_rerun_job)) }, onClick = { menu = false; onRerun() })
                    if (job.webUrl.isNotEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; onWeb() })
                }
            }
        }
        if (open) {
            Column(Modifier.padding(start = 28.dp, end = 16.dp, bottom = 8.dp)) {
                job.steps.forEach { step ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RunStateIcon(step.state, size = 16.dp)
                        Text(
                            step.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 10.dp),
                        )
                        val start = step.startedAt
                        if (start != null && step.state != RunState.SKIPPED) {
                            Text(durationText(((step.completedAt ?: now) - start).coerceAtLeast(0)), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
                TextButton(onClick = onLog) { Text(stringResource(R.string.actions_view_log)) }
            }
        }
    }
}

@Composable
private fun ArtifactRow(artifact: Artifact, onOpen: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().then(if (!artifact.expired) Modifier.clickable(onClick = onOpen) else Modifier).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(ActionsIcons.Artifact, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(artifact.name, style = MaterialTheme.typography.bodyLarge, color = if (artifact.expired) colors.onSurfaceVariant else colors.onSurface)
            val expiresAt = artifact.expiresAt
            val expiry = when {
                artifact.expired -> stringResource(R.string.actions_artifact_expired)
                expiresAt != null -> stringResource(R.string.actions_artifact_expires, timeText(expiresAt))
                else -> null
            }
            Text(
                listOfNotNull(Formatter.formatShortFileSize(context, artifact.sizeBytes), expiry).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
            )
        }
        if (!artifact.expired) Icon(TentakoIcons.OpenInNew, stringResource(R.string.actions_download_on_web), Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}
