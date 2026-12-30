@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.professorengineergit.tentako.core.CheckState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.SnowBurst
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.StateField
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import io.github.professorengineergit.tentako.ui.winterHas
import kotlinx.coroutines.delay

@Composable
fun pullModel(repository: String, number: Int): PullModel = viewModel(LocalSharedOwner.current ?: checkNotNull(LocalViewModelStoreOwner.current), key = "pulls:pull:$repository#$number") { PullModel(repository, number) }

/** Card under the description; who reviews folds away. */
@Composable
fun PullHeader(thread: Thread, main: MainViewModel) {
    val model = pullModel(thread.repository, thread.number)
    val state by model.state.collectAsStateWithLifecycle()
    // new thread object from the issue screen means it refreshed, refresh the card too
    LaunchedEffect(thread) {
        val id = System.identityHashCode(thread)
        if (model.seenThread != null && model.seenThread != id) model.load(true)
        model.seenThread = id
    }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    fun open(path: PullsPath) = main.navigate(Route.Screen("pulls", path.parts()))

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).animateContentSize(),
    ) {
        val pull = state.shown
        val failure = state.failure
        when {
            pull == null && failure != null -> FailureRow(failure, Modifier.padding(16.dp)) { model.load(true) }
            pull == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> Column(Modifier.padding(vertical = 8.dp)) {
                HeaderTop(pull, state, model) { confirm = it }
                StatusRow(pull, state)
                if (failure != null) FailureRow(failure, Modifier.padding(start = 16.dp, end = 8.dp)) { model.load(true) }
                else if (state.partial && !state.loading) Box(Modifier.padding(start = 16.dp, end = 8.dp)) { Partial { model.load(true) } }
                FilesRow(pull) { open(PullsPath.Files(thread.repository, thread.number)) }
                LinkRow(TentakoIcons.Commit, pluralStringResource(R.plurals.pulls_commits, pull.commits, pull.commits), onOpen = { open(PullsPath.Commits(thread.repository, thread.number)) })
                ChecksRow(state) { open(PullsPath.Checks(thread.repository, thread.number)) }
                ReviewersRow(pull, state, model) { sheet = SHEET_REVIEWERS }
                PendingChanges(state.pending, model::discard, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { item ->
                    // about an older commit: decide again with what is there now
                    if (!model.retry(item)) when (PullsOutbox.change(item)) {
                        Change.UPDATE_BRANCH -> model.updateBranch()
                        else -> sheet = SHEET_MERGE
                    }
                }
                Actions(pull, state, model, main, onSheet = { sheet = it }, onDelete = { confirm = CONFIRM_DELETE })
            }
        }
    }

    when (sheet) {
        SHEET_MERGE -> MergeSheet(model, state, onDismiss = { sheet = null })
        SHEET_REVIEW -> {
            val files = { sheet = null; open(PullsPath.Files(thread.repository, thread.number)) }
            SubmitReviewSheet(model, state, onDismiss = { sheet = null }, onWeb = { main.webLink = "${thread.webUrl}/files" }, onOpenFiles = files, onShowNew = files)
        }
        SHEET_REVIEWERS -> ReviewersSheet(model, state, onDismiss = { sheet = null })
    }
    val pull = state.shown ?: return
    val delete = confirm == CONFIRM_DELETE
    if (confirm != null) AlertDialog(
        onDismissRequest = { confirm = null },
        title = { Text(if (delete) stringResource(R.string.pulls_delete_branch_title) else stringResource(R.string.pulls_revert_title, pull.number)) },
        text = { Text(if (delete) stringResource(R.string.pulls_delete_branch_text, pull.headLabel) else stringResource(R.string.pulls_revert_text, pull.baseRef)) },
        confirmButton = {
            TextButton(
                colors = if (delete) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
                onClick = { confirm = null; if (delete) model.deleteBranch() else model.revert() },
            ) {
                Text(stringResource(if (delete) R.string.pulls_delete_branch else R.string.pulls_revert))
            }
        },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val SHEET_MERGE = "merge"
private const val SHEET_REVIEW = "review"
private const val SHEET_REVIEWERS = "reviewers"
private const val CONFIRM_DELETE = "delete"
private const val CONFIRM_REVERT = "revert"

@Composable
private fun FailureRow(failure: Failure, modifier: Modifier, onRetry: () -> Unit) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Text(failure.problem.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
}

/** branches, tap to copy. The menu only holds what is rarely needed, the rest has its place on the card */
@Composable
private fun HeaderTop(pull: PullInfo, state: PullState, model: PullModel, onConfirm: (String) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val toDraft = pull.open && !pull.draft && state.canEdit && !state.merging
    val revert = pull.merged && state.canPush
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = if (toDraft || revert) 4.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            BranchChip(pull.baseRef, Modifier.widthIn(max = 140.dp)) { copy(context, pull.baseRef) }
            Text("←", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
            val head = if (pull.fromFork) pull.headLabel else pull.headRef
            BranchChip(head, Modifier.weight(1f, fill = false)) { copy(context, head) }
        }
        if (toDraft || revert) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (toDraft) DropdownMenuItem(
                    text = { Text(stringResource(R.string.pulls_convert_to_draft)) }, enabled = !state.waiting(Change.DRAFT), onClick = { menu = false; model.setDraft(true) },
                )
                if (revert) DropdownMenuItem(
                    text = { Text(stringResource(R.string.pulls_revert)) }, enabled = !state.waiting(Change.CREATE), onClick = { menu = false; onConfirm(CONFIRM_REVERT) },
                )
            }
        }
    }
}

