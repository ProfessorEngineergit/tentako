@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.draw.rotate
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
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.TentakoIcons

@Composable
fun pullModel(repository: String, number: Int): PullModel = viewModel(key = "pulls:pull:$repository#$number") { PullModel(repository, number) }

/**
 * The pull request card under the description: branches, whether it can be merged, checks,
 * reviewers, and the main actions. Secondary details fold away.
 */
@Composable
fun PullHeader(thread: Thread, main: MainViewModel) {
    val model = pullModel(thread.repository, thread.number)
    val state by model.state.collectAsStateWithLifecycle()
    // The issue screen made a new thread object: it was refreshed, so refresh this card too.
    LaunchedEffect(thread) {
        val id = System.identityHashCode(thread)
        if (model.seenThread != null && model.seenThread != id) model.load(true)
        model.seenThread = id
    }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).animateContentSize(),
    ) {
        val pull = state.shown
        when {
            pull == null && state.failure != null -> Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(state.failure!!.problem.message(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { model.load(true) }) { Text(stringResource(R.string.retry)) }
            }
            pull == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> Column(Modifier.padding(vertical = 8.dp)) {
                HeaderTop(pull, state, model, main, onSheet = { sheet = it }, onConfirm = { confirm = it })
                Branches(pull)
                StatusRow(pull, state)
                ChecksRow(state) { main.navigate(Route.Screen("pulls", PullsPath.Checks(thread.repository, thread.number).parts())) }
                ReviewersRow(state, model) { sheet = SHEET_REVIEWERS }
                PendingChanges(state.pending, model::discard, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                Actions(pull, state, thread, main, model, onSheet = { sheet = it })
            }
        }
    }

    when (sheet) {
        SHEET_MERGE -> MergeSheet(model, state, onDismiss = { sheet = null })
        SHEET_REVIEW -> SubmitReviewSheet(model, state, onDismiss = { sheet = null }, onOpenFiles = {
            sheet = null
            main.navigate(Route.Screen("pulls", PullsPath.Files(thread.repository, thread.number).parts()))
        })
        SHEET_REVIEWERS -> ReviewersSheet(model, state, onDismiss = { sheet = null })
    }
    confirm?.let { what ->
        val pull = state.shown
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.pulls_delete_branch_title)) },
            text = { Text(stringResource(R.string.pulls_delete_branch_text, pull?.headLabel ?: what)) },
            confirmButton = {
                TextButton(onClick = { model.deleteBranch(); confirm = null }) { Text(stringResource(R.string.pulls_delete_branch)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private const val SHEET_MERGE = "merge"
private const val SHEET_REVIEW = "review"
private const val SHEET_REVIEWERS = "reviewers"

/** Size of the change, a refresh and the overflow with the less common actions. */
@Composable
private fun HeaderTop(pull: PullInfo, state: PullState, model: PullModel, main: MainViewModel, onSheet: (String) -> Unit, onConfirm: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var revertAsk by remember { mutableStateOf(false) }
    val colors = LocalStateColors.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.pulls_title_card), style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
        )
        Text("+${pull.additions}", color = colors.open, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
        Text(" −${pull.deletions}", color = colors.closed, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
        if (state.loading) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(24.dp)) }
        } else {
            IconButton(onClick = { model.load(true) }) { Icon(Icons.Filled.Refresh, stringResource(R.string.pulls_refresh)) }
        }
        if (revertAsk) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { revertAsk = false },
                title = { Text(stringResource(R.string.pulls_revert_title, pull.number)) },
                text = { Text(stringResource(R.string.pulls_revert_text, pull.baseRef)) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { revertAsk = false; model.revert() }) { Text(stringResource(R.string.pulls_revert)) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { revertAsk = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val canPush = state.repo?.canPush == true || state.isAuthor
                if (pull.open && canPush) {
                    if (pull.draft) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.pulls_ready_for_review)) }, onClick = { menu = false; model.setDraft(false) })
                    } else {
                        DropdownMenuItem(text = { Text(stringResource(R.string.pulls_convert_to_draft)) }, onClick = { menu = false; model.setDraft(true) })
                    }
                    if (pull.mergeableState == "behind") {
                        DropdownMenuItem(text = { Text(stringResource(R.string.pulls_update_branch)) }, onClick = { menu = false; model.updateBranch() })
                    }
                    if (pull.autoMerge) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.pulls_auto_merge_off)) }, onClick = { menu = false; model.autoMerge(null) })
                    }
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.pulls_request_reviewers)) }, onClick = { menu = false; onSheet(SHEET_REVIEWERS) })
                if (pull.merged && state.repo?.canPush == true) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.pulls_revert)) }, onClick = { menu = false; revertAsk = true })
                }
                if (pull.merged && pull.headRepo != null && state.repo?.canPush == true && state.repo.deleteBranchOnMerge.not()) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.pulls_delete_branch)) }, onClick = { menu = false; onConfirm(pull.headLabel) })
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.pulls_checks)) },
                    onClick = { menu = false; main.navigate(Route.Screen("pulls", PullsPath.Checks(model.repository, model.number).parts())) },
                )
            }
        }
    }
}

