@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

import io.github.professorengineergit.tentako.ui.LinesBar
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalConfiguration
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.Outbox
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.floatingAction
import io.github.professorengineergit.tentako.ui.floatingSurface
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.launch

@Composable
fun WebButton(main: MainViewModel, url: String) =
    IconButton(onClick = { main.webLink = url }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }

/** On wide screens the file list stays on the left. */
@Composable
fun FilesScreen(repository: String, number: Int, main: MainViewModel) {
    val model: FilesModel = viewModel(key = "pulls:files:$repository#$number") { FilesModel(repository, number) }
    val pullModel = pullModel(repository, number)
    val state by model.state.collectAsStateWithLifecycle()
    val pullState by pullModel.state.collectAsStateWithLifecycle()
    val prefs by PullsSettings.state.collectAsStateWithLifecycle()
    io.github.professorengineergit.tentako.ui.MarksRead(repository, number, state.files?.fetchedAt)
    val web = "${Hosts.web}/$repository/pull/$number/files"
    var filtering by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // the field was asked for and wants the keyboard
    var seeking by remember { mutableStateOf(false) }
    val hideViewed = prefs.hideViewed
    var hiddenTypes by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var fileSheet by rememberSaveable { mutableStateOf(false) }
    var optionsSheet by rememberSaveable { mutableStateOf(false) }
    var reviewSheet by rememberSaveable { mutableStateOf(false) }
    val selection = model.selection
    val composer = model.composer
    val scope = rememberCoroutineScope()
    val allViews = state.files?.value.orEmpty()
    val views = remember(allViews, query, hideViewed, hiddenTypes, state.localViewed, state.meta) {
        allViews.filter {
            (query.isBlank() || it.path.contains(query.trim(), ignoreCase = true)) && (!hideViewed || !state.viewed(it.file)) &&
                fileType(it.path) !in hiddenTypes
        }
    }
    val pane = remember(state.files != null) { model.pane(state) }
    val current by remember(pane) { derivedStateOf { pane.currentFile() } }
    val shownFiles = pane.content.views
    val guest = AppGraph.session.guest

    BackHandler(enabled = selection != null) { model.selection = null }
    val hiding = views.size < allViews.size
    fun showAll() {
        query = ""
        hiddenTypes = emptyList()
        PullsSettings.update { it.copy(hideViewed = false) }
    }

    val actions = DiffActions(
        repository, number,
        selection = selection,
        onLine = { view, line -> model.selection = selection.tapped(view.path, line) },
        onGutter = { view, line ->
            if (selection != null) model.selection = selection.tapped(view.path, line)
            else Diff.anchor(line, line)?.let { model.composer = ComposerTarget.New(repository, number, view.path, it, listOf(line), state.head) }
        },
        onLongLine = { view, line -> model.selection = LineSelection(view.path, line, line) },
        isViewed = state::viewed,
        onViewed = model::setViewed,
        onReply = { model.composer = ComposerTarget.Reply(repository, number, it) },
        onResolve = model::resolve,
        onEditDraft = { d ->
            val view = allViews.firstOrNull { it.path == d.path }.takeIf { d !in state.strayDrafts }
            model.composer = ComposerTarget.Edit(d, view?.let { Diff.covered(it.hunks, d.anchor) }.orEmpty())
        },
        onDeleteDraft = { d ->
            model.deleteDraft(d.id)
            Snacks.show(Snack(R.string.pulls_draft_deleted, action = R.string.undo) { model.addDraft(d) })
        },
        canWrite = !guest,
        isResolving = { it.threadId != null && it.threadId in state.resolving },
        replyStarted = { AppGraph.drafts.get(ComposerTarget.replyKey(repository, number, it.root.id)).isNotBlank() },
    )
    val drafted = state.draft?.comments?.size ?: 0
    // a review can wait here while the pull request gets closed; it still has to go somewhere
    val review = !guest && state.files != null && (state.pull?.open != false || state.draft != null)
    // a phone lying down: every line counts, the bars scroll away with the title
    val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp

    ScreenScaffold(
        stringResource(R.string.pulls_files_title), main, subtitle = "$repository #$number",
        actions = {
            if (low && state.files != null) {
                FileSteps(current, shownFiles.size, onStep = { scope.launch { pane.jumpTo(it) } }, onFiles = { fileSheet = true })
                if (review) ReviewButton(drafted, state.pending) { reviewSheet = true }
            }
            IconButton(onClick = {
                // open but scrolled away: bring it back instead of closing it unseen
                if (filtering && pane.list.firstVisibleItemIndex == 0) {
                    filtering = false
                    query = ""
                } else {
                    filtering = true
                    seeking = true
                    scope.launch { pane.list.scrollToItem(0) }
                }
            }) {
                BadgedBox(badge = { if (hiding) Badge() }) {
                    Icon(Icons.Filled.Search, stringResource(if (hiding) R.string.pulls_filter_files_on else R.string.pulls_filter_files))
                }
            }
            IconButton(onClick = { optionsSheet = true }) { Icon(Icons.Filled.Settings, stringResource(R.string.pulls_diff_options)) }
            WebButton(main, web)
        },
        bottomBar = {
            AnimatedContent(
                targetState = selection != null,
                transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) },
                label = "bottom",
            ) { selecting ->
                if (selecting) {
                    SelectionBar(selection, onCancel = { model.selection = null }) {
                        val s = selection ?: return@SelectionBar
                        val view = allViews.firstOrNull { it.path == s.path } ?: return@SelectionBar
                        val anchor = s.anchor ?: return@SelectionBar
                        model.composer = ComposerTarget.New(repository, number, s.path, anchor, Diff.covered(view.hunks, anchor), state.head)
                        model.selection = null
                    }
                } else if (state.files != null && !low) {
                    Bar {
                        FileSteps(current, shownFiles.size, onStep = { scope.launch { pane.jumpTo(it) } }, onFiles = { fileSheet = true })
                        Spacer(Modifier.weight(1f))
                        if (review) ReviewButton(drafted, state.pending) { reviewSheet = true }
                    }
                }
            }
        },
    ) { padding ->
        val loadState = LoadState(state.files, state.loading, state.failure)
        LoadedContent(
            loadState, { model.load(true) }, main, web, Modifier.padding(padding), scopes = PullsData.quiet,
            onRevalidate = { model.load(it, replace = false) },
        ) { _ ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 840.dp
                val diffWidth = if (wide) maxWidth - 300.dp else maxWidth
                val style = rememberDiffStyle(prefs, diffWidth)
                val images = state.pull?.let { p -> ImageSource(p.baseRepo, p.baseSha, p.headRepo ?: p.baseRepo, p.headSha) }
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        FileList(shownFiles, state::viewed, current, Modifier.width(300.dp).fillMaxHeight()) { i -> scope.launch { pane.jumpTo(i) } }
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        DiffPane(
                            views, pane, style, state.comments, actions, images,
                            onWeb = { v -> main.webLink = v.file.blobUrl ?: web },
                            modifier = Modifier.fillMaxSize(), compactHeaders = low,
                        ) {
                            Summary(
                                state, views, allViews, model.syncsViewed, filtering, query, { query = it }, hideViewed, { v -> PullsSettings.update { it.copy(hideViewed = v) } }, hiddenTypes, { hiddenTypes = it }, model, actions,
                                seeking, onSought = { seeking = false }, onShowAll = ::showAll,
                                onWeb = { main.webLink = web },
                            )
                        }
                        // only on the full list, a filter would point the saved spot at another file
                        if (!hiding) {
                            ResumeDiff(state.pull?.headSha?.let { "$repository#$number@$it" }, pane, quiet = low)
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            state.newHead != null, Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
                        ) {
                            Surface(shape = CircleShape, color = floatingSurface(), shadowElevation = 6.dp) {
                                Row(Modifier.padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.pulls_new_commits), style = MaterialTheme.typography.labelLarge)
                                    TextButton(onClick = { model.selection = null; model.load(true) }) {
                                        Text(stringResource(R.string.pulls_new_commits_show), color = floatingAction())
                                    }
                                }
                            }
                        }
                        io.github.professorengineergit.tentako.ui.ToTop(pane.list, Modifier.align(Alignment.BottomEnd), hidden = pane.resumedAt != null)
                    }
                }
            }
        }
    }

    if (fileSheet) {
        ModalBottomSheet(onDismissRequest = { fileSheet = false }, sheetState = rememberModalBottomSheetState()) {
            FileList(shownFiles, state::viewed, current, Modifier.fillMaxWidth().padding(bottom = 16.dp)) { i ->
                fileSheet = false
                scope.launch { pane.jumpTo(i) }
            }
        }
    }
    if (optionsSheet) {
        ModalBottomSheet(onDismissRequest = { optionsSheet = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) { DiffOptions() }
        }
    }
    if (reviewSheet) {
        SubmitReviewSheet(pullModel, pullState, onDismiss = { reviewSheet = false }, onWeb = { main.webLink = web }, onOpenFiles = null, onShowNew = { reviewSheet = false; model.load(true) })
    }
    composer?.let { target ->
        LineComposer(
            repository, target, reviewStarted = drafted > 0, onDismiss = { model.composer = null }, onWeb = { main.webLink = web },
            onAddToReview = { text ->
                when (target) {
                    is ComposerTarget.New -> model.addDraft(target, text)
                    is ComposerTarget.Edit -> model.editDraft(target.draft.id, text)
                    is ComposerTarget.Reply -> Unit
                }
            },
            onSendNow = { text ->
                when (target) {
                    is ComposerTarget.New -> model.comment(target, text)
                    is ComposerTarget.Reply -> model.reply(target.thread, text)
                    is ComposerTarget.Edit -> Unit
                }
            },
        )
    }
}

