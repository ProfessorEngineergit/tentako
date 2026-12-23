package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.core.FastOutSlowInEasing

import androidx.compose.runtime.snapshotFlow

import androidx.compose.runtime.LaunchedEffect

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hold to confirm. A liquid fill runs across while the finger stays down, the ticks get denser towards the end,
 * letting go early drains it again. Done: [onConfirmed] and a short burst.
 * Screen readers get [onAccessibleClick] instead, usually the old confirmation dialog.
 */
@Composable
fun HoldButton(
    label: String,
    holdingLabel: String,
    doneLabel: String,
    color: Color,
    onConfirmed: () -> Unit,
    onAccessibleClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdMillis: Int = 1100,
    onProgress: (Float) -> Unit = {},
) {
    val feel = rememberFeel()
    val motion = LocalSettings.current.motion
    val scope = rememberCoroutineScope()
    val confirmed by rememberUpdatedState(onConfirmed)
    val progress = remember { Animatable(0f) }
    val reported by rememberUpdatedState(onProgress)
    LaunchedEffect(progress) { snapshotFlow { progress.value }.collect { reported(it) } }
    val burst = remember { Animatable(0f) }
    val wave = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val sparks = remember { List(28) { Spark(Random.nextFloat() * 2 * PI.toFloat(), 0.5f + Random.nextFloat(), 2f + Random.nextFloat() * 3f) } }
    val onColor = inkOn(color)
    val shape = RoundedCornerShape(28.dp)

    Box(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { if (enabled && !done) onAccessibleClick(); true }
            }
            .graphicsLayer {
                val squash = if (holding) 0.97f + 0.03f * (1f - progress.value) else 1f
                scaleX = squash; scaleY = squash
                alpha = if (enabled) 1f else 0.4f
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (done) return@awaitEachGesture
                    holding = true
                    var ticks: Job? = null
                    val fill = scope.launch {
                        feel.begin()
                        ticks = launch {
                            // faster and stronger towards the end
                            while (true) {
                                val p = progress.value
                                delay((150 - 110 * p).toLong().coerceAtLeast(35))
                                if (p > 0.06f) feel.tick(p)
                            }
                        }
                        if (motion != MotionLevel.OFF) launch { wave.animateTo(wave.value + 40f, tween(holdMillis * 4, easing = LinearEasing)) }
                        progress.animateTo(1f, tween((holdMillis * (1f - progress.value)).toInt(), easing = LinearEasing))
                        ticks?.cancel()
                        done = true
                        holding = false
                        feel.land()
                        // first of all: whoever closes the sheet during the burst has still confirmed
                        confirmed()
                        if (motion != MotionLevel.OFF) burst.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                    }
                    // ends with the finger, when it slides off, or when a list takes the drag for scrolling
                    val slack = 24.dp.toPx()
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                        val inside = change != null && change.position.x in -slack..size.width + slack && change.position.y in -slack..size.height + slack
                    } while (change != null && change.pressed && (done || (inside && !change.isConsumed)))
                    if (!done) {
                        fill.cancel(); ticks?.cancel()
                        holding = false
                        if (progress.value > 0.1f) feel.drop()
                        scope.launch { progress.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 300f)) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize().clip(shape)) {
            drawRect(color.copy(alpha = 0.28f))
            val p = progress.value
            if (p > 0f) {
                // fill with a wobbly front edge, like liquid sloshing forward
                val front = size.width * p
                val amp = if (p < 1f) 6.dp.toPx() * (1f - p * 0.6f) else 0f
                val path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(front, 0f)
                    val steps = 16
                    for (i in 0..steps) {
                        val y = size.height * i / steps
                        val x = front + amp * sin(y / size.height * 2 * PI.toFloat() + wave.value)
                        lineTo(x, y)
                    }
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(path, color)
                // glow at the front, Gemini press-and-hold style
                val glow = lerp(color, Color.White, 0.45f)
                clipPath(path) {
                    drawCircle(
                        Brush.radialGradient(listOf(glow.copy(alpha = 0.9f * (1f - burst.value)), Color.Transparent), Offset(front, size.height / 2), size.height * 1.2f),
                        radius = size.height * 1.2f, center = Offset(front, size.height / 2),
                    )
                }
            }
        }
        if (burst.value > 0f) {
            Canvas(Modifier.matchParentSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                val b = burst.value
                sparks.forEach { s ->
                    val d = size.height * 1.6f * s.speed * b
                    drawCircle(lerp(color, Color.White, 0.5f).copy(alpha = 1f - b), s.size.dp.toPx() * (1.4f - b * 0.6f), c + Offset(cos(s.angle) * d * 1.8f, sin(s.angle) * d))
                }
            }
        }
        Text(
            when { done -> doneLabel; holding -> holdingLabel; else -> label },
            color = if (progress.value > 0.5f || done) onColor else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

private class Spark(val angle: Float, val speed: Float, val size: Float)

