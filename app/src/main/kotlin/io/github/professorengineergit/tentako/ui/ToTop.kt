package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedVisibility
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
    ToTop(far, state, modifier) { state.scrollTo(0) }
}

@Composable
fun ToTop(state: LazyListState, modifier: Modifier = Modifier, hidden: Boolean = false) {
    val sizes = remember(state) { HashMap<Int, Int>() }
    val far by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val shown = info.visibleItemsInfo
            shown.forEach { sizes[it.index] = it.size }
            farDown(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, sizes, if (shown.isEmpty()) 0 else shown.sumOf { it.size } / shown.size, info.viewportSize.height * SHOW_AFTER)
        }
    }
    ToTop(far && !hidden, state, modifier) { state.scrollToItem(0) }
}

/** a list holds on to its first row, so what arrives above it is out of sight. At the very top it should show instead */
@Composable
fun KeepTop(state: LazyListState, content: Any?) {
    val seen = remember(state) { arrayOf(content) }
    if (seen[0] == content) return
    seen[0] = content
    if (Snapshot.withoutReadObservation { !state.canScrollBackward }) state.requestScrollToItem(0)
}

/** appears after scrolling down a long page. Touching the page on the way up stops it right there */
@Composable
private fun ToTop(far: Boolean, state: ScrollableState, modifier: Modifier, jump: suspend () -> Unit) {
    val settings = LocalSettings.current
    if (!settings.toTop) return
    val scope = rememberCoroutineScope()
    val page = LocalWindowInfo.current.containerSize.height.toFloat()
    val leap by rememberUpdatedState(jump)
    // a message would lie under it
    val message by Snacks.current.collectAsState()
    AnimatedVisibility(far && message == null, modifier.padding(16.dp), enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f)) {
        SmallFloatingActionButton(
            onClick = { scope.launch { if (settings.motion == MotionLevel.FULL) state.glideToTop(page) else leap() } },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ) { Icon(RepoIcons.Up, stringResource(R.string.to_top)) }
    }
}

/** speeds up on the way, so very long files don't take forever. A touch takes over, it has priority */
private suspend fun ScrollableState.glideToTop(page: Float) = scroll {
    var last = withFrameNanos { it }
    var seconds = 0f
    while (true) {
        val now = withFrameNanos { it }
        val passed = ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        seconds += passed
        if (scrollBy(-page * glideSpeed(seconds) * passed) == 0f && passed > 0f) break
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
