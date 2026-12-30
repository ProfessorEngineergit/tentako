package io.github.professorengineergit.tentako.features.actions

import io.github.professorengineergit.tentako.ui.threadTitle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.saveable.Saver
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.features.repos.ProblemLine
import io.github.professorengineergit.tentako.features.repos.ProblemState
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.RefreshBox
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.professorengineergit.tentako.ui.CodeFont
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
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.features.repos.Downloads
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

@Composable
private fun runModel(repository: String, runId: Long, attempt: Int?): RunViewModel =
    viewModel(key = "actions-run:$repository:$runId:$attempt") { RunViewModel(repository, runId, attempt) }

@Composable
fun RunScreen(repository: String, runId: Long, attempt: Int?, main: MainViewModel) {
    val context = LocalContext.current
    val run = runModel(repository, runId, attempt).state.collectAsStateWithLifecycle().value.run?.value
    val webUrl = "${Hosts.web}/$repository/actions/runs/$runId" + (attempt?.let { "/attempts/$it" } ?: "")
    ScreenScaffold(
        title = if (run == null) stringResource(R.string.actions_run_title) else stringResource(R.string.actions_run_number, run.name, run.number),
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
        RunDetail(repository, runId, attempt, main, Modifier.fillMaxSize().underBars(padding), titled = false) { main.back() }
    }
}

private sealed interface Confirm {
    data class Rerun(val failedOnly: Boolean, val jobId: Long? = null) : Confirm
    data class Cancel(val force: Boolean) : Confirm
    data object DeleteLogs : Confirm
    data object DeleteRun : Confirm
    data object Approve : Confirm
    data object Deployments : Confirm

    companion object {
        /** a question stays open when the phone turns */
        val Saver = Saver<Confirm?, String>(
            save = { c ->
                when (c) {
                    null -> null
                    is Rerun -> "rerun:${c.failedOnly}:${c.jobId ?: ""}"
                    is Cancel -> "cancel:${c.force}"
                    DeleteLogs -> "logs"
                    DeleteRun -> "run"
                    Approve -> "approve"
                    Deployments -> "deployments"
                }
            },
            restore = { text ->
                val parts = text.split(':')
                when (parts[0]) {
                    "rerun" -> Rerun(parts[1].toBoolean(), parts[2].toLongOrNull())
                    "cancel" -> Cancel(parts[1].toBoolean())
                    "logs" -> DeleteLogs
                    "run" -> DeleteRun
                    "approve" -> Approve
                    else -> Deployments
                }
            },
        )
    }
}