@Composable
private fun Summary(
    state: FilesState,
    views: List<FileView>,
    all: List<FileView>,
    syncs: Boolean,
    filtering: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    hideViewed: Boolean,
    onHideViewed: (Boolean) -> Unit,
    hiddenTypes: List<String>,
    onHiddenTypes: (List<String>) -> Unit,
    model: FilesModel,
    actions: DiffActions,
    seeking: Boolean,
    onSought: () -> Unit,
    onShowAll: () -> Unit,
    onWeb: () -> Unit,
) {
    val states = LocalStateColors.current
    val viewed = all.count { state.viewed(it.file) }
    val progress by animateFloatAsState(if (all.isEmpty()) 0f else viewed / all.size.toFloat(), label = "viewed")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // the title bar already says what this is
            Hint(
                stringResource(R.string.pulls_viewed_count, viewed, all.size) + " · " +
                    stringResource(if (syncs) R.string.pulls_viewed_synced else R.string.pulls_viewed_local),
                Modifier.weight(1f).padding(end = 12.dp),
            )
            Text("+${all.sumOf { it.file.additions }}", color = states.open, fontFamily = CodeFont)
            Text(" −${all.sumOf { it.file.deletions }}", color = states.closed, fontFamily = CodeFont)
        }
        // no dot at the end and a track of its own colour, or an empty bar looks full
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth(), color = states.open, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            gapSize = 0.dp, drawStopIndicator = {},
        )
        AnimatedVisibility(filtering, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val field = remember { FocusRequester() }
                LaunchedEffect(seeking) {
                    if (!seeking) return@LaunchedEffect
                    field.requestFocus()
                    onSought()
                }
                SearchField(query, onQuery, stringResource(R.string.pulls_filter_files), Modifier.focusRequester(field))
                FilterChip(selected = hideViewed, onClick = { onHideViewed(!hideViewed) }, label = { Text(stringResource(R.string.pulls_hide_viewed)) })
                // one chip per file type, tap hides it ("lock files and snapshots: later")
                val types = remember(all) { all.groupingBy { fileType(it.path) }.eachCount().entries.sortedByDescending { it.value } }
                if (types.size > 1) {
                    Text(stringResource(R.string.pulls_file_types), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        types.forEach { (type, count) ->
                            val shown = type !in hiddenTypes
                            FilterChip(
                                selected = shown,
                                onClick = { onHiddenTypes(if (shown) hiddenTypes + type else hiddenTypes - type) },
                                label = { Text("$type · $count") },
                            )
                        }
                    }
                }
            }
        }
        if (views.isEmpty() && all.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Hint(stringResource(R.string.pulls_no_matching_files), Modifier.weight(1f))
            TextButton(onClick = onShowAll) { Text(stringResource(R.string.pulls_show_all_files)) }
        }
        if (views.any { v -> v.hunks.any { it.whitespaceOnly } } && !PullsSettings.value.showWhitespace) Hint(stringResource(R.string.pulls_whitespace_note))
        val total = state.pull?.changedFiles ?: 0
        if (total > all.size && query.isBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            Hint(stringResource(R.string.pulls_files_cut, all.size, total), Modifier.weight(1f))
            TextButton(onClick = onWeb) { Text(stringResource(R.string.open_in_web)) }
        }
        if (state.partial) Partial { model.load(true) }
        state.strayDrafts.forEach { d ->
            StrayDraftCard(d, actions) {
                PullsStore.editReview(model.repository, model.number, state.head) { DraftPlaces.intoSummary(it, setOf(d.id)) }
                Snacks.show(Snack(R.string.pulls_draft_in_summary))
            }
        }
        if (state.strayThreads.isNotEmpty()) {
            Text(stringResource(R.string.pulls_threads_elsewhere), style = MaterialTheme.typography.labelLarge)
            state.strayThreads.forEach { t ->
                Hint(t.root.path)
                ThreadCard(t, actions, showHunk = true)
            }
        }
        PendingChanges(state.pending, model::discard)
    }
}

