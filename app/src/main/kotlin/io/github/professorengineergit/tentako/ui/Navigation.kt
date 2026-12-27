package io.github.professorengineergit.tentako.ui

import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlinx.coroutines.launch
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.TabLabels
import io.github.professorengineergit.tentako.features.repos.RepoIcons

class TabSpec(val id: TabId, @StringRes val label: Int, val icon: ImageVector, val badge: Int = 0) {
    val route: Route get() = Route.of(id)
}

@StringRes
fun tabLabel(id: TabId): Int = when (id) {
    TabId.INBOX -> R.string.tab_inbox
    TabId.WORK -> R.string.tab_work
    TabId.EXPLORE -> R.string.tab_explore
    TabId.YOU -> R.string.tab_you
    TabId.PULLS -> R.string.tab_pulls
    TabId.ACTIONS -> R.string.tab_actions
    TabId.FEED -> R.string.tab_feed
    TabId.STARRED -> R.string.tab_starred
    TabId.DASHBOARD -> R.string.tab_dashboard
}

fun tabIcon(id: TabId): ImageVector = when (id) {
    TabId.INBOX -> TentakoIcons.Inbox
    TabId.WORK -> TentakoIcons.Work
    TabId.EXPLORE -> Icons.Outlined.Search
    TabId.YOU -> Icons.Outlined.Person
    TabId.PULLS -> TentakoIcons.PullRequest
    TabId.ACTIONS -> TentakoIcons.Checks
    TabId.FEED -> TentakoIcons.Feed
    TabId.STARRED -> RepoIcons.Star
    TabId.DASHBOARD -> LayoutIcons.Dashboard
}

fun tabSpecs(ids: List<TabId>, unread: Int): List<TabSpec> =
    ids.map { TabSpec(it, tabLabel(it), tabIcon(it), if (it == TabId.INBOX) unread else 0) }

