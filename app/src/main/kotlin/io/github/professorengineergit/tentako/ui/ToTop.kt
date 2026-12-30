package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import kotlinx.coroutines.launch

private const val SHOW_AFTER = 1.5f

@Composable
fun ToTop(state: ScrollState, modifier: Modifier = Modifier) {
    val far by remember(state) { derivedStateOf { state.viewportSize > 0 && state.value > state.viewportSize * SHOW_AFTER } }
    val below by remember(state) { derivedStateOf { state.viewportSize > 0 && state.value > 0 && state.maxValue - state.value > state.viewportSize * SHOW_AFTER } }
    Jumps(far, below, state, modifier) { up -> state.scrollTo(if (up) 0 else state.maxValue) }
}

/**
 * Up once the start is far away, and below it [down] while the end is. That one waits for the first scroll, a list is mostly
 * read from its start. [downFromStart]: not in conversations, there the newest is at the end
 */
@Composable
fun ToTop(state: LazyListState, modifier: Modifier = Modifier, hidden: Boolean = false, down: Boolean = true, downFromStart: Boolean = false) {
    val sizes = remember(state) { HashMap<Int, Int>() }
    val far by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val shown = info.visibleItemsInfo
            shown.forEach { sizes[it.index] = it.size }
            farDown(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, sizes, if (shown.isEmpty()) 0 else shown.sumOf { it.size } / shown.size, info.viewportSize.height * SHOW_AFTER)
        }
    }
    val below by remember(state, downFromStart) {
        derivedStateOf {
            val info = state.layoutInfo
            val shown = info.visibleItemsInfo
            val last = shown.lastOrNull()
            shown.forEach { sizes[it.index] = it.size }
            last != null && (downFromStart || state.canScrollBackward) &&
                farUp(last.index, last.offset + last.size - info.viewportEndOffset, info.totalItemsCount, sizes, shown.sumOf { it.size } / shown.size, info.viewportSize.height * SHOW_AFTER)
        }
    }
    Jumps(far && !hidden, below && down && !hidden, state, modifier) { up ->
        if (up) state.scrollToItem(0) else {
            state.scrollToItem((state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            // the last one can be longer than the screen
            state.scroll { scrollBy(1_000_000f) }
        }
    }
}

/** a list holds on to its first row, so what arrives above it is out of sight. At the very top it should show instead */
@Composable
fun KeepTop(state: LazyListState, content: Any?) {
    val seen = remember(state) { arrayOf(content) }
    if (seen[0] == content) return
    seen[0] = content
    if (Snapshot.withoutReadObservation { !state.canScrollBackward }) state.requestScrollToItem(0)
}

/** one button in one place, it points where the page was last moved. Touching the page on the way stops it right there */
@Composable
private fun Jumps(up: Boolean, down: Boolean, state: ScrollableState, modifier: Modifier, jump: suspend (up: Boolean) -> Unit) {
    val settings = LocalSettings.current
    if (!settings.toTop) return
    val scope = rememberCoroutineScope()
    val page = LocalWindowInfo.current.containerSize.height.toFloat()
    val leap by rememberUpdatedState(jump)
    // a message would lie under it
    val message by Snacks.current.collectAsState()
    val go = { toStart: Boolean ->
        scope.launch { if (settings.motion == MotionLevel.FULL) state.glide(if (toStart) -page else page) else leap(toStart) }
        Unit
    }
    val towards = jumpsUp(up, down, state.lastScrolledForward)
    // keeps its arrow while it fades out
    val shown = remember { booleanArrayOf(true) }
    if (towards != null) shown[0] = towards
    val toStart = shown[0]
    val turn by animateFloatAsState(if (toStart) 0f else 180f, if (settings.motion == MotionLevel.OFF) snap() else spring(stiffness = Spring.StiffnessMediumLow), label = "jump")
    AnimatedVisibility(towards != null && message == null, modifier.padding(16.dp), enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f)) {
        SmallFloatingActionButton(onClick = { go(toStart) }, containerColor = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(RepoIcons.Up, stringResource(if (toStart) R.string.to_top else R.string.to_bottom), Modifier.graphicsLayer { rotationZ = turn })
        }
    }
}

/** null: nowhere worth jumping to. With both ends far away it goes on in the direction of the last scroll */
internal fun jumpsUp(up: Boolean, down: Boolean, forward: Boolean): Boolean? = when {
    up && down -> !forward
    up -> true
    down -> false
    else -> null
}

/** speeds up on the way, so very long files don't take forever. A touch takes over, it has priority. [page] < 0 = up */
private suspend fun ScrollableState.glide(page: Float) = scroll {
    var last = withFrameNanos { it }
    var seconds = 0f
    while (true) {
        val now = withFrameNanos { it }
        val passed = ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        seconds += passed
        if (scrollBy(page * glideSpeed(seconds) * passed) == 0f && passed > 0f) break
    }
}

/** screens per second */
internal fun glideSpeed(seconds: Float): Float = 4f + 20f * seconds

/** items above aren't measured any more. One that was seen has its [sizes], the others are guessed to be [usual] */
internal fun farDown(first: Int, offset: Int, sizes: Map<Int, Int>, usual: Int, limit: Float): Boolean {
    var above = offset
    var i = first
    while (above <= limit && i > 0) above += sizes[--i] ?: usual
    return above > limit
}

/** the same towards the end. [hidden]: how much of the [last] one on screen is still below */
internal fun farUp(last: Int, hidden: Int, count: Int, sizes: Map<Int, Int>, usual: Int, limit: Float): Boolean {
    var below = hidden
    var i = last
    while (below <= limit && i < count - 1) below += sizes[++i] ?: usual
    return below > limit
}
