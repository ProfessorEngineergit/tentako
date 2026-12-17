package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The physics of the welcome screen's field of strokes, kept apart from Compose so it can be
 * tested: thick rounded strokes on a loose grid, each turned along a slowly moving flow. A
 * finger pushes nearby strokes away and swirls them; springs bring them back.
 */
class FlowStrokes(width: Float, height: Float, private val unit: Float, seed: Int = 7) {
    val count: Int
    val baseX: FloatArray
    val baseY: FloatArray
    val length: FloatArray
    val tint: FloatArray
    val ox: FloatArray
    val oy: FloatArray
    private val vx: FloatArray
    private val vy: FloatArray
    val turn: FloatArray
    private val vt: FloatArray
    /** How strongly each stroke is being pushed right now, 0 to 1. */
    val pushed: FloatArray

    init {
        val random = Random(seed)
        val spacing = 46f * unit
        val cols = max(1, (width / spacing).toInt() + 2)
        val rows = max(1, (height / spacing).toInt() + 2)
        count = cols * rows
        baseX = FloatArray(count); baseY = FloatArray(count); length = FloatArray(count); tint = FloatArray(count)
        ox = FloatArray(count); oy = FloatArray(count); vx = FloatArray(count); vy = FloatArray(count)
        turn = FloatArray(count); vt = FloatArray(count); pushed = FloatArray(count)
        for (i in 0 until count) {
            val c = i % cols
            val r = i / cols
            // Every other row shifted by half, plus a little jitter, so it reads as a field, not a grid.
            baseX[i] = (c - 0.5f + if (r % 2 == 0) 0f else 0.5f) * spacing + (random.nextFloat() - 0.5f) * spacing * 0.35f
            baseY[i] = (r - 0.5f) * spacing + (random.nextFloat() - 0.5f) * spacing * 0.35f
            length[i] = (14f + random.nextFloat() * 16f) * unit
            tint[i] = random.nextFloat()
        }
    }

    /** The flow's direction at a point, in radians. [t] is seconds. */
    fun flow(x: Float, y: Float, t: Float): Float =
        sin(x / unit * 0.011f + t * 0.35f) * 1.3f + cos(y / unit * 0.008f - t * 0.22f) * 1.1f + sin((x + y) / unit * 0.004f + t * 0.1f) * 0.6f

    /**
     * Moves everything on by [dt] seconds. [finger] is where the finger is (null when lifted),
     * [fingerVelocity] how fast it moves, in pixels per second. Returns how many strokes the
     * finger reached for the first time in this step, for a haptic tick.
     */
    fun step(dt: Float, finger: Offset?, fingerVelocity: Offset): Int {
        val radius = 120f * unit
        val stiffness = 160f
        val damping = 13f
        var entered = 0
        for (i in 0 until count) {
            var targetX = 0f
            var targetY = 0f
            var targetTurn = 0f
            var push = 0f
            if (finger != null) {
                val px = baseX[i] + ox[i] - finger.x
                val py = baseY[i] + oy[i] - finger.y
                val d = max(1f, hypot(px, py))
                if (d < radius) {
                    val f = 1f - d / radius
                    push = f * f
                    targetX = px / d * push * radius * 0.55f
                    targetY = py / d * push * radius * 0.55f
                    // Swirl: strokes turn across the direction to the finger.
                    targetTurn = push * 1.6f * if ((px * fingerVelocity.y - py * fingerVelocity.x) >= 0f) 1f else -1f
                    vx[i] += fingerVelocity.x * 0.02f * f
                    vy[i] += fingerVelocity.y * 0.02f * f
                }
            }
            if (push > 0.05f && pushed[i] <= 0.05f) entered++
            pushed[i] = push
            vx[i] += (stiffness * (targetX - ox[i]) - damping * vx[i]) * dt
            vy[i] += (stiffness * (targetY - oy[i]) - damping * vy[i]) * dt
            vt[i] += (stiffness * 0.8f * (targetTurn - turn[i]) - damping * 0.8f * vt[i]) * dt
            ox[i] += vx[i] * dt
            oy[i] += vy[i] * dt
            turn[i] += vt[i] * dt
        }
        return entered
    }

    /** True when every stroke is (nearly) back in place. */
    fun resting(): Boolean {
        for (i in 0 until count) if (abs(ox[i]) > 0.5f || abs(oy[i]) > 0.5f || abs(turn[i]) > 0.01f) return false
        return true
    }
}

/**
 * A field of thick rounded strokes that drift along a flow and get out of the finger's way.
 * Playful on purpose: it is the first thing people see. With reduced motion the flow stands
 * still and only the finger moves strokes; with motion off nothing moves.
 */
@Composable
fun FlowField(modifier: Modifier = Modifier) {
    val level = LocalSettings.current.motion
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.primaryContainer)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val strokes = remember(size) { if (size == IntSize.Zero) null else FlowStrokes(size.width.toFloat(), size.height.toFloat(), density) }
    val touch = remember { Touch() }
    var frame by remember { mutableLongStateOf(0L) }
    var seconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(strokes, level) {
        val field = strokes ?: return@LaunchedEffect
        if (level == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        var lastTick = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                if (level == MotionLevel.FULL) seconds += dt
                val entered = field.step(dt, touch.at, touch.velocity)
                touch.velocity = touch.velocity * 0.85f
                if (entered > 0 && level == MotionLevel.FULL && now - lastTick > 40_000_000L) {
                    tick(haptics)
                    lastTick = now
                }
                frame = now
            }
        }
    }

    Canvas(
        modifier.onSizeChanged { size = it }.pointerInput(level) {
            if (level == MotionLevel.OFF) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                touch.at = down.position
                touch.time = down.uptimeMillis
                if (level == MotionLevel.FULL) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dtMs = max(1L, change.uptimeMillis - touch.time)
                    touch.velocity = change.positionChange() * (1000f / dtMs)
                    touch.time = change.uptimeMillis
                    touch.at = change.position
                }
                touch.at = null
            }
        },
    ) {
        frame // redraw on every step
        val field = strokes ?: return@Canvas
        val width = 11f * density
        for (i in 0 until field.count) {
            val x = field.baseX[i] + field.ox[i]
            val y = field.baseY[i] + field.oy[i]
            val angle = field.flow(field.baseX[i], field.baseY[i], seconds) + field.turn[i]
            val push = field.pushed[i]
            val half = field.length[i] * (1f + push * 0.5f) / 2f
            val dx = cos(angle) * half
            val dy = sin(angle) * half
            val base = palette[(field.tint[i] * palette.size).toInt().coerceIn(0, palette.lastIndex)]
            val color = lerp(base.copy(alpha = 0.3f + field.tint[i] * 0.3f), base, push)
            drawLine(color, Offset(x - dx, y - dy), Offset(x + dx, y + dy), strokeWidth = width * (1f + push * 0.4f), cap = StrokeCap.Round)
        }
    }
}

/** Where the finger is, shared between the touch handler and the frame loop. */
private class Touch {
    var at: Offset? = null
    var velocity: Offset = Offset.Zero
    var time: Long = 0L
}

private fun tick(haptics: HapticFeedback) = haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)

