package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.profileTap
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.GroupMargin
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.RepoLabel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ThreadSeed
import io.github.professorengineergit.tentako.ui.ThreadSeeds
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.stateText
import io.github.professorengineergit.tentako.ui.threadTitle
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** labels right under the author, tappable. The pencil needs triage access */
@Composable
fun ThreadLabels(thread: Thread, main: MainViewModel) {
    val state by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
    val meta = state.loaded?.value
    val labels = meta?.labels ?: thread.labels.map { LabelInfo(it.name, it.color) }
    val edit = meta?.permission?.canTriage == true
    if (labels.isEmpty() && !edit) return
    var picking by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        labels.forEach { label ->
            LabelChip(label.name, label.color, Modifier.clip(CircleShape).clickable(role = Role.Button) { main.navigate(listWith(thread, "label", label.name)) })
        }
        if (edit) AddChip(if (labels.isEmpty()) R.string.issues_add_labels else R.string.issues_labels, if (labels.isEmpty()) Icons.Filled.Add else Icons.Outlined.Edit) { picking = true }
    }
    if (picking) LabelPicker(thread.repository, labels.map { it.name }.toSet(), onDone = { chosen ->
        picking = false
        IssuesStore.changeAll(Change.labels(thread.repository, thread.number, labels, chosen), R.string.issues_snack_labels)
    }, onDismiss = { picking = false })
}

private fun listWith(thread: Thread, qualifier: String, value: String): Route =
    if (thread.isPullRequest) IssuesFeature.screen(thread.repository, "issues", "is:pr is:open $qualifier:\"$value\"")
    else IssuesFeature.screen(thread.repository, "issues", "is:open $qualifier:\"$value\"")

/** pinned and locked, beside the state */
@Composable
fun ThreadMarks(thread: Thread) {
    val state by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
    val meta = state.loaded?.value
    if (meta?.pinned == true) Mark(IssueIcons.Pin, stringResource(R.string.issues_pinned))
    if (meta?.locked ?: thread.locked) {
        Mark(IssueIcons.Lock, meta?.lockReason?.let { stringResource(R.string.issues_locked_as, lockReasonText(it)) } ?: stringResource(R.string.issues_locked))
    }
}