/** base ← head, each copied with a tap. */
@Composable
private fun Branches(pull: PullInfo) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BranchChip(pull.baseRef, Modifier.weight(1f, fill = false)) { copy(context, pull.baseRef) }
        Text(" ← ", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val head = if (pull.headRepo != null && pull.headRepo != pull.baseRepo) pull.headLabel else pull.headRef
        BranchChip(head, Modifier.weight(1f, fill = false)) { copy(context, head) }
    }
}

@Composable
fun BranchChip(name: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(8.dp), modifier = modifier,
    ) {
        Text(
            name, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.pulls_copy_branch), onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** One sentence that says whether this can be merged, with the colour GitHub uses for it. */
@Composable
private fun StatusRow(pull: PullInfo, state: PullState) {
    val status = if (state.merging) null else PullLogic.status(pull, state.counts)
    val colors = LocalStateColors.current
    val (color, title, text) = when (status) {
        null -> Triple(mergedColor(), R.string.pulls_status_merging, R.string.pulls_status_merging_text)
        PullLogic.Status.MERGED -> Triple(mergedColor(), R.string.pulls_status_merged, R.string.pulls_status_merged_text)
        PullLogic.Status.CLOSED -> Triple(colors.closed, R.string.pulls_status_closed, R.string.pulls_status_closed_text)
        PullLogic.Status.DRAFT -> Triple(colors.neutral, R.string.pulls_status_draft, R.string.pulls_status_draft_text)
        PullLogic.Status.CONFLICTS -> Triple(colors.closed, R.string.pulls_status_conflicts, R.string.pulls_status_conflicts_text)
        PullLogic.Status.CHECKS_FAILING -> Triple(colors.closed, R.string.pulls_status_failing, R.string.pulls_status_failing_text)
        PullLogic.Status.BEHIND -> Triple(checkColor(CheckState.PENDING), R.string.pulls_status_behind, R.string.pulls_status_behind_text)
        PullLogic.Status.BLOCKED -> Triple(checkColor(CheckState.PENDING), R.string.pulls_status_blocked, R.string.pulls_status_blocked_text)
        PullLogic.Status.CHECKS_PENDING -> Triple(checkColor(CheckState.PENDING), R.string.pulls_status_pending, R.string.pulls_status_pending_text)
        PullLogic.Status.CHECKING -> Triple(colors.neutral, R.string.pulls_status_checking, R.string.pulls_status_checking_text)
        PullLogic.Status.READY -> Triple(colors.open, R.string.pulls_status_ready, R.string.pulls_status_ready_text)
    }
    val icon = when (status) {
        null, PullLogic.Status.MERGED -> TentakoIcons.Merged
        PullLogic.Status.CLOSED -> TentakoIcons.PullClosed
        PullLogic.Status.DRAFT -> TentakoIcons.Draft
        PullLogic.Status.READY -> TentakoIcons.Done
        else -> TentakoIcons.PullRequest
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Hint(stringResource(text))
            if (pull.autoMerge && pull.open) Hint(stringResource(R.string.pulls_auto_merge_on_text))
            state.queue?.takeIf { it.inQueue && pull.open }?.let { q ->
                Hint(q.position?.let { stringResource(R.string.pulls_queue_position, it) } ?: stringResource(R.string.pulls_queue_in))
            }
        }
    }
}

