package io.github.professorengineergit.tentako.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

enum class ForkStep { READY, COPYING, DONE }

/**
 * A repository growing a branch of its own: the line splits off, the app's pixels carry the copy across
 * while GitHub works, and the new end lights up when it is there. Decoration only, the text says the state.
 */
@Composable
fun ForkScene(step: ForkStep, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalSettings.current.motion
    val still = motion == MotionLevel.OFF
    val grown = remember { Animatable(if (step == ForkStep.READY) 0f else 1f) }
    val landed = remember { Animatable(if (step == ForkStep.DONE) 1f else 0f) }
    val ring = remember { Animatable(1f) }
    var time by remember { mutableFloatStateOf(0f) }
    val feel = rememberFeel()
    val felt = remember { arrayOf(step) }
    LaunchedEffect(step) {
        if (felt[0] == step) return@LaunchedEffect
        felt[0] = step
        when (step) {
            // a few steps, not for as long as a slow connection takes
            ForkStep.COPYING -> repeat(6) { feel.play(Moments.sneak, HapticFeedbackType.SegmentTick); delay(620) }
            ForkStep.DONE -> feel.play(Moments.forked)
            ForkStep.READY -> Unit
        }
    }
    LaunchedEffect(step, still) {
        val branch = if (step == ForkStep.READY) 0f else 1f
        val end = if (step == ForkStep.DONE) 1f else 0f
        if (still) {
            grown.snapTo(branch); landed.snapTo(end); ring.snapTo(1f)
            return@LaunchedEffect
        }
        // already there when the copy is done: it lights up at once
        if (grown.value != branch) grown.animateTo(branch, tween(620, easing = FastOutSlowInEasing))
        if (step == ForkStep.DONE && landed.value < 1f) {
            launch { ring.snapTo(0f); ring.animateTo(1f, tween(720)) }
            landed.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
        } else if (step != ForkStep.DONE) landed.snapTo(0f)
    }
    LaunchedEffect(step, motion) {
        if (step != ForkStep.COPYING || motion != MotionLevel.FULL) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) time += min(0.05f, (now - last) / 1e9f)
            last = now
        }
    }
    val curve = remember { Path() }
    val part = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(modifier.fillMaxWidth().height(96.dp).clearAndSetSemantics {}) {
        val line = 3.dp.toPx()
        val r = 11.dp.toPx()
        val left = size.width * 0.16f
        val right = size.width * 0.84f
        val low = size.height * 0.76f
        val high = size.height * 0.26f
        // the original line runs on underneath
        drawLine(colors.outlineVariant, Offset(left, low), Offset(right, low), line, StrokeCap.Round)
        curve.reset()
        curve.moveTo(left, low)
        curve.cubicTo(left + (right - left) * 0.42f, low, left + (right - left) * 0.34f, high, right, high)
        measure.setPath(curve, false)
        val length = measure.length
        part.reset()
        measure.getSegment(0f, length * grown.value, part, true)
        drawPath(part, lerp(colors.outline, colors.primary, grown.value), style = Stroke(line, cap = StrokeCap.Round))

        if (step == ForkStep.COPYING && motion == MotionLevel.FULL) {
            val side = 5.dp.toPx()
            repeat(PIXELS) { i ->
                val at = (time * 0.42f + i.toFloat() / PIXELS) % 1f
                if (at > grown.value) return@repeat
                val spot = measure.getPosition(length * at)
                val edge = (min(at, 1f - at) * 6f).coerceIn(0f, 1f)
                val lift = sin(time * 4f + i * 1.7f) * 4.dp.toPx()
                val s = side * (0.5f + 0.5f * edge)
                drawRoundRect(
                    BrandBurst[i % BrandBurst.size].copy(alpha = edge), Offset(spot.x - s / 2, spot.y + lift - s / 2), Size(s, s), CornerRadius(1.4.dp.toPx()),
                )
            }
        }

        fun node(at: Offset, scale: Float, filled: Float) {
            drawCircle(lerp(colors.surfaceContainerHigh, colors.primary, filled), r * scale, at)
            drawCircle(lerp(colors.outline, colors.primary, filled), r * scale, at, style = Stroke(line))
        }
        node(Offset(left, low), 1f, 1f)
        node(Offset(right, low), 0.7f, 0f)
        val end = Offset(right, high)
        if (grown.value > 0.9f) node(end, 0.75f + 0.45f * landed.value, landed.value.coerceIn(0f, 1f))
        if (ring.value < 1f) repeat(12) { k ->
            val a = k * 2 * PI.toFloat() / 12
            val d = r * (1.3f + 1.7f * ring.value)
            val s = 5.dp.toPx() * (1f - ring.value)
            val c = end + Offset(cos(a) * d, sin(a) * d)
            drawRoundRect(BrandBurst[k % BrandBurst.size].copy(alpha = 1f - ring.value), Offset(c.x - s / 2, c.y - s / 2), Size(s, s), CornerRadius(1.4.dp.toPx()))
        }
    }
}

private const val PIXELS = 14