@Composable
private fun Mark(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
fun ThreadReactions(thread: Thread) {
    val state by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
    val meta = state.loaded?.value ?: return
    ReactionBar(meta.reactions, enabled = !meta.locked || meta.permission.canWrite) { reaction, add ->
        IssuesStore.change(
            Change.React(thread.repository, thread.number, meta.nodeId, null, reaction, add),
            if (add) R.string.issues_snack_reacted else R.string.issues_snack_unreacted, undo = false,
        )
    }
}

/** people, milestone, links. editable with triage access, read-only otherwise. Empty fields are small buttons, not rows */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThreadDetails(thread: Thread, main: MainViewModel) {
    val repository = thread.repository
    val number = thread.number
    // needs an account, GitHub answers nothing without one
    if (AppGraph.session.guest) {
        Text(
            stringResource(R.string.issues_details_sign_in), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        return
    }
    var seen by remember(repository, number) { mutableStateOf<Thread?>(null) }
    LaunchedEffect(thread) {
        IssuesStore.loadViewer()
        // new thread value = refreshed, reload details too
        IssuesStore.loadMeta(repository, number, refresh = seen != null)
        seen = thread
    }
    val state by remember(repository, number) { IssuesStore.meta(repository, number) }.collectAsState(IssuesStore.MetaState())
    val pending by remember(repository, number) { IssuesStore.pending(repository, number) }.collectAsState(emptyList())
    val prefs by IssuesSettings.state.collectAsState()
    val me by IssuesStore.viewer.collectAsState()
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    val meta = state.loaded?.value

    PendingCard(pending, Modifier.padding(horizontal = GroupMargin, vertical = 4.dp))
    GroupCard {
        if (meta == null) {
            val problem = state.problem
            if (problem != null) Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(stringResource(R.string.issues_details_failed), style = MaterialTheme.typography.bodyMedium)
                    Text(problem.message(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { IssuesStore.loadMeta(repository, number, refresh = true) }) { Text(stringResource(R.string.retry)) }
            } else LoadingIndicator(Modifier.padding(16.dp).size(32.dp).align(Alignment.CenterHorizontally))
            return@GroupCard
        }
        val edit = meta.permission.canTriage
        Spacer(Modifier.height(6.dp))
        if (meta.assignees.isNotEmpty()) {
            MetaRow(Icons.Outlined.Person, stringResource(R.string.issues_assignees), edit, onEdit = { picker = Picker.ASSIGNEES }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    meta.assignees.forEach { person ->
                        Row(Modifier.clip(CircleShape).profileTap(person.login, true).padding(end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(person, 24.dp)
                            Text(person.login, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
        meta.type?.takeIf { !meta.isPullRequest }?.let { type ->
            MetaRow(IssueIcons.Type, stringResource(R.string.issues_type), edit, onEdit = { picker = Picker.TYPE }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(typeColor(type.color), 10.dp)
                    Text(type.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        meta.milestone?.let { m ->
            MetaRow(IssueIcons.Milestone, stringResource(R.string.issues_milestone), edit, onEdit = { picker = Picker.MILESTONE }) {
                Column(Modifier.clickable(role = Role.Button) { main.navigate(listWith(thread, "milestone", m.title)) }) {
                    Text(Emoji.replace(m.title), style = MaterialTheme.typography.bodyMedium)
                    m.dueOn?.let { due ->
                        Text(
                            stringResource(R.string.issues_due, DateFormat.getDateInstance().format(Date(due))),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (meta.projects.isNotEmpty()) MetaRow(IssueIcons.Project, stringResource(R.string.issues_projects), false) {
            meta.projects.forEach { p ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { main.openLink(p.url) }.padding(vertical = 4.dp)) {
                    Text(p.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    p.status?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (meta.linked.isNotEmpty()) MetaRow(IssueIcons.Link, stringResource(R.string.issues_development), false) {
            meta.linked.forEach { LinkedLine(it.repository, it.number, it.title, it.state, it.isPullRequest, repository, main) }
        }
        if (!meta.isPullRequest) Relations(meta, repository, number, edit, main) { adding = it }
        if (meta.participants.isNotEmpty()) {
            MetaRow(IssueIcons.People, pluralStringResource(R.plurals.issues_participants, meta.participantCount, meta.participantCount), false) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    meta.participants.forEach { Avatar(it, 28.dp, profile = true) }
                }
            }
        }
        if (edit) FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (meta.assignees.isEmpty()) {
                val mine = me
                if (mine != null) AddChip(R.string.issues_assign_yourself) {
                    IssuesStore.change(Change.AddAssignees(repository, number, listOf(mine)), R.string.issues_snack_assigned)
                }
                AddChip(R.string.issues_assign) { picker = Picker.ASSIGNEES }
            }
            if (!meta.isPullRequest && meta.type == null && meta.types.isNotEmpty()) AddChip(R.string.issues_type) { picker = Picker.TYPE }
            if (meta.milestone == null) AddChip(R.string.issues_milestone) { picker = Picker.MILESTONE }
            if (!meta.isPullRequest && meta.relations.subIssues.isEmpty()) AddChip(R.string.issues_sub_issue) { adding = "sub" }
            if (!meta.isPullRequest && meta.relations.blockedBy.isEmpty()) AddChip(R.string.issues_blocked_by) { adding = "blocker" }
        }
        val subscribed = meta.subscription == Subscription.SUBSCRIBED
        Row(
            Modifier.fillMaxWidth().toggleable(subscribed, role = Role.Switch) { on ->
                IssuesStore.change(Change.Subscribe(repository, number, meta.nodeId, on), if (on) R.string.issues_snack_subscribed else R.string.issues_snack_unsubscribed)
            }.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(IssueIcons.Bell, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.issues_notify_me), style = MaterialTheme.typography.bodyMedium)
                if (meta.subscription == Subscription.IGNORED) Text(
                    stringResource(R.string.issues_muted), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(subscribed, onCheckedChange = null)
        }
    }
    if (prefs.recentEvents && meta != null) GroupCard { RecentEvents(repository, number, thread, main) }

    val current = meta ?: return
    when (picker) {
        Picker.ASSIGNEES -> AssigneePicker(repository, current.assignees.map { it.login }.toSet(), onDone = { chosen ->
            picker = null
            IssuesStore.changeAll(Change.assignees(repository, number, current.assignees, chosen), R.string.issues_snack_assigned)
        }, onDismiss = { picker = null })
        Picker.MILESTONE -> MilestonePicker(repository, current.milestone?.number, onDone = { m ->
            picker = null
            if (m?.number != current.milestone?.number) IssuesStore.change(Change.SetMilestone(repository, number, m?.number, m?.title), R.string.issues_snack_milestone)
        }, onDismiss = { picker = null })
        Picker.TYPE -> TypePicker(repository, current.types, current.type?.name, onDone = { t ->
            picker = null
            if (t?.name != current.type?.name) IssuesStore.change(Change.SetType(repository, number, t?.name), R.string.issues_snack_type)
        }, onDismiss = { picker = null })
        Picker.LABELS, Picker.AUTHOR, null -> {}
    }
    adding?.let { kind ->
        RelateDialog(
            title = stringResource(if (kind == "sub") R.string.issues_add_sub_issue else R.string.issues_add_blocker),
            repository = repository, self = number,
            onDismiss = { adding = null },
            onFound = { other ->
                adding = null
                if (kind == "sub") IssuesStore.change(Change.SubIssue(repository, number, current.nodeId, other.nodeId, other.repository, other.number, other.title, add = true), R.string.issues_snack_sub_added)
                else IssuesStore.change(Change.BlockedBy(repository, number, current.nodeId, other.nodeId, other.repository, other.number, other.title, add = true), R.string.issues_snack_blocker_added)
            },
        )
    }
}

@Composable
private fun AddChip(text: Int, icon: ImageVector = Icons.Filled.Add, onClick: () -> Unit) =
    AssistChip(onClick, label = { Text(stringResource(text)) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) })

/** name above the value, so neither runs out of room */
@Composable
private fun MetaRow(icon: ImageVector, title: String, editable: Boolean, onEdit: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.padding(top = 10.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
        if (editable) IconButton(onClick = onEdit) {
            Icon(Icons.Outlined.Edit, stringResource(R.string.issues_edit_field, title), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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

@Composable
private fun RecentEvents(repository: String, number: Int, thread: Thread, main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    // the old ones stay until the new ones are here
    var events by remember(repository, number) { mutableStateOf<List<TimelineEvent>?>(null) }
    LaunchedEffect(thread) {
        try {
            events = IssuesStore.timeline(repository, number, refresh = events != null).value
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // the link below still leads to the timeline and its error
        }
    }
    val shown = remember(events, prefs.minorEvents) { events.orEmpty().shown(comments = false, minor = prefs.minorEvents).takeLast(4) }
    Column(Modifier.padding(top = 8.dp)) {
        shown.forEach { EventRow(it, compact = true, main = main, isPullRequest = thread.isPullRequest, Modifier.padding(horizontal = 16.dp), repository) }
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { main.navigate(IssuesFeature.screen(repository, number.toString(), "timeline")) }
                .heightIn(min = 48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(IssueIcons.Timeline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.issues_all_events), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp).weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Relations(meta: ThreadMeta, repository: String, number: Int, edit: Boolean, main: MainViewModel, onAdd: (String) -> Unit) {
    val r = meta.relations
    r.parent?.let { parent ->
        MetaRow(IssueIcons.Link, stringResource(R.string.issues_parent), false) { RelatedLine(parent, repository, main, null) }
    }
    if (r.subIssues.isNotEmpty()) MetaRow(IssueIcons.SubIssues, stringResource(R.string.issues_sub_issues), false) {
        if (r.subTotal > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(progress = { r.subCompleted / r.subTotal.toFloat() }, modifier = Modifier.weight(1f).height(6.dp))
            Text(
                stringResource(R.string.issues_sub_progress, r.subCompleted, r.subTotal),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp),
            )
        }
        r.subIssues.forEach { sub ->
            RelatedLine(sub, repository, main, if (edit) ({
                IssuesStore.change(Change.SubIssue(repository, number, meta.nodeId, sub.nodeId, sub.repository, sub.number, sub.title, add = false), R.string.issues_snack_sub_removed)
            }) else null)
        }
        if (edit) AddChip(R.string.issues_add_sub_issue) { onAdd("sub") }
    }
    if (r.blockedBy.isNotEmpty()) MetaRow(IssueIcons.Lock, stringResource(R.string.issues_blocked_by), false) {
        r.blockedBy.forEach { other ->
            RelatedLine(other, repository, main, if (edit) ({
                IssuesStore.change(Change.BlockedBy(repository, number, meta.nodeId, other.nodeId, other.repository, other.number, other.title, add = false), R.string.issues_snack_blocker_removed)
            }) else null)
        }
        if (edit) AddChip(R.string.issues_add_blocker) { onAdd("blocker") }
    }
    if (r.blocking.isNotEmpty()) MetaRow(IssueIcons.Lock, stringResource(R.string.issues_blocking), false) {
        r.blocking.forEach { RelatedLine(it, repository, main, null) }
    }
}

@Composable
private fun RelatedLine(item: RelatedIssue, repository: String, main: MainViewModel, onRemove: (() -> Unit)?) =
    LinkedLine(item.repository, item.number, item.title, item.state, false, repository, main, onRemove)

@Composable
private fun LinkedLine(
    itsRepository: String, number: Int, title: String, state: ItemState, isPullRequest: Boolean, repository: String, main: MainViewModel, onRemove: (() -> Unit)? = null,
) {
    val target = itsRepository.ifEmpty { repository }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) {
            ThreadSeeds.put(target, number, ThreadSeed(title, state, isPullRequest))
            main.navigate(Route.Thread(target, number, title))
        }.heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(stateIcon(state, isPullRequest), stringResource(stateText(state)), Modifier.size(18.dp), tint = LocalStateColors.current.of(state, isPullRequest))
        Column(Modifier.padding(start = 8.dp).weight(1f)) {
            Text(threadTitle(title), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            RepoLabel(if (target == repository) "" else target, number, MaterialTheme.typography.labelMedium, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onRemove != null) IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Close, stringResource(R.string.issues_remove_relation), Modifier.size(18.dp))
        }
    }
}

/** "#12", "owner/repo#12", a link, or words to pick from */
@Composable
private fun RelateDialog(title: String, repository: String, self: Int, onDismiss: () -> Unit, onFound: (RelatedIssue) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notFound by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun take(reference: String) {
        if (busy) return
        busy = true
        scope.launch {
            // an issue can't belong to itself
            val found = IssuesStore.findIssue(repository, reference)?.takeIf { it.number != self || it.repository != repository }
            busy = false
            if (found == null) notFound = true else onFound(found)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.oneLine(); notFound = false }, singleLine = true,
                    label = { Text(stringResource(R.string.issues_relation_hint)) },
                    isError = notFound,
                    supportingText = if (notFound) ({ Text(stringResource(R.string.issues_relation_not_found)) }) else null,
                )
                IssueMatches(repository, self, text) { take("#${it.number}") }
            }
        },
        confirmButton = {
            TextButton(enabled = IssueReference.parse(text, repository) != null && !busy, onClick = { take(text) }) { Text(stringResource(R.string.issues_relation_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
