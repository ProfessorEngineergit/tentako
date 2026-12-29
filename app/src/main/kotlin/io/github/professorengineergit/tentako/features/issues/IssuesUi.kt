package io.github.professorengineergit.tentako.features.issues

import android.content.ClipData
import android.content.ClipboardManager
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.PillField
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.lowWindow
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException

/** a comfortable line length, in the middle on wide windows */
internal fun Modifier.readable(): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = 840.dp).fillMaxWidth()

@Composable
fun Avatar(person: Person, size: Dp = 24.dp, profile: Boolean = false) =
    io.github.professorengineergit.tentako.features.repos.Avatar(person.login, person.avatarUrl.ifBlank { null }, size, profile = profile)

fun labelColor(hex: String): Color = runCatching { Color("#$hex".toColorInt()) }.getOrDefault(Color.Gray)

/** GitHub gives issue type colours as names (red, blue...) */
fun typeColor(name: String): Color = when (name.lowercase()) {
    "red" -> Color(0xFFCF222E)
    "orange" -> Color(0xFFBC4C00)
    "yellow" -> Color(0xFF9A6700)
    "green" -> Color(0xFF1A7F37)
    "blue" -> Color(0xFF0969DA)
    "purple" -> Color(0xFF8250DF)
    "pink" -> Color(0xFFBF3989)
    else -> labelColor(name.ifBlank { "59636E" })
}

fun copyText(text: String, label: String = "text") {
    AppGraph.context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    Snacks.show(Snack(R.string.issues_copied))
}

@Composable
fun MarkdownEditor(text: String, onText: (String) -> Unit, placeholder: String, repository: String, modifier: Modifier = Modifier, minLines: Int = 8, onWeb: (() -> Unit)? = null) {
    var preview by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                Text(stringResource(R.string.write))
            }
            SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                Text(stringResource(R.string.preview))
            }
        }
        if (preview) {
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(vertical = 8.dp)) {
                if (text.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else MarkdownText(text, translate = false)
            }
        } else {
            MarkdownField(text, onText, placeholder, repository, minLines = minLines, onWeb = onWeb)
        }
    }
}

