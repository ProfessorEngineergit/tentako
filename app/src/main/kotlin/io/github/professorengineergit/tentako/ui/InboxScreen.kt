package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.data.SwipeAction
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun InboxScreen(model: InboxViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    var snoozing by remember { mutableStateOf<Notification?>(null) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val settings = LocalSettings.current
    val selection = rememberSelection()
    var snoozingMany by remember { mutableStateOf<List<Notification>?>(null) }
    LaunchedEffect(Unit) { model.load(refresh = false) }
    val shown = state.sections.flatMap { it.items }
    LaunchedEffect(shown) { selection.retain(shown.map { it.id }.toSet()) }
    LaunchedEffect(state.filter) { selection.clear() }
    val picked = { shown.filter { it.id in selection } }

    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }?.let { Motion.threadKey(it.repository, it.number) }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (selection.active) SelectionBar(selection, all = { shown.map { it.id } }) {
                IconButton(onClick = { model.done(picked()); selection.clear() }) { Icon(TentakoIcons.Done, stringResource(R.string.action_done)) }
                IconButton(onClick = { model.read(picked()); selection.clear() }) { Icon(TentakoIcons.MarkRead, stringResource(R.string.action_read)) }
                if (state.filter != InboxFilter.SNOOZED) {
                    IconButton(onClick = { snoozingMany = picked() }) { Icon(TentakoIcons.Snooze, stringResource(R.string.action_snooze)) }
                }
                IconButton(onClick = { model.mute(picked()); selection.clear() }) { Icon(TentakoIcons.Mute, stringResource(R.string.action_mute)) }
            } else RootTopBar(
                title = stringResource(R.string.tab_inbox),
                subtitle = state.fetchedAt?.let { stringResource(R.string.updated, timeText(it)) },
                scroll = scroll,
                navigationIcon = { DrawerButton(main) },
                actions = { LayoutButton(main) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FilterRow(state, model::setFilter)
            StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            PullToRefreshBox(isRefreshing = state.loading && state.loadedOnce, onRefresh = { model.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
                when {
                    !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    state.sections.isEmpty() && state.problem != null -> EmptyState(
                        TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry),
                    ) { model.load(refresh = true) }
                    state.sections.isEmpty() -> EmptyState(TentakoIcons.Done, stringResource(R.string.empty_inbox), stringResource(R.string.empty_inbox_text))
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        state.problem?.let { problem ->
                            item { Text(problem.message(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
                        }
                        state.sections.forEach { section ->
                            if (section.titleRes != null || section.title != null) {
                                stickyHeader(key = "h:${section.titleRes}:${section.title}") {
                                    SectionHeader(section.titleRes?.let { stringResource(it) } ?: section.title.orEmpty())
                                }
                            }
                            itemsIndexed(section.items, key = { _, it -> it.id }) { index, item ->
                                SwipeRow(
                                    item = item,
                                    onAction = { action ->
                                        swipeAction(action, item, model, snooze = if (state.filter == InboxFilter.SNOOZED) null else ({ snoozing = it }))
                                    },
                                    onOpen = { openNotification(item, model, main, settings.openMarksRead) },
                                    highlighted = open != null && item.number?.let { Motion.threadKey(item.repository, it) } == open,
                                    selection = selection,
                                    modifier = Modifier.animateItem(
                                        Motion.itemFade(settings.motion), Motion.itemPlacement(settings.motion), Motion.itemFade(settings.motion),
                                    ).padding(horizontal = GroupMargin, vertical = GroupGap / 2).clip(groupShape(index, section.items.size)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    snoozing?.let { item -> SnoozeSheet(onDismiss = { snoozing = null }) { until -> model.snooze(item, until); snoozing = null } }
    snoozingMany?.let { items ->
        SnoozeSheet(onDismiss = { snoozingMany = null }) { until -> model.snooze(items, until); snoozingMany = null; selection.clear() }
    }
}

@Composable
private fun FilterRow(state: InboxState, onSelect: (InboxFilter) -> Unit) {
    var more by remember { mutableStateOf(false) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(InboxFilter.entries.filter { it.primary }) { filter ->
            FilterChip(
                selected = state.filter == filter,
                onClick = { onSelect(filter) },
                label = { Text(chipLabel(filter, state.counts[filter] ?: 0)) },
            )
        }
        item {
            val secondary = state.filter.takeIf { !it.primary }
            Box {
                FilterChip(
                    selected = secondary != null,
                    onClick = { more = true },
                    label = { Text(secondary?.let { chipLabel(it, state.counts[it] ?: 0) } ?: stringResource(R.string.filter_more)) },
                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
                )
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    InboxFilter.entries.filter { !it.primary }.forEach { filter ->
                        DropdownMenuItem(
                            text = { Text(chipLabel(filter, state.counts[filter] ?: 0)) },
                            onClick = {
                                onSelect(filter)
                                more = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun chipLabel(filter: InboxFilter, count: Int): String =
    stringResource(filter.label) + if (count > 0 && filter != InboxFilter.ALL) " $count" else ""

/** Opens a notification's thread (or its page) and marks it read if the settings say so. */
fun openNotification(item: Notification, model: InboxViewModel, main: MainViewModel, marksRead: Boolean) {
    if (marksRead) model.read(item)
    item.account?.let { login ->
        // Another account's thread may be private to it: open it as that account.
        if (!AppGraph.switchAccount(login, item.webUrl)) Snacks.show(Snack(R.string.accounts_wait_for_outbox))
        return
    }
    // Seen now, so it need not wait in the shade.
    if (!AppGraph.session.demo) Notifier(AppGraph.context).let { it.cancel(item.id); it.updateSummary(silent = true, removed = listOf(item.id)) }
    val number = item.number
    if (number != null) main.navigate(Route.Thread(item.repository, number, item.title)) else main.openLink(item.webUrl)
}

/** Runs a swipe. Without [snooze] (in the snoozed list) the snooze swipe wakes the item instead. */
fun swipeAction(action: SwipeAction, item: Notification, model: InboxViewModel, snooze: ((Notification) -> Unit)?) {
    when (action) {
        SwipeAction.DONE -> model.done(item)
        SwipeAction.READ -> model.read(item)
        SwipeAction.SNOOZE -> if (snooze == null) model.wake(item) else snooze(item)
        SwipeAction.NONE -> Unit
    }
}

/**
 * A notification row with the swipes from the settings. The colour fills in and the icon pops
 * once the swipe goes far enough to count, with a light tick, so it is clear before letting go.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeRow(
    item: Notification,
    onAction: (SwipeAction) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier,
    highlighted: Boolean = false,
    selection: Selection? = null,
) {
    val selecting = selection?.active == true
    val settings = LocalSettings.current
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { it * SWIPE_THRESHOLD })
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(0) }
    // Far enough to count once let go: the same rule the swipe itself uses.
    val armed by remember {
        derivedStateOf { width > 0 && abs(runCatching { state.requireOffset() }.getOrDefault(0f)) >= width * SWIPE_THRESHOLD }
    }
    LaunchedEffect(armed) { if (armed) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    SwipeToDismissBox(
        state = state,
        modifier = modifier.onSizeChanged { width = it.width },
        enableDismissFromStartToEnd = !selecting && settings.swipeRight != SwipeAction.NONE,
        enableDismissFromEndToStart = !selecting && settings.swipeLeft != SwipeAction.NONE,
        onDismiss = { direction ->
            val action = if (direction == SwipeToDismissBoxValue.StartToEnd) settings.swipeRight else settings.swipeLeft
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onAction(action)
            if (action != SwipeAction.DONE) scope.launch { state.reset() }
        },
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val action = if (toRight) settings.swipeRight else settings.swipeLeft
            val colors = MaterialTheme.colorScheme
            val (color, icon, label) = when (action) {
                SwipeAction.DONE -> Triple(colors.primaryContainer, TentakoIcons.Done, R.string.action_done)
                SwipeAction.READ -> Triple(colors.secondaryContainer, TentakoIcons.MarkRead, R.string.action_read)
                SwipeAction.SNOOZE -> Triple(colors.tertiaryContainer, TentakoIcons.Snooze, R.string.action_snooze)
                SwipeAction.NONE -> Triple(Color.Transparent, TentakoIcons.Done, R.string.action_done)
            }
            val background by animateColorAsState(if (armed) color else colors.surfaceContainerHigh, label = "swipeColor")
            val scale by animateFloatAsState(if (armed) 1.2f else 0.85f, Motion.bouncy(settings.motion), label = "swipeIcon")
            Row(
                Modifier.fillMaxSize().background(background).padding(horizontal = 24.dp),
                horizontalArrangement = if (toRight) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
            }
        },
    ) {
        NotificationRow(item, highlighted, onOpen, selection)
    }
}

private const val SWIPE_THRESHOLD = 0.35f

@Composable
private fun NotificationRow(item: Notification, highlighted: Boolean, onOpen: () -> Unit, selection: Selection?) {
    val selected = selection != null && item.id in selection
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.containerTransform(item.number?.let { Motion.threadKey(item.repository, it) })
            .fillMaxWidth().background(if (highlighted || selected) colors.secondaryContainer else colors.surfaceContainerLow)
            .then(if (selection != null) Modifier.selectableRow(selection, item.id, onOpen) else Modifier.clickable(onClick = onOpen))
            .padding(start = 8.dp, end = 16.dp, top = if (compact) 8.dp else 14.dp, bottom = if (compact) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(3.dp).height(if (compact) 28.dp else 40.dp)
                .background(if (item.unread) colors.primary else Color.Transparent, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(9.dp))
        Box(
            Modifier.size(if (compact) 32.dp else 40.dp).background(if (selected) colors.primary else colors.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(selected, label = "selected") { on ->
                if (on) Icon(TentakoIcons.Done, null, Modifier.size(20.dp), tint = colors.onPrimary)
                else Icon(kindIcon(item.kind), null, Modifier.size(20.dp), tint = if (item.unread) colors.primary else colors.onSurfaceVariant)
            }
            // In the combined inbox: whose notification it is, as a small badge.
            item.account?.let { login ->
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp)
                        .border(2.dp, colors.surfaceContainerLow, CircleShape)
                        .semantics { contentDescription = login },
                ) { io.github.professorengineergit.tentako.features.repos.Avatar(login, null, 18.dp) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.repository + (item.number?.let { " #$it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(timeText(item.updatedAt), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Text(
                item.title,
                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = if (item.unread) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            if (!compact) {
                Text(
                    stringResource(reasonText(item.reason)), style = MaterialTheme.typography.labelSmall,
                    color = if (item.reason.needsYou) colors.tertiary else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnoozeSheet(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val now = ZonedDateTime.now()
    val at = { time: ZonedDateTime -> time.toInstant().toEpochMilli() }
    val evening = now.with(LocalTime.of(18, 0))
    val options = buildList {
        add(R.string.snooze_hours to at(now.plusHours(3)))
        if (now.isBefore(evening.minusHours(1))) add(R.string.snooze_evening to at(evening))
        add(R.string.snooze_tomorrow to at(now.plusDays(1).with(LocalTime.of(8, 0))))
        add(R.string.snooze_monday to at(now.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(LocalTime.of(8, 0))))
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(stringResource(R.string.snooze_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        options.forEach { (label, until) ->
            ListItem(
                headlineContent = { Text(stringResource(label)) },
                supportingContent = { Text(formatTime(androidx.compose.ui.platform.LocalContext.current, until, io.github.professorengineergit.tentako.data.DateStyle.EXACT)) },
                leadingContent = { Icon(TentakoIcons.Snooze, null) },
                modifier = Modifier.clickable { onPick(until) },
            )
        }
        Text(
            stringResource(R.string.snooze_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
        )
    }
}
