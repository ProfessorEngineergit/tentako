package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.annotation.StringRes
import io.github.professorengineergit.tentako.data.DateStyle
import io.github.professorengineergit.tentako.data.Updates
import io.github.professorengineergit.tentako.data.Snoozes
import io.github.professorengineergit.tentako.data.WinterEffect
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.withFrameNanos
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.ui.platform.LocalContext
import android.text.format.DateUtils
import android.content.Context
import io.github.professorengineergit.tentako.features.actions.ActionsIcons
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.background.Notifier
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.data.SwipeAction
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun InboxScreen(model: InboxViewModel, main: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val scroll = rootScroll()
    val settings = LocalSettings.current
    val selection = rememberSelection()
    val confirm = rememberConfirm()
    val rows = rememberListPlaces().of(state.filter)
    KeepTop(rows, state.sections)
    BarComesBack(rows, scroll.state)
    // ids, so the question is still there after a rotation
    var snoozing by rememberSaveable { mutableStateOf<List<String>?>(null) }
    PreloadRows(rows, remember(state.sections) {
        state.sections.flatMap { it.items }.filter { it.account == null }.mapNotNull { item ->
            val number = item.number
            val target = if (number != null) PreloadTarget(item.repository, number, item.updatedAt) else PreloadTarget.page(main.featureRoute(item.webUrl, native = true), item.updatedAt)
            target?.let { item.id to it }
        }.toMap()
    })
    KeepFresh(state.fetchedAt, failed = state.fetchedAt == null && state.problem != null, busy = state.loading, scopes = remember { setOf(io.github.professorengineergit.tentako.data.Freshness.INBOX) }) { model.load(it) }
    val shown = state.sections.flatMap { it.items }
    LaunchedEffect(shown, state.loadedOnce) { if (state.loadedOnce) selection.retain(shown.map { it.id }.toSet()) }
    // only when it really changes, a rotation starts this effect again
    var filteredBy by rememberSaveable { mutableStateOf(state.filter) }
    LaunchedEffect(state.filter) {
        if (filteredBy != state.filter) selection.clear()
        filteredBy = state.filter
    }
    val picked = { shown.filter { it.id in selection } }

    // decided when the screen opens, nothing may move under a finger
    val starOpen by StarAsk.open.collectAsStateWithLifecycle()
    var askStar by remember { mutableStateOf(StarAsk.open.value) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) { askStar = StarAsk.open.value }
    val star = askStar && starOpen && !selection.active && state.filter == InboxFilter.ALL && state.problem == null && state.stale == null
    KeepTop(rows, star)
    val lookAtTentako = { main.openLink("${Hosts.DOTCOM_WEB}/${Updates.REPO}", here = true) }

    val open = (main.stack.last() as? Route.Thread)?.takeIf { main.twoPane }?.let { Motion.threadKey(it.repository, it.number) }

    PageScaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (selection.active) SelectionBar(selection, all = { shown.map { it.id } }) {
                IconButton(onClick = { confirm.bulk(picked().size, R.string.action_done) { model.done(picked()); selection.clear() } }) { Icon(TentakoIcons.Done, stringResource(R.string.action_done)) }
                IconButton(onClick = { confirm.bulk(picked().size, R.string.action_read) { model.read(picked()); selection.clear() } }) { Icon(TentakoIcons.MarkRead, stringResource(R.string.action_read)) }
                if (state.filter == InboxFilter.SNOOZED) IconButton(onClick = { model.wake(picked()); selection.clear() }) { Icon(TentakoIcons.Inbox, stringResource(R.string.threads_wake)) }
                else IconButton(onClick = { snoozing = picked().map { it.id } }) { Icon(TentakoIcons.Snooze, stringResource(R.string.action_snooze)) }
                IconButton(onClick = { confirm.bulk(picked().size, R.string.action_mute) { model.mute(picked()); selection.clear() } }) { Icon(TentakoIcons.Mute, stringResource(R.string.action_mute)) }
            } else RootTopBar(
                title = stringResource(R.string.tab_inbox),
                subtitle = state.fetchedAt?.let { updatedText(it) },
                scroll = scroll,
                navigationIcon = { DrawerButton(main) },
                actions = { LayoutButton(main) },
            )
        },
    ) { padding -> BehindBars(padding) {
        Column(Modifier.fillMaxSize().underBars(padding)) {
            FilterRow(state, model::setFilter)
            StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            MissingAccounts(state.missing) { model.load(refresh = true) }
            RefreshBox(isRefreshing = state.loading && state.loadedOnce, onRefresh = { model.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
                when {
                    !state.loadedOnce -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TentakoLoader() }
                    state.sections.isEmpty() && state.problem != null -> EmptyState(
                        TentakoIcons.CloudOff, state.problem!!.message(), action = stringResource(R.string.retry),
                    ) { model.load(refresh = true) }
                    state.sections.isEmpty() -> InboxZero(cut = state.cut && state.filter != InboxFilter.SNOOZED, star = if (star) lookAtTentako else null) { main.webLink = "${Hosts.web}/notifications" }
                    else -> LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = listEnd()) {
                        state.problem?.let { problem ->
                            item { RefreshFailed(problem, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { model.load(refresh = true) } }
                        }
                        if (star) item(key = "star") { StarCard(lookAtTentako, Modifier.animateItem()) }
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
                                        swipeAction(action, item, model, snooze = if (state.filter == InboxFilter.SNOOZED) null else ({ snoozing = listOf(it.id) }))
                                    },
                                    onOpen = { openNotification(item, model, main, settings.openMarksRead) },
                                    highlighted = open != null && item.number?.let { Motion.threadKey(item.repository, it) } == open,
                                    selection = selection,
                                    snoozedUntil = if (state.filter == InboxFilter.SNOOZED) state.snoozedUntil[item.id] else null,
                                    modifier = Modifier.animateItem(
                                        Motion.itemFade(settings.motion), Motion.itemPlacement(settings.motion), Motion.itemFade(settings.motion),
                                    ).padding(horizontal = GroupMargin, vertical = GroupGap / 2).clip(groupShape(index, section.items.size)),
                                )
                            }
                        }
                        if (state.cut && state.filter != InboxFilter.SNOOZED) item(key = "older") {
                            OlderOnWeb(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp)) { main.webLink = "${Hosts.web}/notifications" }
                        }
                    }
                }
                ToTop(rows, Modifier.align(Alignment.BottomEnd).padding(bottom = LocalCoveredEnd.current))
            }
        }
    } }
    snoozing?.let { ids ->
        SnoozeSheet(onDismiss = { snoozing = null }) { until ->
            val items = shown.filter { it.id in ids }
            if (items.size == 1) model.snooze(items[0], until) else model.snooze(items, until)
            snoozing = null
            selection.clear()
        }
    }
}

