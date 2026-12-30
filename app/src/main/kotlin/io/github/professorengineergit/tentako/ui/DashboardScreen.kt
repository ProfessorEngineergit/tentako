package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.platform.LocalDensity
import io.github.professorengineergit.tentako.data.Freshness
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.remember
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.FilterChip
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.features.issues.TriageList

/** in the order maintainers usually work through them */
enum class DashSection(@StringRes val label: Int, val reason: Reason?) {
    REVIEW(R.string.dash_needs_review, Reason.REVIEW_REQUESTED),
    ASSIGNED(R.string.dash_assigned, Reason.ASSIGN),
    MENTIONS(R.string.dash_mentions, Reason.MENTION),
    CI(R.string.dash_ci, Reason.CI),
    /** unlabelled and unassigned; comes from the issues feature's triage list */
    UNTRIAGED(R.string.dash_untriaged, null),
}

/** everything except [DashSection.UNTRIAGED] */
fun dashboardBuckets(items: List<Notification>): Map<DashSection, List<Notification>> =
    DashSection.entries.filter { it.reason != null }.associateWith { section -> items.filter { it.reason == section.reason } }

/** first with unread, else first non-empty, else triage */
fun firstSection(buckets: Map<DashSection, List<Notification>>): DashSection =
    buckets.entries.firstOrNull { (_, list) -> list.any { it.unread } }?.key
        ?: buckets.entries.firstOrNull { (_, list) -> list.isNotEmpty() }?.key
        ?: DashSection.UNTRIAGED

private fun sectionIcon(section: DashSection): ImageVector = when (section) {
    DashSection.REVIEW -> TentakoIcons.PullRequest
    DashSection.ASSIGNED -> TentakoIcons.Work
    DashSection.MENTIONS -> TentakoIcons.Discussion
    DashSection.CI -> TentakoIcons.Checks
    DashSection.UNTRIAGED -> TentakoIcons.IssueOpen
}

/** Maintainer start screen. Built from inbox notifications plus the issues triage queue. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(inbox: InboxViewModel, main: MainViewModel) {
    val state by inbox.state.collectAsStateWithLifecycle()
    val settings = LocalSettings.current
    LaunchedEffect(Unit) { if (!state.loadedOnce) inbox.load(refresh = false) }
    KeepFresh(state.fetchedAt, busy = state.loading, scopes = remember { setOf(Freshness.INBOX) }) { inbox.load(it) }
    val buckets = dashboardBuckets(state.active)
    var chosen by rememberSaveable { mutableStateOf<DashSection?>(null) }
    // only once, otherwise reading items makes the screen jump to another section
    LaunchedEffect(state.loadedOnce) { if (chosen == null && state.loadedOnce) chosen = firstSection(buckets) }
    val section = chosen ?: DashSection.REVIEW
    val scroll = rootScroll()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            RootTopBar(
                title = stringResource(R.string.tab_dashboard), subtitle = state.fetchedAt?.let { updatedText(it) }, scroll = scroll,
                navigationIcon = { DrawerButton(main) }, actions = { LayoutButton(main) },
            )
        },
    ) { padding ->
        BehindBars(padding) { Column(Modifier.fillMaxSize().underBars(padding)) {
            // a low window has no height for tiles
            val low = LocalWindowShape.current.low
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (low) 0.dp else 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DashSection.entries) { s ->
                    val list = buckets[s]
                    val unread = list?.count { it.unread } ?: 0
                    if (low) FilterChip(
                        selected = s == section, onClick = { chosen = s },
                        label = { Text(listOfNotNull(stringResource(s.label), unread.takeIf { it > 0 }?.toString()).joinToString(" ")) },
                    ) else DashTile(s, total = list?.size, unread = unread, selected = s == section) { chosen = s }
                }
            }
            StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            MissingAccounts(state.missing) { inbox.load(refresh = true) }
            if (state.loadedOnce && state.stale == null) state.problem?.let { RefreshFailed(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { inbox.load(refresh = true) } }
            AnimatedContent(section, transitionSpec = { Motion.swap(settings.motion) }, label = "dashSection", modifier = Modifier.weight(1f)) { shown ->
                if (shown == DashSection.UNTRIAGED) {
                    TriageList(null, main)
                } else {
                    NotificationSection(buckets[shown].orEmpty(), state, inbox, main)
                }
            }
        } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationSection(items: List<Notification>, state: InboxState, inbox: InboxViewModel, main: MainViewModel) {
    val settings = LocalSettings.current
    var snoozing by remember { mutableStateOf<Notification?>(null) }
    snoozing?.let { item -> SnoozeSheet(onDismiss = { snoozing = null }) { until -> inbox.snooze(item, until); snoozing = null } }
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }?.let { Motion.threadKey(it.repository, it.number) }
    val list = rememberLazyListState()
    KeepTop(list, items)
    RefreshBox(isRefreshing = state.loading && state.loadedOnce, onRefresh = { inbox.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
        when {
            !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
            items.isEmpty() && state.problem != null -> EmptyState(
                TentakoIcons.CloudOff, state.problem.message(), action = stringResource(R.string.retry),
            ) { inbox.load(refresh = true) }
            items.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.dash_empty), stringResource(R.string.dash_empty_text))
            else -> LazyColumn(Modifier.fillMaxSize(), list, contentPadding = listEnd()) {
                itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                    SwipeRow(
                        item = item,
                        onAction = { action -> swipeAction(action, item, inbox, snooze = { snoozing = item }) },
                        onOpen = { openNotification(item, inbox, main, settings.openMarksRead) },
                        highlighted = open != null && item.number?.let { Motion.threadKey(item.repository, it) } == open,
                        modifier = Modifier.animateItem(Motion.itemFade(settings.motion), Motion.itemPlacement(settings.motion), Motion.itemFade(settings.motion))
                            .padding(horizontal = GroupMargin, vertical = GroupGap / 2).clip(groupShape(index, items.size)),
                    )
                }
            }
        }
        if (items.isNotEmpty()) ToTop(list, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
    }
}

@Composable
private fun DashTile(section: DashSection, total: Int?, unread: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val level = LocalSettings.current.motion
    val container by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerHigh, label = "tile")
    val content = if (selected) colors.onPrimaryContainer else colors.onSurface
    val scale by animateFloatAsState(if (selected) 1f else 0.96f, Motion.bouncy(level), label = "tileScale")
    // what waits for you, like the chips in the inbox; the rest is said next to it
    val counted = total?.let { stringResource(R.string.dash_unread_of, unread, it) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(if (selected) 24.dp else 16.dp),
        color = container,
        contentColor = content,
        modifier = Modifier.width(132.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)).graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { role = Role.Tab; this.selected = selected; if (counted != null) stateDescription = counted },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(sectionIcon(section), null, Modifier.size(20.dp), tint = if (selected) colors.primary else colors.onSurfaceVariant)
            Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.Bottom) {
                Text(
                    if (total == null) "" else unread.toString(), style = MaterialTheme.typography.headlineMedium,
                    color = if (unread > 0 && !selected) colors.primary else content,
                )
                if (total != null && total > unread) Text(
                    " / $total", style = MaterialTheme.typography.labelLarge, color = if (selected) content else colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Text(stringResource(section.label), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
