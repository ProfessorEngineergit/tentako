package io.github.professorengineergit.tentako.features.issues

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.Problem
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.timeText
import kotlin.coroutines.cancellation.CancellationException

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TimelineScreen(repository: String, number: Int, main: MainViewModel) {
    val context = LocalContext.current
    val prefs by IssuesSettings.state.collectAsState()
    var loaded by remember { mutableStateOf<Loaded<List<TimelineEvent>>?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var loading by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var comments by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(attempt) {
        loading = true
        problem = null
        try {
            loaded = IssuesStore.timeline(repository, number, refresh = attempt > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = e.problem(context)
        }
        loading = false
    }
    ScreenScaffold(stringResource(R.string.issues_timeline), main, subtitle = "$repository #$number") { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = comments, onClick = { comments = !comments }, label = { Text(stringResource(R.string.issues_show_comments)) })
                FilterChip(
                    selected = prefs.minorEvents, onClick = { IssuesSettings.update { it.copy(minorEvents = !it.minorEvents) } },
                    label = { Text(stringResource(R.string.issues_show_minor)) },
                )
            }
            StaleBanner(loaded?.stale, loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            PullToRefreshBox(isRefreshing = loading && loaded != null, onRefresh = { attempt++ }, modifier = Modifier.fillMaxSize()) {
                val events = loaded?.value?.filter { (comments || it.kind != "commented") && (prefs.minorEvents || !it.minor) }
                when {
                    events == null && problem != null -> EmptyState(TentakoIcons.CloudOff, problem!!.message(), action = stringResource(R.string.retry)) { attempt++ }
                    events == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    events.isEmpty() -> EmptyState(IssueIcons.Timeline, stringResource(R.string.issues_timeline_empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                        items(events) { event ->
                            EventRow(event, compact = false, main = main)
                            if (event.kind == "commented" || event.kind == "reviewed") HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

// comments show full text in full screen mode
@Composable
fun EventRow(event: TimelineEvent, compact: Boolean, main: MainViewModel) {
    val url = event.url
    val modifier = if (url != null) Modifier.clickable { main.openLink(url) } else Modifier
    Row(modifier.fillMaxWidth().padding(vertical = if (compact) 3.dp else 6.dp), verticalAlignment = Alignment.Top) {
        Icon(eventIcon(event.kind), null, Modifier.size(18.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 10.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    eventText(event), style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (compact) 1 else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if ((event.kind == "labeled" || event.kind == "unlabeled") && event.subject.isNotEmpty()) {
                    Box(Modifier.padding(start = 6.dp).widthIn(max = 160.dp)) { LabelChip(event.subject, event.detail) }
                }
            }
            Text(timeText(event.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!compact && (event.kind == "commented" || event.kind == "reviewed") && event.detail.isNotBlank()) MarkdownText(event.detail)
        }
    }
}

private fun eventIcon(kind: String): ImageVector = when (kind) {
    "labeled", "unlabeled" -> IssueIcons.Label
    "assigned", "unassigned", "review_requested", "review_request_removed" -> Icons.Filled.Person
    "milestoned", "demilestoned" -> IssueIcons.Milestone
    "renamed" -> Icons.Filled.Edit
    "closed" -> stateIcon(ItemState.CLOSED, false)
    "reopened" -> stateIcon(ItemState.OPEN, false)
    "merged" -> stateIcon(ItemState.MERGED, true)
    "referenced", "committed" -> TentakoIcons.Commit
    "cross-referenced", "connected", "disconnected", "marked_as_duplicate", "unmarked_as_duplicate" -> IssueIcons.Link
    "locked", "unlocked" -> IssueIcons.Lock
    "pinned", "unpinned" -> IssueIcons.Pin
    "commented", "reviewed" -> TentakoIcons.Discussion
    "issue_type_added", "issue_type_changed", "issue_type_removed" -> IssueIcons.Type
    "subscribed", "unsubscribed", "mentioned" -> IssueIcons.Bell
    else -> IssueIcons.Timeline
}

@Composable
private fun eventText(e: TimelineEvent): String {
    val who = e.actor
    return when (e.kind) {
        "labeled" -> stringResource(R.string.issues_event_labeled, who)
        "unlabeled" -> stringResource(R.string.issues_event_unlabeled, who)
        "assigned" -> if (e.subject == who) stringResource(R.string.issues_event_self_assigned, who) else stringResource(R.string.issues_event_assigned, who, e.subject)
        "unassigned" -> stringResource(R.string.issues_event_unassigned, who, e.subject)
        "milestoned" -> stringResource(R.string.issues_event_milestoned, who, e.subject)
        "demilestoned" -> stringResource(R.string.issues_event_demilestoned, who, e.subject)
        "renamed" -> stringResource(R.string.issues_event_renamed, who, e.detail, e.subject)
        "closed" -> when (e.subject) {
            "not_planned" -> stringResource(R.string.issues_event_closed_not_planned, who)
            "duplicate" -> stringResource(R.string.issues_event_closed_duplicate, who)
            else -> if (e.detail.isNotEmpty()) stringResource(R.string.issues_event_closed_commit, who, e.detail) else stringResource(R.string.issues_event_closed, who)
        }
        "reopened" -> stringResource(R.string.issues_event_reopened, who)
        "merged" -> stringResource(R.string.issues_event_merged, who, e.detail)
        "referenced" -> stringResource(R.string.issues_event_referenced, who, e.subject)
        "cross-referenced" -> stringResource(R.string.issues_event_cross_referenced, who, e.subject, e.detail)
        "review_requested" -> stringResource(R.string.issues_event_review_requested, who, e.subject)
        "review_request_removed" -> stringResource(R.string.issues_event_review_request_removed, who, e.subject)
        "reviewed" -> when (e.subject) {
            "approved" -> stringResource(R.string.issues_event_approved, who)
            "changes_requested" -> stringResource(R.string.issues_event_changes_requested, who)
            else -> stringResource(R.string.issues_event_reviewed, who)
        }
        "commented" -> stringResource(R.string.issues_event_commented, who)
        "committed" -> stringResource(R.string.issues_event_committed, who, e.subject, e.detail)
        "locked" -> if (e.subject.isNotEmpty()) stringResource(R.string.issues_event_locked_as, who, lockReasonText(e.subject)) else stringResource(R.string.issues_event_locked, who)
        "unlocked" -> stringResource(R.string.issues_event_unlocked, who)
        "pinned" -> stringResource(R.string.issues_event_pinned, who)
        "unpinned" -> stringResource(R.string.issues_event_unpinned, who)
        "transferred" -> stringResource(R.string.issues_event_transferred, who)
        "marked_as_duplicate" -> stringResource(R.string.issues_event_marked_duplicate, who)
        "unmarked_as_duplicate" -> stringResource(R.string.issues_event_unmarked_duplicate, who)
        "connected" -> stringResource(R.string.issues_event_connected, who)
        "disconnected" -> stringResource(R.string.issues_event_disconnected, who)
        "head_ref_deleted" -> stringResource(R.string.issues_event_branch_deleted, who)
        "head_ref_restored" -> stringResource(R.string.issues_event_branch_restored, who)
        "head_ref_force_pushed", "base_ref_force_pushed" -> stringResource(R.string.issues_event_force_pushed, who)
        "convert_to_draft" -> stringResource(R.string.issues_event_draft, who)
        "ready_for_review" -> stringResource(R.string.issues_event_ready, who)
        "mentioned" -> stringResource(R.string.issues_event_mentioned, who)
        "subscribed" -> stringResource(R.string.issues_event_subscribed, who)
        "unsubscribed" -> stringResource(R.string.issues_event_unsubscribed, who)
        "comment_deleted" -> stringResource(R.string.issues_event_comment_deleted, who)
        "issue_type_added" -> stringResource(R.string.issues_event_type_added, who, e.subject)
        "issue_type_changed" -> stringResource(R.string.issues_event_type_changed, who, e.detail, e.subject)
        "issue_type_removed" -> stringResource(R.string.issues_event_type_removed, who, e.subject.ifEmpty { e.detail })
        else -> stringResource(R.string.issues_event_other, who, e.kind.replace('_', ' '))
    }
}
