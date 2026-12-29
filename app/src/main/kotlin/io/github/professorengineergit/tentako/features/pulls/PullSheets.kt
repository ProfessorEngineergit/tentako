@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.ui.oneLine
import io.github.professorengineergit.tentako.features.issues.MarkdownField
import io.github.professorengineergit.tentako.ui.rememberConfirm
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Surface
import io.github.professorengineergit.tentako.data.AppGraph
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import io.github.professorengineergit.tentako.ui.HoldButton
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf

fun methodText(method: MergeMethod) = when (method) {
    MergeMethod.MERGE -> R.string.pulls_method_merge
    MergeMethod.SQUASH -> R.string.pulls_method_squash
    MergeMethod.REBASE -> R.string.pulls_method_rebase
}

/** Only methods the repo allows; the confirmation spells out exactly what goes where. */
@Composable
fun MergeSheet(model: PullModel, state: PullState, onDismiss: () -> Unit) {
    val pull = state.shown ?: return
    val prefs = PullsSettings.value
    val methods = state.repo?.methods?.ifEmpty { null } ?: MergeMethod.entries
    var method by rememberSaveable { mutableStateOf(prefs.mergeMethod?.takeIf { it in methods } ?: methods.first()) }
    // what GitHub would write, to start from
    val defaults by produceState(emptyMap<MergeMethod, MergeText>()) { value = PullsData.mergeTexts(model.repository, pull) }
    // edits stick per method and outlive the sheet, until it is merged. Untouched = the repository's own setting decides
    var titles by rememberSaveable { mutableStateOf(model.mergeDrafts(PullModel.TITLE)) }
    var messages by rememberSaveable { mutableStateOf(model.mergeDrafts(PullModel.MESSAGE)) }
    val usual = defaults[method]
    val title = MergeText.sent(titles[method.name], usual?.title)?.ifBlank { null }
    val message = MergeText.sent(messages[method.name], usual?.message)
    fun type(part: String, text: String) {
        if (part == PullModel.TITLE) titles = titles + (method.name to text) else messages = messages + (method.name to text)
        val same = text == (if (part == PullModel.TITLE) usual?.title else usual?.message)
        model.keepMergeDraft(method, part, if (same) "" else text)
    }
    val autoDelete = state.repo?.deleteBranchOnMerge == true
    var deleteBranch by rememberSaveable { mutableStateOf(prefs.deleteBranch && !autoDelete && state.canDeleteBranch) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val status = PullLogic.status(pull, state.counts)
    val ready = status == PullLogic.Status.READY || status == PullLogic.Status.CHECKING
    val canAuto = !pull.autoMerge && !ready && (state.access?.canAutoMerge ?: (state.repo?.allowAutoMerge == true))
    val undo = AppGraph.settings.value.undoSeconds > 0

    // rest sinks back while holding
    var hold by remember { mutableFloatStateOf(0f) }
    val sink = { androidx.compose.ui.Modifier.graphicsLayer { alpha = 1f - 0.65f * hold; val s = 1f - 0.015f * hold; scaleX = s; scaleY = s } }
    val sheetColor = androidx.compose.ui.graphics.lerp(BottomSheetDefaults.ContainerColor, Color.Black, 0.45f * hold)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetColor,
        scrimColor = Color.Black.copy(alpha = 0.32f + 0.5f * hold),
        dragHandle = { Box(sink()) { BottomSheetDefaults.DragHandle() } },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(sink(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.pulls_merge_title, pull.number), style = MaterialTheme.typography.titleLarge)
            Hint(stringResource(R.string.pulls_merge_into, pull.headLabel, pull.baseRef))
            // three names don't fit beside each other on a phone
            val narrow = LocalConfiguration.current.let { (it.screenWidthDp - 40) / it.fontScale < methods.size * 140 }
            if (methods.size > 1 && narrow) Column(Modifier.selectableGroup()) {
                methods.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = method == m, role = Role.RadioButton) { method = m }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = method == m, onClick = null)
                        Text(stringResource(methodText(m)), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            } else if (methods.size > 1) {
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
                    OutlinedTextField(titles[method.name] ?: usual?.title.orEmpty(), { type(PullModel.TITLE, it.oneLine()) }, label = { Text(stringResource(R.string.pulls_commit_title)) }, placeholder = { Text(stringResource(R.string.pulls_commit_message_default)) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        messages[method.name] ?: usual?.message.orEmpty(), { type(PullModel.MESSAGE, it) }, label = { Text(stringResource(R.string.pulls_commit_message)) },
                        placeholder = if (usual?.message.isNullOrBlank()) ({ Text(stringResource(R.string.pulls_commit_message_default)) }) else null, minLines = 3, maxLines = 8, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            when {
                autoDelete -> Hint(stringResource(R.string.pulls_branch_auto_deleted))
                state.canDeleteBranch -> CheckRow(stringResource(R.string.pulls_delete_branch_after, pull.headRef), deleteBranch) { deleteBranch = it }
            }
            if (!ready) Text(stringResource(R.string.pulls_merge_not_ready), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
            val queue = state.queue
            if (queue != null) {
                // merge queue: GitHub merges once the queue's checks pass
                Hint(stringResource(R.string.pulls_queue_text))
                // not ready yet: GitHub puts it in the queue by itself once it is
                val later = !queue.inQueue && canAuto
                Button(
                    onClick = { if (later) model.autoMerge(method) else model.queue(!queue.inQueue); onDismiss() }, modifier = Modifier.fillMaxWidth(),
                    enabled = !state.waiting(Change.QUEUE) && !state.waiting(Change.AUTO_MERGE),
                    colors = ButtonDefaults.buttonColors(containerColor = mergedColor(), contentColor = Color.White),
                ) { Text(stringResource(if (queue.inQueue) R.string.pulls_dequeue else if (later) R.string.pulls_auto_merge_on else R.string.pulls_enqueue)) }
            } else FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = if (tight()) 1 else 2,
            ) {
                if (canAuto) {
                    OutlinedButton(onClick = { model.autoMerge(method, title, message); onDismiss() }, modifier = Modifier.weight(1f).heightIn(min = 56.dp).then(sink())) {
                        Text(stringResource(R.string.pulls_auto_merge_on), maxLines = 2, textAlign = TextAlign.Center)
                    }
                }
                val scope = rememberCoroutineScope()
                HoldButton(
                    label = stringResource(R.string.pulls_hold_to),
                    holdingLabel = stringResource(R.string.pulls_hold_keep),
                    doneLabel = stringResource(R.string.pulls_snack_merging),
                    color = mergedColor(),
                    onConfirmed = {
                        model.merge(method, title, message, deleteBranch)
                        // let the burst play before the sheet goes
                        scope.launch { delay(450); onDismiss() }
                    },
                    onAccessibleClick = { confirm = true },
                    modifier = Modifier.weight(1f),
                    onProgress = { hold = it },
                )
            }
            if (queue == null) Box(sink()) { Hint(stringResource(R.string.pulls_hold_hint) + if (undo) " " + stringResource(R.string.pulls_undo_hint) else "") }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.pulls_merge_confirm_title, pull.number)) },
            text = {
                Text(
                    stringResource(R.string.pulls_merge_confirm_text, stringResource(methodText(method)), pull.headLabel, pull.baseRef, model.repository) +
                        (if (undo) " " + stringResource(R.string.pulls_undo_hint) else "") +
                        (if (deleteBranch) "\n\n" + stringResource(R.string.pulls_merge_confirm_delete, pull.headRef) else ""),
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

/** shared by all composers here */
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
        if (text.isBlank()) Hint(stringResource(R.string.nothing_to_preview)) else MarkdownText(text, translate = false)
    }
}

/** [onOpenFiles] null: they are behind the sheet already */
@Composable
fun SubmitReviewSheet(model: PullModel, state: PullState, onDismiss: () -> Unit, onWeb: () -> Unit, onOpenFiles: (() -> Unit)?, onShowNew: () -> Unit) {
    val pull = state.shown ?: return
    val draft = state.draft
    var summary by rememberSaveable { mutableStateOf(draft?.summary.orEmpty()) }
    var event by rememberSaveable { mutableStateOf(ReviewEvent.COMMENT) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var discardStarted by rememberSaveable { mutableStateOf(false) }
    val comments = draft?.comments?.size ?: 0
    val read = remember(draft, pull.headSha) { model.readHead() }
    val stray = draft?.stray(read).orEmpty()
    val started = state.startedElsewhere?.takeIf { !state.waiting(Change.DISCARD_REVIEW) }
    // its lines are another version's, ours would land beside them
    val apart = started != null && comments > 0 && started.commitId != read
    fun keep(text: String) {
        if (text != (PullsStore.review(model.repository, model.number)?.summary ?: "")) {
            PullsStore.editReview(model.repository, model.number, read) { it.copy(summary = text) }
        }
    }
    LaunchedEffect(summary) {
        delay(300)
        keep(summary)
    }
    val close = { keep(summary); onDismiss() }
    val confirm = rememberConfirm()
    val canSend = stray.isEmpty() && !apart && !state.waiting(Change.REVIEW) && when (event) {
        ReviewEvent.APPROVE -> true
        // GitHub wants to know what should change, line comments alone are refused
        ReviewEvent.REQUEST_CHANGES -> summary.isNotBlank()
        ReviewEvent.COMMENT -> summary.isNotBlank() || comments > 0 || started != null
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // the buttons stay in view on a low screen
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.pulls_finish_review), style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hint(
                    if (comments == 0) stringResource(R.string.pulls_review_no_comments)
                    else pluralStringResource(R.plurals.pulls_review_comments, comments, comments),
                    Modifier.weight(1f),
                )
                if (onOpenFiles != null) TextButton(onClick = { keep(summary); onOpenFiles() }) { Text(stringResource(R.string.pulls_open_files)) }
            }
            if (read != pull.headSha) Notice(stringResource(R.string.pulls_review_older, read.take(7)), stringResource(R.string.pulls_new_commits_show)) { keep(summary); onShowNew() }
            if (stray.isNotEmpty()) Notice(pluralStringResource(R.plurals.pulls_review_stray, stray.size, stray.size), stringResource(R.string.pulls_draft_to_summary)) {
                keep(summary)
                PullsStore.editReview(model.repository, model.number, read) { DraftPlaces.intoSummary(it, stray.map { c -> c.id }.toSet()) }
                summary = PullsStore.review(model.repository, model.number)?.summary.orEmpty()
            }
            if (started != null) Notice(stringResource(if (apart) R.string.pulls_review_started_apart else R.string.pulls_review_started), stringResource(R.string.pulls_review_started_discard)) { discardStarted = true }
            WritePreview(preview) { preview = it }
            if (preview) MarkdownPreview(summary) else MarkdownField(
                summary, { summary = it }, stringResource(R.string.pulls_review_summary), model.repository, { keep(summary); onWeb() }, minLines = 4,
                known = (listOf(pull.author) + state.reviewers.filter { !it.isTeam }.map { it.name }).distinct(),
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
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
        ) {
                if (draft != null) TextButton(onClick = { discard = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.pulls_discard_review)) } else Spacer(Modifier)
                Button(onClick = { confirm.send { model.submitReview(event, summary, started); onDismiss() } }, enabled = canSend) {
                    Text(stringResource(R.string.pulls_submit_review))
                }
        }
    }
    if (discardStarted && started != null) {
        AlertDialog(
            onDismissRequest = { discardStarted = false },
            title = { Text(stringResource(R.string.pulls_review_started_discard)) },
            text = { Text(stringResource(R.string.pulls_review_started_discard_text)) },
            confirmButton = { TextButton(onClick = { discardStarted = false; model.discardStarted(started) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.pulls_discard)) } },
            dismissButton = { TextButton(onClick = { discardStarted = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(stringResource(R.string.pulls_discard_review_title)) },
            text = { Text(if (comments > 0) pluralStringResource(R.plurals.pulls_discard_review_text, comments, comments) else stringResource(R.string.pulls_discard_summary_text)) },
            confirmButton = {
                TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), onClick = {
                    PullsStore.saveReview(null, model.repository, model.number)
                    discard = false
                    onDismiss()
                }) { Text(stringResource(R.string.pulls_discard)) }
            },
            dismissButton = { TextButton(onClick = { discard = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Notice(text: String, action: String, onClick: () -> Unit) = Surface(
    shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.fillMaxWidth(),
) {
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        TextButton(onClick = onClick, modifier = Modifier.align(Alignment.End)) { Text(action) }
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

/** list needs push access, typing a login always works */
@Composable
fun ReviewersSheet(model: PullModel, state: PullState, onDismiss: () -> Unit) {
    val pull = state.shown ?: return
    val people by produceState<List<String>?>(null) { value = PullsData.collaborators(model.repository) ?: emptyList() }
    val teams by produceState(emptyList<String>()) { value = PullsData.teams(model.repository) }
    var query by rememberSaveable { mutableStateOf("") }
    var users by rememberSaveable { mutableStateOf(setOf<String>()) }
    var picked by rememberSaveable { mutableStateOf(setOf<String>()) }
    val taken = pull.requestedReviewers.toSet() + pull.author
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // the button stays in view above the keyboard, the list takes what is left
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 480.dp)) {
                    if (typed != null) item { CheckRow(stringResource(R.string.pulls_ask_login, typed), typed in users) { users = if (it) users + typed else users - typed } }
                    items(teamMatches, key = { "t:$it" }) { t -> CheckRow("@$t", t in picked) { picked = if (it) picked + t else picked - t } }
                    items(matches, key = { "u:$it" }) { u -> CheckRow(u, u in users) { users = if (it) users + u else users - u } }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Button(onClick = { model.requestReviewers(users, picked); onDismiss() }, enabled = users.isNotEmpty() || picked.isNotEmpty()) {
                    Text(stringResource(R.string.pulls_request))
                }
            }
        }
    }
}
