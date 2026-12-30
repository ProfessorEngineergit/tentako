package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.text.selection.SelectionContainer
import io.github.professorengineergit.tentako.features.translate.translatedTitle
import io.github.professorengineergit.tentako.features.translate.TranslateLine
import io.github.professorengineergit.tentako.features.issues.placed
import io.github.professorengineergit.tentako.features.issues.FieldEdit
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Comment
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Thread
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Freshness
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.features.Action
import io.github.professorengineergit.tentako.features.Features
import io.github.professorengineergit.tentako.features.issues.AttachButton
import io.github.professorengineergit.tentako.features.issues.Change
import io.github.professorengineergit.tentako.features.issues.IssueActions
import io.github.professorengineergit.tentako.features.issues.IssueIcons
import io.github.professorengineergit.tentako.features.issues.IssuesFeature
import io.github.professorengineergit.tentako.features.issues.IssuesStore
import io.github.professorengineergit.tentako.features.issues.MarkdownField
import io.github.professorengineergit.tentako.features.issues.TaskProgress
import io.github.professorengineergit.tentako.features.issues.ThreadLabels
import io.github.professorengineergit.tentako.features.issues.ThreadMarks
import io.github.professorengineergit.tentako.features.issues.ThreadReactions
import io.github.professorengineergit.tentako.features.issues.copyText
import io.github.professorengineergit.tentako.features.issues.isFor
import io.github.professorengineergit.tentako.features.issues.readable
import io.github.professorengineergit.tentako.features.issues.rememberTicks
import io.github.professorengineergit.tentako.features.pulls.Change as PullChange
import io.github.professorengineergit.tentako.features.pulls.PullsOutbox
import io.github.professorengineergit.tentako.features.repos.Avatar
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.features.repos.profileTap
import io.github.professorengineergit.tentako.features.repos.shareText
import kotlinx.coroutines.launch

/** too low for a bar at the bottom, e.g. a phone on its side */
@Composable
internal fun lowWindow(): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp

