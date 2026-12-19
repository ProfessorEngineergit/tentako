package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ManageScreen(repository: String, number: Int, mode: String, main: MainViewModel) {
    LaunchedEffect(Unit) { if (IssuesStore.currentMeta(repository, number) == null) IssuesStore.loadMeta(repository, number, refresh = false) }
    val state by remember { IssuesStore.meta(repository, number) }.collectAsState(IssuesStore.MetaState())
    val title = stringResource(
        when (mode) {
            "lock" -> R.string.issues_lock
            "transfer" -> R.string.issues_transfer
            "duplicate" -> R.string.issues_close_duplicate
            "unduplicate" -> R.string.issues_unmark_duplicate
            "delete" -> R.string.issues_delete_issue
            else -> R.string.issues_insert_reply
        },
    )
    ScreenScaffold(title, main, subtitle = "$repository #$number") { padding ->
        val meta = state.loaded?.value
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when {
                mode == "reply" -> SavedReplies(repository, number, main)
                meta == null && state.failed -> EmptyState(TentakoIcons.CloudOff, stringResource(R.string.issues_details_failed), action = stringResource(R.string.retry)) {
                    IssuesStore.loadMeta(repository, number, refresh = true)
                }
                meta == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp).widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (mode) {
                        "lock" -> LockForm(repository, number, main)
                        "transfer" -> TransferForm(repository, number, meta, main)
                        "duplicate" -> DuplicateForm(repository, number, meta, unmark = false, main)
                        "unduplicate" -> DuplicateForm(repository, number, meta, unmark = true, main)
                        "delete" -> DeleteForm(repository, number, meta, main)
                    }
                }
            }
        }
    }
}

private val LockReasons = listOf(
    null to R.string.issues_lock_no_reason,
    "off-topic" to R.string.issues_lock_off_topic,
    "too heated" to R.string.issues_lock_too_heated,
    "resolved" to R.string.issues_lock_resolved,
    "spam" to R.string.issues_lock_spam,
)