@Composable
private fun BranchChip(name: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CopyChip(name, modifier, stringResource(R.string.pulls_copy_branch), onClick)

@Composable
fun CopyChip(name: String, modifier: Modifier = Modifier, label: String = stringResource(R.string.repos_copy), onClick: () -> Unit) {
    Surface(
        onClick = onClick, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp), modifier = modifier.semantics { onClick(label, null) },
    ) {
        Text(
            name, style = MaterialTheme.typography.labelMedium, fontFamily = CodeFont, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

/** in GitHub's colour for that state. The title bar already names it, this says what it means */
@Composable
private fun StatusRow(pull: PullInfo, state: PullState) {
    // "ready" is for when the checks are known
    val status = if (state.merging) null else PullLogic.status(pull, state.counts).let { if (it == PullLogic.Status.READY && state.loading && state.checks == null) PullLogic.Status.CHECKING else it }
    val colors = LocalStateColors.current
    val waiting = checkColor(CheckState.PENDING)
    val color = when (status) {
        null, PullLogic.Status.MERGED -> mergedColor()
        PullLogic.Status.CLOSED, PullLogic.Status.CONFLICTS, PullLogic.Status.CHECKS_FAILING -> colors.closed
        PullLogic.Status.DRAFT, PullLogic.Status.CHECKING -> colors.neutral
        PullLogic.Status.BEHIND, PullLogic.Status.BLOCKED, PullLogic.Status.CHECKS_PENDING, PullLogic.Status.CHECKS_WAITING -> waiting
        PullLogic.Status.READY -> colors.open
    }
    val title: String
    val text: String?
    when {
        status == null -> { title = stringResource(R.string.pulls_status_merging); text = stringResource(R.string.pulls_status_sending_text) }
        state.closing != null && state.closing.error == null && !pull.merged -> {
            title = stringResource(if (pull.open) R.string.pulls_status_reopening else R.string.pulls_status_closing)
            text = stringResource(R.string.pulls_status_sending_text)
        }
        status == PullLogic.Status.MERGED -> { title = stringResource(R.string.pulls_status_merged_text, pull.baseRef); text = null }
        status == PullLogic.Status.CLOSED -> { title = stringResource(R.string.pulls_status_closed_text); text = null }
        status == PullLogic.Status.DRAFT -> { title = stringResource(R.string.pulls_status_draft_text); text = null }
        else -> {
            val (a, b) = when (status) {
                PullLogic.Status.CONFLICTS -> R.string.pulls_status_conflicts to R.string.pulls_status_conflicts_text
                PullLogic.Status.CHECKS_FAILING -> R.string.pulls_status_failing to R.string.pulls_status_failing_text
                PullLogic.Status.CHECKS_WAITING -> R.string.pulls_status_waiting to R.string.pulls_status_waiting_text
                PullLogic.Status.BEHIND -> R.string.pulls_status_behind to R.string.pulls_status_behind_text
                PullLogic.Status.BLOCKED -> R.string.pulls_status_blocked to R.string.pulls_status_blocked_text
                PullLogic.Status.CHECKS_PENDING -> R.string.pulls_status_pending to R.string.pulls_status_pending_text
                PullLogic.Status.CHECKING -> R.string.pulls_status_checking to R.string.pulls_status_checking_text
                else -> R.string.pulls_status_ready to R.string.pulls_status_ready_text
            }
            title = stringResource(a)
            text = stringResource(b)
        }
    }
    val icon = when (status) {
        null, PullLogic.Status.MERGED -> TentakoIcons.Merged
        PullLogic.Status.CLOSED -> TentakoIcons.PullClosed
        PullLogic.Status.DRAFT -> TentakoIcons.Draft
        PullLogic.Status.READY -> TentakoIcons.Done
        else -> TentakoIcons.PullRequest
    }
    // merged gets GitHub's woven field of merge marks; it plays in once if you watched it happen
    var wasMerging by remember { mutableStateOf(false) }
    // the demo merges at once, without the state in between
    if (status == null || (AppGraph.session.demo && status != PullLogic.Status.MERGED)) wasMerging = true
    var centre by remember { mutableStateOf(Offset.Zero) }
    val justMerged = wasMerging && status == PullLogic.Status.MERGED
    // on the thud of the haptics, when the two lines lock together
    val snow = winterHas(WinterEffect.MERGE)
    LaunchedEffect(justMerged) { if (justMerged && snow) { delay(450); SnowBurst.fire(centre) } }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { centre = it.boundsInWindow().center }.padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).height(IntrinsicSize.Min)) {
        if (status == PullLogic.Status.MERGED) {
            StateField(TentakoIcons.Merged, color, Modifier.matchParentSize(), celebrate = wasMerging, snow = snow)
        } else if (status == PullLogic.Status.CLOSED) {
            StateField(TentakoIcons.PullClosed, color, Modifier.matchParentSize())
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (text != null) Hint(text)
                if (pull.open) {
                    if (pull.autoMerge) Hint(stringResource(R.string.pulls_auto_merge_on_text))
                    state.queue?.takeIf { it.inQueue }?.let { q ->
                        Hint(q.position?.let { stringResource(R.string.pulls_queue_position, it) } ?: stringResource(R.string.pulls_queue_in))
                    }
                    if (pull.stacked) Hint(stringResource(R.string.pulls_stacked) + ". " + stringResource(R.string.pulls_stacked_text))
                }
            }
        }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, text: String, onOpen: () -> Unit, details: @Composable RowScope.() -> Unit = {}) {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp).weight(1f))
        details()
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FilesRow(pull: PullInfo, onOpen: () -> Unit) {
    val colors = LocalStateColors.current
    LinkRow(RepoIcons.File, pluralStringResource(R.plurals.pulls_files_changed, pull.changedFiles, pull.changedFiles), onOpen) {
        Text("+${pull.additions}", color = colors.open, style = MaterialTheme.typography.labelMedium, fontFamily = CodeFont, maxLines = 1)
        Text(" −${pull.deletions}", color = colors.closed, style = MaterialTheme.typography.labelMedium, fontFamily = CodeFont, maxLines = 1)
    }
}