/** comments and entries of the features by time, as (index of the comment or null, key of the entry or null) */
internal fun conversation(comments: List<Long>, entries: List<Pair<String, Long>>): List<Pair<Int?, String?>> {
    val rest = ArrayDeque(entries.sortedBy { it.second })
    return buildList {
        comments.forEachIndexed { i, at ->
            while (rest.isNotEmpty() && rest.first().second < at) add(null to rest.removeFirst().first)
            add(i to null)
        }
        rest.forEach { add(null to it.first) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailScreen(model: DetailViewModel, main: MainViewModel, focusComment: Long? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    KeepFresh(
        state.loaded?.fetchedAt, failed = state.loaded == null && state.problem != null, busy = state.loading,
        scopes = remember(model) { setOf(Freshness.thread(model.repository, model.number)) },
    ) { model.revalidate(it) }
    MarksRead(model.repository, model.number, state.loaded?.fetchedAt, answered = state.pending.any { it.kind == Outbox.Kind.COMMENT && it.error == null }) { model.revalidate(true) }
    val thread = state.loaded?.value
    val webUrl = thread?.webUrl ?: "${Hosts.web}/${model.repository}/issues/${model.number}"
    var composing by rememberSaveable { mutableStateOf(false) }
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Action?>(null) }
    // the one the tabs use
    val inbox: InboxViewModel = viewModel { InboxViewModel() }
    val inboxState by inbox.state.collectAsStateWithLifecycle()
    val entry = inboxState.entryOf(model.repository, model.number)
    var snoozing by rememberSaveable { mutableStateOf(false) }
    val low = lowWindow()
    val guest = AppGraph.session.guest
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val block = thread?.let { t -> Features.all.firstNotNullOfOrNull { it.commentBlock(t) } }

    // a quote is there to be answered
    val quoted by IssueActions.quoted.collectAsStateWithLifecycle()
    var focus by remember { mutableStateOf(false) }
    LaunchedEffect(quoted, block) {
        if (quoted != model.draftKey || thread == null) return@LaunchedEffect
        IssueActions.quoted.value = null
        if (block == null) { focus = true; composing = true } else Snacks.show(Snack(R.string.issues_snack_quoted))
    }

    var fab by remember { mutableStateOf(0.dp) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { main.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { ThreadPlace(model.repository, model.number, main) },
                actions = {
                    if (entry != null) IconButton(onClick = { inbox.done(entry); main.back() }) { Icon(TentakoIcons.Done, stringResource(R.string.action_done)) }
                    val snoozed = entry != null && inboxState.isSnoozed(entry)
                    ThreadMenu(
                        state, model, main, webUrl, onSheet = { sheet = it }, onConfirmClose = { confirmClose = true },
                        snooze = entry?.let { if (snoozed) R.string.threads_wake to { inbox.wake(listOf(it)) } else R.string.action_snooze to { snoozing = true } },
                    ) {
                        scope.launch { list.scrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }
                    }
                },
                scrollBehavior = scroll,
            )
        },
        // low windows keep their height for the text
        bottomBar = { MeasuredBar { if (thread != null && !low) CommentBar(model, block, guest) { if (guest) main.leaveGuest() else { focus = false; composing = true } } } },
        floatingActionButton = {
            MeasuredFab({ fab = it }) {
                if (thread != null && low && block == null && !guest) FloatingActionButton(onClick = { focus = false; composing = true }) {
                    Icon(Icons.Outlined.Edit, stringResource(R.string.write_comment))
                }
            }
        },
    ) { padding ->
        RefreshBox(
            isRefreshing = state.loading && thread != null, onRefresh = { model.load(refresh = true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val seed = if (thread == null) model.seed else null
            when {
                thread != null -> Conversation(state, thread, model, main, focusComment, block.takeIf { low }, low, fab, scroll.state, list) { sheet = it }
                // what the list knew, the rest follows
                seed != null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readable().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThreadTop(seed.title, state.state ?: seed.state, seed.isPullRequest == true)
                    if (seed.author != null) PostHeader(seed.author, seed.createdAt)
                    if (seed.labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        seed.labels.forEach { LabelChip(it.name, it.color) }
                    }
                    if (!seed.body.isNullOrBlank()) MarkdownText(seed.body)
                    val problem = state.problem
                    if (problem != null) Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(problem.message(), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { model.load(refresh = true) }) { Text(stringResource(R.string.retry)) }
                    } else Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { TentakoLoader() }
                }
                state.problem != null -> EmptyState(
                    TentakoIcons.CloudOff, state.problem!!.message(), stringResource(R.string.not_saved_yet),
                    stringResource(R.string.retry),
                ) { model.load(refresh = true) }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            }
        }
    }

    sheet?.let { action -> ActionSheet(action) { sheet = null } }
    if (composing) Composer(model, low, focus, onDismiss = { composing = false }, onUploadOnWeb = { main.webLink = webUrl })
    if (snoozing) SnoozeSheet(onDismiss = { snoozing = false }) { until ->
        snoozing = false
        entry?.let { inbox.snooze(it, until); main.back() }
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text(stringResource(R.string.confirm_close_pr)) },
        text = { Text(stringResource(R.string.confirm_close_pr_text, "${model.repository} #${model.number}")) },
        confirmButton = { TextButton(onClick = { model.change(Outbox.Kind.CLOSE); confirmClose = false }) { Text(stringResource(R.string.close_pr)) } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Repository and number first, the owner small below. Each leads to its own page, together they fill the height of the bar */
@Composable
private fun ThreadPlace(repository: String, number: Int, main: MainViewModel) {
    val owner = repository.substringBefore('/')
    @Composable
    fun Part(label: String, url: String, align: Alignment, content: @Composable () -> Unit) = Box(
        Modifier.heightIn(min = 32.dp).widthIn(min = 96.dp).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = label) { main.openLink(url) }.padding(horizontal = 4.dp),
        contentAlignment = align,
    ) { content() }
    Column {
        Part(stringResource(R.string.threads_open_repository), "${Hosts.web}/$repository", Alignment.BottomStart) {
            RepoLabel(repository.substringAfter('/'), number, MaterialTheme.typography.titleMedium, MaterialTheme.colorScheme.onSurface)
        }
        Part(stringResource(R.string.open_profile, owner), "${Hosts.web}/$owner", Alignment.TopStart) {
            Text(owner, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** the ways to close or reopen a thread, with the words for doing just that and for a comment before it */
private class StateChange(val kind: Outbox.Kind, val label: Int, val withComment: Int)

private fun stateChanges(state: ItemState?, isPullRequest: Boolean): List<StateChange> = when (state) {
    ItemState.OPEN, ItemState.DRAFT -> if (isPullRequest) listOf(StateChange(Outbox.Kind.CLOSE, R.string.close_pull_request, R.string.comment_and_close)) else listOf(
        StateChange(Outbox.Kind.CLOSE, R.string.close_completed, R.string.comment_and_close),
        StateChange(Outbox.Kind.CLOSE_NOT_PLANNED, R.string.close_not_planned, R.string.comment_and_close_not_planned),
    )
    ItemState.CLOSED, ItemState.NOT_PLANNED -> listOf(StateChange(Outbox.Kind.REOPEN, R.string.reopen, R.string.comment_and_reopen))
    else -> emptyList()
}

/** what may be done to the state of this thread. Permission unknown yet = offered, GitHub decides */
@Composable
private fun allowedChanges(state: DetailState, model: DetailViewModel): List<StateChange> {
    val thread = state.loaded?.value ?: return emptyList()
    val me by IssuesStore.viewer.collectAsState()
    val meta by remember(model) { IssuesStore.meta(model.repository, model.number) }.collectAsState(IssuesStore.MetaState())
    val may = !AppGraph.session.guest && (meta.loaded?.value?.permission?.canTriage != false || (me != null && thread.author == me))
    return if (may) stateChanges(state.state, thread.isPullRequest) else emptyList()
}

@Composable
private fun ThreadMenu(
    state: DetailState, model: DetailViewModel, main: MainViewModel, webUrl: String, onSheet: (Action) -> Unit, onConfirmClose: () -> Unit,
    /** for a thread in the inbox: word and action */
    snooze: Pair<Int, () -> Unit>?,
    onNewest: () -> Unit,
) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val thread = state.loaded?.value
    val changes = allowedChanges(state, model)
    @Composable
    fun Entry(text: Int, danger: Boolean = false, onClick: () -> Unit) =
        DropdownMenuItem(text = { Text(stringResource(text), color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) }, onClick = { open = false; onClick() })
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // a few comments are quicker to scroll
            if ((thread?.comments?.size ?: 0) > 5) Entry(R.string.threads_newest_comment, onClick = onNewest)
            snooze?.let { (label, run) -> Entry(label, onClick = run) }
            changes.forEach { change ->
                Entry(change.label) {
                    // undo is the way back, without it ask first
                    if (thread?.isPullRequest == true && change.kind == Outbox.Kind.CLOSE && AppGraph.settings.value.undoSeconds == 0) onConfirmClose() else model.change(change.kind)
                }
            }
            thread?.let { t ->
                Features.all.flatMap { it.threadActions(t) }.forEach { action ->
                    Entry(action.label, action.danger) { if (action.sheet != null) onSheet(action) else action.run(main) }
                }
            }
            Entry(R.string.share) { shareText(context, webUrl) }
            Entry(R.string.copy_link) { copyText(webUrl, "link") }
            Entry(R.string.open_in_web) { main.webLink = webUrl }
        }
    }
}

@Composable
private fun CommentBar(model: DetailViewModel, block: String?, guest: Boolean, onWrite: () -> Unit) {
    val draft by model.draft.collectAsStateWithLifecycle()
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().then(if (block == null) Modifier.clickable(role = Role.Button, onClick = onWrite) else Modifier)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .readable().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (block != null) BlockNotice(block) else {
                Text(
                    stringResource(if (guest) R.string.guest_comment else if (draft.isBlank()) R.string.write_comment else R.string.continue_draft),
                    color = if (draft.isBlank() && !guest) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (!guest) Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun BlockNotice(text: String) {
    Icon(IssueIcons.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
}

@Composable
private fun Conversation(
    state: DetailState, thread: Thread, model: DetailViewModel, main: MainViewModel, focusComment: Long?,
    /** shown at the end where there is no bar */
    block: String?,
    low: Boolean,
    fab: Dp,
    bar: TopAppBarState,
    list: LazyListState,
    onSheet: (Action) -> Unit,
) {
    BarComesBack(list, bar)
    val entries = Features.all.flatMap { it.entries(thread, main) }
    val times = entries.map { it.key to it.time }
    val rows = remember(thread.comments, times) { conversation(thread.comments.map { it.createdAt }, times) }
    val byKey = entries.associateBy { it.key }
    var focused by rememberSaveable(focusComment) { mutableStateOf(false) }
    LaunchedEffect(rows, focusComment) {
        if (focused || focusComment == null) return@LaunchedEffect
        val i = rows.indexOfFirst { (comment, _) -> comment != null && thread.comments[comment].id == focusComment }
        // the description is the first row
        if (i >= 0) { list.animateScrollToItem(i + 1); focused = true }
    }
    val comments = rememberCommentList(list)
    Box(Modifier.fillMaxSize()) {
        // the last lines end above the buttons
        LazyColumn(Modifier.fillMaxSize().then(comments.viewport), state = list, contentPadding = PaddingValues(bottom = 88.dp)) {
            item(key = "top") {
                Column(Modifier.readable()) {
                    Opening(state, thread, model, main, onSheet)
                    // PR details, assignees, checks etc. come from the features
                    val saved = state.saved ?: thread
                    Features.all.forEach { it.ThreadSection(saved, main) }
                    if (rows.isNotEmpty()) HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            items(
                rows.size,
                key = { i -> rowKey(thread, rows[i]) },
                contentType = { i -> if (rows[i].first != null) "comment" else "entry" },
            ) { i ->
                Column(Modifier.readable()) {
                    val (comment, entry) = rows[i]
                    if (comment != null) CommentRow(thread, thread.comments[comment], rememberLongComment(comments, rowKey(thread, rows[i])), focusComment, main, onSheet) else byKey[entry]?.content?.invoke()
                    thread.leftOut?.takeIf { comment != null && thread.comments[comment].id == it.after }?.let { LeftOutRow(it.count, state.loading) { model.loadWhole() } }
                    if (i < rows.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            items(state.pending, key = { it.id }) { pending -> PendingItem(pending, thread.isPullRequest, model, Modifier.readable()) }
            if (block != null) item(key = "block") {
                Row(Modifier.readable().padding(20.dp), verticalAlignment = Alignment.CenterVertically) { BlockNotice(block) }
            }
        }
        CompositionLocalProvider(LocalFabSpace provides fab) { ToTop(list, Modifier.align(Alignment.BottomEnd), downFromStart = true) }
    }
}

private fun rowKey(thread: Thread, row: Pair<Int?, String?>): Any = row.second ?: thread.comments[row.first!!].id.takeIf { it != 0L } ?: "own:${row.first}"

/** the middle of a very long thread */
@Composable
private fun LeftOutRow(count: Int, loading: Boolean, onLoad: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(pluralStringResource(R.plurals.thread_left_out, count, count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        TextButton(onClick = onLoad, enabled = !loading) { Text(stringResource(if (loading) R.string.thread_left_out_loading else R.string.thread_left_out_load)) }
    }
}

/** title, state and what is special about the thread */
@Composable
private fun ThreadTop(title: String, state: ItemState?, isPullRequest: Boolean, merging: Boolean = false, pill: @Composable (ItemState) -> Unit = { StatePill(it, isPullRequest) }, marks: @Composable () -> Unit = {}) {
    SelectionContainer { Text(threadTitle(translatedTitle(title)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (merging) MergingPill() else if (state != null) pill(state)
        marks()
    }
}

/** a tap on "Open" moves the issue on or closes it */
@Composable
private fun IssueStatePill(shown: ItemState, state: DetailState, model: DetailViewModel, main: MainViewModel) {
    val changes = allowedChanges(state, model)
    val meta by remember(model) { IssuesStore.meta(model.repository, model.number) }.collectAsState(IssuesStore.MetaState())
    val details = meta.loaded?.value
    val isOpen = shown == ItemState.OPEN
    val now = details?.status?.takeIf { isOpen && it.open }
    val triage = details?.permission?.canTriage == true && !AppGraph.session.guest
    val steps = if (isOpen && triage) details.statuses.filter { it.open } else emptyList()
    val step = now?.takeIf { !it.plain }?.name
    if (changes.isEmpty()) return StatePill(shown, false, step)
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.issues_status_change)
    Box {
        StatePill(
            shown, false, step, menu = true,
            modifier = Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(role = Role.DropdownList, onClickLabel = label) { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            steps.forEach { s ->
                val chosen = s.id == now?.id
                DropdownMenuItem(
                    text = { Text(s.name) },
                    leadingIcon = { if (chosen) Icon(Icons.Filled.Check, stringResource(R.string.issues_status_now)) },
                    onClick = {
                        open = false
                        if (!chosen) IssuesStore.change(Change.SetStatus(model.repository, model.number, details!!.nodeId, s.id, s.name), R.string.issues_snack_status, listOf(s.name))
                    },
                )
            }
            if (steps.isNotEmpty()) HorizontalDivider()
            val inset: (@Composable () -> Unit)? = if (steps.isNotEmpty()) ({}) else null
            changes.forEach { change -> DropdownMenuItem(text = { Text(stringResource(change.label)) }, leadingIcon = inset, onClick = { open = false; model.change(change.kind) }) }
            if (isOpen && triage) DropdownMenuItem(
                text = { Text(stringResource(R.string.issues_close_duplicate)) },
                leadingIcon = inset,
                onClick = { open = false; main.navigate(IssuesFeature.screen(model.repository, model.number.toString(), "manage", "duplicate")) },
            )
        }
    }
}

/** the state on its way, in the place of the state */
@Composable
private fun MergingPill() {
    val color = LocalStateColors.current.of(ItemState.MERGED, true)
    Surface(color = color.copy(alpha = 0.16f), contentColor = color, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(TentakoIcons.Merged, null, Modifier.size(16.dp))
            Text(stringResource(R.string.pulls_status_merging), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** the description and all that belongs to it */
@Composable
private fun Opening(state: DetailState, thread: Thread, model: DetailViewModel, main: MainViewModel, onSheet: (Action) -> Unit) {
    val shown = state.state ?: thread.state
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StaleBanner(state.loaded?.stale, state.loaded?.fetchedAt)
        // still there from before, so say that it is old and why
        if (state.loaded?.stale == null) state.problem?.let { problem ->
            RefreshFailed(problem) { model.load(refresh = true) }
        }
        // closed issues get the same woven field of their mark as merged pull requests
        Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            if (!thread.isPullRequest && (shown == ItemState.CLOSED || shown == ItemState.NOT_PLANNED)) StateField(
                stateIcon(shown, false), LocalStateColors.current.of(shown, false), Modifier.matchParentSize(), celebrate = state.changing,
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val waiting by AppGraph.outbox.state.collectAsStateWithLifecycle()
                val merging = thread.isPullRequest && waiting.any { it.error == null && it.isFor(thread.repository, thread.number) && PullsOutbox.change(it) == PullChange.MERGE }
                ThreadTop(
                    thread.title, shown, thread.isPullRequest, merging,
                    pill = { if (thread.isPullRequest) StatePill(it, true) else IssueStatePill(it, state, model, main) },
                ) { ThreadMarks(thread) }
            }
        }
        val opening = remember(thread) { Comment(thread.author, thread.body, thread.createdAt, url = thread.webUrl, raw = thread.raw) }
        PostHeader(
            thread.author, thread.createdAt, association = thread.authorAssociation, onMention = IssueActions.mentionIn(thread),
            menu = {
                // editing appears once it is known who is asking
                val me by IssuesStore.viewer.collectAsState()
                val meta by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
                val actions = remember(thread, opening, me, meta) { Features.all.flatMap { it.commentActions(thread, opening) } }
                CommentMenu(actions, main, onSheet)
            },
        )
        ThreadLabels(thread, main)
        val ticks = rememberTicks(thread.repository, thread.number, null, thread.author, thread.written)
        if (thread.body.isBlank()) {
            Text(stringResource(R.string.no_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (LocalSettings.current.translate) TranslateLine(thread.title, thread.title, breaks = true)
        }
        else if (thread.isPullRequest) {
            // merge state and reviews come below, don't bury them
            io.github.professorengineergit.tentako.features.people.Collapsible(360.dp) { MarkdownText(thread.body, ticks = ticks, title = thread.title) }
        } else MarkdownText(thread.body, ticks = ticks, title = thread.title)
        TaskProgress(thread)
        ThreadReactions(thread)
    }
}

internal fun isLong(body: String): Boolean = body.length > 1_500 || body.count { it == '\n' } > 30

/** who and when, the same above the description and every comment. [menu] always keeps its place */
@Composable
private fun PostHeader(
    author: String, at: Long?, edited: Boolean = false, association: String = "NONE", isAuthor: Boolean = false, modifier: Modifier = Modifier, onMention: ((String) -> Unit)? = null, menu: (@Composable () -> Unit)? = null,
) {
    Row(modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).profileTap(author, true, onMention).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(author, null, 32.dp)
                Column(Modifier.padding(start = 10.dp, end = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            author, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        )
                        RoleBadge(association, author = isAuthor, Modifier.padding(start = 6.dp))
                    }
                    if (at != null) Text(
                        timeText(at) + if (edited) " · " + stringResource(R.string.comment_edited) else "",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        menu?.invoke()
    }
}

@Composable
private fun CommentRow(thread: Thread, comment: Comment, long: LongComment, focusComment: Long?, main: MainViewModel, onSheet: (Action) -> Unit) {
    val plain = MaterialTheme.colorScheme.background
    val background = if (comment.id != 0L && comment.id == focusComment) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f).compositeOver(plain) else plain
    val meta by remember(thread.repository, thread.number) { IssuesStore.meta(thread.repository, thread.number) }.collectAsState(IssuesStore.MetaState())
    val hidden = meta.loaded?.value?.comments?.get(comment.id)?.minimized == true
    val foldable = !hidden && isLong(comment.body)
    Column(long.block.background(background).fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PostHeader(
            comment.author, comment.createdAt, comment.edited, comment.association, isAuthor = comment.author == thread.author,
            modifier = long.header(background).padding(start = 20.dp, end = 20.dp, top = 10.dp), onMention = IssueActions.mentionIn(thread),
        ) {
            if (foldable) FoldButton(long)
            // just sent, GitHub's version with its id follows in a moment
            if (comment.id != 0L || AppGraph.session.demo) CommentMenu(Features.all.flatMap { it.commentActions(thread, comment) }, main, onSheet)
        }
        if (!foldable || !long.folded) Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val body: @Composable () -> Unit = {
                MarkdownText(comment.body, ticks = rememberTicks(thread.repository, thread.number, comment.id, comment.author, comment.written))
            }
            if (Features.all.none { it.CommentBody(thread, comment, body) }) body()
            Features.all.forEach { it.CommentFooter(thread, comment, main) }
        }
    }
}

/** our comment that isn't on GitHub yet, or a close that was refused */
@Composable
private fun PendingItem(item: Outbox.Pending, isPullRequest: Boolean, model: DetailViewModel, modifier: Modifier) {
    val online by AppGraph.connectivity.state.collectAsStateWithLifecycle()
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(22.dp), modifier = modifier.padding(horizontal = GroupMargin, vertical = 8.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            val change = item.kind != Outbox.Kind.COMMENT
            if (change) Text(stringResource(when {
                item.kind == Outbox.Kind.REOPEN -> R.string.reopen
                isPullRequest -> R.string.close_pull_request
                item.kind == Outbox.Kind.CLOSE_NOT_PLANNED -> R.string.close_not_planned
                else -> R.string.close_completed
            }), style = MaterialTheme.typography.bodyMedium)
            else MarkdownText(item.body.orEmpty(), translate = false)
            FlowRow {
                if (item.error != null) TextButton(onClick = { model.retry(item.id) }) { Text(stringResource(R.string.retry)) }
                TextButton(onClick = { model.discard(item) }) { Text(stringResource(if (change) R.string.discard else R.string.back_to_draft)) }
            }
        }
    }
}

/** draft is saved while typing; send is undoable for a few seconds. The text scrolls, the buttons never leave the screen */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Composer(model: DetailViewModel, low: Boolean, focus: Boolean, onDismiss: () -> Unit, onUploadOnWeb: () -> Unit) {
    val confirm = rememberConfirm()
    // own copy, a text field must not wait for a flow
    var text by remember { mutableStateOf(model.draft.value) }
    val set = { next: String -> text = next; model.type(next) }
    LaunchedEffect(model) { model.draft.collect { if (it != text) text = it } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.keepDraft() }
    DisposableEffect(model) { onDispose { model.keepDraft() } }
    val field = remember { FieldEdit() }
    val edit = { how: (TextFieldValue) -> TextFieldValue -> field.change(text, set, how) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val state by model.state.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = if (low) 4.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (low) 4.dp else 12.dp)) {
            if (!low) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !preview, onClick = { preview = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.write), maxLines = 1)
                }
                SegmentedButton(selected = preview, onClick = { preview = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.preview), maxLines = 1)
                }
            }
            if (preview) {
                Box(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    if (text.isBlank()) Text(stringResource(R.string.nothing_to_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else MarkdownText(text, translate = false)
                }
            } else {
                val thread = state.loaded?.value
                MarkdownField(
                    text, set, stringResource(R.string.comment_placeholder), model.repository, null, Modifier.weight(1f, fill = false),
                    minLines = if (low) 1 else 6, marks = !low, soft = true, focus = focus, attach = false, outside = field,
                    // whoever wrote last is the most likely one
                    known = remember(thread) { thread?.let { t -> (t.comments.asReversed().map { it.author } + t.author).distinct() }.orEmpty() },
                )
            }
            // large text needs the room: without the icon, and on a line of its own
            val large = LocalDensity.current.fontScale >= 1.5f
            val changes = allowedChanges(state, model)
            @Composable
            fun Send(modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                // the menu keeps its place, the word gives way
                Button(onClick = { confirm.send { model.send(text); onDismiss() } }, enabled = text.isNotBlank(), modifier = Modifier.weight(1f, fill = false)) {
                    if (!large) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.comment), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (changes.isNotEmpty()) Box {
                    var more by remember { mutableStateOf(false) }
                    IconButton(onClick = { more = true }, enabled = text.isNotBlank()) { Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.more)) }
                    DropdownMenu(more, { more = false }) {
                        changes.forEach { change ->
                            DropdownMenuItem(text = { Text(stringResource(change.withComment)) }, onClick = { more = false; confirm.send { model.send(text, change.kind); onDismiss() } })
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AttachButton(model.repository, text, edit) { model.keepDraft(); onUploadOnWeb() }
                SavedRepliesButton(text) { reply -> edit { it.placed(listOf(reply)) }; preview = false }
                if (low) IconButton(onClick = { preview = !preview }) {
                    if (preview) Icon(Icons.Outlined.Edit, stringResource(R.string.write)) else Icon(RepoIcons.Eye, stringResource(R.string.preview))
                }
                // half a word is worth less than none
                var cut by remember { mutableStateOf(false) }
                Text(
                    if (text.isBlank()) "" else stringResource(R.string.draft_saved), maxLines = 1, overflow = TextOverflow.Clip, onTextLayout = { cut = it.hasVisualOverflow },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp).alpha(if (cut) 0f else 1f),
                )
                if (!large || low) Send(Modifier)
            }
            if (large && !low) Send(Modifier.align(Alignment.End))
        }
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
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.more), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                DropdownMenuItem(text = { Text(stringResource(action.label), color = if (action.danger) MaterialTheme.colorScheme.error else Color.Unspecified) }, onClick = {
                    open = false
                    if (action.sheet != null) onSheet(action) else action.run(main)
                })
            }
        }
    }
}

/** owner, member... like on github. [author] also marks the thread's opener */
@Composable
fun RoleBadge(association: String, author: Boolean, modifier: Modifier = Modifier) {
    val role = when (association) {
        "OWNER" -> R.string.role_owner
        "MEMBER" -> R.string.role_member
        "COLLABORATOR" -> R.string.role_collaborator
        "CONTRIBUTOR" -> R.string.role_contributor
        else -> if (author) R.string.role_author else return
    }
    Surface(
        shape = RoundedCornerShape(50), color = Color.Transparent,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier,
    ) {
        Text(
            stringResource(role), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}