@Composable
private fun FilterRow(state: InboxState, onSelect: (InboxFilter) -> Unit) {
    var more by remember { mutableStateOf(false) }
    val primary = InboxFilter.entries.filter { it.primary }
    val row = rememberLazyListState()
    // the chip in use is always whole on screen, the last one takes on longer names
    LaunchedEffect(state.filter) {
        val index = primary.indexOf(state.filter).let { if (it < 0) primary.size else it }
        withFrameNanos { }
        val area = row.layoutInfo
        val chip = area.visibleItemsInfo.firstOrNull { it.index == index }
        val end = area.viewportEndOffset - area.afterContentPadding
        when {
            chip == null || chip.offset < 0 -> row.animateScrollToItem(index)
            chip.offset + chip.size > end -> row.animateScrollBy((chip.offset + chip.size - end).toFloat())
        }
    }
    LazyRow(state = row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(primary) { filter ->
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

fun openNotification(item: Notification, model: InboxViewModel, main: MainViewModel, marksRead: Boolean) {
    item.account?.let { login ->
        // may be private to that account, so switch to it. first the switch, it waits for an empty outbox
        if (!AppGraph.switchAccount(login, item.webUrl)) Snacks.show(Snack(R.string.accounts_wait_for_outbox))
        else if (marksRead) model.read(item)
        return
    }
    if (marksRead) model.read(item)
    // clear it from the shade
    if (!AppGraph.session.demo) Notifier(AppGraph.context).let { it.cancel(item.id); it.updateSummary(silent = true, removed = listOf(item.id)) }
    val number = item.number
    if (number != null) main.navigate(Route.Thread(item.repository, number, item.title, item.commentId)) else main.openLink(item.webUrl, here = true)
}

/** without [snooze] (snoozed list) the snooze swipe wakes it instead */
fun swipeAction(action: SwipeAction, item: Notification, model: InboxViewModel, snooze: ((Notification) -> Unit)?) {
    when (action) {
        SwipeAction.DONE -> model.done(item)
        SwipeAction.READ -> model.read(item)
        SwipeAction.SNOOZE -> if (snooze == null) model.wake(listOf(item)) else snooze(item)
        SwipeAction.NONE -> Unit
    }
}

/** right and left. Snoozed ones can always be woken, whatever was chosen: in the place of a swipe that says less there */
internal fun swipesFor(right: SwipeAction, left: SwipeAction, snoozed: Boolean): Pair<SwipeAction, SwipeAction> = when {
    !snoozed || right == SwipeAction.SNOOZE || left == SwipeAction.SNOOZE -> right to left
    left == SwipeAction.DONE && right != SwipeAction.DONE -> SwipeAction.SNOOZE to left
    else -> right to SwipeAction.SNOOZE
}

@Composable
fun SwipeRow(
    item: Notification,
    onAction: (SwipeAction) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier,
    highlighted: Boolean = false,
    selection: Selection? = null,
    /** set in the list of snoozed ones */
    snoozedUntil: Long? = null,
) {
    val selecting = selection?.active == true
    val settings = LocalSettings.current
    val (swipeRight, swipeLeft) = swipesFor(settings.swipeRight, settings.swipeLeft, snoozedUntil != null)
    fun swipe(action: SwipeAction): Swipe? {
        val (icon, label) = when (action) {
            SwipeAction.DONE -> TentakoIcons.Done to R.string.action_done
            SwipeAction.READ -> TentakoIcons.MarkRead to R.string.action_read
            SwipeAction.SNOOZE -> if (snoozedUntil != null) TentakoIcons.Inbox to R.string.threads_wake else TentakoIcons.Snooze to R.string.action_snooze
            SwipeAction.NONE -> return null
        }
        return Swipe(SwipePalettes.getValue(action), icon, label, leaves = action == SwipeAction.DONE) { onAction(action) }
    }
    SwipeBox(swipe(swipeRight), swipe(swipeLeft), modifier, enabled = !selecting) { NotificationRow(item, highlighted, onOpen, selection, snoozedUntil) }
}

/** what a swipe to one side does. [leaves]: the row goes away by it */
class Swipe(val palette: List<Color>, val icon: ImageVector, @StringRes val label: Int, val leaves: Boolean, val run: () -> Unit)

/** colour fills and icon pops (with a tick) once the swipe passes the threshold */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeBox(right: Swipe?, left: Swipe?, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val settings = LocalSettings.current
    // not saved: a row that undo brings back starts where it belongs
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { it * SWIPE_THRESHOLD } }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(0) }
    // same threshold the swipe itself uses
    val armed by remember {
        derivedStateOf { width > 0 && abs(runCatching { state.requireOffset() }.getOrDefault(0f)) >= width * SWIPE_THRESHOLD }
    }
    LaunchedEffect(armed) { if (armed) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    // 0 at rest, 1 at the threshold
    val progress by remember {
        derivedStateOf { if (width == 0) 0f else abs(runCatching { state.requireOffset() }.getOrDefault(0f)) / (width * SWIPE_THRESHOLD) }
    }
    // two soft detents on the way, so the distance can be felt
    val detent by remember { derivedStateOf { (progress * 3f).toInt().coerceAtMost(3) } }
    val feel = rememberFeel()
    LaunchedEffect(detent) { if (detent in 1..2) feel.tick(detent * 0.3f) }
    SwipeToDismissBox(
        state = state,
        modifier = modifier.onSizeChanged { width = it.width },
        enableDismissFromStartToEnd = enabled && right != null,
        enableDismissFromEndToStart = enabled && left != null,
        onDismiss = { direction ->
            val swipe = if (direction == SwipeToDismissBoxValue.StartToEnd) right else left
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            swipe?.run?.invoke()
            scope.launch {
                // a done row leaves. Still here after that: it was undone at once
                if (swipe?.leaves == true) delay(700)
                state.reset()
            }
        },
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val swipe = (if (toRight) right else left) ?: return@SwipeToDismissBox
            val colors = MaterialTheme.colorScheme
            val onColor = Color.White
            // colour floods out of the icon once armed, drains back if you return
            val reveal by animateFloatAsState(if (armed) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = 380f), label = "reveal")
            val scale by animateFloatAsState(if (armed) 1.15f else 0.75f + 0.25f * progress.coerceAtMost(1f), Motion.bouncy(settings.motion), label = "swipeIcon")
            val ring = colors.onSurfaceVariant
            val ringOnField = Color.White.copy(alpha = 0.75f)
            Box(Modifier.fillMaxSize().background(colors.surfaceContainerHigh)) {
                SwipeField(
                    offset = { runCatching { state.requireOffset() }.getOrDefault(0f) }, progress = { progress }, armed = reveal,
                    palette = swipe.palette, modifier = Modifier.matchParentSize(),
                )
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalArrangement = if (toRight) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // icon at the outer edge, label towards the card
                    if (!toRight) {
                    Text(
                        stringResource(swipe.label), style = MaterialTheme.typography.labelLarge, color = lerp(ringOnField, onColor, reveal),
                        modifier = Modifier.padding(end = 8.dp).graphicsLayer { alpha = (progress * 1.5f).coerceIn(0f, 1f) },
                    )
                    }
                    Box(
                        Modifier.size(40.dp).drawBehind {
                            // how far is left to go, until it's armed
                            if (reveal < 1f) drawArc(
                                ringOnField.copy(alpha = 0.7f * (1f - reveal)), -90f, 360f * progress.coerceAtMost(1f), false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(swipe.icon, null, Modifier.graphicsLayer { scaleX = scale; scaleY = scale }, tint = lerp(ringOnField, onColor, reveal))
                    }
                    if (toRight) {
                    Text(
                        stringResource(swipe.label), style = MaterialTheme.typography.labelLarge, color = lerp(ringOnField, onColor, reveal),
                        modifier = Modifier.padding(start = 8.dp).graphicsLayer { alpha = (progress * 1.5f).coerceIn(0f, 1f) },
                    )
                    }
                }
            }
        },
    ) {
        // the row lifts off like a card while you drag it
        val lift = progress.coerceAtMost(1f)
        Box(
            Modifier.graphicsLayer {
                shape = RoundedCornerShape((18 * lift).dp)
                clip = lift > 0f
                shadowElevation = 6.dp.toPx() * lift
            },
        ) { content() }
    }
}

private const val SWIPE_THRESHOLD = 0.35f

@Composable
private fun NotificationRow(item: Notification, highlighted: Boolean, onOpen: () -> Unit, selection: Selection?, snoozedUntil: Long?) {
    val selected = selection != null && item.id in selection
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    val state = knownState(item.repository, item.number)
    val unread = stringResource(R.string.threads_unread)
    val quiet = colors.onSurfaceVariant
    // unread stands out three ways: brighter card, strong title, dot. Read ones step back
    Row(
        Modifier.containerTransform(item.number?.let { Motion.threadKey(item.repository, it) })
            .fillMaxWidth()
            .background(if (highlighted || selected) colors.secondaryContainer else if (item.unread) colors.surfaceContainerHigh else colors.surfaceContainerLow)
            .then(if (selection != null) Modifier.selectableRow(selection, item.id, onOpen) else Modifier.clickable(onClick = onOpen))
            .semantics { if (item.unread) stateDescription = unread }
            .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(if (compact) 32.dp else 40.dp).background(if (selected) colors.primary else if (item.unread) colors.surfaceContainerHighest else colors.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(selected, label = "selected") { on ->
                if (on) Icon(TentakoIcons.Done, null, Modifier.size(20.dp), tint = colors.onPrimary)
                else if (state != null) Icon(
                    stateIcon(state, item.kind == SubjectKind.PULL_REQUEST), stringResource(stateText(state)), Modifier.size(20.dp),
                    tint = LocalStateColors.current.of(state).copy(alpha = if (item.unread) 1f else 0.7f),
                )
                else {
                    val passed = if (item.kind == SubjectKind.CHECK_SUITE) runOutcome(item.title) else null
                    val states = LocalStateColors.current
                    // the title says it in words
                    Icon(
                        if (passed == null) kindIcon(item.kind) else if (passed) ActionsIcons.Success else ActionsIcons.Failure, null, Modifier.size(20.dp),
                        tint = if (passed == null) quiet else (if (passed) states.open else states.closed).copy(alpha = if (item.unread) 1f else 0.7f),
                    )
                }
            }
            // combined inbox: account badge
            item.account?.let { login ->
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp)
                        .border(2.dp, colors.surfaceContainerLow, CircleShape)
                        .semantics { contentDescription = login },
                ) { io.github.professorengineergit.tentako.features.repos.Avatar(login, null, 18.dp) }
            }
        }
        Spacer(Modifier.width(12.dp))
        val twoDates = LocalSettings.current.dates == DateStyle.BOTH
        val time = @Composable { Text(timeText(item.updatedAt), style = MaterialTheme.typography.labelSmall, color = if (item.unread) colors.primary else quiet, maxLines = 1) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RepoLabel(item.repository, item.number, MaterialTheme.typography.labelMedium, quiet, Modifier.weight(1f))
                if (!twoDates) time()
                if (item.unread) Box(Modifier.size(8.dp).background(colors.primary, CircleShape))
            }
            // both dates next to it would leave no room for the repository
            if (twoDates) time()
            Text(
                threadTitle(item.title),
                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = if (item.unread) FontWeight.SemiBold else FontWeight.Normal,
                color = if (item.unread) colors.onSurface else quiet,
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            if (snoozedUntil != null) Text(
                if (snoozedUntil == Snoozes.UNTIL_NEWS) stringResource(R.string.snooze_back_news) else stringResource(R.string.snooze_back, backAt(LocalContext.current, snoozedUntil)), style = MaterialTheme.typography.labelSmall, color = colors.primary,
            )
            else if (!compact) {
                Text(
                    stringResource(reasonText(item.reason)), style = MaterialTheme.typography.labelSmall,
                    color = if (item.unread && item.reason.needsYou && !io.github.professorengineergit.tentako.core.Importance.isBot(item)) colors.tertiary else quiet,
                )
            }
        }
    }
}