/** also used next to the list on wide screens, there [titled] says which run it is */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RunDetail(repository: String, runId: Long, attempt: Int?, main: MainViewModel, modifier: Modifier = Modifier, titled: Boolean = true, onDeleted: () -> Unit = {}) {
    val context = LocalContext.current
    val model = runModel(repository, runId, attempt)
    val state by model.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable(stateSaver = Confirm.Saver) { mutableStateOf<Confirm?>(null) }
    var expanded by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var autoExpanded by rememberSaveable { mutableStateOf(false) }
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val run = state.run?.value
    WhileActive(run != null && attempt == null && run.state.isActive, settings.autoRefreshSeconds) { model.load(refresh = true, quiet = true) }
    // failed jobs start expanded, once, like the website
    LaunchedEffect(state.jobs) {
        if (!autoExpanded && state.jobs.isNotEmpty()) {
            expanded = expanded + state.jobs.filter { it.state.isFailure }.map { it.id }
            autoExpanded = true
        }
    }

    RefreshBox(isRefreshing = state.loading && run != null, onRefresh = { model.load(refresh = true) }, modifier = modifier) {
        when {
            run == null && state.problem != null -> ProblemState(state.problem!!, { main.webLink = "${Hosts.web}/$repository/actions/runs/$runId" }) { model.load(refresh = true) }
            run == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = listEnd(32.dp)) {
                item { StaleBanner(state.run?.stale, state.run?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                state.problem?.let { p -> item { ProblemLine(p) { model.load(refresh = true) } } }
                item { Summary(run, attempt, titled, main) { confirm = it } }
                item { FailedChanges(state.failed, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                item { RunActions(run, state, attempt, onRerunNow = { model.rerun(it, debug = false) }) { confirm = it } }
                if (run.state == RunState.ACTION_REQUIRED && ActionsWrites.key(Change.APPROVE, run.id) !in state.active) {
                    item { ApprovalCard(run) { confirm = Confirm.Approve } }
                }
                if (state.deployments.isNotEmpty() && ActionsWrites.key(Change.DEPLOYMENTS, run.id) !in state.active) {
                    item { DeploymentsCard(state) { confirm = Confirm.Deployments } }
                }
                items(state.missing.sorted(), key = { "missing:$it" }) { part -> MissingPart(part) { model.load(refresh = true) } }
                if (attempt == null && run.attempt > 1) item { Attempts(run, main) }
                val notes = state.annotations.values.flatten()
                if (notes.isNotEmpty()) {
                    item { SectionHeader(pluralStringResource(R.plurals.actions_annotations_count, notes.size, notes.size)) }
                    itemsIndexed(notes) { i, note -> Column(Modifier.grouped(i, notes.size)) { AnnotationRow(note, main) } }
                }
                if (state.jobs.isNotEmpty()) item { SectionHeader(pluralStringResource(R.plurals.actions_jobs_count, state.jobs.size, state.jobs.size)) }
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
                        onLog = { step -> main.navigate(Route.Screen(ActionsFeature.id, ActionsLinks.log(repository, job.id, step))) },
                        onRerun = { if (settings.confirmRerun) confirm = Confirm.Rerun(failedOnly = false, jobId = job.id) else model.rerunJob(job, debug = false) },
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
                    itemsIndexed(state.artifacts, key = { _, it -> "artifact:${it.id}" }) { i, artifact ->
                        Column(Modifier.grouped(i, state.artifacts.size)) {
                            ArtifactRow(artifact) {
                                if (Downloads.artifact(context, repository, artifact.id, artifact.name)) Snacks.show(Snack(R.string.repos_snack_downloading, listOf(artifact.name)))
                                else main.webLink = "${Hosts.web}/$repository/actions/runs/${run.id}/artifacts/${artifact.id}"
                            }
                        }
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
            is Confirm.Rerun -> {
                val job = state.jobs.firstOrNull { it.id == current.jobId }
                if (current.jobId == null || job != null) RerunDialog(job?.name ?: name, current.failedOnly, onDismiss = done) { debug ->
                    done()
                    if (job != null) model.rerunJob(job, debug) else model.rerun(current.failedOnly, debug)
                }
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
private fun Summary(run: WorkflowRun, attempt: Int?, titled: Boolean, main: MainViewModel, onConfirm: (Confirm) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f),
            ) {
                Surface(color = run.state.color(), contentColor = Color.White, shape = RoundedCornerShape(50)) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(run.state.icon(), null, Modifier.size(16.dp))
                        Text(stringResource(run.state.label()), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
                    }
                }
                Text(
                    listOfNotNull(
                        if (titled) stringResource(R.string.actions_run_number, run.name, run.number) else null,
                        if (run.attempt > 1 || attempt != null) stringResource(R.string.actions_attempt, attempt ?: run.attempt) else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            // an old attempt is only there to be read
            if (attempt == null) RunMenu(run, Modifier.offset(x = 12.dp), onConfirm) else Spacer(Modifier.height(48.dp))
        }
        Text(threadTitle(run.title), style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            run.branch?.let { BranchLabel(it) }
            Text(
                stringResource(R.string.actions_triggered, eventText(run.event), run.triggeringActor ?: run.actor ?: "?", timeText(run.createdAt)),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            )
        }
        // sha opens the commit, message is just context
        Row(
            Modifier.fillMaxWidth().clickable { main.openLink("${Hosts.web}/${run.repository}/commit/${run.sha}") }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(TentakoIcons.Commit, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(run.sha.take(7), fontFamily = CodeFont, style = MaterialTheme.typography.labelLarge, color = colors.primary, modifier = Modifier.padding(start = 6.dp))
            Text(
                run.commitMessage?.lineSequence()?.firstOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp),
            )
        }
        run.runTime(clock(run.state.isActive))?.let { time -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ActionsIcons.Timer, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text(
                stringResource(R.string.actions_total_duration, durationText(time)),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp),
            )
        } }
        run.pullRequests.forEach { number ->
            Row(
                Modifier.fillMaxWidth().clickable { main.openLink("${Hosts.web}/${run.repository}/pull/$number") }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(TentakoIcons.PullRequest, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Text(stringResource(R.string.actions_pull, "$number"), style = MaterialTheme.typography.labelLarge, color = colors.primary, modifier = Modifier.padding(start = 6.dp))
            }
        }
        if (run.isFromFork) {
            Text(stringResource(R.string.actions_from_fork, run.headRepository.orEmpty()), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun RunActions(run: WorkflowRun, state: RunDetailState, attempt: Int?, onRerunNow: (Boolean) -> Unit, onConfirm: (Confirm) -> Unit) {
    val settings by ActionsSettingsStore.state.collectAsStateWithLifecycle()
    val note = pendingNote(run.id, state.active)
    val deleting = ActionsWrites.key(Change.DELETE_RUN, run.id) in state.active
    var rerunMenu by remember { mutableStateOf(false) }
    val anyFailed = state.jobs.any { it.state.isFailure || it.state == RunState.CANCELLED } || run.state.isFailure
    // plain re-run goes out right away without debug logging; the last menu entry asks first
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
                // one line each, wrapped text squeezed them on narrow phones
                OutlinedButton(onClick = { onConfirm(Confirm.Cancel(force = false)) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Close, null, Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.actions_cancel_run), modifier = Modifier.padding(start = 6.dp),
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                if (!io.github.professorengineergit.tentako.data.AppGraph.session.demo) FollowButton(run, Modifier.weight(1f))
            } else if (attempt == null && run.state != RunState.ACTION_REQUIRED) {
                Box {
                    Button(onClick = { rerunMenu = true }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.actions_rerun), modifier = Modifier.weight(1f, fill = false).padding(start = 6.dp))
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
        }
    }
}

@Composable
private fun RunMenu(run: WorkflowRun, modifier: Modifier, onConfirm: (Confirm) -> Unit) {
    var more by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
            if (run.state.isActive) {
                DropdownMenuItem(text = { Text(stringResource(R.string.actions_force_cancel)) }, onClick = { more = false; onConfirm(Confirm.Cancel(force = true)) })
            } else {
                DropdownMenuItem(text = { Text(stringResource(R.string.actions_delete_logs), color = MaterialTheme.colorScheme.error) }, onClick = { more = false; onConfirm(Confirm.DeleteLogs) })
                DropdownMenuItem(text = { Text(stringResource(R.string.actions_delete_run), color = MaterialTheme.colorScheme.error) }, onClick = { more = false; onConfirm(Confirm.DeleteRun) })
            }
        }
    }
}

@Composable
private fun MissingPart(part: RunPart, onRetry: () -> Unit) {
    val text = when (part) {
        RunPart.ANNOTATIONS -> R.string.actions_part_annotations
        RunPart.ARTIFACTS -> R.string.actions_part_artifacts
        RunPart.DEPLOYMENTS -> R.string.actions_part_deployments
    }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
private fun ApprovalCard(run: WorkflowRun, onApprove: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
    Column(Modifier.padding(horizontal = 16.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.actions_earlier_attempts), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    "${note.path}:${note.startLine}", fontFamily = CodeFont, style = MaterialTheme.typography.labelSmall,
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
    onToggle: () -> Unit, onLog: (step: Int?) -> Unit, onRerun: () -> Unit, onWeb: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val now = clock(job.state.isActive)
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RunStateIcon(job.state)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(job.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val details = listOfNotNull(job.runTime(now)?.let { durationText(it) }, job.labels.firstOrNull())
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
                    DropdownMenuItem(text = { Text(stringResource(R.string.actions_view_log)) }, onClick = { menu = false; onLog(null) })
                    if (canRerun && !job.state.isActive) DropdownMenuItem(text = { Text(stringResource(R.string.actions_rerun_job)) }, onClick = { menu = false; onRerun() })
                    if (job.webUrl.isNotEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.open_in_web)) }, onClick = { menu = false; onWeb() })
                }
            }
        }
        if (open) {
            Column(Modifier.padding(start = 28.dp, end = 16.dp, bottom = 8.dp)) {
                job.steps.forEach { step ->
                    // there is a log once the job is done, and only of what ran
                    val logged = !job.state.isActive && step.state != RunState.SKIPPED
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .then(if (logged) Modifier.clickable(onClickLabel = stringResource(R.string.actions_view_log)) { onLog(step.number) } else Modifier)
                            .heightIn(min = 40.dp).padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                TextButton(onClick = { onLog(null) }) { Text(stringResource(R.string.actions_view_log)) }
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
        if (!artifact.expired) Icon(RepoIcons.Download, stringResource(R.string.repos_download), Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}

/** a live notification that follows the run until it ends, so you can leave the app */
@Composable
private fun FollowButton(run: WorkflowRun, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val following by remember(run.id) { io.github.professorengineergit.tentako.background.RunFollower.following(context, run.id) }
        .collectAsStateWithLifecycle(false)
    val start = {
        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
        io.github.professorengineergit.tentako.background.RunFollower.follow(context, run.repository, run.id)
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { start() }
    androidx.compose.material3.FilledTonalButton(onClick = {
        if (following) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            io.github.professorengineergit.tentako.background.RunFollower.stop(context, run.id)
        } else if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else start()
    }, modifier = modifier) {
        androidx.compose.animation.AnimatedContent(following, label = "follow") { on ->
            Text(
                stringResource(if (on) R.string.live_run_following else R.string.live_run_follow),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}
