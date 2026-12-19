package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Route
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import kotlinx.coroutines.launch

@Composable
fun TriageScreen(repository: String, main: MainViewModel) {
    ScreenScaffold(stringResource(R.string.issues_triage), main, subtitle = repository) { padding ->
        TriageList(listOf(repository), main, Modifier.padding(padding))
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
    LaunchedEffect(Unit) { IssuesStore.loadViewer() }
    // no repos or owner: everything of the signed-in user
    val scope = triageScope(repos, owner ?: viewer.takeIf { repos.isNullOrEmpty() })
    if (scope.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    val model: IssueSearchModel = viewModel(key = "issues:triage:" + scope.joinToString(" ")) { IssueSearchModel(scope) }
    val filter = IssueFilter.triage(prefs.triageUnlabeled, prefs.triageUnassigned, prefs.triageLabel)
    LaunchedEffect(filter) { model.apply(filter) }
    val state by model.state.collectAsStateWithLifecycle()
    val multiRepo = scope.size != 1 || !scope[0].startsWith("repo:")

    var handled by remember { mutableStateOf(emptySet<String>()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var picker by remember { mutableStateOf<Pair<Picker, List<IssueRow>>?>(null) }
    var closing by remember { mutableStateOf<List<IssueRow>?>(null) }
    val rows = state.rows.filter { it.key !in handled }
    val selecting = selected.isNotEmpty()

    fun done(targets: List<IssueRow>, changes: List<Change>, message: Int, args: List<Any> = emptyList()) {
        val keys = targets.map { it.key }.toSet()
        handled = handled + keys
        selected = selected - keys
        IssuesStore.changeAll(changes, message, args) { handled = handled - keys }
    }

    fun assignMe(targets: List<IssueRow>) {
        val me = viewer ?: return
        done(targets, targets.map { Change.AddAssignees(it.repository, it.number, listOf(me)) }, R.string.issues_snack_assigned)
    }

    fun closeNotPlanned(targets: List<IssueRow>) =
        done(targets, targets.map { Change.Close(it.repository, it.number, "not_planned") }, R.string.issues_snack_closed_count, listOf(targets.size))

    fun swipe(action: TriageSwipe, row: IssueRow) = when (action) {
        TriageSwipe.ASSIGN_ME -> assignMe(listOf(row))
        TriageSwipe.CLOSE_NOT_PLANNED -> closeNotPlanned(listOf(row))
        TriageSwipe.LABEL -> picker = Picker.LABELS to listOf(row)
        TriageSwipe.NONE -> {}
    }

    Column(modifier.fillMaxSize()) {
        if (selecting) {
            val targets = rows.filter { it.key in selected }
            val oneRepo = targets.map { it.repository }.distinct().size == 1
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
                    Text(pluralStringResource(R.plurals.issues_selected, targets.size, targets.size), Modifier.weight(1f))
                    IconButton(enabled = oneRepo, onClick = { picker = Picker.LABELS to targets }) { Icon(IssueIcons.Label, stringResource(R.string.issues_add_labels)) }
                    IconButton(enabled = oneRepo, onClick = { picker = Picker.ASSIGNEES to targets }) { Icon(Icons.Filled.Person, stringResource(R.string.issues_assign)) }
                    IconButton(onClick = { closing = targets }) { Icon(TentakoIcons.NotPlanned, stringResource(R.string.issues_close_not_planned)) }
                }
            }
        }
        StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        val list = rememberLazyListState()
        val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= list.layoutInfo.totalItemsCount - 5 } == true } }
        LaunchedEffect(nearEnd) { if (nearEnd) model.more() }
        PullToRefreshBox(isRefreshing = state.loading && state.loaded, onRefresh = { handled = emptySet(); model.refresh() }, modifier = Modifier.fillMaxSize()) {
            when {
                !state.loaded && state.problem != null -> EmptyState(TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry)) { model.refresh() }
                !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                rows.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.issues_triage_empty), stringResource(R.string.issues_triage_empty_text))
                else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Text(
                            pluralStringResource(R.plurals.issues_triage_waiting, state.total, state.total),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                    items(rows, key = { it.key }) { row ->
                        val toggle = { selected = if (row.key in selected) selected - row.key else selected + row.key }
                        TriageSwipeRow(prefs, enabled = !selecting, onSwipe = { swipe(it, row) }) {
                            IssueRowItem(
                                row, multiRepo, selected = row.key in selected, selecting = selecting,
                                onClick = { if (selecting) toggle() else main.navigate(Route.Thread(row.repository, row.number, row.title)) },
                                onLongClick = toggle,
                            ) {
                                if (!selecting) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { picker = Picker.LABELS to listOf(row) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.issues_label_action)) }
                                    TextButton(onClick = { picker = Picker.ASSIGNEES to listOf(row) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.issues_assign)) }
                                    TextButton(onClick = { closeNotPlanned(listOf(row)) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.issues_close_short)) }
                                    TextButton(
                                        onClick = { main.navigate(IssuesFeature.screen(row.repository, row.number.toString(), "manage", "duplicate")) },
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) { Text(stringResource(R.string.issues_duplicate_short)) }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    if (!state.end) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                }
            }
        }
    }

    picker?.let { (kind, targets) ->
        val repository = targets.first().repository
        when (kind) {
            Picker.LABELS -> LabelPicker(repository, emptySet(), onDone = { chosen ->
                picker = null
                if (chosen.isNotEmpty()) done(targets, targets.map { Change.AddLabels(it.repository, it.number, chosen.map { l -> l.name }) }, R.string.issues_snack_labels)
            }, onDismiss = { picker = null })
            Picker.ASSIGNEES -> AssigneePicker(repository, emptySet(), onDone = { chosen ->
                picker = null
                if (chosen.isNotEmpty()) done(targets, targets.map { Change.AddAssignees(it.repository, it.number, chosen.map { p -> p.login }) }, R.string.issues_snack_assigned)
            }, onDismiss = { picker = null })
            else -> picker = null
        }
    }
    closing?.let { targets ->
        ConfirmDialog(
            stringResource(R.string.issues_close_confirm_title),
            pluralStringResource(R.plurals.issues_close_confirm_text, targets.size, targets.size, targets.joinToString(", ") { "#${it.number}" }),
            stringResource(R.string.issues_close_not_planned),
            onConfirm = { closing = null; closeNotPlanned(targets) },
            onDismiss = { closing = null },
        )
    }
}

private val IssueRow.key get() = "$repository#$number"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TriageSwipeRow(prefs: IssuesPrefs, enabled: Boolean, onSwipe: (TriageSwipe) -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    SwipeToDismissBox(
        state = state,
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