@Composable
private fun ChecksRow(state: PullState, onOpen: () -> Unit) {
    val counts = state.counts ?: return
    if (counts.total == 0) return
    LinkRow(TentakoIcons.Checks, pluralStringResource(R.plurals.pulls_checks_count, counts.total, counts.total), onOpen) {
        CountPills(counts)
    }
}

@Composable
internal fun CountPills(counts: CheckCounts, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    CountPill(CheckState.FAILURE, counts.failing)
    CountPill(CheckState.ACTION_REQUIRED, counts.needsYou)
    CountPill(CheckState.PENDING, counts.pending)
    CountPill(CheckState.SUCCESS, counts.passing)
    // or the numbers don't add up
    CountPill(CheckState.SKIPPED, counts.other)
}

@Composable
private fun CountPill(state: CheckState, count: Int) {
    if (count == 0) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        CheckIcon(state, size = 16.dp)
        Text("$count", style = MaterialTheme.typography.labelLarge, color = checkColor(state), modifier = Modifier.padding(start = 3.dp))
    }
}

@Composable
private fun ReviewersRow(pull: PullInfo, state: PullState, model: PullModel, onRequest: () -> Unit) {
    val reviewers = state.reviewers
    val canAsk = pull.open && !AppGraph.session.guest && (state.canPush || state.repo?.canTriage == true)
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "turn")
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().then(if (reviewers.isEmpty()) Modifier else Modifier.clickable { open = !open })
            .heightIn(min = 48.dp).padding(start = 16.dp, end = if (reviewers.isEmpty()) 8.dp else 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RepoIcons.People, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        val approved = reviewers.count { it.state == ReviewState.APPROVED }
        val changes = reviewers.count { it.state == ReviewState.CHANGES_REQUESTED }
        val waiting = reviewers.count { it.state == ReviewState.PENDING }
        val summary = when {
            reviewers.isEmpty() -> stringResource(R.string.pulls_no_reviewers)
            // a number stays with its word
            else -> listOfNotNull(
                approved.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pulls_approvals, it, it) },
                changes.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pulls_change_requests, it, it) },
                waiting.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pulls_waiting, it, it) },
            ).ifEmpty { listOf(pluralStringResource(R.plurals.pulls_reviewers, reviewers.size, reviewers.size)) }.joinToString(" · ") { it.replace(' ', '\u00a0') }
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp).weight(1f))
        if (reviewers.isNotEmpty()) Icon(
            Icons.Filled.KeyboardArrowDown, stringResource(if (open) R.string.pulls_collapse else R.string.pulls_expand), Modifier.rotate(turn),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        ) else if (canAsk) TextButton(onClick = onRequest) { Text(stringResource(R.string.pulls_request)) }
    }
    AnimatedVisibility(open && reviewers.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 4.dp)) {
            reviewers.forEach { r ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(reviewIcon(r.state), null, Modifier.size(20.dp), tint = reviewColor(r.state))
                    if (!r.isTeam) Box(Modifier.padding(start = 12.dp)) { Avatar(r.name) }
                    Column(Modifier.padding(start = if (r.isTeam) 12.dp else 8.dp).weight(1f)) {
                        Text(if (r.isTeam) "@${r.name}" else r.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Hint(stringResource(reviewText(r.state)))
                    }
                    if (canAsk) {
                        val busy = state.waiting(Change.REVIEWERS)
                        if (!r.isTeam && !r.requested && r.state != ReviewState.APPROVED) {
                            TextButton(onClick = { model.requestReviewers(listOf(r.name), emptyList()) }, enabled = !busy) { Text(stringResource(R.string.pulls_rerequest)) }
                        }
                        if (r.requested) TextButton(onClick = { model.removeReviewer(r.name, r.isTeam) }, enabled = !busy) { Text(stringResource(R.string.pulls_remove)) }
                    }
                }
            }
            if (canAsk) TextButton(onClick = onRequest) { Text(stringResource(R.string.pulls_request_reviewers)) }
        }
    }
}

