@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.GitHubLinks
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.delay

fun methodText(method: MergeMethod) = when (method) {
    MergeMethod.MERGE -> R.string.pulls_method_merge
    MergeMethod.SQUASH -> R.string.pulls_method_squash
    MergeMethod.REBASE -> R.string.pulls_method_rebase
}

/**
 * Merging: only the methods the repository allows, an editable commit message, and a final
 * confirmation that names exactly what goes where.
 */
@Composable
fun MergeSheet(model: PullModel, state: PullState, onDismiss: () -> Unit) {
    val pull = state.shown ?: return
    val prefs = PullsSettings.value
    val methods = state.repo?.methods?.ifEmpty { null } ?: MergeMethod.entries
    var method by rememberSaveable { mutableStateOf(prefs.mergeMethod?.takeIf { it in methods } ?: methods.first()) }
    var title by rememberSaveable(method) {
        mutableStateOf(if (method == MergeMethod.SQUASH) "${pull.title} (#${pull.number})" else "Merge pull request #${pull.number} from ${pull.headLabel.replace(':', '/')}")
    }
    var message by rememberSaveable { mutableStateOf("") }
    val autoDelete = state.repo?.deleteBranchOnMerge == true
    var deleteBranch by rememberSaveable { mutableStateOf(prefs.deleteBranch && !autoDelete && pull.headRepo != null) }
    var confirm by remember { mutableStateOf(false) }
    val status = PullLogic.status(pull, state.counts)
    val ready = status == PullLogic.Status.READY || status == PullLogic.Status.CHECKING
    val canAuto = state.repo?.allowAutoMerge == true && !pull.autoMerge && !ready

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.pulls_merge_title, pull.number), style = MaterialTheme.typography.titleLarge)
            Hint(stringResource(R.string.pulls_merge_into, pull.headLabel, pull.baseRef))
            if (methods.size > 1) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    methods.forEachIndexed { i, m ->
                        SegmentedButton(selected = method == m, onClick = { method = m }, shape = SegmentedButtonDefaults.itemShape(i, methods.size)) {
                            Text(stringResource(methodText(m)), maxLines = 1)
                        }
                    }
                }
            }
            Hint(stringResource(when (method) {
                MergeMethod.MERGE -> R.string.pulls_method_merge_text
                MergeMethod.SQUASH -> R.string.pulls_method_squash_text
                MergeMethod.REBASE -> R.string.pulls_method_rebase_text
            }))
            AnimatedVisibility(method != MergeMethod.REBASE) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.pulls_commit_title)) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        message, { message = it }, label = { Text(stringResource(R.string.pulls_commit_message)) },
                        placeholder = { Text(stringResource(R.string.pulls_commit_message_default)) }, minLines = 3, maxLines = 8, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            when {
                autoDelete -> Hint(stringResource(R.string.pulls_branch_auto_deleted))
                pull.headRepo != null -> CheckRow(stringResource(R.string.pulls_delete_branch_after, pull.headRef), deleteBranch) { deleteBranch = it }
            }
            if (!ready) Text(stringResource(R.string.pulls_merge_not_ready), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            val queue = state.queue
            if (queue != null) {
                // This branch merges through a queue: GitHub merges once the queue's checks pass.
                Hint(stringResource(R.string.pulls_queue_text))
                Button(
                    onClick = { model.queue(!queue.inQueue); onDismiss() }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = mergedColor(), contentColor = Color.White),
                ) { Text(stringResource(if (queue.inQueue) R.string.pulls_dequeue else R.string.pulls_enqueue)) }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (canAuto) {
                    OutlinedButton(onClick = { model.autoMerge(method, title, message); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.pulls_auto_merge_on), maxLines = 2)
                    }
                }
                Button(
                    onClick = { confirm = true }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = mergedColor(), contentColor = Color.White),
                ) { Text(stringResource(methodText(method))) }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.pulls_merge_confirm_title, pull.number)) },
            text = {
                Text(
                    stringResource(R.string.pulls_merge_confirm_text, stringResource(methodText(method)), pull.headLabel, pull.baseRef, model.repository) +
                        if (deleteBranch) "\n\n" + stringResource(R.string.pulls_merge_confirm_delete, pull.headRef) else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    model.merge(method, title, message, deleteBranch)
                    onDismiss()
                }) { Text(stringResource(R.string.pulls_merge)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(checked = checked, onCheckedChange = null)
    Text(text, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
}

/** Write / Preview switch used by every composer of this feature. */
@Composable
fun WritePreview(preview: Boolean, onChange: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(selected = !preview, onClick = { onChange(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.write)) }
        SegmentedButton(selected = preview, onClick = { onChange(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.preview)) }
    }
}

@Composable
fun MarkdownPreview(text: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(vertical = 8.dp)) {
        if (text.isBlank()) Hint(stringResource(R.string.nothing_to_preview)) else MarkdownText(text)
    }
}

