package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.drag
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.launch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.TabId
import io.github.professorengineergit.tentako.data.Tabs
import kotlin.math.roundToInt

// bottom bar gets too crowded to hit beyond this

// long press on the tab bar. drag up out of the bar to remove, down from the tray to add, applies on release. see docs/INTERACTION.md
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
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
    // swipe the panel down to finish, like any bottom sheet
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val dismissAt = with(density) { 96.dp.toPx() }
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
                if (!inBar && order.size >= Tabs.MAX) return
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
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f * (1f - (pull.value / (dismissAt * 3f)).coerceIn(0f, 0.8f))))
            .clickable(remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it / 3 } + fadeIn()) {
            Surface(
                Modifier.widthIn(max = 640.dp).fillMaxWidth()
                    .graphicsLayer { translationY = pull.value }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .onGloballyPositioned { panel = it.positionInRoot() }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val at = panel + down.position
                            val hit = chips.entries.firstOrNull { it.value.contains(at) }
                            if (hit == null) {
                                val tracker = VelocityTracker()
                                var total = 0f
                                var armed = false
                                drag(down.id) { change ->
                                    total = (total + change.positionChange().y).coerceAtLeast(0f)
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    if (total > dismissAt != armed) {
                                        armed = total > dismissAt
                                        if (armed) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    }
                                    scope.launch { pull.snapTo(total) }
                                    if (total > 0f) change.consume()
                                }
                                if (armed || tracker.calculateVelocity().y > 1600f) close()
                                else scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
                                return@awaitEachGesture
                            }
                            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (start == null) {
                                // tap in the tray appends
                                if (hit.key !in order && order.size < Tabs.MAX) {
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
                val low = LocalWindowShape.current.low
                val narrow = LocalWindowShape.current.width < 480
                // the tiles can't scroll, a drag moves them; so everything has to fit
                val tile = 64.dp + 16.dp * (density.fontScale - 1f).coerceAtLeast(0f)
                val more = @Composable { TextButton(onClick = { close(); main.layoutSheet = true }) { Text(stringResource(R.string.arrange_more)) } }
                val finish = @Composable { Button(onClick = { close() }) { Text(stringResource(R.string.arrange_done)) } }
                Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
                    if (low) Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.arrange_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!narrow) more()
                        finish()
                    } else {
                        BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                        Text(stringResource(R.string.arrange_title), style = MaterialTheme.typography.titleLarge)
                    }
                    if (!low) Text(
                        stringResource(R.string.arrange_hint), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.arrange_tray), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        if (low && narrow) more()
                    }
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
                                Modifier.size(84.dp, tile).onGloballyPositioned { chips[tab] = it.boundsInRoot() }
                                    .semantics {
                                        customActions = listOf(CustomAccessibilityAction(addLabel) {
                                            if (order.size < Tabs.MAX) commit(order + tab); true
                                        })
                                    },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Row(
                            Modifier.fillMaxWidth().height(tile + 16.dp).padding(6.dp).onGloballyPositioned { bar = it.boundsInRoot() },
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
                    if (order.size >= Tabs.MAX) {
                        Text(
                            stringResource(R.string.arrange_full, Tabs.MAX), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    // one below the other once large text needs the width
                    if (!low) FlowRow(
                        Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        more()
                        finish()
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

/** [ghost] marks where the dragged tab lands */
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
            TabText(stringResource(tabLabel(tab)), Modifier.padding(top = 4.dp), MaterialTheme.typography.labelMedium)
        }
    }
}