@Composable
private fun ChecksRow(state: PullState, onOpen: () -> Unit) {
    val counts = state.counts ?: return
    if (counts.total == 0) return
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.pulls_checks), onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TentakoIcons.Checks, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            pluralStringResource(R.plurals.pulls_checks_count, counts.total, counts.total), style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 12.dp).weight(1f),
        )
        CountPill(CheckState.SUCCESS, counts.passing)
        CountPill(CheckState.FAILURE, counts.failing)
        CountPill(CheckState.PENDING, counts.pending)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CountPill(state: CheckState, count: Int) {
    if (count == 0) return
    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckIcon(state, Modifier.size(16.dp))
        Text("$count", style = MaterialTheme.typography.labelLarge, color = checkColor(state), modifier = Modifier.padding(start = 2.dp))
    }
}

@Composable
private fun ReviewersRow(state: PullState, model: PullModel, onRequest: () -> Unit) {
    val reviewers = state.reviewers
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "turn")
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TentakoIcons.Discussion, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        val approved = reviewers.count { it.state == ReviewState.APPROVED }
        val changes = reviewers.count { it.state == ReviewState.CHANGES_REQUESTED }
        val waiting = reviewers.count { it.state == ReviewState.PENDING }
        val summary = when {
            reviewers.isEmpty() -> stringResource(R.string.pulls_no_reviewers)
            else -> listOfNotNull(
                approved.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pulls_approvals, it, it) },
                changes.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pulls_change_requests, it, it) },
                waiting.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pulls_waiting, it, it) },
            ).ifEmpty { listOf(pluralStringResource(R.plurals.pulls_reviewers, reviewers.size, reviewers.size)) }.joinToString(" · ")
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp).weight(1f))
        Icon(Icons.Filled.KeyboardArrowDown, stringResource(if (open) R.string.pulls_collapse else R.string.pulls_expand), Modifier.rotate(turn))
    }
    AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 4.dp)) {
            reviewers.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(reviewIcon(r.state), stringResource(reviewText(r.state)), Modifier.size(18.dp), tint = reviewColor(r.state))
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(if (r.isTeam) "@${r.name}" else r.name, style = MaterialTheme.typography.bodyMedium)
                        Hint(stringResource(reviewText(r.state)))
                    }
                    if (!r.isTeam && !r.requested && r.state != ReviewState.APPROVED) {
                        TextButton(onClick = { model.requestReviewers(listOf(r.name), emptyList()) }) { Text(stringResource(R.string.pulls_rerequest)) }
                    }
                    if (r.requested) {
                        TextButton(onClick = { model.removeReviewer(r.name, r.isTeam) }) { Text(stringResource(R.string.pulls_remove)) }
                    }
                }
            }
            TextButton(onClick = onRequest) { Text(stringResource(R.string.pulls_request_reviewers)) }
        }
    }
}

/** The main actions, always visible and within thumb reach. */
@Composable
private fun Actions(pull: PullInfo, state: PullState, thread: Thread, main: MainViewModel, model: PullModel, onSheet: (String) -> Unit) {
    val drafted = state.draft?.comments?.size ?: 0
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = { main.navigate(Route.Screen("pulls", PullsPath.Files(thread.repository, thread.number).parts())) }) {
            Text(pluralStringResource(R.plurals.pulls_files_changed, pull.changedFiles, pull.changedFiles))
        }
        OutlinedButton(onClick = { main.navigate(Route.Screen("pulls", PullsPath.Commits(thread.repository, thread.number).parts())) }) {
            Text(pluralStringResource(R.plurals.pulls_commits, pull.commits, pull.commits))
        }
        if (pull.open) {
            BadgedBox(badge = { if (drafted > 0) Badge { Text("$drafted") } }) {
                FilledTonalButton(onClick = { onSheet(SHEET_REVIEW) }) {
                    Text(stringResource(if (drafted > 0) R.string.pulls_finish_review else R.string.pulls_review))
                }
            }
            if (pull.draft && (state.repo?.canPush == true || state.isAuthor)) {
                FilledTonalButton(onClick = { model.setDraft(false) }) { Text(stringResource(R.string.pulls_ready_for_review)) }
            }
            val canMerge = state.repo?.canPush == true && !pull.draft && !state.merging
            if (canMerge) {
                Button(onClick = { onSheet(SHEET_MERGE) }, colors = ButtonDefaults.buttonColors(containerColor = mergedColor(), contentColor = Color.White)) {
                    Icon(TentakoIcons.Merged, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pulls_merge))
                }
            }
        }
    }
}
