package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** M3 Expressive groups: large outer corners, small inner ones, thin gap instead of a divider. */
fun groupShape(index: Int, count: Int, outer: Dp = 22.dp, inner: Dp = 6.dp): Shape {
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** also the group's margin from the screen edges */
val GroupGap = 2.dp
val GroupMargin = 12.dp

/** for a fixed handful of rows inside a scrolling column */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = GroupMargin, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
        content = content,
    )
}

fun Modifier.grouped(index: Int, count: Int): Modifier = composed {
    padding(horizontal = GroupMargin, vertical = GroupGap / 2)
        .clip(groupShape(index, count))
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
}
