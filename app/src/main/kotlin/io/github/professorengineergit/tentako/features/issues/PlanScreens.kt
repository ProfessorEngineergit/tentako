package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.oneLine
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.features.repos.FormSheet
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.features.repos.Loadable
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import java.util.TimeZone
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.map

/** our own changes on top, so a new label is there before GitHub has it */
internal fun List<LabelInfo>.withLabels(changes: List<Change>): List<LabelInfo> = changes.fold(this) { all, c ->
    when (c) {
        is Change.SaveLabel -> all.filterNot { it.name.equals(c.was ?: c.name, true) || it.name.equals(c.name, true) } + LabelInfo(c.name, c.color, c.description)
        is Change.DeleteLabel -> all.filterNot { it.name.equals(c.name, true) }
        else -> all
    }
}.sortedBy { it.name.lowercase() }

/** a new one has no number yet, it gets a negative one until GitHub answers */
internal fun List<MilestoneInfo>.withMilestones(changes: List<Change>): List<MilestoneInfo> = changes.fold(this) { all, c ->
    when (c) {
        is Change.SaveMilestone ->
            if (c.milestone == null) all.filterNot { it.title.equals(c.title, true) } + MilestoneInfo(-1 - all.size, c.title, c.due, true, c.description)
            else all.map { if (it.number == c.milestone) it.copy(title = c.title, dueOn = c.due, description = c.description) else it }
        is Change.OpenMilestone -> all.map { if (it.number == c.milestone) it.copy(open = c.open) else it }
        is Change.DeleteMilestone -> all.filterNot { it.number == c.milestone }
        else -> all
    }
}

@Composable
private fun ownChanges(repository: String, since: Long): List<Change> {
    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    return remember(own, repository, since) { own.since(since).mapNotNull { Change.fromTag(it.tag) }.filter { it.repository == repository && it.number == 0 } }
}

/** what GitHub refused or still waits, for this kind of change only */
@Composable
private fun Waiting(repository: String, mine: (Change) -> Boolean) {
    val items by remember(repository) { IssuesStore.pending(repository, 0).map { all -> all.filter { (_, c) -> mine(c) } } }.collectAsState(emptyList())
    PendingCard(items, Modifier.readable().padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
private fun canWrite(repository: String): Boolean {
    if (AppGraph.session.guest) return false
    val permission by produceState(IssuesStore.knownPermission(repository), repository) {
        try {
            value = IssuesStore.permission(repository)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // unknown, so nothing is offered that would be refused
        }
    }
    return permission.canWrite
}

@Composable
fun LabelsScreen(repository: String, main: MainViewModel) {
    val web = "${Hosts.web}/$repository/labels"
    val model: LoadModel<List<LabelInfo>> = viewModel(key = "issues:labels:$repository") { LoadModel { IssuesStore.loadLabels(repository, it) } }
    val writable = canWrite(repository)
    var query by rememberSaveable { mutableStateOf("") }
    // "" = a new one, otherwise the label's name
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var known by remember { mutableStateOf(emptyList<LabelInfo>()) }
    ScreenScaffold(
        stringResource(R.string.issues_labels), main, subtitle = repository,
        actions = { IconButton(onClick = { main.webLink = web }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
        floatingActionButton = { if (writable) NewButton(R.string.issues_label_new) { editing = "" } },
    ) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { loaded ->
            val changes = ownChanges(repository, model.loadedAt ?: 0)
            val all = remember(loaded, changes) { loaded.withLabels(changes) }
            LaunchedEffect(all) { known = all }
            val shown = remember(all, query) { all.filter { query.isBlank() || it.name.contains(query.trim(), true) || it.description.contains(query.trim(), true) } }
            Column(Modifier.fillMaxSize()) {
                if (all.size > 8) PillField(query, { query = it }, stringResource(R.string.issues_labels_search), Modifier.readable().padding(horizontal = 16.dp, vertical = 4.dp))
                Waiting(repository) { it is Change.SaveLabel || it is Change.DeleteLabel }
                if (shown.isEmpty()) EmptyState(IssueIcons.Label, stringResource(R.string.issues_labels_none))
                else {
                    val list = rememberLazyListState()
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = listEnd(if (writable) 96.dp else 24.dp, top = 4.dp)) {
                            itemsIndexed(shown, key = { _, it -> it.name }) { index, label ->
                                Row(
                                    Modifier.readable().grouped(index, shown.size).clickable { main.navigate(IssuesFeature.screen(repository, "issues", "is:open label:\"${label.name}\"")) }
                                        .padding(start = 16.dp, end = if (writable) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        LabelChip(label.name, label.color)
                                        if (label.description.isNotBlank()) Text(Emoji.replace(label.description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (writable) RowMenu(label.name) { close ->
                                        DropdownMenuItem(text = { Text(stringResource(R.string.issues_edit)) }, onClick = { close(); editing = label.name })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.issues_delete), color = MaterialTheme.colorScheme.error) }, onClick = { close(); deleting = label.name })
                                    }
                                }
                            }
                        }
                        ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current + if (writable) 72.dp else 0.dp))
                    }
                }
            }
        }
    }
    editing?.let { name -> LabelSheet(repository, known.firstOrNull { it.name == name }, known) { editing = null } }
    deleting?.let { name ->
        ConfirmDialog(
            stringResource(R.string.issues_label_delete, name), stringResource(R.string.issues_label_delete_text), stringResource(R.string.issues_delete),
            onConfirm = { deleting = null; IssuesStore.change(Change.DeleteLabel(repository, name), R.string.issues_snack_label_deleted, listOf(name)) },
            onDismiss = { deleting = null }, danger = true,
        )
    }
}

