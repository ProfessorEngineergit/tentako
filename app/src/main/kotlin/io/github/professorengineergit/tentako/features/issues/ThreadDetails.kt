package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/**
 * The details below an issue or pull request's description: reactions, assignees, labels, type,
 * milestone, projects, linked work, participants, notifications and lock state. People with
 * triage access can change them right here; everyone else sees them read-only.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThreadDetails(thread: Thread, main: MainViewModel) {
    val repository = thread.repository
    val number = thread.number
    var loadedOnce by remember(repository, number) { mutableStateOf(false) }
    LaunchedEffect(thread) {
        IssuesStore.loadViewer()
        // A new thread value means the screen was refreshed: ask again for the details too.
        IssuesStore.loadMeta(repository, number, refresh = loadedOnce)
        loadedOnce = true
    }
    val state by remember(repository, number) { IssuesStore.meta(repository, number) }.collectAsState(IssuesStore.MetaState())
    val pending by remember(repository, number) { IssuesStore.pending(repository, number) }.collectAsState(emptyList())
    val prefs by IssuesSettings.state.collectAsState()
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    val meta = state.loaded?.value

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (meta == null) {
            when {
                state.failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.issues_details_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { IssuesStore.loadMeta(repository, number, refresh = true) }) { Text(stringResource(R.string.retry)) }
                }
                else -> LoadingIndicator(Modifier.size(32.dp).align(Alignment.CenterHorizontally))
            }
            return@Column
        }
        val edit = meta.permission.canTriage
        ReactionBar(meta.reactions, enabled = !meta.locked || meta.permission.canWrite) { reaction, add ->
            IssuesStore.change(Change.React(repository, number, meta.nodeId, null, reaction, add), if (add) R.string.issues_snack_reacted else R.string.issues_snack_unreacted, undo = false)
        }
        PendingCard(pending)

        MetaRow(IssueIcons.People, stringResource(R.string.issues_assignees), edit, onEdit = { picker = Picker.ASSIGNEES }) {
            if (meta.assignees.isEmpty()) {
                val me = IssuesStore.viewer.collectAsState().value
                if (edit && me != null) {
                    Text(
                        stringResource(R.string.issues_assign_yourself), color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(role = Role.Button) {
                            IssuesStore.change(Change.SetAssignees(repository, number, listOf(me)), R.string.issues_snack_assigned)
                        },
                    )
                } else Empty(R.string.issues_no_one)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    meta.assignees.forEach { person ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { main.openLink("https://github.com/${person.login}") }) {
                            Avatar(person, 22.dp)
                            Text(person.login, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
        MetaRow(IssueIcons.Label, stringResource(R.string.issues_labels), edit, onEdit = { picker = Picker.LABELS }) {
            if (meta.labels.isEmpty()) Empty(R.string.issues_none_yet)
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                meta.labels.forEach { LabelChip(it.name, it.color) }
            }
        }
        if (!meta.isPullRequest && (meta.types.isNotEmpty() || meta.type != null)) {
            MetaRow(IssueIcons.Type, stringResource(R.string.issues_type), edit, onEdit = { picker = Picker.TYPE }) {
                val type = meta.type
                if (type == null) Empty(R.string.issues_no_type)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(typeColor(type.color), 10.dp)
                    Text(type.name, Modifier.padding(start = 6.dp))
                }
            }
        }
        MetaRow(IssueIcons.Milestone, stringResource(R.string.issues_milestone), edit, onEdit = { picker = Picker.MILESTONE }) {
            val m = meta.milestone
            if (m == null) Empty(R.string.issues_no_milestone)
            else Column {
                Text(m.title, modifier = Modifier.clickable { main.webLink = "https://github.com/$repository/milestone/${m.number}" })
                m.dueOn?.let { due ->
                    Text(
                        stringResource(R.string.issues_due, DateFormat.getDateInstance().format(Date(due))),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (meta.projects.isNotEmpty()) {
            MetaRow(IssueIcons.Project, stringResource(R.string.issues_projects), false) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    meta.projects.forEach { p ->
                        Row(Modifier.clickable { main.webLink = p.url }) {
                            Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            p.status?.let { Text(" · $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
        if (meta.linked.isNotEmpty()) {
            MetaRow(IssueIcons.Link, stringResource(R.string.issues_development), false) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    meta.linked.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { main.navigate(Route.Thread(item.repository, item.number, item.title)) },
                        ) {
                            Icon(stateIcon(item.state, item.isPullRequest), stringResource(stateText(item.state)), Modifier.size(16.dp), tint = LocalStateColors.current.of(item.state))
                            Text(
                                (if (item.repository == repository) "#${item.number} " else "${item.repository}#${item.number} ") + item.title,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        if (!meta.isPullRequest) Relations(meta, repository, number, edit, main)
        if (meta.participants.isNotEmpty()) {
            MetaRow(IssueIcons.People, androidx.compose.ui.res.pluralStringResource(R.plurals.issues_participants, meta.participantCount, meta.participantCount), false) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    meta.participants.forEach { Avatar(it, 26.dp) }
                }
            }
        }
        MetaRow(IssueIcons.Bell, stringResource(R.string.issues_notifications), false) {
            val subscribed = meta.subscription == Subscription.SUBSCRIBED
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (subscribed) R.string.issues_subscribed_text else R.string.issues_not_subscribed_text),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = {
                    IssuesStore.change(
                        Change.Subscribe(repository, number, meta.nodeId, !subscribed),
                        if (subscribed) R.string.issues_snack_unsubscribed else R.string.issues_snack_subscribed,
                    )
                }) { Text(stringResource(if (subscribed) R.string.issues_unsubscribe else R.string.issues_subscribe)) }
            }
        }
        if (meta.locked) {
            MetaRow(IssueIcons.Lock, stringResource(R.string.issues_locked), false) {
                Text(
                    meta.lockReason?.let { stringResource(R.string.issues_locked_as, lockReasonText(it)) } ?: stringResource(R.string.issues_locked_text),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (prefs.recentEvents) RecentEvents(repository, number, thread, main)
    }

    val current = meta ?: return
    when (picker) {
        Picker.LABELS -> LabelPicker(repository, current.labels.map { it.name }.toSet(), onDone = { chosen ->
            picker = null
            if (chosen.map { it.name }.toSet() != current.labels.map { it.name }.toSet()) {
                IssuesStore.change(Change.SetLabels(repository, number, chosen.map { it.name }, chosen.map { it.color }), R.string.issues_snack_labels)
            }
        }, onDismiss = { picker = null })
        Picker.ASSIGNEES -> AssigneePicker(repository, current.assignees.map { it.login }.toSet(), onDone = { chosen ->
            picker = null
            if (chosen.map { it.login }.toSet() != current.assignees.map { it.login }.toSet()) {
                IssuesStore.change(Change.SetAssignees(repository, number, chosen.map { it.login }), R.string.issues_snack_assigned)
            }
        }, onDismiss = { picker = null })
        Picker.MILESTONE -> MilestonePicker(repository, current.milestone?.number, onDone = { m ->
            picker = null
            if (m?.number != current.milestone?.number) IssuesStore.change(Change.SetMilestone(repository, number, m?.number, m?.title), R.string.issues_snack_milestone)
        }, onDismiss = { picker = null })
        Picker.TYPE -> TypePicker(repository, current.types, current.type?.name, onDone = { t ->
            picker = null
            if (t?.name != current.type?.name) IssuesStore.change(Change.SetType(repository, number, t?.name), R.string.issues_snack_type)
        }, onDismiss = { picker = null })
        null -> {}
    }
}

@Composable
private fun Empty(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** One line of details: icon and name on the left, the value on the right, editable when allowed. */
@Composable
private fun MetaRow(icon: ImageVector, title: String, editable: Boolean, onEdit: () -> Unit = {}, content: @Composable () -> Unit) {
    val modifier = if (editable) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.issues_edit_field, title), onClick = onEdit) else Modifier
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Row(Modifier.widthIn(min = 112.dp, max = 132.dp).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, modifier = Modifier.padding(start = 6.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) { content() }
        if (editable) Icon(Icons.Filled.Edit, null, Modifier.size(18.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun lockReasonText(reason: String): String = when (reason.lowercase().replace('_', ' ')) {
    "off topic", "off-topic" -> stringResource(R.string.issues_lock_off_topic)
    "too heated" -> stringResource(R.string.issues_lock_too_heated)
    "resolved" -> stringResource(R.string.issues_lock_resolved)
    "spam" -> stringResource(R.string.issues_lock_spam)
    else -> reason
}

/** The last few events, with a way into the full timeline. */
@Composable
private fun RecentEvents(repository: String, number: Int, thread: Thread, main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    val events by produceState<List<TimelineEvent>?>(null, thread) {
        value = runCatching { IssuesStore.timeline(repository, number, refresh = false).value }.getOrNull()
    }
    val shown = events.orEmpty().filter { it.kind != "commented" && (prefs.minorEvents || !it.minor) }.takeLast(4)
    Column {
        shown.forEach { EventRow(it, compact = true, main = main) }
        Row(
            Modifier.fillMaxWidth().clickable { main.navigate(Route.Screen(IssuesFeature.id, listOf(repository, number.toString(), "timeline"))) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(IssueIcons.Timeline, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.issues_timeline), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp).weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Parent, sub-issues with their progress, and what blocks this issue or is blocked by it. */
@Composable
private fun Relations(meta: ThreadMeta, repository: String, number: Int, edit: Boolean, main: MainViewModel) {
    val r = meta.relations
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    r.parent?.let { parent ->
        MetaRow(IssueIcons.Link, stringResource(R.string.issues_parent), false) { RelatedLine(parent, repository, main, null) }
    }
    if (r.subIssues.isNotEmpty() || edit) {
        MetaRow(IssueIcons.Triage, stringResource(R.string.issues_sub_issues), false) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (r.subTotal > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { r.subCompleted / r.subTotal.toFloat() },
                            modifier = Modifier.weight(1f).height(6.dp),
                        )
                        Text(
                            stringResource(R.string.issues_sub_progress, r.subCompleted, r.subTotal),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                r.subIssues.forEach { sub ->
                    RelatedLine(sub, repository, main, if (edit) ({
                        IssuesStore.change(Change.SubIssue(repository, number, meta.nodeId, sub.nodeId, sub.repository, sub.number, sub.title, add = false), R.string.issues_snack_sub_removed)
                    }) else null)
                }
                if (edit) AddLink(R.string.issues_add_sub_issue) { adding = "sub" }
            }
        }
    }
    if (r.blockedBy.isNotEmpty() || edit) {
        MetaRow(IssueIcons.Lock, stringResource(R.string.issues_blocked_by), false) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                r.blockedBy.forEach { other ->
                    RelatedLine(other, repository, main, if (edit) ({
                        IssuesStore.change(Change.BlockedBy(repository, number, meta.nodeId, other.nodeId, other.repository, other.number, other.title, add = false), R.string.issues_snack_blocker_removed)
                    }) else null)
                }
                if (r.blockedBy.isEmpty() && !edit) Empty(R.string.issues_none_yet)
                if (edit) AddLink(R.string.issues_add_blocker) { adding = "blocker" }
            }
        }
    }
    if (r.blocking.isNotEmpty()) {
        MetaRow(IssueIcons.Lock, stringResource(R.string.issues_blocking), false) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { r.blocking.forEach { RelatedLine(it, repository, main, null) } }
        }
    }
    adding?.let { kind ->
        RelateDialog(
            title = stringResource(if (kind == "sub") R.string.issues_add_sub_issue else R.string.issues_add_blocker),
            repository = repository,
            onDismiss = { adding = null },
            onFound = { other ->
                adding = null
                if (kind == "sub") IssuesStore.change(Change.SubIssue(repository, number, meta.nodeId, other.nodeId, other.repository, other.number, other.title, add = true), R.string.issues_snack_sub_added)
                else IssuesStore.change(Change.BlockedBy(repository, number, meta.nodeId, other.nodeId, other.repository, other.number, other.title, add = true), R.string.issues_snack_blocker_added)
            },
        )
    }
}

@Composable
private fun RelatedLine(item: RelatedIssue, repository: String, main: MainViewModel, onRemove: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { main.navigate(Route.Thread(item.repository, item.number, item.title)) }) {
        Icon(stateIcon(item.state, false), stringResource(stateText(item.state)), Modifier.size(16.dp), tint = LocalStateColors.current.of(item.state))
        Text(
            (if (item.repository == repository || item.repository.isEmpty()) "#${item.number} " else "${item.repository}#${item.number} ") + item.title,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).weight(1f),
        )
        if (onRemove != null) {
            androidx.compose.material3.IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(androidx.compose.material.icons.Icons.Filled.Close, stringResource(R.string.issues_remove_relation), Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun AddLink(text: Int, onClick: () -> Unit) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 2.dp))
}

/** Asks for "#12", "owner/repo#12" or a link, looks the issue up and hands it back. */
@Composable
private fun RelateDialog(title: String, repository: String, onDismiss: () -> Unit, onFound: (RelatedIssue) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notFound by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = text, onValueChange = { text = it; notFound = false }, singleLine = true,
                label = { Text(stringResource(R.string.issues_relation_hint)) },
                isError = notFound,
                supportingText = if (notFound) ({ Text(stringResource(R.string.issues_relation_not_found)) }) else null,
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    val found = IssuesStore.findIssue(repository, text)
                    busy = false
                    if (found == null) notFound = true else onFound(found)
                }
            }) { Text(stringResource(R.string.issues_relation_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
