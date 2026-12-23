package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.ui.LocalCoveredEnd
import io.github.professorengineergit.tentako.ui.underBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.features.repos.LoadModel
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LabelChip
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.MarkdownText
import io.github.professorengineergit.tentako.ui.RefreshBox
import io.github.professorengineergit.tentako.ui.RefreshFailed
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.ThreadSeeds
import io.github.professorengineergit.tentako.ui.ToTop
import io.github.professorengineergit.tentako.ui.problem
import io.github.professorengineergit.tentako.ui.stateIcon
import io.github.professorengineergit.tentako.ui.timeText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TimelineScreen(repository: String, number: Int, main: MainViewModel) {
    val prefs by IssuesSettings.state.collectAsState()
    val model = viewModel(key = "issues:timeline:$repository#$number") { LoadModel { IssuesStore.timeline(repository, number, it) } }
    val state by model.state.collectAsStateWithLifecycle()
    val (loaded, loading, problem) = state
    var comments by rememberSaveable { mutableStateOf(true) }
    val list = rememberLazyListState()
    val pull = ThreadSeeds.of(repository, number)?.isPullRequest ?: loaded?.value.orEmpty().any { it.kind == "committed" || it.kind == "merged" }
    ScreenScaffold(stringResource(R.string.issues_timeline), main, subtitle = "$repository #$number") { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            FlowRow(Modifier.readable().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = comments, onClick = { comments = !comments }, label = { Text(stringResource(R.string.issues_show_comments)) })
                FilterChip(
                    selected = prefs.minorEvents, onClick = { IssuesSettings.update { it.copy(minorEvents = !it.minorEvents) } },
                    label = { Text(stringResource(R.string.issues_show_minor)) },
                )
            }
            StaleBanner(loaded?.stale, loaded?.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (loaded != null && loaded.stale == null) problem?.let { RefreshFailed(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { model.load(true) } }
            RefreshBox(isRefreshing = loading && loaded != null, onRefresh = { model.load(true) }, modifier = Modifier.fillMaxSize()) {
                val all = loaded?.value
                val events = remember(all, comments, prefs.minorEvents) { all?.shown(comments, prefs.minorEvents) }
                when {
                    events == null && problem != null -> EmptyState(TentakoIcons.CloudOff, problem.message(), action = stringResource(R.string.retry)) { model.load(true) }
                    events == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                    events.isEmpty() -> EmptyState(IssueIcons.Timeline, stringResource(R.string.issues_timeline_empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = LocalCoveredEnd.current + 16.dp)) {
                        items(events) { event ->
                            Column(Modifier.readable()) {
                                EventRow(event, compact = false, main = main, isPullRequest = pull, repository = repository)
                                if (event.kind == "commented" || event.kind == "reviewed") HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
                ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
            }
        }
    }
}

/** what is worth a row. A merge also closes, that is one event and not two */
internal fun List<TimelineEvent>.shown(comments: Boolean, minor: Boolean): List<TimelineEvent> {
    val merges = filter { it.kind == "merged" }.map { it.createdAt }
    return filter { e ->
        (comments || e.kind != "commented") && (minor || !e.minor) &&
            !(e.kind == "closed" && merges.any { kotlin.math.abs(it - e.createdAt) < 60_000 })
    }
}

/** "#12" inside the same repository */
internal fun shortReference(reference: String, repository: String): String =
    if (repository.isNotEmpty() && reference.startsWith("$repository#", ignoreCase = true)) reference.drop(repository.length) else reference

// comments show full text in full screen mode
@Composable
fun EventRow(event: TimelineEvent, compact: Boolean, main: MainViewModel, isPullRequest: Boolean, modifier: Modifier = Modifier, repository: String = "") {
    val url = event.url
    val label = event.kind == "labeled" || event.kind == "unlabeled"
    Row(
        (if (url != null) Modifier.clickable { main.openLink(url) } else Modifier).then(modifier).fillMaxWidth().padding(vertical = if (compact) 4.dp else 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(eventIcon(event, isPullRequest), null, Modifier.padding(top = 2.dp).size(20.dp), tint = eventTint(event, isPullRequest))
        Column(Modifier.padding(start = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(
                    eventText(event, repository), style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (compact) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                )
                if (label && event.subject.isNotEmpty()) LabelChip(event.subject, event.detail)
            }
            Text(timeText(event.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!compact && (event.kind == "commented" || event.kind == "reviewed") && event.detail.isNotBlank()) MarkdownText(event.detail)
        }
    }
}

private fun eventState(event: TimelineEvent): ItemState? = when (event.kind) {
    "closed" -> if (event.subject == "not_planned" || event.subject == "duplicate") ItemState.NOT_PLANNED else ItemState.CLOSED
    "reopened", "ready_for_review" -> ItemState.OPEN
    "merged" -> ItemState.MERGED
    "convert_to_draft" -> ItemState.DRAFT
    else -> null
}

/** changes of the state wear its colour, the rest stays quiet */
@Composable
private fun eventTint(event: TimelineEvent, isPullRequest: Boolean): Color = eventState(event)?.let { LocalStateColors.current.of(it, isPullRequest) } ?: MaterialTheme.colorScheme.onSurfaceVariant

private fun eventIcon(event: TimelineEvent, isPullRequest: Boolean): ImageVector = eventState(event)?.let { stateIcon(it, isPullRequest) } ?: when (event.kind) {
    "labeled", "unlabeled" -> IssueIcons.Label
    "assigned", "unassigned", "review_requested", "review_request_removed" -> Icons.Outlined.Person
    "milestoned", "demilestoned" -> IssueIcons.Milestone
    "renamed" -> Icons.Outlined.Edit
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
private fun eventText(e: TimelineEvent, repository: String): String {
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
        "cross-referenced" -> stringResource(R.string.issues_event_cross_referenced, who, shortReference(e.subject, repository), e.detail)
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
