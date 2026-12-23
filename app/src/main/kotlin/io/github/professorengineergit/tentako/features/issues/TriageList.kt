package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.KeepFresh
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.PreloadRows
import io.github.professorengineergit.tentako.ui.PreloadTarget
import io.github.professorengineergit.tentako.ui.RefreshBox
import io.github.professorengineergit.tentako.ui.RefreshFailed
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.SelectionBar
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.rememberSelection
import kotlinx.coroutines.launch

@Composable
fun TriageScreen(repository: String, main: MainViewModel) {
    ScreenScaffold(stringResource(R.string.issues_triage), main, subtitle = repository) { padding ->
        TriageList(listOf(repository), main, Modifier.underBars(padding))
    }
}

/** empty or null [repos] = everything of [owner] (user or org) */
fun triageScope(repos: List<String>?, owner: String?): List<String> = when {
    !repos.isNullOrEmpty() -> repos.map { "repo:$it" }
    owner != null -> listOf("user:$owner")
    else -> emptyList()
}

/** Open issues without labels or assignees, oldest first. Long press for bulk actions, handled ones disappear until Undo */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TriageList(repos: List<String>?, main: MainViewModel, modifier: Modifier = Modifier, owner: String? = null) {
    val prefs by IssuesSettings.state.collectAsState()
    val viewer by IssuesStore.viewer.collectAsState()
    val viewerProblem by IssuesStore.viewerProblem.collectAsState()
    LaunchedEffect(Unit) { IssuesStore.loadViewer() }
    // no repos or owner: everything of the signed-in user
    val scope = triageScope(repos, owner ?: viewer.takeIf { repos.isNullOrEmpty() })
    if (scope.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            viewerProblem?.let { EmptyState(TentakoIcons.CloudOff, it.message(), action = stringResource(R.string.retry)) { IssuesStore.loadViewer() } } ?: TentakoLoader()
        }
        return
    }
    val model: IssueSearchModel = viewModel(key = "issues:triage:" + scope.joinToString(" ")) { IssueSearchModel(scope) }
    val filter = IssueFilter.triage(prefs.triageUnlabeled, prefs.triageUnassigned, prefs.triageLabel)
    LaunchedEffect(filter) { model.apply(filter) }
    val state by model.state.collectAsStateWithLifecycle()
    KeepFresh(state.fetchedAt, busy = state.loading) { model.revalidate(it) }
    val multiRepo = scope.size != 1 || !scope[0].startsWith("repo:")

    // whatever got a label, somebody assigned or was closed is dealt with
    val rows = rememberRows(state) { before, now -> now.labels == before.labels && now.assignees == before.assignees && filter.keeps(now, viewer) }
    val total = (state.total - (state.rows.size - rows.size)).coerceAtLeast(rows.size)
    val selection = rememberSelection()
    LaunchedEffect(rows) { if (state.loaded) selection.retain(rows.map { it.key }.toSet()) }
    var sheet by rememberSaveable { mutableStateOf<TriageSheet?>(null) }
    // one row, or all selected ones
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }?.let { IssuesStore.key(it.repository, it.number) }

    fun ask(what: TriageSheet, row: IssueRow? = null) {
        target = row?.key
        sheet = what
    }

    fun done(changes: List<Change>, message: Int, args: List<Any> = emptyList(), many: Int? = null) {
        sheet = null
        if (target == null) selection.clear()
        IssuesStore.changeAll(changes, message, args, many)
    }

    fun close(targets: List<IssueRow>, reason: String) =
        done(targets.map { Change.Close(it.repository, it.number, reason) }, R.string.issues_snack_closed_many, listOf(targets.size), many = R.string.issues_snack_closed_many)

    fun swipe(action: TriageSwipe, row: IssueRow) {
        target = row.key
        when (action) {
            TriageSwipe.ASSIGN_ME -> viewer?.let { done(listOf(Change.AddAssignees(row.repository, row.number, listOf(it))), R.string.issues_snack_assigned, many = R.string.issues_snack_assigned_many) }
                ?: viewerProblem?.let { Snacks.show(Snack(it.text, listOfNotNull(it.arg))) }
            TriageSwipe.CLOSE_NOT_PLANNED -> close(listOf(row), "not_planned")
            TriageSwipe.LABEL -> ask(TriageSheet.LABELS, row)
            TriageSwipe.NONE -> {}
        }
    }

    Column(modifier.fillMaxSize()) {
        if (selection.active) {
            val targets = rows.filter { it.key in selection }
            // labels and people belong to one repository
            val oneRepo = targets.map { it.repository }.distinct().size == 1
            // below a bar that already keeps clear of the system bars
            Box(Modifier.consumeWindowInsets(WindowInsets.safeDrawing)) { SelectionBar(selection, all = { rows.map { it.key } }, total = total) {
                IconButton(enabled = oneRepo, onClick = { ask(TriageSheet.LABELS) }) { Icon(IssueIcons.Label, stringResource(R.string.issues_add_labels)) }
                IconButton(enabled = oneRepo, onClick = { ask(TriageSheet.ASSIGNEES) }) { Icon(IssueIcons.People, stringResource(R.string.issues_assign)) }
                IconButton(onClick = { ask(TriageSheet.CLOSE) }) { Icon(TentakoIcons.IssueClosed, stringResource(R.string.issues_close_short)) }
            } }
        }
        StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (state.failedPage == 1 && state.loaded && state.stale == null) state.problem?.let { RefreshFailed(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { model.refresh() } }
        val list = rememberLazyListState()
        PreloadRows(list, remember(rows) { rows.associate { it.key to PreloadTarget(it.repository, it.number, it.updatedAt) } })
        LoadMore(list, state, rows.size, model)
        RefreshBox(isRefreshing = state.loading && state.loaded, onRefresh = { model.refresh() }, modifier = Modifier.fillMaxSize()) {
            when {
                !state.loaded && state.problem != null -> EmptyState(TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry)) { model.refresh() }
                !state.loaded || rows.isEmpty() && !state.end && state.problem == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                rows.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.issues_triage_empty), stringResource(R.string.issues_triage_empty_text))
                else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = listEnd()) {
                    item {
                        ListCount(pluralStringResource(R.plurals.issues_triage_waiting, total, total))
                    }
                    itemsIndexed(rows, key = { _, it -> it.key }) { index, row ->
                        TriageSwipeRow(prefs, enabled = !selection.active, modifier = Modifier.grouped(index, rows.size), onSwipe = { swipe(it, row) }) {
                            IssueRowItem(
                                row, multiRepo, selection, highlighted = row.key == open,
                                onOpen = { main.navigate(Route.Thread(row.repository, row.number, row.title)) },
                            ) {
                                if (!selection.active) TriageButtons(
                                    onLabel = { ask(TriageSheet.LABELS, row) }, onAssign = { ask(TriageSheet.ASSIGNEES, row) }, onClose = { ask(TriageSheet.CLOSE, row) },
                                    onDuplicate = { main.navigate(IssuesFeature.screen(row.repository, row.number.toString(), "manage", "duplicate")) },
                                )
                            }
                        }
                    }
                    listFooter(state, model)
                }
            }
            ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
        }
    }

    val what = sheet ?: return
    val targets = rows.filter { if (target != null) it.key == target else it.key in selection }
    if (targets.isEmpty()) {
        // dealt with elsewhere meanwhile
        if (state.loaded) LaunchedEffect(Unit) { sheet = null }
        return
    }
    val repository = targets.first().repository
    when (what) {
        TriageSheet.LABELS -> LabelPicker(repository, emptySet(), onDone = { chosen ->
            if (chosen.isEmpty()) sheet = null
            else done(targets.map { Change.AddLabels(it.repository, it.number, chosen.map { l -> l.name }, chosen.map { l -> l.color }) }, R.string.issues_snack_labels)
        }, onDismiss = { sheet = null })
        TriageSheet.ASSIGNEES -> AssigneePicker(repository, emptySet(), onDone = { chosen ->
            if (chosen.isEmpty()) sheet = null
            else done(targets.map { Change.AddAssignees(it.repository, it.number, chosen.map { p -> p.login }) }, R.string.issues_snack_assigned)
        }, onDismiss = { sheet = null })
        TriageSheet.CLOSE -> CloseSheet(targets.size, onDismiss = { sheet = null }) { reason -> close(targets, reason) }
    }
}