@Composable
private fun FileList(views: List<FileView>, viewed: (FileChange) -> Boolean, current: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    val states = LocalStateColors.current
    // the file on screen in sight, with a little of what comes before it
    val list = rememberLazyListState((current - 2).coerceAtLeast(0))
    LaunchedEffect(current) {
        val shown = list.layoutInfo.visibleItemsInfo
        if (shown.isNotEmpty() && shown.none { it.index == current }) list.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    val next = nextUnviewed(views.map { viewed(it.file) }, current)
    Column(modifier) {
        // without any mark it would only be the next file
        if (next != null && views.any { viewed(it.file) }) TextButton(onClick = { onPick(next) }, modifier = Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.pulls_next_unviewed)) }
        LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(), state = list) {
            itemsIndexed(views, key = { _, v -> v.path }) { i, view ->
                val selected = i == current
                Row(
                    Modifier.fillMaxWidth().background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .clickable { onPick(i) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(view.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dir = view.path.substringBeforeLast('/', "")
                        if (dir.isNotEmpty()) Text(dir, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    }
                    Text("+${view.file.additions}", style = MaterialTheme.typography.labelSmall, color = states.open, fontFamily = CodeFont)
                    Text(" −${view.file.deletions}", style = MaterialTheme.typography.labelSmall, color = states.closed, fontFamily = CodeFont)
                    Spacer(Modifier.width(8.dp))
                    if (viewed(view.file)) Icon(Icons.Filled.Check, stringResource(R.string.pulls_viewed), Modifier.size(18.dp), tint = states.open)
                    else Spacer(Modifier.size(18.dp))
                }
            }
        }
    }
}

