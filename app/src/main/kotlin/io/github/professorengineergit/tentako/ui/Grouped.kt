package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shape of one row in a group of [count] rows, in the Material 3 Expressive way: the group
 * has large outer corners, rows inside it small ones, and a thin gap instead of a divider.
 */
fun groupShape(index: Int, count: Int, outer: Dp = 22.dp, inner: Dp = 6.dp): Shape {
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** The gap between rows of a group, and the margin of a group from the screen's edges. */
val GroupGap = 2.dp
val GroupMargin = 12.dp
