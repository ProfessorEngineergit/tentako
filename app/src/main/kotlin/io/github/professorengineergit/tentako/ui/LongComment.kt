package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.professorengineergit.tentako.R
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** the list the comments are in. Its LazyColumn needs [viewport] */
@Stable
class CommentList(val state: LazyListState) {
    internal var place: LayoutCoordinates? = null
    val viewport = Modifier.onPlaced { place = it }
}

/** a comment that can be folded, and whose header stays in sight while its text scrolls by */
@Stable
class LongComment(private val list: CommentList, private val key: Any, folded: MutableState<Boolean>) {
    var folded by folded
        private set
    private var height by mutableIntStateOf(0)
    private var pinned by mutableStateOf(false)

    val block = Modifier.onSizeChanged { height = it.height }

    private fun index() = list.state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.index

    suspend fun toggle() {
        // folded from the middle, the list would land somewhere below
        val back = if (pinned && !folded) index() else null
        folded = !folded
        if (back == null) return
        list.state.requestScrollToItem(back)
        // what comes back above it still grows for a moment and would push it out
        withTimeoutOrNull(1_500) {
            while (!list.state.isScrollInProgress) {
                val info = list.state.layoutInfo
                if (info.visibleItemsInfo.none { it.key == key && it.offset + it.size <= info.viewportEndOffset }) list.state.requestScrollToItem(back)
                withFrameNanos { }
            }
        }
    }

    /** the header has to be the first thing in [block] */
    @Composable
    fun header(background: Color): Modifier {
        val scope = rememberCoroutineScope()
        val line = MaterialTheme.colorScheme.outlineVariant
        val back = stringResource(R.string.threads_comment_start)
        return Modifier.zIndex(1f).layout { measurable, constraints ->
            val header = measurable.measure(constraints)
            layout(header.width, header.height) {
                val view = list.place?.takeIf { it.isAttached }
                val above = coordinates?.let { view?.localPositionOf(it, Offset.Zero) }?.let { -it.y.toInt() } ?: 0
                // a short one is gone before anyone asks whose it is
                val long = view != null && height > view.size.height / 2
                val shift = if (long) above.coerceIn(0, (height - header.height).coerceAtLeast(0)) else 0
                pinned = shift > 0
                header.place(0, shift)
            }
        }.drawBehind {
            drawRect(background)
            if (pinned) drawRect(line, Offset(0f, size.height - 1.dp.toPx()), size.copy(height = 1.dp.toPx()))
        }.then(
            if (pinned) Modifier.clickable(onClickLabel = back) { index()?.let { scope.launch { list.state.animateScrollToItem(it) } } } else Modifier,
        )
    }
}

@Composable
fun rememberLongComment(list: CommentList, key: Any): LongComment {
    val folded = rememberSaveable(key) { mutableStateOf(false) }
    return remember(list, key, folded) { LongComment(list, key, folded) }
}

@Composable
fun FoldButton(comment: LongComment) {
    val scope = rememberCoroutineScope()
    IconButton(onClick = { scope.launch { comment.toggle() } }) {
        Icon(
            if (comment.folded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
            stringResource(if (comment.folded) R.string.md_expand else R.string.md_collapse),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
