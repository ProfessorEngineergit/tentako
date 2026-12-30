package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** a bar that scrolls sideways fades out where more follows. Goes in front of horizontalScroll */
fun Modifier.fadingEdges(state: ScrollState, width: Dp = 28.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val wide = width.toPx().coerceAtMost(size.width / 2)
        val (left, right) = sides(state, wide)
        if (left > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - left), Color.Black), 0f, wide), size = Size(wide, size.height), blendMode = BlendMode.DstIn)
        if (right > 0f) drawRect(
            Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - right)), size.width - wide, size.width),
            Offset(size.width - wide, 0f), Size(wide, size.height), blendMode = BlendMode.DstIn,
        )
    }

/** the same for what can be thousands of pixels high, too much for a layer of its own: [color] is what lies behind it */
fun Modifier.fadingInto(color: Color, state: ScrollState, width: Dp = 28.dp): Modifier = drawWithContent {
    drawContent()
    val wide = width.toPx().coerceAtMost(size.width / 2)
    val (left, right) = sides(state, wide)
    val clear = color.copy(alpha = 0f)
    if (left > 0f) drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = left), clear), 0f, wide), size = Size(wide, size.height))
    if (right > 0f) drawRect(Brush.horizontalGradient(listOf(clear, color.copy(alpha = right)), size.width - wide, size.width), Offset(size.width - wide, 0f), Size(wide, size.height))
}

private fun DrawScope.sides(state: ScrollState, wide: Float): Pair<Float, Float> {
    val (start, end) = fades(state.value, state.maxValue, wide)
    return if (layoutDirection == LayoutDirection.Rtl) end to start else start to end
}

/** how strong each side fades, grows with the first bit of scrolling. [max] is Int.MAX_VALUE until it is measured */
internal fun fades(value: Int, max: Int, width: Float): Pair<Float, Float> =
    if (max == Int.MAX_VALUE || width <= 0f) 0f to 0f
    else (value / width).coerceIn(0f, 1f) to ((max - value) / width).coerceIn(0f, 1f)
