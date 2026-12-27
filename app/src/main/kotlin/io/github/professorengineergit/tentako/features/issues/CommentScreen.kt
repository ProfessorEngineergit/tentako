package io.github.professorengineergit.tentako.features.issues

import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Demo
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.timeText

val HideReasons = listOf(
    "OFF_TOPIC" to R.string.issues_hide_off_topic,
    "OUTDATED" to R.string.issues_hide_outdated,
    "RESOLVED" to R.string.issues_hide_resolved,
    "DUPLICATE" to R.string.issues_hide_duplicate,
    "SPAM" to R.string.issues_hide_spam,
    "ABUSE" to R.string.issues_hide_abuse,
)

/** [ref] = comment id, or "i<index>" for demo comments */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CommentScreen(repository: String, number: Int, ref: String, mode: String?, main: MainViewModel) {
    val context = LocalContext.current
    val demo = AppGraph.session.demo
    val model = viewModel(key = "issues:comment:$repository#$number:$ref") {
        LoadModel(autoLoad = false) { refresh ->
            if (demo) {
                val index = ref.removePrefix("i").toIntOrNull() ?: 0
                val raw = Demo.thread(repository, number, null).comments.getOrNull(index)?.let {
                    IssuesParsing.RawComment(it.id, it.author, it.body, it.createdAt, "${Hosts.web}/$repository/issues/$number", "")
                } ?: error("No such comment")
                Loaded(raw, System.currentTimeMillis(), null)
            } else AppGraph.api.read("/repos/$repository/issues/comments/${ref.toLong()}", refresh) { IssuesParsing.parseComment(it) }
            // an edit starts from what is on GitHub now
        }.also { it.load(refresh = mode == "edit") }
    }
    val state by model.state.collectAsStateWithLifecycle()
    val own by remember { OwnChanges.flow }.collectAsState(OwnChanges.now)
    // a box ticked here shows at once
    val comment = state.loaded?.let { loaded ->
        val edit = own.since(loaded.fetchedAt).mapNotNull { Change.fromTag(it.tag) as? Change.EditComment }.lastOrNull { it.commentId == loaded.value.id && it.repository == repository }
        if (edit == null || demo) loaded.value else loaded.value.copy(body = edit.body)
    }
    val problem = state.problem
    LaunchedEffect(Unit) {
        IssuesStore.loadViewer()
        if (IssuesStore.currentMeta(repository, number) == null) IssuesStore.loadMeta(repository, number, refresh = false)
    }
    val metaState by remember { IssuesStore.meta(repository, number) }.collectAsState(IssuesStore.MetaState())
    val viewer by IssuesStore.viewer.collectAsState()
    var editing by rememberSaveable { mutableStateOf(mode == "edit") }
    var deleting by rememberSaveable { mutableStateOf(mode == "delete") }
    var hiding by rememberSaveable { mutableStateOf(mode == "hide") }

    ScreenScaffold(stringResource(if (editing) R.string.issues_edit_comment else R.string.issues_comment), main, subtitle = "$repository #$number") { padding ->
        val c = comment
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                c == null && problem != null -> EmptyState(TentakoIcons.CloudOff, problem.message(), action = stringResource(R.string.retry)) { model.load(refresh = true) }
                c == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                editing -> CommentEditor(repository, number, c, onWeb = { main.webLink = it }) { saved -> if (saved) main.back() else editing = false }
                else -> {
                    val meta = metaState.loaded?.value
                    val extra = meta?.comments?.get(c.id)
                    val own = c.author == viewer
                    val canHide = extra?.canMinimize ?: (meta?.permission?.canTriage == true)
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readable().padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(Change.avatarOf(c.author), 28.dp, profile = true)
                            Text(c.author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                            Text(" · " + timeText(c.createdAt), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (extra?.minimized == true) {
                            Text(
                                stringResource(R.string.issues_hidden_as, hideReasonText(extra.minimizedReason)),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        MarkdownText(c.body, ticks = rememberTicks(repository, number, c.id, c.author, c.body))
                        when {
                            extra != null && meta != null -> ReactionBar(extra.reactions, enabled = !meta.locked || meta.permission.canWrite, showAll = true) { r, add ->
                                IssuesStore.change(
                                    Change.React(repository, number, extra.nodeId, c.id, r, add),
                                    if (add) R.string.issues_snack_reacted else R.string.issues_snack_unreacted, undo = false,
                                )
                            }
                            metaState.loading || (meta == null && !metaState.failed) -> LoadingIndicator(Modifier.padding(4.dp))
                            else -> Text(stringResource(R.string.issues_reactions_unavailable), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ActionRow(TentakoIcons.Discussion, stringResource(R.string.issues_quote_reply)) {
                            IssueActions.quote(repository, number, c.body, c.body)
                            main.back()
                        }
                        ActionRow(TentakoIcons.Copy, stringResource(R.string.issues_copy_text)) { copyText(c.body) }
                        ActionRow(RepoIcons.Link, stringResource(R.string.copy_link)) { copyText(c.url, "link") }
                        if (own) {
                            ActionRow(Icons.Outlined.Edit, stringResource(R.string.issues_edit)) { editing = true }
                            ActionRow(Icons.Outlined.Delete, stringResource(R.string.issues_delete), danger = true) { deleting = true }
                        }
                        if (canHide && extra != null) {
                            if (extra.minimized) ActionRow(RepoIcons.Eye, stringResource(R.string.issues_unhide)) {
                                IssuesStore.change(Change.Minimize(repository, number, c.id, extra.nodeId, null), R.string.issues_snack_unhidden)
                            } else ActionRow(RepoIcons.EyeOff, stringResource(R.string.issues_hide)) { hiding = true }
                        }
                        if (!own) ActionRow(Icons.Outlined.Warning, stringResource(R.string.issues_report)) { main.webLink = IssueActions.reportUrl(c.url, c.author) }
                    }
                    if (deleting) {
                        ConfirmDialog(
                            stringResource(R.string.issues_delete_comment_title),
                            stringResource(R.string.issues_delete_comment_text, "$repository #$number"),
                            stringResource(R.string.issues_delete),
                            onConfirm = {
                                deleting = false
                                IssuesStore.change(Change.DeleteComment(repository, number, c.id), R.string.issues_snack_comment_deleted)
                                main.back()
                            },
                            onDismiss = { deleting = false }, danger = true,
                        )
                    }
                    if (hiding && extra != null) HideDialog(onDismiss = { hiding = false }) { reason ->
                        hiding = false
                        IssuesStore.change(Change.Minimize(repository, number, c.id, extra.nodeId, reason), R.string.issues_snack_hidden)
                    }
                }
            }
        }
    }
}

@Composable
fun hideReasonText(reason: String?): String {
    val match = HideReasons.firstOrNull { it.first.equals(reason?.replace(' ', '_')?.replace('-', '_'), ignoreCase = true) }
    return match?.let { stringResource(it.second) } ?: reason.orEmpty().lowercase()
}

@Composable
private fun ActionRow(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) },
        leadingContent = { Icon(icon, null, tint = if (danger) MaterialTheme.colorScheme.error else LocalContentColor.current) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun HideDialog(onDismiss: () -> Unit, onHide: (String) -> Unit) {
    var reason by remember { mutableStateOf(HideReasons.first().first) }
    ConfirmDialog(
        stringResource(R.string.issues_hide_title), stringResource(R.string.issues_hide_text), stringResource(R.string.issues_hide),
        onConfirm = { onHide(reason) }, onDismiss = onDismiss,
    ) {
        Column {
            HideReasons.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = reason == value, role = Role.RadioButton) { reason = value }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = reason == value, onClick = null)
                    Text(stringResource(label), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/** what is typed, next to GitHub's version. Lives as a draft until saved */
private class CommentEdit(val comment: IssuesParsing.RawComment) {
    private val key = EditDrafts.comment(comment.id)
    var text by mutableStateOf(AppGraph.drafts.get(key).ifEmpty { comment.body })
    val changed: Boolean get() = text.trim() != comment.body.trim()
    var restored by mutableStateOf(changed)
    private var done = false

    fun keep() {
        if (!done) AppGraph.drafts.put(key, if (changed) text else "")
    }

    fun drop() {
        done = true
        AppGraph.drafts.put(key, "")
    }

    fun restore(text: String) = AppGraph.drafts.put(key, text)
}

@Composable
private fun CommentEditor(repository: String, number: Int, comment: IssuesParsing.RawComment, onWeb: (String) -> Unit, onDone: (saved: Boolean) -> Unit) {
    val edit = remember(comment) { CommentEdit(comment) }
    KeepDraft(edit.text) { edit.keep() }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).readable().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (edit.restored) DraftNotice(onStartOver = {
            val text = edit.text
            edit.text = comment.body
            edit.restored = false
            draftDiscarded { edit.text = text; edit.restore(text) }
        })
        MarkdownEditor(edit.text, { edit.text = it }, stringResource(R.string.comment_placeholder), repository, onWeb = { edit.keep(); onWeb(comment.url) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                val text = edit.text
                val changed = edit.changed
                edit.drop()
                if (changed) draftDiscarded { edit.restore(text) }
                onDone(false)
            }) { Text(stringResource(R.string.cancel)) }
            Button(onClick = {
                IssuesStore.change(Change.EditComment(repository, number, comment.id, edit.text.trim()), R.string.issues_snack_comment_saved)
                edit.drop()
                onDone(true)
            }, enabled = edit.text.isNotBlank() && edit.changed) { Text(stringResource(R.string.issues_save)) }
        }
    }
}