@Composable
private fun LockForm(repository: String, number: Int, main: MainViewModel) {
    var reason by rememberSaveable { mutableStateOf<String?>(null) }
    Text(stringResource(R.string.issues_lock_text, "$repository #$number"))
    Column {
        LockReasons.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().selectable(reason == value, role = Role.RadioButton) { reason = value }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = reason == value, onClick = null)
                Text(stringResource(label), Modifier.padding(start = 8.dp))
            }
        }
    }
    Button(onClick = {
        IssuesStore.change(Change.Lock(repository, number, reason), R.string.issues_snack_locked)
        main.back()
    }) {
        Icon(Icons.Filled.Lock, null)
        Text(stringResource(R.string.issues_lock), Modifier.padding(start = 8.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferForm(repository: String, number: Int, meta: ThreadMeta, main: MainViewModel) {
    val context = LocalContext.current
    var repos by remember { mutableStateOf<List<RepoChoice>?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<RepoChoice?>(null) }
    LaunchedEffect(attempt) {
        problem = null
        try {
            repos = if (AppGraph.session.demo) listOf(RepoChoice("example/ink", "demo-ink", false), RepoChoice("example/kelp", "demo-kelp", true))
            else AppGraph.api.readAll("/user/repos?sort=pushed&per_page=100", refresh = attempt > 0, maxPages = 3) { IssuesParsing.parseRepos(it) }.value
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.problem(context)
        }
    }
    Text(stringResource(R.string.issues_transfer_text))
    OutlinedTextField(
        value = query, onValueChange = { query = it }, singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) },
        placeholder = { Text(stringResource(R.string.issues_filter_items)) }, modifier = Modifier.fillMaxWidth(),
    )
    val list = repos
    when {
        list == null && problem != null -> {
            Text(problem!!.message(), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
        }
        list == null -> LoadingIndicator()
        else -> list.filter { it.fullName != repository && (query.isBlank() || it.fullName.contains(query.trim(), ignoreCase = true)) }.take(60).forEach { repo ->
            ListItem(
                headlineContent = { Text(repo.fullName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = if (repo.private) ({ Text(stringResource(R.string.issues_private)) }) else null,
                modifier = Modifier.clickable { target = repo },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
    target?.let { repo ->
        ConfirmDialog(
            stringResource(R.string.issues_transfer_confirm_title),
            stringResource(R.string.issues_transfer_confirm_text, "$repository #$number", repo.fullName),
            stringResource(R.string.issues_transfer),
            onConfirm = {
                target = null
                IssuesStore.change(Change.Transfer(repository, number, meta.nodeId, repo.nodeId, repo.fullName), R.string.issues_snack_transferred, listOf(repo.fullName))
                main.back()
            },
            onDismiss = { target = null },
        )
    }
}

@Composable
private fun DuplicateForm(repository: String, number: Int, meta: ThreadMeta, unmark: Boolean, main: MainViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    val other = text.trim().removePrefix("#").toIntOrNull()?.takeIf { it > 0 && it != number }
    var found by remember { mutableStateOf<Pair<String, String>?>(null) }
    var looking by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(false) }
    LaunchedEffect(other) {
        found = null
        missing = false
        if (other == null) return@LaunchedEffect
        delay(400)
        looking = true
        found = runCatching { IssuesStore.issueRef(repository, other) }.getOrNull()
        missing = found == null
        looking = false
    }
    Text(stringResource(if (unmark) R.string.issues_unmark_duplicate_text else R.string.issues_duplicate_text))
    OutlinedTextField(
        value = text, onValueChange = { text = it }, singleLine = true, label = { Text(stringResource(R.string.issues_duplicate_of)) },
        prefix = { Text("#") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
    )
    when {
        looking -> Text(stringResource(R.string.issues_looking), color = MaterialTheme.colorScheme.onSurfaceVariant)
        found != null -> Text("#$other ${found!!.second}", style = MaterialTheme.typography.titleSmall)
        missing -> Text(stringResource(R.string.issues_not_found_number), color = MaterialTheme.colorScheme.error)
    }
    val ready = other != null && found != null
    if (unmark) {
        Button(enabled = ready, onClick = {
            IssuesStore.change(Change.Unduplicate(repository, number, meta.nodeId, found!!.first), R.string.issues_snack_unmarked)
            main.back()
        }) { Text(stringResource(R.string.issues_unmark_duplicate)) }
    } else {
        Button(enabled = ready, onClick = {
            // the comment is what links them on GitHub
            IssuesStore.comment(repository, number, "Duplicate of #$other", R.string.issues_snack_marked_duplicate)
            IssuesStore.change(Change.Close(repository, number, "duplicate"), R.string.issues_snack_closed_duplicate)
            main.back()
        }) { Text(stringResource(R.string.issues_close_duplicate)) }
        OutlinedButton(enabled = ready, onClick = {
            IssuesStore.comment(repository, number, "Duplicate of #$other", R.string.issues_snack_marked_duplicate)
            main.back()
        }) { Text(stringResource(R.string.issues_mark_duplicate)) }
    }
}

@Composable
private fun DeleteForm(repository: String, number: Int, meta: ThreadMeta, main: MainViewModel) {
    var typed by rememberSaveable { mutableStateOf("") }
    if (meta.permission != Permission.ADMIN) {
        Text(stringResource(R.string.issues_delete_admin_only))
        return
    }
    Text(stringResource(R.string.issues_delete_text, "$repository #$number"), color = MaterialTheme.colorScheme.error)
    OutlinedTextField(
        value = typed, onValueChange = { typed = it }, singleLine = true,
        label = { Text(stringResource(R.string.issues_delete_type_number, number)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
    )
    Button(
        enabled = typed.trim().removePrefix("#") == number.toString(),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
        onClick = {
            IssuesStore.change(Change.DeleteIssue(repository, number, meta.nodeId), R.string.issues_snack_deleted, listOf("#$number"))
            // pops this and the deleted issue's screen
            main.back()
            main.back()
        },
    ) { Text(stringResource(R.string.issues_delete_issue)) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SavedReplies(repository: String, number: Int, main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    var remote by remember { mutableStateOf<List<Snippet>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            remote = IssuesStore.savedReplies()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            remote = emptyList()
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Text(stringResource(R.string.issues_reply_note), Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SectionTitle(stringResource(R.string.issues_saved_replies)) }
        val list = remote
        when {
            list == null -> item { LoadingIndicator(Modifier.padding(20.dp)) }
            failed -> item { Text(stringResource(R.string.issues_saved_replies_failed), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            list.isEmpty() -> item { Text(stringResource(R.string.issues_saved_replies_empty), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> items(list) { SnippetRow(it) { pick(repository, number, it, main) } }
        }
        item { SectionTitle(stringResource(R.string.issues_snippets)) }
        if (prefs.snippets.isEmpty()) item {
            Text(stringResource(R.string.issues_snippets_empty), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(prefs.snippets) { SnippetRow(it) { pick(repository, number, it, main) } }
        item {
            OutlinedButton(onClick = { main.navigate(IssuesFeature.screen("settings")) }, modifier = Modifier.padding(20.dp)) {
                Text(stringResource(R.string.issues_manage_snippets))
            }
        }
    }
}

private fun pick(repository: String, number: Int, snippet: Snippet, main: MainViewModel) {
    IssueActions.addToDraft(repository, number, snippet.body, R.string.issues_snack_reply_added)
    main.back()
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp))
}

@Composable
fun SnippetRow(snippet: Snippet, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(snippet.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(snippet.body, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
