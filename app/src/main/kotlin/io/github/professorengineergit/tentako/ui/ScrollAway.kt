package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/** once [list] rests at its top again, also after a jump that no bar scrolled along with */
@Composable
internal fun BackAtTop(list: LazyListState, then: suspend () -> Unit) {
    val action by rememberUpdatedState(then)
    LaunchedEffect(list) {
        snapshotFlow { list.canScrollBackward || list.isScrollInProgress }.distinctUntilChanged().drop(1).collectLatest { away -> if (!away) action() }
    }
}

/** a top bar that jumps don't bring back by themselves */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BarComesBack(list: LazyListState, bar: TopAppBarState) = BackAtTop(list) {
    if (bar.contentOffset < 0f) animate(bar.heightOffset, 0f) { at, _ -> bar.heightOffset = at }
    bar.contentOffset = 0f
}

/** the [header] makes room while the content scrolls down and is back with the first move up. A new [reset] brings it back too */
@Composable
fun ScrollAway(reset: Any?, list: LazyListState, header: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var height by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reset) { offset = 0f }
    BackAtTop(list) { animate(offset, 0f) { at, _ -> offset = at } }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val before = offset
                offset = (before + available.y).coerceIn(-height.toFloat(), 0f)
                return Offset(0f, offset - before)
            }
        }
    }
    Layout(content = { Box { header() }; Box(propagateMinConstraints = true) { content() } }, modifier = modifier.clipToBounds().nestedScroll(connection)) { (above, below), constraints ->
        val top = above.measure(Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth))
        height = top.height
        val shown = (top.height + offset.roundToInt()).coerceIn(0, minOf(top.height, constraints.maxHeight))
        val rest = below.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight - shown))
        layout(constraints.maxWidth, constraints.maxHeight) {
            top.place(0, shown - top.height)
            rest.place(0, shown)
        }
    }
}