/** Finishing a review: a summary, and Comment, Approve or Request changes. */
@Composable
fun SubmitReviewSheet(model: PullModel, state: PullState, onDismiss: () -> Unit, onOpenFiles: () -> Unit) {
    val pull = state.shown ?: return
    val draft = state.draft
    var summary by rememberSaveable { mutableStateOf(draft?.summary.orEmpty()) }
    var event by rememberSaveable { mutableStateOf(ReviewEvent.COMMENT) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val comments = draft?.comments?.size ?: 0
    LaunchedEffect(summary) {
        delay(300)
        if (summary != (PullsStore.review(model.repository, model.number)?.summary ?: "")) {
            PullsStore.editReview(model.repository, model.number, pull.headSha) { it.copy(summary = summary) }
        }
    }
    val canSend = when (event) {
        ReviewEvent.APPROVE -> true
        else -> summary.isNotBlank() || comments > 0
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.pulls_finish_review), style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hint(
                    if (comments == 0) stringResource(R.string.pulls_review_no_comments)
                    else pluralStringResource(R.plurals.pulls_review_comments, comments, comments),
                    Modifier.weight(1f),
                )
                TextButton(onClick = onOpenFiles) { Text(stringResource(R.string.pulls_open_files)) }
            }
            WritePreview(preview) { preview = it }
            if (preview) MarkdownPreview(summary) else OutlinedTextField(
                summary, { summary = it }, placeholder = { Text(stringResource(R.string.pulls_review_summary)) },
                minLines = 4, maxLines = 10, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            )
            Column {
                ReviewEvent.entries.forEach { e ->
                    val allowed = e == ReviewEvent.COMMENT || !state.isAuthor
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = event == e, enabled = allowed, role = Role.RadioButton) { event = e }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = event == e, onClick = null, enabled = allowed)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(stringResource(eventText(e)), fontWeight = FontWeight.Medium, color = if (allowed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            Hint(stringResource(if (!allowed) R.string.pulls_event_own else eventHint(e)))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (draft != null) TextButton(onClick = { discard = true }) { Text(stringResource(R.string.pulls_discard_review)) }
                Spacer(Modifier.weight(1f))
                Button(onClick = { model.submitReview(event, summary); onDismiss() }, enabled = canSend) {
                    Text(stringResource(R.string.pulls_submit_review))
                }
            }
        }
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.pulls_discard_review_title)) },
            text = { Text(pluralStringResource(R.plurals.pulls_discard_review_text, comments, comments)) },
            confirmButton = {
                TextButton(onClick = {
                    PullsStore.saveReview(null, model.repository, model.number)
                    discard = false
                    onDismiss()
                }) { Text(stringResource(R.string.pulls_discard)) }
            },
            dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun eventText(e: ReviewEvent) = when (e) {
    ReviewEvent.COMMENT -> R.string.pulls_event_comment
    ReviewEvent.APPROVE -> R.string.pulls_event_approve
    ReviewEvent.REQUEST_CHANGES -> R.string.pulls_event_request_changes
}

private fun eventHint(e: ReviewEvent) = when (e) {
    ReviewEvent.COMMENT -> R.string.pulls_event_comment_text
    ReviewEvent.APPROVE -> R.string.pulls_event_approve_text
    ReviewEvent.REQUEST_CHANGES -> R.string.pulls_event_request_changes_text
}

/** Asking people and teams for a review. The list needs push access; a login can always be typed. */
@Composable
fun ReviewersSheet(model: PullModel, state: PullState, onDismiss: () -> Unit) {
    val pull = state.shown ?: return
    val people by produceState<List<String>?>(null) { value = PullsData.collaborators(model.repository) ?: emptyList() }
    val teams by produceState(emptyList<String>()) { value = PullsData.teams(model.repository) }
    var query by rememberSaveable { mutableStateOf("") }
    var users by remember { mutableStateOf(setOf<String>()) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val taken = pull.requestedReviewers.toSet() + pull.author
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pulls_request_reviewers), style = MaterialTheme.typography.titleLarge)
            SearchField(query, { query = it.trim().removePrefix("@") }, stringResource(R.string.pulls_search_people))
            val list = people
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            } else {
                val q = query.lowercase()
                val matches = list.filter { it !in taken && q in it.lowercase() }
                val teamMatches = teams.filter { it !in pull.requestedTeams && q in it.lowercase() }
                val typed = query.takeIf { GitHubLinks.isLogin(it) && it !in list && it !in taken }
                if (list.isEmpty()) Hint(stringResource(R.string.pulls_people_unavailable))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    if (typed != null) item { CheckRow(stringResource(R.string.pulls_ask_login, typed), typed in users) { users = if (it) users + typed else users - typed } }
                    items(teamMatches, key = { "t:$it" }) { t -> CheckRow("@$t", t in picked) { picked = if (it) picked + t else picked - t } }
                    items(matches, key = { "u:$it" }) { u -> CheckRow(u, u in users) { users = if (it) users + u else users - u } }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Button(onClick = { model.requestReviewers(users, picked); onDismiss() }, enabled = users.isNotEmpty() || picked.isNotEmpty()) {
                    Icon(TentakoIcons.Discussion, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pulls_request))
                }
            }
        }
    }
}