// the ones github.com offers
private val LabelColors = listOf(
    "b60205", "d93f0b", "fbca04", "0e8a16", "006b75", "1d76db", "0052cc", "5319e7",
    "e99695", "f9d0c4", "fef2c0", "c2e0c6", "bfdadc", "c5def5", "bfd4f2", "d4c5f9",
)

internal fun isHexColor(text: String): Boolean = Regex("[0-9a-fA-F]{6}").matches(text)

@Composable
private fun LabelSheet(repository: String, label: LabelInfo?, all: List<LabelInfo>, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(label?.name.orEmpty()) }
    var about by rememberSaveable { mutableStateOf(label?.description.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(label?.color?.lowercase() ?: LabelColors.random()) }
    val taken = all.any { it.name != label?.name && it.name.equals(name.trim(), ignoreCase = true) }
    FormSheet(
        stringResource(if (label == null) R.string.issues_label_new else R.string.issues_label_edit), onDismiss,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            Button(enabled = name.isNotBlank() && !taken && isHexColor(color), onClick = {
                IssuesStore.change(
                    Change.SaveLabel(repository, label?.name, name.trim(), color.lowercase(), about.trim()),
                    if (label == null) R.string.issues_snack_label_created else R.string.issues_snack_label_changed, listOf(name.trim()),
                )
                onDismiss()
            }) { Text(stringResource(if (label == null) R.string.issues_create else R.string.issues_save)) }
        },
    ) {
        // as it will look
        LabelChip(name.ifBlank { stringResource(R.string.issues_label_name) }, color.takeIf(::isHexColor) ?: "888888")
        OutlinedTextField(
            name, { name = it.oneLine().take(50) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.issues_label_name)) }, isError = taken,
            supportingText = if (taken) ({ Text(stringResource(R.string.issues_label_taken)) }) else null,
        )
        OutlinedTextField(about, { about = it.oneLine().take(100) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.issues_about)) }, maxLines = 3)
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LabelColors.forEach { hex ->
                val on = color.equals(hex, ignoreCase = true)
                Box(
                    Modifier.size(44.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { color = hex }.semantics { contentDescription = "#$hex" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(32.dp).background(Color(0xFF000000 or hex.toLong(16)), CircleShape)
                            .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                    )
                }
            }
        }
        OutlinedTextField(
            color, { typed -> color = typed.removePrefix("#").filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }.take(6) },
            singleLine = true, prefix = { Text("#") }, label = { Text(stringResource(R.string.issues_label_color)) }, isError = !isHexColor(color),
        )
    }
}

@Composable
private fun NewButton(text: Int, onClick: () -> Unit) =
    ExtendedFloatingActionButton(onClick = onClick, icon = { Icon(Icons.Filled.Add, stringResource(text)) }, text = { Text(stringResource(text)) })

