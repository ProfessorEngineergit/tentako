@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package io.github.professorengineergit.tentako.features.pulls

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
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
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.launch

/** Side by side when there is room: the pane is wide, e.g. a tablet or a phone in landscape. */
fun splitFor(mode: DiffMode, paneWidth: androidx.compose.ui.unit.Dp) = when (mode) {
    DiffMode.AUTO -> paneWidth >= 720.dp
    DiffMode.UNIFIED -> false
    DiffMode.SPLIT -> true
}

@Composable
fun WebButton(main: MainViewModel, url: String) =
    IconButton(onClick = { main.webLink = url }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) }

/**
 * Files changed: the diff of every file with review comments, viewed marks and the pending
 * review. On wide screens the file list stays on the left.
 */
@Composable
fun FilesScreen(repository: String, number: Int, main: MainViewModel) {
    val model: FilesModel = viewModel(key = "pulls:files:$repository#$number") { FilesModel(repository, number) }
    val pullModel = pullModel(repository, number)
    val state by model.state.collectAsStateWithLifecycle()
    val pullState by pullModel.state.collectAsStateWithLifecycle()
    val prefs by PullsSettings.state.collectAsStateWithLifecycle()
    val web = "https://github.com/$repository/pull/$number/files"
    var filtering by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var hideViewed by rememberSaveable { mutableStateOf(false) }
    var hiddenTypes by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var fileSheet by remember { mutableStateOf(false) }
    var optionsSheet by remember { mutableStateOf(false) }
    var reviewSheet by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<LineSelection?>(null) }
    var composer by remember { mutableStateOf<ComposerTarget?>(null) }
    val scope = rememberCoroutineScope()
    val allViews = state.files?.value.orEmpty()
    val views = remember(allViews, query, hideViewed, hiddenTypes, state.localViewed, state.meta) {
        allViews.filter {
            (query.isBlank() || it.path.contains(query.trim(), ignoreCase = true)) && (!hideViewed || !state.viewed(it.file)) &&
                fileType(it.path) !in hiddenTypes
        }
    }
    // Viewed files start folded, like on GitHub.
    val pane = remember(state.files != null) { DiffPaneState(allViews.filter { state.viewed(it.file) }.map { it.path }.toSet()) }
    val current by remember { derivedStateOf { pane.currentFile() } }

    val actions = DiffActions(
        selection = selection,
        onLine = { view, line ->
            val s = selection
            if (s != null) {
                selection = if (s.path == view.path && s.start.hunk == line.hunk) s.copy(end = line) else null
            } else {
                Diff.anchor(line, line)?.let { composer = ComposerTarget.New(repository, number, view.path, it, listOf(line)) }
            }
        },
        onLongLine = { view, line -> selection = LineSelection(view.path, line, line) },
        isViewed = state::viewed,
        onViewed = model::setViewed,
        onReply = { composer = ComposerTarget.Reply(repository, number, it) },
        onResolve = model::resolve,
        onEditDraft = { d ->
            val view = allViews.firstOrNull { it.path == d.path }
            composer = ComposerTarget.Edit(d, view?.let { Diff.covered(it.hunks, d.anchor) }.orEmpty())
        },
        onDeleteDraft = { d ->
            model.deleteDraft(d.id)
            Snacks.show(Snack(R.string.pulls_draft_deleted, action = R.string.undo) { model.addDraft(d.path, d.anchor, d.body) })
        },
    )
    val drafted = state.draft?.comments?.size ?: 0
    val open = state.pull?.open != false

    ScreenScaffold(
        stringResource(R.string.pulls_files_title), main, subtitle = "$repository #$number",
        actions = {
            IconButton(onClick = { filtering = !filtering }) { Icon(Icons.Filled.Search, stringResource(R.string.pulls_filter_files)) }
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
                    SelectionBar(selection, onCancel = { selection = null }) {
                        val s = selection ?: return@SelectionBar
                        val view = allViews.firstOrNull { it.path == s.path } ?: return@SelectionBar
                        val anchor = s.anchor ?: return@SelectionBar
                        composer = ComposerTarget.New(repository, number, s.path, anchor, Diff.covered(view.hunks, anchor))
                        selection = null
                    }
                } else if (state.files != null) {
                    ReviewBar(
                        file = current, files = views.size, drafted = drafted, showReview = open,
                        onPrevious = { scope.launch { pane.jumpTo((current - 1).coerceAtLeast(0)) } },
                        onNext = { scope.launch { pane.jumpTo((current + 1).coerceAtMost(views.lastIndex.coerceAtLeast(0))) } },
                        onFiles = { fileSheet = true },
                        onReview = { reviewSheet = true },
                    )
                }
            }
        },
    ) { padding ->
        val loadState = LoadState(state.files, state.loading, state.failure)
        LoadedContent(loadState, { model.load(true) }, main, web, Modifier.padding(padding)) { _ ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 840.dp
                val diffWidth = if (wide) maxWidth - 300.dp else maxWidth
                val style = rememberDiffStyle(prefs, splitFor(prefs.diffMode, diffWidth))
                val images = state.pull?.let { p -> ImageSource(p.baseRepo, p.baseSha, p.headRepo ?: p.baseRepo, p.headSha) }
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        FileList(views, state::viewed, current, Modifier.width(300.dp).fillMaxHeight()) { i -> scope.launch { pane.jumpTo(i) } }
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    DiffPane(
                        views, pane, style, state.comments, actions, images,
                        onWeb = { v -> main.webLink = v.file.blobUrl ?: web },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        Summary(state, views, allViews, model.syncsViewed, filtering, query, { query = it }, hideViewed, { hideViewed = it }, hiddenTypes, { hiddenTypes = it }, model)
                    }
                }
            }
        }
    }

    if (fileSheet) {
        ModalBottomSheet(onDismissRequest = { fileSheet = false }, sheetState = rememberModalBottomSheetState()) {
            FileList(views, state::viewed, current, Modifier.fillMaxWidth().padding(bottom = 16.dp)) { i ->
                fileSheet = false
                scope.launch { pane.jumpTo(i) }
            }
        }
    }
    if (optionsSheet) {
        ModalBottomSheet(onDismissRequest = { optionsSheet = false }) { Column(Modifier.padding(bottom = 16.dp)) { DiffOptions() } }
    }
    if (reviewSheet) {
        SubmitReviewSheet(pullModel, pullState, onDismiss = { reviewSheet = false }, onOpenFiles = { reviewSheet = false })
    }
    composer?.let { target ->
        LineComposer(
            target, reviewStarted = drafted > 0, onDismiss = { composer = null },
            onAddToReview = { text ->
                when (target) {
                    is ComposerTarget.New -> model.addDraft(target.path, target.anchor, text)
                    is ComposerTarget.Edit -> model.editDraft(target.draft.id, text)
                    is ComposerTarget.Reply -> Unit
                }
            },
            onSendNow = { text ->
                val restore: (String) -> Unit = { body -> io.github.professorengineergit.tentako.data.AppGraph.drafts.put(target.draftKey, body) }
                when (target) {
                    is ComposerTarget.New -> model.comment(target.path, target.anchor, text, restore)
                    is ComposerTarget.Reply -> model.reply(target.thread, text, restore)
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
) {
    val states = LocalStateColors.current
    val viewed = all.count { state.viewed(it.file) }
    val progress by animateFloatAsState(if (all.isEmpty()) 0f else viewed / all.size.toFloat(), label = "viewed")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.pulls_files_changed, all.size, all.size), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text("+${all.sumOf { it.file.additions }}", color = states.open, fontFamily = FontFamily.Monospace)
            Text(" −${all.sumOf { it.file.deletions }}", color = states.closed, fontFamily = FontFamily.Monospace)
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Hint(
            stringResource(R.string.pulls_viewed_count, viewed, all.size) + " · " +
                stringResource(if (syncs) R.string.pulls_viewed_synced else R.string.pulls_viewed_local),
        )
        AnimatedVisibility(filtering, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SearchField(query, onQuery, stringResource(R.string.pulls_filter_files))
                FilterChip(selected = hideViewed, onClick = { onHideViewed(!hideViewed) }, label = { Text(stringResource(R.string.pulls_hide_viewed)) })
                // One chip per file type; tapping hides that type, as in "lock files and snapshots: later".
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
        if (views.isEmpty() && all.isNotEmpty()) Hint(stringResource(R.string.pulls_no_matching_files))
        if (views.any { v -> v.hunks.any { it.whitespaceOnly } } && !PullsSettings.value.showWhitespace) Hint(stringResource(R.string.pulls_whitespace_note))
        PendingChanges(state.pending, model::discard)
    }
}

/** The files, with their state and a check when viewed. Tapping one jumps to it. */
@Composable
private fun FileList(views: List<FileView>, viewed: (FileChange) -> Boolean, current: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    val states = LocalStateColors.current
    LazyColumn(modifier) {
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
                Text("+${view.file.additions}", style = MaterialTheme.typography.labelSmall, color = states.open, fontFamily = FontFamily.Monospace)
                Text(" −${view.file.deletions}", style = MaterialTheme.typography.labelSmall, color = states.closed, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.width(8.dp))
                if (viewed(view.file)) Icon(Icons.Filled.Check, stringResource(R.string.pulls_viewed), Modifier.size(18.dp), tint = states.open)
                else Spacer(Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SelectionBar(selection: LineSelection?, onCancel: () -> Unit, onComment: () -> Unit) {
    val anchor = selection?.anchor
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
            Column(Modifier.weight(1f)) {
                Text(
                    if (anchor?.startLine != null) stringResource(R.string.pulls_lines_range, anchor.startLine, anchor.line)
                    else stringResource(R.string.pulls_line, anchor?.line ?: 0),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(stringResource(R.string.pulls_select_hint), style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onComment, enabled = anchor != null) { Text(stringResource(R.string.comment)) }
        }
    }
}

/** Previous and next file, the file list, and the review, within thumb reach. */
@Composable
private fun ReviewBar(
    file: Int,
    files: Int,
    drafted: Int,
    showReview: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onFiles: () -> Unit,
    onReview: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrevious, enabled = file > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.pulls_previous_file)) }
            TextButton(onClick = onFiles) {
                Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (files == 0) "–" else stringResource(R.string.pulls_file_of, (file + 1).coerceAtMost(files), files))
            }
            IconButton(onClick = onNext, enabled = file < files - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.pulls_next_file)) }
            Spacer(Modifier.weight(1f))
            if (showReview) {
                BadgedBox(badge = { if (drafted > 0) Badge { Text("$drafted") } }, modifier = Modifier.padding(end = 12.dp)) {
                    Button(onClick = onReview, shape = RoundedCornerShape(16.dp)) {
                        Text(stringResource(if (drafted > 0) R.string.pulls_finish_review else R.string.pulls_review))
                    }
                }
            }
        }
    }
}

/** A file's type for filtering: its extension, or its name when it has none (Makefile, Dockerfile). */
internal fun fileType(path: String): String {
    val name = path.substringAfterLast('/')
    val dot = name.lastIndexOf('.')
    return if (dot > 0 && dot < name.length - 1) "." + name.substring(dot + 1).lowercase() else name
}
