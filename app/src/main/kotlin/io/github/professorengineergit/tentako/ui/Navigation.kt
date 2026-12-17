package io.github.professorengineergit.tentako.ui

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
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import io.github.professorengineergit.tentako.data.LayoutMode
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.TabLabels

/** A tab as shown: where it goes, its name, icon and unread count. */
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
    TabId.DASHBOARD -> LayoutIcons.Dashboard
}

fun tabSpecs(ids: List<TabId>, unread: Int): List<TabSpec> =
    ids.map { TabSpec(it, tabLabel(it), tabIcon(it), if (it == TabId.INBOX) unread else 0) }

/** Icons only the layout parts need. */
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

/** Arranging takes a longer hold than selecting, so a long press meant for something else never starts it. */
const val ARRANGE_HOLD = 1.5f

/**
 * Calls [onLongPress] when the finger rests on this area, even over the tabs inside it, and then
 * swallows the rest of that touch so the tab under the finger is not selected as well.
 */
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
private fun TabIcon(tab: TabSpec, selected: Boolean) {
    val level = LocalSettings.current.motion
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, Motion.bouncy(level), label = "tabIcon")
    val icon = @Composable { Icon(tab.icon, null, Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) }
    if (tab.badge > 0) BadgedBox(badge = { Badge { Text("${tab.badge}") } }) { icon() } else icon()
}

private fun labelFor(labels: TabLabels, tab: TabSpec): (@Composable () -> Unit)? =
    if (labels == TabLabels.NEVER) null else ({ TabText(stringResource(tab.label)) })

/** A tab label that shrinks a little rather than being cut off when many tabs share the bar. */
@Composable
private fun TabText(text: String) {
    val style = LocalTextStyle.current
    BasicText(
        text, maxLines = 1, style = style.copy(color = LocalContentColor.current),
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

@Composable
fun TabBar(tabs: List<TabSpec>, selected: TabId?, labels: TabLabels, onSelect: (TabSpec) -> Unit, onLongPress: () -> Unit) {
    val longPress by rememberUpdatedState(onLongPress)
    NavigationBar(Modifier.longPressAnywhere(ARRANGE_HOLD) { longPress() }) {
        tabs.forEach { tab ->
            val label = labelFor(labels, tab)
            NavigationBarItem(
                selected = selected == tab.id,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, selected == tab.id) },
                label = label,
                alwaysShowLabel = labels == TabLabels.ALWAYS,
            )
        }
    }
}

@Composable
fun TabRail(tabs: List<TabSpec>, selected: TabId?, labels: TabLabels, onSelect: (TabSpec) -> Unit, onLongPress: () -> Unit) {
    val longPress by rememberUpdatedState(onLongPress)
    NavigationRail(
        Modifier.fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .longPressAnywhere(ARRANGE_HOLD) { longPress() },
    ) {
        // Scrolls when many tabs meet a short landscape window.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Spacer(Modifier.height(8.dp))
            tabs.forEach { tab ->
                NavigationRailItem(
                    selected = selected == tab.id,
                    onClick = { onSelect(tab) },
                    icon = { TabIcon(tab, selected == tab.id) },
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
        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).longPressAnywhere(ARRANGE_HOLD) { longPress() },
    ) {
        tabs.forEachIndexed { i, tab ->
            val showLabel = labels == TabLabels.ALWAYS || (labels == TabLabels.SELECTED && i == index)
            Tab(
                selected = i == index,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, i == index) },
                text = if (showLabel) ({ Text(stringResource(tab.label), maxLines = 1) }) else null,
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun DrawerTabs(tabs: List<TabSpec>, selected: TabId?, onSelect: (TabSpec) -> Unit, onLayout: () -> Unit) {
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
    }
}

/** Top bar button that opens the layout switcher. */
@Composable
fun LayoutButton(main: MainViewModel) {
    IconButton(onClick = { main.layoutSheet = true }) { Icon(LayoutIcons.Layout, stringResource(R.string.layout_switch)) }
}

/** Menu button of the minimal layout, on screens at the root of a tab. */
@Composable
fun DrawerButton(main: MainViewModel) {
    if (LocalSettings.current.layout != LayoutMode.MINIMAL || main.stack.size > 1) return
    IconButton(onClick = { main.drawerOpen = true }) { Icon(Icons.Outlined.Menu, stringResource(R.string.open_menu)) }
}