/** the next one after [current] without a mark, from the top again after the last */
internal fun nextUnviewed(viewed: List<Boolean>, current: Int): Int? =
    ((current + 1..viewed.lastIndex) + (0 until current.coerceAtMost(viewed.size))).firstOrNull { !viewed[it] }

@Composable
private fun SelectionBar(selection: LineSelection?, onCancel: () -> Unit, onComment: () -> Unit) {
    val anchor = selection?.anchor
    LinesBar(
        if (anchor?.startLine != null) stringResource(R.string.pulls_lines_range, anchor.startLine, anchor.line) else stringResource(R.string.pulls_line, anchor?.line ?: 0),
        stringResource(R.string.pulls_select_hint), onCancel,
    ) { Button(onClick = onComment, enabled = anchor != null) { Text(stringResource(R.string.comment)) } }
}

/** below the content, also under the keyboard and beside a camera */
@Composable
internal fun Modifier.barInsets() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))

/** within thumb reach. The bar's colour goes on under the gesture area, its content doesn't */
@Composable
internal fun Bar(start: androidx.compose.ui.unit.Dp = 4.dp, content: @Composable RowScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(
        Modifier.fillMaxWidth().barInsets().padding(start = start, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

/** a small screen with large text: words stand below each other or give way to numbers */
@Composable
internal fun tight() = LocalConfiguration.current.let { it.screenWidthDp / it.fontScale < 300 }

@Composable
private fun FileSteps(file: Int, files: Int, onStep: (Int) -> Unit, onFiles: () -> Unit) {
    IconButton(onClick = { onStep(file - 1) }, enabled = file > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.pulls_previous_file)) }
    TextButton(onClick = onFiles, enabled = files > 0) {
        val now = (file + 1).coerceAtMost(files)
        if (!tight()) {
            Icon(Icons.AutoMirrored.Filled.List, stringResource(R.string.pulls_open_files), Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(if (files == 0) "–" else if (tight()) "$now/$files" else stringResource(R.string.pulls_file_of, now, files), maxLines = 1)
    }
    IconButton(onClick = { onStep(file + 1) }, enabled = file < files - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.pulls_next_file)) }
}

@Composable
private fun ReviewButton(drafted: Int, pending: List<Outbox.Pending>, onClick: () -> Unit) {
    val sending = pending.any { PullsOutbox.change(it) == Change.REVIEW && it.error == null }
    BadgedBox(badge = { if (drafted > 0) Badge { Text("$drafted") } }) {
        Button(onClick = onClick, enabled = !sending) {
            Text(stringResource(if (sending) R.string.pending_sending else if (drafted > 0 && !tight()) R.string.pulls_finish_review else R.string.pulls_review), maxLines = 1)
        }
    }
}

/** extension, or the name if there's none (Makefile, Dockerfile) */
internal fun fileType(path: String): String {
    val name = path.substringAfterLast('/')
    val dot = name.lastIndexOf('.')
    return if (dot > 0 && dot < name.length - 1) "." + name.substring(dot + 1).lowercase() else name
}
