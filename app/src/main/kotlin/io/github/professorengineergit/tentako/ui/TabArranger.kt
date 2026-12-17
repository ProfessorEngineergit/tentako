package io.github.professorengineergit.tentako.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.Tabs
import kotlin.math.roundToInt

/** More tabs than this and a bottom bar gets too crowded to hit. */
private const val MAX_TABS = 6

/**
 * Arranging the tabs by hand, opened with a long press on the tab bar. Tabs in the bar move
 * with a drag and the others make room; dragging one up out of the bar puts it away, and
 * dragging one down from the tray adds it. Changes apply as soon as a tab is let go.
 * See docs/INTERACTION.md.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TabArranger(main: MainViewModel) {
    val settings = LocalSettings.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val removeGap = with(density) { 32.dp.toPx() }
    val below = with(density) { 56.dp.toPx() }

    val addLabel = stringResource(R.string.arrange_add)
    var order by remember { mutableStateOf(settings.tabs) }
    val tray = Tabs.CHOOSABLE.filter { it !in order }
    var dragged by remember { mutableStateOf<TabId?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var panel by remember { mutableStateOf(Offset.Zero) }
    var bar by remember { mutableStateOf(Rect.Zero) }
    val chips = remember { mutableStateMapOf<TabId, Rect>() }

    fun close() { main.setTabs(order); main.arranging = false }
    fun commit(new: List<TabId>) { order = new; main.setTabs(new) }
    LaunchedEffect(Unit) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    BackHandler { close() }

    fun move(at: Offset) {
        val tab = dragged ?: return
        pointer = at
        val inBar = tab in order
        when {
            at.y < bar.top - removeGap -> if (inBar && order.size > 1) {
                order = order - tab
                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
            at.y <= bar.bottom + below -> {
                if (!inBar && order.size >= MAX_TABS) return
                val slot = Tabs.slotAt(at.x, bar.left, bar.width, if (inBar) order.size else order.size + 1)
                if (!inBar || order.indexOf(tab) != slot) {
                    order = Tabs.place(order, tab, slot)
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                }
            }
        }
    }

    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
    Box(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it / 3 } + fadeIn()) {
            Surface(
                Modifier.widthIn(max = 640.dp).fillMaxWidth()
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .onGloballyPositioned { panel = it.positionInRoot() }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val at = panel + down.position
                            val hit = chips.entries.firstOrNull { it.value.contains(at) } ?: return@awaitEachGesture
                            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (start == null) {
                                // A tap on a tab in the tray adds it at the end.
                                if (hit.key !in order && order.size < MAX_TABS) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    commit(order + hit.key)
                                }
                                return@awaitEachGesture
                            }
                            dragged = hit.key
                            grab = at - hit.value.topLeft
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            move(panel + start.position)
                            drag(start.id) { change -> move(panel + change.position); change.consume() }
                            dragged = null
                            commit(order)
                        }
                    },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(stringResource(R.string.arrange_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.arrange_hint), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
                    )
                    Text(stringResource(R.string.arrange_tray), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (tray.isEmpty()) {
                            Text(
                                stringResource(R.string.arrange_tray_empty), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 20.dp),
                            )
                        }
                        tray.forEach { tab ->
                            TabTile(
                                tab, ghost = tab == dragged,
                                Modifier.size(84.dp, 64.dp).onGloballyPositioned { chips[tab] = it.boundsInRoot() }
                                    .semantics {
                                        customActions = listOf(CustomAccessibilityAction(addLabel) {
                                            if (order.size < MAX_TABS) commit(order + tab); true
                                        })
                                    },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Row(
                            Modifier.fillMaxWidth().height(80.dp).padding(6.dp).onGloballyPositioned { bar = it.boundsInRoot() },
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            order.forEachIndexed { index, tab ->
                                val actions = barActions(tab, index, order, ::commit)
                                TabTile(
                                    tab, ghost = tab == dragged, inBar = true,
                                    modifier = Modifier.weight(1f).fillMaxSize().onGloballyPositioned { chips[tab] = it.boundsInRoot() }
                                        .semantics { customActions = actions },
                                )
                            }
                        }
                    }
                    if (order.size >= MAX_TABS) {
                        Text(
                            stringResource(R.string.arrange_full, MAX_TABS), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { close(); main.layoutSheet = true }) { Text(stringResource(R.string.arrange_more)) }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { close() }) { Text(stringResource(R.string.arrange_done)) }
                    }
                }
            }
        }
        dragged?.let { tab ->
            val size = chips[tab]?.size
            val lift by animateFloatAsState(1.08f, label = "lift")
            if (size != null) {
                val w = with(density) { size.width.toDp() }
                val h = with(density) { size.height.toDp() }
                TabTile(
                    tab, ghost = false, inBar = tab in order, lifted = true,
                    modifier = Modifier.offset { (pointer - grab - origin).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                        .size(w, h).graphicsLayer { scaleX = lift; scaleY = lift },
                )
            }
        }
    }
}

@Composable
private fun barActions(tab: TabId, index: Int, order: List<TabId>, commit: (List<TabId>) -> Unit): List<CustomAccessibilityAction> = buildList {
    val left = stringResource(R.string.arrange_move_left)
    val right = stringResource(R.string.arrange_move_right)
    val remove = stringResource(R.string.arrange_remove)
    if (index > 0) add(CustomAccessibilityAction(left) { commit(Tabs.place(order, tab, index - 1)); true })
    if (index < order.lastIndex) add(CustomAccessibilityAction(right) { commit(Tabs.place(order, tab, index + 1)); true })
    if (order.size > 1) add(CustomAccessibilityAction(remove) { commit(order - tab); true })
}

/** One tab as a tile: its icon and name. A [ghost] marks where the dragged tab will land. */
@Composable
private fun TabTile(tab: TabId, ghost: Boolean, modifier: Modifier = Modifier, inBar: Boolean = false, lifted: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.graphicsLayer { alpha = if (ghost) 0.25f else 1f },
        shape = RoundedCornerShape(18.dp),
        color = when {
            lifted -> colors.primaryContainer
            inBar -> colors.surfaceContainerLow
            else -> colors.secondaryContainer
        },
        shadowElevation = if (lifted) 8.dp else 0.dp,
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(tabIcon(tab), null, Modifier.size(22.dp))
            Text(
                stringResource(tabLabel(tab)), style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