/** refused by GitHub, or waiting for a connection */
@Composable
fun PendingCard(items: List<Pair<Outbox.Pending, Change>>, modifier: Modifier = Modifier) {
    val failed = items.filter { it.first.error != null }
    val waiting = items.size - failed.size
    if (items.isEmpty()) return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (waiting > 0) {
                Text(
                    androidx.compose.ui.res.pluralStringResource(R.plurals.issues_pending_changes, waiting, waiting),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            failed.forEach { (item, change) ->
                Text(stringResource(R.string.issues_not_sent, stringResource(changeText(change)), item.error.orEmpty()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                Row {
                    TextButton(onClick = { IssuesStore.retry(item.id) }) { Text(stringResource(R.string.retry)) }
                    TextButton(onClick = { IssuesStore.discard(item.id) }) { Text(stringResource(R.string.issues_discard)) }
                }
            }
        }
    }
}

@StringRes
internal fun changeText(change: Change): Int = when (change) {
    is Change.SetLabels, is Change.AddLabels, is Change.RemoveLabel -> R.string.issues_labels
    is Change.SetAssignees, is Change.AddAssignees, is Change.RemoveAssignees -> R.string.issues_assignees
    is Change.SetMilestone -> R.string.issues_milestone
    is Change.SetType -> R.string.issues_type
    is Change.SetStatus -> R.string.issues_status
    is Change.Lock -> R.string.issues_lock
    is Change.Unlock -> R.string.issues_unlock
    is Change.Subscribe -> R.string.issues_notify_me
    is Change.Pin -> if (change.pinned) R.string.issues_pin else R.string.issues_unpin
    is Change.SubIssue -> R.string.issues_sub_issue
    is Change.BlockedBy -> R.string.issues_blocked_by
    is Change.React -> R.string.issues_react
    is Change.EditThread -> R.string.issues_edit_thread
    is Change.EditComment -> R.string.issues_edit_comment
    is Change.DeleteComment -> R.string.issues_delete
    is Change.Minimize -> if (change.reason != null) R.string.issues_hide else R.string.issues_unhide
    is Change.Close -> when (change.reason) {
        "completed" -> R.string.issues_close_completed
        "not_planned" -> R.string.issues_close_not_planned
        "duplicate" -> R.string.issues_close_duplicate
        else -> R.string.issues_close_short
    }
    is Change.Reopen -> R.string.issues_reopen_short
    is Change.Transfer -> R.string.issues_transfer
    is Change.DeleteIssue -> R.string.issues_delete_issue
    is Change.Unduplicate -> R.string.issues_unmark_duplicate
    is Change.Create -> R.string.issues_new
    is Change.SaveLabel -> if (change.was == null) R.string.issues_label_new else R.string.issues_label_edit
    is Change.DeleteLabel -> R.string.issues_label_remove
    is Change.SaveMilestone -> if (change.milestone == null) R.string.issues_milestone_new else R.string.issues_milestone_edit
    is Change.OpenMilestone -> R.string.issues_milestone_edit
    is Change.DeleteMilestone -> R.string.issues_milestone_remove
}

/** for anything big or hard to undo */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, enabled: Boolean = true, danger: Boolean = false, extra: @Composable () -> Unit = {}) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text)
                extra()
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm, enabled = enabled,
                colors = if (danger) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** items load on open. [multi]: apply with the button, otherwise on tap */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> PickerSheet(
    title: String,
    load: suspend () -> List<T>,
    key: (T) -> String,
    text: (T) -> String,
    selected: Set<String>,
    multi: Boolean,
    onDone: (List<T>) -> Unit,
    onDismiss: () -> Unit,
    /** keeps chosen values the loaded list lacks (beyond the page limit, no longer assignable) */
    missing: (String) -> T? = { null },
    /** something else than what is listed, by its name */
    typed: ((String) -> T)? = null,
    none: String? = null,
    onNone: () -> Unit = {},
    leading: @Composable (T) -> Unit = {},
    supporting: (T) -> String? = { null },
    /** as many as [load] gets at most */
    limit: Int = Int.MAX_VALUE,
) {
    var items by remember { mutableStateOf<List<T>?>(null) }
    var failure by remember { mutableStateOf<io.github.professorengineergit.tentako.ui.Problem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable(stateSaver = listSaver<Set<String>, String>({ it.toList() }, { it.toSet() })) { mutableStateOf(selected) }
    // on a phone's side, with the keyboard open, every line counts
    val low = lowWindow()
    val context = LocalContext.current
    val problemText = failure
    LaunchedEffect(attempt) {
        failure = null
        try {
            items = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e.problem(context)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val field: @Composable (Modifier) -> Unit = { modifier ->
            PillField(
                value = query, onValueChange = { query = it }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = if (low) title else stringResource(R.string.issues_filter_items), modifier = modifier,
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (low) field(Modifier.weight(1f)) else Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (multi) {
                    Button(onClick = {
                        val loaded = items.orEmpty()
                        val have = loaded.map(key).toSet()
                        onDone(loaded.filter { key(it) in chosen } + chosen.filter { it !in have }.mapNotNull(missing))
                    }, enabled = items != null) {
                        Text(stringResource(R.string.issues_apply))
                    }
                }
            }
            if (!low) field(Modifier.fillMaxWidth())
        }
        val list = items
        when {
            list == null && problemText != null -> Column(Modifier.padding(20.dp)) {
                Text(problemText.message(), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
            }
            list == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> {
                val shown = list.filter { query.isBlank() || text(it).contains(query.trim(), ignoreCase = true) }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                    if (none != null && query.isBlank()) {
                        item {
                            ListItem(
                                headlineContent = { Text(none) },
                                leadingContent = { RadioButton(selected = chosen.isEmpty(), onClick = null) },
                                modifier = Modifier.clickable(role = Role.RadioButton) { onNone() },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            )
                        }
                    }
                    val name = query.trim()
                    if (typed != null && name.isNotEmpty() && ' ' !in name && shown.none { key(it).equals(name, true) }) item(key = " typed") {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.issues_use_typed, name)) },
                            leadingContent = { Icon(Icons.Filled.Search, null) },
                            modifier = Modifier.clickable(role = Role.Button) { onDone(listOf(typed(name))) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    } else if (shown.isEmpty()) {
                        item { Text(stringResource(R.string.issues_nothing_found), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(shown, key = { key(it) }) { item ->
                        val k = key(item)
                        val on = k in chosen
                        ListItem(
                            headlineContent = { Text(text(item)) },
                            supportingContent = supporting(item)?.takeIf { it.isNotBlank() }?.let { s -> { Text(s, maxLines = 2) } },
                            leadingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (multi) Checkbox(checked = on, onCheckedChange = null) else RadioButton(selected = on, onClick = null)
                                    leading(item)
                                }
                            },
                            modifier = Modifier.clickable(role = if (multi) Role.Checkbox else Role.RadioButton) {
                                if (multi) chosen = if (on) chosen - k else chosen + k else onDone(listOf(item))
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                    if (list.size >= limit) item {
                        Text(stringResource(R.string.issues_picker_more, limit), Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun Dot(color: Color, size: Dp = 14.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}