object LayoutIcons {
    private fun lines(name: String, vararg d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        d.forEach {
            addPath(
                addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    val Dashboard = lines(
        "dashboard",
        "M4,4 H10 V11 H4 Z", "M14,4 H20 V8 H14 Z", "M14,12 H20 V20 H14 Z", "M4,15 H10 V20 H4 Z",
    )
    val Layout = lines(
        "layout",
        "M5,3 H19 a2,2 0 0,1 2,2 V19 a2,2 0 0,1 -2,2 H5 a2,2 0 0,1 -2,-2 V5 a2,2 0 0,1 2,-2 Z", "M3,16 H21", "M9,16 V21",
    )
}

/** longer hold than selecting so a stray long press doesn't start arranging */
const val ARRANGE_HOLD = 1.5f

/** fires even over the tabs inside, then eats the rest of the touch so the tab doesn't get selected too */
fun Modifier.longPressAnywhere(holdFactor: Float = 1f, onLongPress: () -> Unit): Modifier = pointerInput(holdFactor) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val lifted = withTimeoutOrNull((viewConfiguration.longPressTimeoutMillis * holdFactor).toLong()) {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
            true
        }
        if (lifted == null) {
            onLongPress()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

@Composable
private fun TabIcon(tab: TabSpec, selected: Boolean, named: Boolean) {
    val level = LocalSettings.current.motion
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, Motion.bouncy(level), label = "tabIcon")
    // without a label below, the icon has to say the name
    val icon = @Composable { Icon(tab.icon, if (named) null else stringResource(tab.label), Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) }
    if (tab.badge > 0) BadgedBox(badge = { Badge { Text(if (tab.badge > 99) "99+" else "${tab.badge}", style = MaterialTheme.typography.labelSmall.upTo(1.3f)) } }) { icon() } else icon()
}

private fun labelFor(labels: TabLabels, tab: TabSpec): (@Composable () -> Unit)? =
    if (labels == TabLabels.NEVER) null else ({ TabText(stringResource(tab.label)) })

/** grows with the system's font size only this far, for the few places that can't make room */
@Composable
internal fun TextStyle.upTo(scale: Float): TextStyle {
    val now = LocalDensity.current.fontScale
    return if (now <= scale) this else copy(fontSize = fontSize * (scale / now), lineHeight = lineHeight * (scale / now))
}

// shrinks a bit instead of getting cut off with many tabs or large text; [grow] caps the text size
// so that short and long names in one bar don't end up far apart
@Composable
internal fun TabText(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current, grow: Float = 1.3f) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val least = 9.sp / scale
    val most = style.fontSize * (minOf(scale, grow) / scale)
    BasicText(
        text, modifier, maxLines = 1, style = style.copy(color = LocalContentColor.current),
        autoSize = TextAutoSize.StepBased(minFontSize = least, maxFontSize = most, stepSize = 0.5.sp),
    )
}

// own bar instead of NavigationBar: its 64dp indicator spills past the screen edge with 6 tabs on a small phone.
// the pill slides between tabs, its leading edge a little ahead of the trailing one so it stretches on the way
@Composable
fun TabBar(tabs: List<TabSpec>, selected: TabId?, labels: TabLabels, onSelect: (TabSpec) -> Unit, onLongPress: () -> Unit) {
    val longPress by rememberUpdatedState(onLongPress)
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val motion = LocalSettings.current.motion
    val density = LocalDensity.current
    val index = tabs.indexOfFirst { it.id == selected }
    var width by remember { mutableIntStateOf(0) }
    val slot = if (tabs.isEmpty()) 0f else width / tabs.size.toFloat()
    val pillWidth = with(density) { minOf(64.dp.toPx(), slot - 10.dp.toPx()).coerceAtLeast(0f) }
    val left = remember { Animatable(Float.NaN) }
    val right = remember { Animatable(Float.NaN) }
    LaunchedEffect(index, slot, pillWidth) {
        if (index < 0 || slot <= 0f) return@LaunchedEffect
        val center = slot * (index + 0.5f)
        val l = center - pillWidth / 2
        val r = center + pillWidth / 2
        if (left.value.isNaN() || motion == MotionLevel.OFF) { left.snapTo(l); right.snapTo(r); return@LaunchedEffect }
        val forward = l > left.value
        val lead = spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
        val trail = spring<Float>(dampingRatio = 0.8f, stiffness = 380f)
        launch { left.animateTo(l, if (forward) trail else lead) }
        launch { right.animateTo(r, if (forward) lead else trail) }
    }
    Surface(color = colors.surfaceContainer, tonalElevation = 0.dp) {
        Box(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 4.dp).height(if (labels == TabLabels.NEVER) 56.dp else 80.dp)
                .onSizeChanged { width = it.width }
                .longPressAnywhere(ARRANGE_HOLD) { longPress() },
        ) {
            if (index >= 0 && !left.value.isNaN()) {
                val pillColor = colors.secondaryContainer
                Canvas(Modifier.fillMaxSize()) {
                    val h = 32.dp.toPx()
                    val top = 12.dp.toPx()
                    drawRoundRect(pillColor, Offset(left.value, top), Size(right.value - left.value, h), CornerRadius(h / 2))
                }
            }
            Row(Modifier.fillMaxSize().selectableGroup()) {
                tabs.forEachIndexed { i, tab ->
                    val isSelected = i == index
                    val showLabel = labels == TabLabels.ALWAYS || (labels == TabLabels.SELECTED && isSelected)
                    val content by animateColorAsState(if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant, label = "tabColor")
                    val press = remember { MutableInteractionSource() }
                    val pressed by press.collectIsPressedAsState()
                    // gives a little under the thumb, springs back on release
                    val squash by animateFloatAsState(if (pressed) 0.84f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "tabPress")
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(
                                selected = isSelected, role = Role.Tab,
                                interactionSource = press, indication = null,
                                onClick = {
                                    if (!isSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onSelect(tab)
                                },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 12.dp).height(32.dp).graphicsLayer { scaleX = squash; scaleY = squash }, contentAlignment = Alignment.Center) {
                            CompositionLocalProvider(LocalContentColor provides content) { TabIcon(tab, isSelected, showLabel) }
                        }
                        AnimatedVisibility(showLabel || labels == TabLabels.ALWAYS) {
                            CompositionLocalProvider(
                                LocalContentColor provides if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                                LocalTextStyle provides MaterialTheme.typography.labelMedium,
                            ) {
                                Box(Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)) { TabText(stringResource(tab.label)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TabRail(tabs: List<TabSpec>, selected: TabId?, labels: TabLabels, onSelect: (TabSpec) -> Unit, onLongPress: () -> Unit) {
    val longPress by rememberUpdatedState(onLongPress)
    NavigationRail(
        Modifier.fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime).only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .longPressAnywhere(ARRANGE_HOLD) { longPress() },
    ) {
        // scroll for many tabs in a short landscape window
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Spacer(Modifier.height(8.dp))
            tabs.forEach { tab ->
                val inView = remember { BringIntoViewRequester() }
                LaunchedEffect(selected, tabs.size) { if (selected == tab.id) inView.bringIntoView() }
                NavigationRailItem(
                    modifier = Modifier.bringIntoViewRequester(inView),
                    selected = selected == tab.id,
                    onClick = { onSelect(tab) },
                    icon = { TabIcon(tab, selected == tab.id, labels == TabLabels.ALWAYS || (labels == TabLabels.SELECTED && selected == tab.id)) },
                    label = labelFor(labels, tab),
                    alwaysShowLabel = labels == TabLabels.ALWAYS,
                )
            }
        }
    }
}

@Composable
fun TopTabs(tabs: List<TabSpec>, selected: TabId?, labels: TabLabels, onSelect: (TabSpec) -> Unit, onLongPress: () -> Unit) {
    val longPress by rememberUpdatedState(onLongPress)
    val index = tabs.indexOfFirst { it.id == selected }.coerceAtLeast(0)
    PrimaryScrollableTabRow(
        selectedTabIndex = index, edgePadding = 8.dp,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).longPressAnywhere(ARRANGE_HOLD) { longPress() },
    ) {
        tabs.forEachIndexed { i, tab ->
            val showLabel = labels == TabLabels.ALWAYS || (labels == TabLabels.SELECTED && i == index)
            Tab(
                selected = i == index,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, i == index, showLabel) },
                text = if (showLabel) ({ Text(stringResource(tab.label), maxLines = 1) }) else null,
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun DrawerTabs(tabs: List<TabSpec>, selected: TabId?, onSelect: (TabSpec) -> Unit, onSettings: () -> Unit, onLayout: () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp).verticalScroll(rememberScrollState())) {
        Text(
            stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 16.dp),
        )
        tabs.forEach { tab ->
            NavigationDrawerItem(
                label = { Text(stringResource(tab.label)) },
                selected = selected == tab.id,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, null) },
                badge = if (tab.badge > 0) ({ Text("${tab.badge}") }) else null,
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.layout_switch)) },
            selected = false,
            onClick = onLayout,
            icon = { Icon(LayoutIcons.Layout, null) },
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.tab_settings)) },
            selected = false,
            onClick = onSettings,
            icon = { Icon(Icons.Outlined.Settings, null) },
        )
    }
}

@Composable
fun LayoutButton(main: MainViewModel) {
    // a guest has one tab only, nothing to rearrange, but no other way to the settings
    if (AppGraph.session.guest) IconButton(onClick = { main.navigate(Route.Settings) }) { Icon(Icons.Outlined.Settings, stringResource(R.string.tab_settings)) }
    else IconButton(onClick = { main.layoutSheet = true }) { Icon(LayoutIcons.Layout, stringResource(R.string.layout_switch)) }
}

// minimal layout, tab roots only
@Composable
fun DrawerButton(main: MainViewModel) {
    if (LocalSettings.current.layout != LayoutMode.MINIMAL || depthOf(main) > 1 || AppGraph.session.guest) return
    IconButton(onClick = { main.drawerOpen = true }) { Icon(Icons.Outlined.Menu, stringResource(R.string.open_menu)) }
}
