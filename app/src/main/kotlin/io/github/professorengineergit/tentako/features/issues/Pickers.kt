package io.github.professorengineergit.tentako.features.issues

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R

enum class Picker { LABELS, ASSIGNEES, MILESTONE, TYPE, AUTHOR }

@Composable
fun LabelPicker(repository: String, selected: Set<String>, onDone: (List<LabelInfo>) -> Unit, onDismiss: () -> Unit) = PickerSheet(
    title = stringResource(R.string.issues_labels),
    load = { IssuesStore.labels(repository) },
    key = { it.name }, text = { it.name }, selected = selected, multi = true,
    onDone = onDone, onDismiss = onDismiss, missing = { LabelInfo(it, "888888") },
    leading = { Dot(labelColor(it.color)) }, supporting = { it.description }, limit = 500,
)

@Composable
fun AssigneePicker(repository: String, selected: Set<String>, onDone: (List<Person>) -> Unit, onDismiss: () -> Unit) = PickerSheet(
    title = stringResource(R.string.issues_assignees),
    load = {
        // viewer first, self-assigning is the common case
        val me = IssuesStore.viewer.value
        IssuesStore.assignable(repository).sortedBy { if (it.login == me) 0 else 1 }
    },
    key = { it.login }, text = { it.login }, selected = selected, multi = true,
    onDone = onDone, onDismiss = onDismiss, missing = { Person(it) },
    leading = { Avatar(it, 28.dp) }, limit = 300,
)

/** one person to filter by, null = anyone. Authors can be anybody, so a name that is not listed works too */
@Composable
fun PersonPicker(repository: String, title: String, selected: String?, first: List<String>, any: String, onDismiss: () -> Unit, onPick: (String?) -> Unit) = PickerSheet(
    title = title,
    load = { (first.map { Person(it) } + IssuesStore.assignable(repository)).groupBy { it.login }.map { (_, same) -> same.last() } },
    key = { it.login }, text = { it.login }, selected = setOfNotNull(selected), multi = false,
    onDone = { onPick(it.firstOrNull()?.login) }, onDismiss = onDismiss, typed = { Person(it) },
    none = any, onNone = { onPick(null) }, leading = { Avatar(it, 28.dp) },
)

@Composable
fun MilestonePicker(repository: String, selected: Int?, onDone: (MilestoneInfo?) -> Unit, onDismiss: () -> Unit) {
    val dueFormat = stringResource(R.string.issues_due)
    PickerSheet(
        title = stringResource(R.string.issues_milestone),
        load = { IssuesStore.milestones(repository) },
        key = { it.number.toString() }, text = { it.title }, selected = setOfNotNull(selected?.toString()), multi = false,
        onDone = { onDone(it.firstOrNull()) }, onDismiss = onDismiss,
        none = stringResource(R.string.issues_no_milestone), onNone = { onDone(null) },
        supporting = { m -> m.dueOn?.let { dueFormat.format(java.text.DateFormat.getDateInstance().format(java.util.Date(it))) } }, limit = 200,
    )
}

@Composable
fun TypePicker(repository: String, known: List<IssueTypeInfo>, selected: String?, onDone: (IssueTypeInfo?) -> Unit, onDismiss: () -> Unit) = PickerSheet(
    title = stringResource(R.string.issues_type),
    load = { known.ifEmpty { IssuesStore.types(repository) } },
    key = { it.name }, text = { it.name }, selected = setOfNotNull(selected), multi = false,
    onDone = { onDone(it.firstOrNull()) }, onDismiss = onDismiss,
    none = stringResource(R.string.issues_no_type), onNone = { onDone(null) },
    leading = { Dot(typeColor(it.color)) }, supporting = { it.description },
)