/** "18:00" today, "Mon 08:00" on another day; nothing is snoozed for longer than a week */
internal fun backAt(context: Context, until: Long): String = DateUtils.formatDateTime(
    context, until, DateUtils.FORMAT_SHOW_TIME or if (DateUtils.isToday(until)) 0 else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnoozeSheet(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val now = ZonedDateTime.now()
    val at = { time: ZonedDateTime -> time.toInstant().toEpochMilli() }
    val evening = now.with(LocalTime.of(18, 0))
    val options = buildList {
        add(R.string.snooze_hours to at(now.plusHours(3)))
        if (now.isBefore(evening.minusHours(1))) add(R.string.snooze_evening to at(evening))
        add(R.string.snooze_tomorrow to at(now.plusDays(1).with(LocalTime.of(8, 0))))
        add(R.string.snooze_monday to at(now.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(LocalTime.of(8, 0))))
        add(R.string.snooze_news to Snoozes.UNTIL_NEWS)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.snooze_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            options.forEach { (label, until) ->
                ListItem(
                    headlineContent = { Text(stringResource(label)) },
                    supportingContent = {
                        Text(
                            if (until == Snoozes.UNTIL_NEWS) stringResource(R.string.snooze_news_text)
                            else formatTime(androidx.compose.ui.platform.LocalContext.current, until, io.github.professorengineergit.tentako.data.DateStyle.EXACT),
                        )
                    },
                    leadingContent = { Icon(TentakoIcons.Snooze, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onPick(until) },
                )
            }
            Text(
                stringResource(R.string.snooze_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
            )
        }
    }
}

// inbox zero is worth a moment: the particles fly into a check, and you can stir them
@Composable
private fun InboxZero(cut: Boolean, star: (() -> Unit)?, onOlder: () -> Unit) {
    val snow = winterHas(WinterEffect.INBOX)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (snow) SwarmScene(Modifier.fillMaxSize(), centerFraction = 0.44f, only = 3, sizeFraction = 0.42f, toFloor = true)
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (snow) Spacer(Modifier.weight(1f)) else SwarmScene(Modifier.fillMaxWidth().weight(1f), centerFraction = 0.55f, only = 3, sizeFraction = 0.42f)
                Text(stringResource(R.string.empty_inbox), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
                Text(
                    stringResource(R.string.empty_inbox_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 6.dp, bottom = if (cut) 12.dp else 56.dp),
                )
                if (cut) OlderOnWeb(Modifier.padding(start = 32.dp, end = 32.dp, bottom = 24.dp), onOlder)
            }
        }
        // on its side the phone has no room for both
        if (star != null && !lowWindow()) StarCard(star, Modifier.padding(bottom = 12.dp))
    }
}

/** GitHub has more than the pages the inbox loads */
@Composable
private fun OlderOnWeb(modifier: Modifier, onOpen: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.inbox_cut, InboxViewModel.LIST_LIMIT), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        TextButton(onClick = onOpen) { Text(stringResource(R.string.inbox_cut_open)) }
    }
}

/** other accounts whose notifications could not be loaded */
@Composable
internal fun MissingAccounts(logins: List<String>, onRetry: () -> Unit) {
    if (logins.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.threads_inbox_missing, logins.joinToString(", ", transform = io.github.professorengineergit.tentako.data.Session::loginOf)), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