@Composable
private fun RowMenu(about: String, items: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.issues_more_for, about)) }
        DropdownMenu(open, { open = false }) { items { open = false } }
    }
}

/** a day without a time zone, GitHub counts it from the morning in UTC */
internal fun dueText(millis: Long): String = DateFormat.getDateInstance().apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))

@Composable
fun MilestonesScreen(repository: String, main: MainViewModel) {
    val web = "${Hosts.web}/$repository/milestones"
    val model: LoadModel<List<MilestoneInfo>> = viewModel(key = "issues:milestones:$repository") { LoadModel { IssuesStore.loadMilestones(repository, it) } }
    val writable = canWrite(repository)
    // 0 = a new one
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Int?>(null) }
    var known by remember { mutableStateOf(emptyList<MilestoneInfo>()) }
    ScreenScaffold(
        stringResource(R.string.issues_milestones), main, subtitle = repository,
        actions = { IconButton(onClick = { main.webLink = web }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
        floatingActionButton = { if (writable) NewButton(R.string.issues_milestone_new) { editing = 0 } },
    ) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) { loaded ->
            val changes = ownChanges(repository, model.loadedAt ?: 0)
            // open ones first, the next due on top
            val all = remember(loaded, changes) { loaded.withMilestones(changes).sortedWith(compareBy({ !it.open }, { it.dueOn ?: Long.MAX_VALUE }, { it.title })) }
            LaunchedEffect(all) { known = all }
            Column(Modifier.fillMaxSize()) {
                Waiting(repository) { it is Change.SaveMilestone || it is Change.OpenMilestone || it is Change.DeleteMilestone }
                if (all.isEmpty()) EmptyState(IssueIcons.Milestone, stringResource(R.string.issues_milestones_none), stringResource(R.string.issues_milestones_none_text))
                else {
                    val list = rememberLazyListState()
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = listEnd(if (writable) 96.dp else 24.dp, top = 4.dp)) {
                            itemsIndexed(all, key = { _, it -> it.number }) { index, m ->
                                MilestoneRow(
                                    m, writable && m.number > 0, Modifier.readable().grouped(index, all.size),
                                    onOpen = { main.navigate(IssuesFeature.screen(repository, "issues", issuesOf(m))) },
                                    onEdit = { editing = m.number },
                                    onToggle = {
                                        IssuesStore.change(
                                            Change.OpenMilestone(repository, m.number, !m.open),
                                            if (m.open) R.string.issues_snack_milestone_closed else R.string.issues_snack_milestone_reopened, listOf(m.title),
                                        )
                                    },
                                    onDelete = { deleting = m.number },
                                )
                            }
                        }
                        ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current + if (writable) 72.dp else 0.dp))
                    }
                }
            }
        }
    }
    editing?.let { n -> MilestoneSheet(repository, known.firstOrNull { it.number == n }, known) { editing = null } }
    known.firstOrNull { it.number == deleting }?.let { m ->
        ConfirmDialog(
            stringResource(R.string.issues_milestone_delete, m.title), stringResource(R.string.issues_milestone_delete_text), stringResource(R.string.issues_delete),
            onConfirm = { deleting = null; IssuesStore.change(Change.DeleteMilestone(repository, m.number, m.title), R.string.issues_snack_milestone_deleted, listOf(m.title)) },
            onDismiss = { deleting = null }, danger = true,
        )
    }
}

