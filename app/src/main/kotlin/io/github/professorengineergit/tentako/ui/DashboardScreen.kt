package io.github.professorengineergit.tentako.ui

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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

/** The sections of the maintainer dashboard, in the order a maintainer usually works them. */
enum class DashSection(@StringRes val label: Int, val reason: Reason?) {
    REVIEW(R.string.dash_needs_review, Reason.REVIEW_REQUESTED),
    ASSIGNED(R.string.dash_assigned, Reason.ASSIGN),
    MENTIONS(R.string.dash_mentions, Reason.MENTION),
    CI(R.string.dash_ci, Reason.CI),
    /** Open issues nobody labelled or assigned yet; loaded by the issues feature's triage list. */
    UNTRIAGED(R.string.dash_untriaged, null),
}

/** Sorts inbox notifications into the dashboard's sections (all but [DashSection.UNTRIAGED]). */
fun dashboardBuckets(items: List<Notification>): Map<DashSection, List<Notification>> =
    DashSection.entries.filter { it.reason != null }.associateWith { section -> items.filter { it.reason == section.reason } }

/** The section to show first: the first with something unread, else the first with anything, else triage. */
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

/**
 * Start screen of the maintainer layout: one tile per kind of work with its count, and the list
 * of the chosen tile below. Uses the inbox's notifications and the issues feature's triage queue.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(inbox: InboxViewModel, main: MainViewModel) {
    val state by inbox.state.collectAsStateWithLifecycle()
    val settings = LocalSettings.current
    LaunchedEffect(Unit) { inbox.load(refresh = false) }
    val buckets = dashboardBuckets(state.active)
    var chosen by rememberSaveable { mutableStateOf<DashSection?>(null) }
    // Pick the first section once; reading items must not make the screen jump to another.
    LaunchedEffect(state.loadedOnce) { if (chosen == null && state.loadedOnce) chosen = firstSection(buckets) }
    val section = chosen ?: DashSection.REVIEW
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.tab_dashboard))
                        state.fetchedAt?.let {
                            Text(
                                stringResource(R.string.updated, timeText(it)), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = { DrawerButton(main) },
                actions = { LayoutButton(main) },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DashSection.entries) { s ->
                    val list = buckets[s]
                    DashTile(s, count = list?.size, unread = list?.count { it.unread } ?: 0, selected = s == section) { chosen = s }
                }
            }
            StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            AnimatedContent(section, transitionSpec = { Motion.swap(settings.motion) }, label = "dashSection", modifier = Modifier.weight(1f)) { shown ->
                if (shown == DashSection.UNTRIAGED) {
                    TriageList(null, main)
                } else {
                    NotificationSection(buckets[shown].orEmpty(), state, inbox, main)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationSection(items: List<Notification>, state: InboxState, inbox: InboxViewModel, main: MainViewModel) {
    val settings = LocalSettings.current
    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }?.let { Motion.threadKey(it.repository, it.number) }
    PullToRefreshBox(isRefreshing = state.loading && state.loadedOnce, onRefresh = { inbox.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
        when {
            !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            items.isEmpty() && state.problem != null -> EmptyState(
                TentakoIcons.CloudOff, state.problem.message(), action = stringResource(R.string.retry),
            ) { inbox.load(refresh = true) }
            items.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.dash_empty), stringResource(R.string.dash_empty_text))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                    SwipeRow(
                        item = item,
                        onAction = { action -> swipeAction(action, item, inbox, snooze = null) },
                        onOpen = { openNotification(item, inbox, main, settings.openMarksRead) },
                        highlighted = open != null && item.number?.let { Motion.threadKey(item.repository, it) } == open,
                        modifier = Modifier.animateItem(Motion.itemFade(settings.motion), Motion.itemPlacement(settings.motion), Motion.itemFade(settings.motion))
                            .padding(horizontal = GroupMargin, vertical = GroupGap / 2).clip(groupShape(index, items.size)),
                    )
                }
            }
        }
    }
}

@Composable
private fun DashTile(section: DashSection, count: Int?, unread: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val level = LocalSettings.current.motion
    val container by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerHigh, label = "tile")
    val content = if (selected) colors.onPrimaryContainer else colors.onSurface
    val scale by animateFloatAsState(if (selected) 1f else 0.96f, Motion.bouncy(level), label = "tileScale")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(if (selected) 24.dp else 16.dp),
        color = container,
        contentColor = content,
        modifier = Modifier.width(132.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { role = Role.Tab; this.selected = selected },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(sectionIcon(section), null, Modifier.size(20.dp), tint = if (selected) colors.primary else colors.onSurfaceVariant)
            Text(
                count?.toString() ?: "·", style = MaterialTheme.typography.headlineMedium,
                color = if (unread > 0 && !selected) colors.primary else content,
            )
            Text(stringResource(section.label), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
