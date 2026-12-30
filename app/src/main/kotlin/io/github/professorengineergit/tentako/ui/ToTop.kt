package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import kotlinx.coroutines.launch

private const val SHOW_AFTER = 1.5f

/** what the two buttons take from the bottom, with the gap to whatever stands above them */
@Composable
fun jumpsHeight(): Dp = (if (LocalSettings.current.toTop) JUMP_HEIGHT * 2 + 9.dp else 0.dp) + 16.dp + LocalFabSpace.current

private val JUMP_HEIGHT = 48.dp

/** [along]: something above them is there, so they are too */
@Composable
fun ToTop(state: ScrollState, modifier: Modifier = Modifier, along: Boolean = false) {
    val far by remember(state) { derivedStateOf { state.viewportSize > 0 && state.value > state.viewportSize * SHOW_AFTER } }
    val below by remember(state) { derivedStateOf { state.viewportSize > 0 && state.value > 0 && state.maxValue - state.value > state.viewportSize * SHOW_AFTER } }
    Jumps(far || below || along, state, modifier) { up -> state.scrollTo(if (up) 0 else state.maxValue) }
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
    Jumps(far || below && down, state, modifier, hidden, down) { up ->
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

/**
 * Two buttons that stay put. [far] changes with every bar that slides away and is false in the middle of a shorter page, so once
 * they are there they stay until the page is back at its start. Touching the page on the way stops it right there
 */
@Composable
private fun Jumps(far: Boolean, state: ScrollableState, modifier: Modifier, hidden: Boolean = false, down: Boolean = true, jump: suspend (up: Boolean) -> Unit) {
    val settings = LocalSettings.current
    if (!settings.toTop) return
    val isFar by rememberUpdatedState(far)
    var shown by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) { snapshotFlow { isFar to state.canScrollBackward }.collect { (now, moved) -> shown = now || shown && moved } }
    val scope = rememberCoroutineScope()
    val page = LocalWindowInfo.current.containerSize.height.toFloat()
    val leap by rememberUpdatedState(jump)
    // a message would lie under it
    val message by Snacks.current.collectAsState()
    val go = { toStart: Boolean ->
        scope.launch { if (settings.motion == MotionLevel.FULL) state.glide(if (toStart) -page else page) else leap(toStart) }
        Unit
    }
    AnimatedVisibility(shown && !hidden && message == null, modifier.padding(start = 16.dp, end = 24.dp, top = 16.dp, bottom = 16.dp + LocalFabSpace.current), enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f)) {
        val colors = MaterialTheme.colorScheme
        Surface(shape = FloatingActionButtonDefaults.smallShape, color = colors.secondaryContainer, shadowElevation = 6.dp) {
            Column {
                JumpButton(RepoIcons.Up, R.string.to_top) { go(true) }
                if (down) {
                    HorizontalDivider(Modifier.width(40.dp), color = colors.onSecondaryContainer.copy(alpha = 0.1f))
                    JumpButton(RepoIcons.Down, R.string.to_bottom) { go(false) }
                }
            }
        }
    }
}

@Composable
private fun JumpButton(icon: ImageVector, label: Int, onClick: () -> Unit) =
    Box(Modifier.size(40.dp, JUMP_HEIGHT).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, stringResource(label)) }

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