@Composable
private fun MilestoneRow(m: MilestoneInfo, writable: Boolean, modifier: Modifier, onOpen: () -> Unit, onEdit: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.clickable(onClick = onOpen).padding(start = 16.dp, end = if (writable) 4.dp else 16.dp, top = 12.dp, bottom = 12.dp)) {
        Icon(IssueIcons.Milestone, null, Modifier.padding(top = 2.dp).size(20.dp), tint = if (m.open) LocalStateColors.current.open else colors.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Emoji.replace(m.title), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // due today is not late yet
            val late = m.open && m.dueOn != null && m.dueOn + DAY < System.currentTimeMillis()
            val due = m.dueOn?.let { stringResource(if (late) R.string.issues_overdue else R.string.issues_due, dueText(it)) }
            Text(
                if (!m.open) stringResource(R.string.issues_milestone_closed) else due ?: stringResource(R.string.issues_no_due),
                style = MaterialTheme.typography.labelMedium, color = if (late) colors.error else colors.onSurfaceVariant,
            )
            if (m.description.isNotBlank()) Text(Emoji.replace(m.description), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val total = m.openIssues + m.closedIssues
            if (total > 0) {
                LinearProgressIndicator(progress = { m.closedIssues.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 12.dp), drawStopIndicator = {})
                Text(
                    pluralStringResource(R.plurals.issues_milestone_progress, total, m.closedIssues, total),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                )
            }
        }
        if (writable) RowMenu(m.title) { close ->
            DropdownMenuItem(text = { Text(stringResource(R.string.issues_edit)) }, onClick = { close(); onEdit() })
            DropdownMenuItem(text = { Text(stringResource(if (m.open) R.string.issues_close_short else R.string.issues_reopen_short)) }, onClick = { close(); onToggle() })
            DropdownMenuItem(text = { Text(stringResource(R.string.issues_delete), color = MaterialTheme.colorScheme.error) }, onClick = { close(); onDelete() })
        }
    }
}

private const val DAY = 24 * 60 * 60_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MilestoneSheet(repository: String, milestone: MilestoneInfo?, all: List<MilestoneInfo>, onDismiss: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(milestone?.title.orEmpty()) }
    var about by rememberSaveable { mutableStateOf(milestone?.description.orEmpty()) }
    var due by rememberSaveable { mutableStateOf(milestone?.dueOn) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val taken = all.any { it.number != milestone?.number && it.title.equals(title.trim(), ignoreCase = true) }
    FormSheet(
        stringResource(if (milestone == null) R.string.issues_milestone_new else R.string.issues_milestone_edit), onDismiss,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            Button(enabled = title.isNotBlank() && !taken, onClick = {
                IssuesStore.change(
                    Change.SaveMilestone(repository, milestone?.number, title.trim(), about.trim(), due),
                    if (milestone == null) R.string.issues_snack_milestone_created else R.string.issues_snack_milestone_changed, listOf(title.trim()),
                )
                onDismiss()
            }) { Text(stringResource(if (milestone == null) R.string.issues_create else R.string.issues_save)) }
        },
    ) {
        OutlinedTextField(
            title, { title = it.oneLine() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.issues_milestone_title)) }, isError = taken,
            supportingText = if (taken) ({ Text(stringResource(R.string.issues_milestone_taken)) }) else null,
        )
        OutlinedTextField(about, { about = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.issues_about)) }, minLines = 2, maxLines = 6)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AssistChip(
                onClick = { picking = true }, label = { Text(due?.let { stringResource(R.string.issues_due, dueText(it)) } ?: stringResource(R.string.issues_due_pick)) },
                leadingIcon = { Icon(IssueIcons.Milestone, null, Modifier.size(18.dp)) },
            )
            if (due != null) TextButton(onClick = { due = null }) { Text(stringResource(R.string.issues_due_remove)) }
        }
    }
    if (picking) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = due)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(enabled = picker.selectedDateMillis != null, onClick = { due = picker.selectedDateMillis; picking = false }) { Text(stringResource(R.string.issues_save)) } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(picker, Modifier.verticalScroll(rememberScrollState())) }
    }
}

/** 8 in the morning UTC is the same day where GitHub does its counting */
internal fun dueOn(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString() + "T08:00:00Z"

/** a closed one is done, there is nothing left open to show */
private fun issuesOf(m: MilestoneInfo) = (if (m.open) "is:open " else "") + "milestone:\"${m.title}\""

/** a link names the number, the list of issues needs the title */
@Composable
fun MilestoneIssues(repository: String, number: Int, main: MainViewModel) {
    val web = "${Hosts.web}/$repository/milestone/$number"
    val model: LoadModel<MilestoneInfo> = viewModel(key = "issues:milestone:$repository:$number") { LoadModel { IssuesStore.loadMilestone(repository, number, it) } }
    val state by model.state.collectAsState()
    state.loaded?.value?.let { return IssueListScreen(repository, issuesOf(it), main) }
    ScreenScaffold(stringResource(R.string.issues_milestone), main, subtitle = repository) { padding ->
        Loadable(model, Modifier.underBars(padding), onWeb = { main.webLink = web }) {}
    }
}
