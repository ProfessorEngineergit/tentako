package io.github.professorengineergit.tentako.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.Action
import io.github.professorengineergit.tentako.features.Features
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailScreen(model: DetailViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val thread = state.loaded?.value
    val webUrl = thread?.webUrl ?: "https://github.com/${model.repository}/issues/${model.number}"
    var composing by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Outbox.Kind?>(null) }
    val draft = remember(composing) { AppGraph.drafts.get(model.draftKey) }
    var sheet by remember { mutableStateOf<Action?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { main.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = {
                    Text("${model.repository} #${model.number}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    IconButton(onClick = { main.webLink = webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }
                    IconButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, webUrl)
                        context.startActivity(Intent.createChooser(send, null))
                    }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            val current = state.state
                            if (thread != null && current != null) {
                                if (current == ItemState.OPEN || current == ItemState.DRAFT) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.close_completed)) }, onClick = {
                                        menu = false
                                        if (thread.isPullRequest) confirm = Outbox.Kind.CLOSE else model.change(Outbox.Kind.CLOSE)
                                    })
                                    if (!thread.isPullRequest) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.close_not_planned)) }, onClick = {
                                            menu = false
                                            model.change(Outbox.Kind.CLOSE_NOT_PLANNED)
                                        })
                                    }
                                } else if (current != ItemState.MERGED) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.reopen)) }, onClick = {
                                        menu = false
                                        model.change(Outbox.Kind.REOPEN)
                                    })
                                }
                            }
                            thread?.let { t ->
                                Features.all.flatMap { it.threadActions(t) }.forEach { action ->
                                    DropdownMenuItem(text = { Text(stringResource(action.label)) }, onClick = {
                                        menu = false
                                        if (action.sheet != null) sheet = action else action.run(main)
                                    })
                                }
                            }
                            DropdownMenuItem(text = { Text(stringResource(R.string.copy_link)) }, onClick = {
                                menu = false
                                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", webUrl))
                            })
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (thread != null) {
                Surface(tonalElevation = 3.dp, modifier = Modifier.navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().clickable { composing = true }.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (draft.isBlank()) stringResource(R.string.write_comment) else stringResource(R.string.continue_draft),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && thread != null, onRefresh = { model.load(refresh = true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                thread == null && state.problem != null -> EmptyState(
                    TentakoIcons.CloudOff, state.problem!!.message(), stringResource(R.string.not_saved_yet),
                    stringResource(R.string.retry),
                ) { model.load(refresh = true) }
                thread == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            StaleBanner(state.loaded?.stale, state.loaded?.fetchedAt)
                            Text(thread.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatePill(state.state ?: thread.state, thread.isPullRequest)
                                Text(
                                    stringResource(R.string.opened_by, thread.author, timeText(thread.createdAt)),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 10.dp),
                                )
                            }
                            if (thread.labels.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    thread.labels.forEach { LabelChip(it.name, it.color) }
                                }
                            }
                            if (thread.body.isNotBlank()) MarkdownText(thread.body) else Text(
                                stringResource(R.string.no_description), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // PR details, assignees, checks etc. come from the features
                        Features.all.forEach { it.ThreadSection(thread, main) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    items(thread.comments) { comment ->
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(comment.author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    " · " + timeText(comment.createdAt), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                                )
                                CommentMenu(Features.all.flatMap { it.commentActions(thread, comment) }, main) { sheet = it }
                            }
                            MarkdownText(comment.body)
                            Features.all.forEach { it.CommentFooter(thread, comment, main) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    items(state.pending, key = { it.id }) { pending -> PendingComment(pending, model) }
                }
            }
        }
    }

    sheet?.let { action -> ActionSheet(action) { sheet = null } }
    if (composing) Composer(model, onDismiss = { composing = false }, onUploadOnWeb = { main.webLink = webUrl })
    confirm?.let { kind ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.confirm_close_pr)) },
            text = { Text(stringResource(R.string.confirm_close_pr_text, "${model.repository} #${model.number}")) },
            confirmButton = { TextButton(onClick = { model.change(kind); confirm = null }) { Text(stringResource(R.string.close_pr)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** our comment that isn't on GitHub yet */
@Composable
private fun PendingComment(item: Outbox.Pending, model: DetailViewModel) {
    val online by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                when {
                    item.error != null -> stringResource(R.string.pending_failed, item.error)
                    !online.online -> stringResource(R.string.pending_offline)
                    item.notBefore > System.currentTimeMillis() -> stringResource(R.string.pending_soon)
                    else -> stringResource(R.string.pending_sending)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (item.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MarkdownText(item.body.orEmpty())
            Row {
                if (item.error != null) TextButton(onClick = { model.retry(item.id) }) { Text(stringResource(R.string.retry)) }
                TextButton(onClick = { model.discard(item) }) { Text(stringResource(R.string.back_to_draft)) }
            }
        }
    }
}

/** draft is saved while typing; send is undoable for a few seconds */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Composer(model: DetailViewModel, onDismiss: () -> Unit, onUploadOnWeb: () -> Unit) {
    val drafts = AppGraph.drafts
    var text by rememberSaveable { mutableStateOf(drafts.get(model.draftKey)) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var attach by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(text) {
        delay(300)
        drafts.put(model.draftKey, text)
    }
    ModalBottomSheet(
        onDismissRequest = {
            drafts.put(model.draftKey, text)
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.write))
                }
                SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.preview))
                }
            }
            if (preview) {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    if (text.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else MarkdownText(text)
                }
            } else {
                TextField(
                    shape = MaterialTheme.shapes.extraLarge, colors = softFieldColors(),
                    value = text, onValueChange = { text = it }, minLines = 6, maxLines = 14,
                    placeholder = { Text(stringResource(R.string.comment_placeholder)) }, modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { attach = true }) { Icon(TentakoIcons.Attach, stringResource(R.string.attach)) }
                Text(
                    if (text.isBlank()) "" else stringResource(R.string.draft_saved),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Button(onClick = { model.send(text); text = ""; onDismiss() }, enabled = text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.comment))
                }
            }
        }
    }
    if (attach) {
        // no upload API for apps, so explain and offer the two workarounds
        AlertDialog(
            onDismissRequest = { attach = false },
            title = { Text(stringResource(R.string.attach_title)) },
            text = { Text(stringResource(R.string.attach_text)) },
            confirmButton = {
                TextButton(onClick = {
                    attach = false
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("comment", text))
                    drafts.put(model.draftKey, text)
                    Snacks.show(Snack(R.string.copied_for_web))
                    onUploadOnWeb()
                }) { Text(stringResource(R.string.attach_on_web)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    attach = false
                    text += (if (text.isEmpty() || text.endsWith("\n")) "" else "\n") + "[](https://)"
                }) { Text(stringResource(R.string.attach_link)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionSheet(action: Action, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        action.sheet?.invoke(onDismiss)
    }
}

@Composable
private fun CommentMenu(actions: List<Action>, main: MainViewModel, onSheet: (Action) -> Unit) {
    if (actions.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.more), Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                DropdownMenuItem(text = { Text(stringResource(action.label)) }, onClick = {
                    open = false
                    if (action.sheet != null) onSheet(action) else action.run(main)
                })
            }
        }
    }
}