/** what you can do with it now, nothing that GitHub would refuse */
@Composable
private fun Actions(pull: PullInfo, state: PullState, model: PullModel, main: MainViewModel, onSheet: (String) -> Unit, onDelete: () -> Unit) {
    if (AppGraph.session.guest) return
    val drafted = state.draft?.comments?.size ?: 0
    // a review written before it was closed can still be sent
    val review = pull.open || state.draft != null
    val idle = !state.merging && state.closing == null
    val update = pull.open && pull.mergeableState == "behind" && state.canEdit
    val delete = !pull.open && state.canDeleteBranch
    if (!review && !delete) return
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (review) {
            val sending = state.waiting(Change.REVIEW)
            BadgedBox(badge = { if (drafted > 0) Badge { Text("$drafted") } }) {
                FilledTonalButton(onClick = { onSheet(SHEET_REVIEW) }, enabled = !sending) {
                    Text(stringResource(if (sending) R.string.pending_sending else if (state.draft != null) R.string.pulls_finish_review else R.string.pulls_review))
                }
            }
        }
        if (pull.open && pull.draft && state.canEdit) {
            FilledTonalButton(onClick = { model.setDraft(false) }, enabled = idle && !state.waiting(Change.DRAFT)) { Text(stringResource(R.string.pulls_ready_for_review)) }
        }
        if (update) FilledTonalButton(onClick = model::updateBranch, enabled = idle && !state.waiting(Change.UPDATE_BRANCH)) { Text(stringResource(R.string.pulls_update_branch)) }
        if (pull.open && pull.autoMerge && state.canEdit) {
            OutlinedButton(onClick = { model.autoMerge(null) }, enabled = idle && !state.waiting(Change.AUTO_MERGE)) { Text(stringResource(R.string.pulls_auto_merge_off)) }
        }
        if (pull.open && pull.stacked) OutlinedButton(onClick = { main.webLink = pull.htmlUrl }) { Text(stringResource(R.string.open_in_web)) }
        else if (pull.open && PullLogic.status(pull, state.counts) == PullLogic.Status.CONFLICTS) {
            // GitHub merges nothing before they are solved, and its page can do that
            if (state.canEdit) OutlinedButton(onClick = { main.webLink = pull.htmlUrl + "/conflicts" }) { Text(stringResource(R.string.pulls_solve_conflicts)) }
        } else if (pull.open && !pull.draft && state.canPush && idle) {
            Button(onClick = { onSheet(SHEET_MERGE) }, colors = ButtonDefaults.buttonColors(containerColor = mergedColor(), contentColor = Color.White)) {
                Icon(TentakoIcons.Merged, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pulls_merge))
            }
        }
        if (delete) OutlinedButton(onClick = onDelete) { Text(stringResource(R.string.pulls_delete_branch)) }
    }
}