private enum class TriageSheet { LABELS, ASSIGNEES, CLOSE }

@Composable
private fun TriageButtons(onLabel: () -> Unit, onAssign: () -> Unit, onClose: () -> Unit, onDuplicate: () -> Unit) {
    // the words line up with the title above
    FlowRow(Modifier.offset(x = (-6).dp)) {
        listOf(
            R.string.issues_label_action to onLabel, R.string.issues_assign to onAssign, R.string.issues_close_short to onClose, R.string.issues_duplicate_short to onDuplicate,
        ).forEach { (text, action) -> TextButton(onClick = action, modifier = Modifier.defaultMinSize(minWidth = 1.dp), contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(text)) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TriageSwipeRow(prefs: IssuesPrefs, enabled: Boolean, modifier: Modifier, onSwipe: (TriageSwipe) -> Unit, content: @Composable () -> Unit) {
    // not saved: a row that undo brings back starts where it belongs
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { it * 0.4f } }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    SwipeToDismissBox(
        state = state, modifier = modifier,
        enableDismissFromStartToEnd = enabled && prefs.swipeRight != TriageSwipe.NONE,
        enableDismissFromEndToStart = enabled && prefs.swipeLeft != TriageSwipe.NONE,
        onDismiss = { direction ->
            val action = if (direction == SwipeToDismissBoxValue.StartToEnd) prefs.swipeRight else prefs.swipeLeft
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onSwipe(action)
            scope.launch { state.reset() }
        },
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val action = if (toRight) prefs.swipeRight else prefs.swipeLeft
            val colors = MaterialTheme.colorScheme
            val background = when (action) {
                TriageSwipe.ASSIGN_ME -> colors.primaryContainer
                TriageSwipe.CLOSE_NOT_PLANNED -> colors.secondaryContainer
                TriageSwipe.LABEL -> colors.tertiaryContainer
                TriageSwipe.NONE -> Color.Transparent
            }
            Row(
                Modifier.fillMaxSize().background(background).padding(horizontal = 24.dp),
                horizontalArrangement = if (toRight) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(action.label), style = MaterialTheme.typography.labelLarge)
            }
        },
    ) { content() }
}
