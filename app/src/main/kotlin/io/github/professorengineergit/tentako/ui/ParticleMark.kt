package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.WinterEffect
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The Tentako octopus out of particles. [formed] 0..1 pulls them in from a loose cloud (pull to refresh follows
 * the finger with it); [busy] keeps them streaming along the outline like a current, which is the loading state.
 */
@Composable
fun ParticleMark(formed: Float, busy: Boolean, modifier: Modifier = Modifier, size: Dp = 44.dp, scatter: Dp = 34.dp) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalSettings.current.motion
    val dots = remember { MarkDots(110) }
    var time by remember { mutableFloatStateOf(0f) }
    val flow = remember { Animatable(0f) }
    LaunchedEffect(busy, motion) {
        if (!busy || motion == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) time += min(0.05f, (now - last) / 1e9f)
            last = now
        }
    }
    LaunchedEffect(busy) { flow.animateTo(if (busy) 1f else 0f, tween(400)) }
    Canvas(
        modifier.size(size + scatter * 2).semantics {
            progressBarRangeInfo = if (busy) ProgressBarRangeInfo.Indeterminate else ProgressBarRangeInfo(formed.coerceIn(0f, 1f), 0f..1f)
        },
    ) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val half = size.toPx() / 2
        val loose = scatter.toPx()
        val f = formed.coerceIn(0f, 1f)
        val n = dots.count
        for (i in 0 until n) {
            // each dot lands a little after the one before: the outline draws itself
            val own = ((f * 1.6f) - dots.delay[i] * 0.6f).coerceIn(0f, 1f)
            val e = own * own * (3f - 2f * own)
            // while busy a wave runs along the outline and every dot breathes around its spot
            val wave = if (busy) sin(time * 5f - i * 0.22f) * flow.value else 0f
            val k = (i * dots.tx.size / n).coerceAtMost(dots.tx.size - 1)
            val k2 = (k + 1).coerceAtMost(dots.tx.size - 1)
            val bob = wave * 1.6.dp.toPx()
            val tx = c.x + dots.tx[k] * half + cos(dots.angle[i]) * bob
            val ty = c.y + dots.ty[k] * half + sin(dots.angle[i]) * bob
            val sx = c.x + cos(dots.angle[i]) * (half + loose * dots.radius[i])
            val sy = c.y + sin(dots.angle[i]) * (half + loose * dots.radius[i]) - loose * 0.6f
            val x = sx + (tx - sx) * e
            val y = sy + (ty - sy) * e
            // dash along the direction of travel, a dot once it's in place
            val dir = if (e < 1f) atan2(ty - sy, tx - sx) else atan2(dots.ty[k2] - dots.ty[k], dots.tx[k2] - dots.tx[k])
            val len = (1f - e) * 5.dp.toPx() + 1.5.dp.toPx() + if (busy) 1.5.dp.toPx() * flow.value else 0f
            val shimmer = (wave + 1f) / 2f
            val color = lerp(lerp(colors.onSurfaceVariant, colors.primary, e), colors.tertiary, shimmer * 0.6f * flow.value)
            val alpha = (0.15f + 0.85f * own).coerceIn(0f, 1f)
            drawLine(
                color.copy(alpha = alpha), Offset(x - cos(dir) * len / 2, y - sin(dir) * len / 2), Offset(x + cos(dir) * len / 2, y + sin(dir) * len / 2),
                strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round,
            )
        }
    }
}

/** branded loading state: the mark, streaming */
@Composable
fun TentakoLoader(modifier: Modifier = Modifier) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(700)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        ParticleMark(enter.value, busy = true, size = 40.dp, scatter = 20.dp)
        if (winterHas(WinterEffect.LOADING)) Snowfall(Modifier.matchParentSize(), count = 28)
    }
}

private class MarkDots(val count: Int) {
    val tx: FloatArray
    val ty: FloatArray
    val angle = FloatArray(count)
    val radius = FloatArray(count)
    val delay = FloatArray(count)

    init {
        // octopus outline only, evenly spaced, in -1..1
        val targets = Symbols.targets(Symbols.LOGO, 0f, 0f, 2f, 0.001f, count, lanes = 1)
        tx = targets.x; ty = targets.y
        val random = Random(11)
        for (i in 0 until count) {
            angle[i] = random.nextFloat() * 2f * PI.toFloat()
            radius[i] = 0.3f + random.nextFloat() * 0.7f
            delay[i] = i.toFloat() / count
        }
    }
}
