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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The welcome screen's creature, kept apart from Compose so it can be tested: a round body with
 * eight arms in 3D, seen from slightly above and turning slowly. Each arm is a chain of points
 * that curls along travelling waves. A finger pushes the arms aside and swirls them, springs
 * bring them back, and a poke on the body makes it squish and flare its arms.
 *
 * Distances are pixels; [unit] is pixels per dp.
 */
class Tentacles(private val unit: Float, seed: Int = 3) {
    companion object {
        const val ARMS = 8
        const val POINTS = 72
        private const val TILT = 0.62f
    }

    private val n = ARMS * POINTS

    /** Where each point is drawn: on screen, with the finger's push included. */
    val x = FloatArray(n)
    val y = FloatArray(n)
    val radius = FloatArray(n)
    /** Distance from the viewer; larger is further away. */
    val depth = FloatArray(n)
    /** The arms from far to near, the order they are drawn in. */
    val order = IntArray(ARMS) { it }
    val armDepth = FloatArray(ARMS)
    /** How strongly the finger touches each arm right now, 0 to 1. */
    val armTouch = FloatArray(ARMS)

    private val baseX = FloatArray(n)
    private val baseY = FloatArray(n)
    private val ox = FloatArray(n)
    private val oy = FloatArray(n)
    private val vx = FloatArray(n)
    private val vy = FloatArray(n)
    private val length: FloatArray
    private val phase: FloatArray

    var centerX = 0f
    var centerY = 0f
    val coreRadius get() = 52f * unit

    /** The body's squish after a poke, and how far the arms flare out; both spring back to 0. */
    var squish = 0f
        private set
    var flare = 0f
        private set
    private var squishV = 0f
    private var flareV = 0f

    init {
        val random = Random(seed)
        length = FloatArray(ARMS) { 168f + random.nextFloat() * 44f }
        phase = FloatArray(ARMS) { random.nextFloat() * 2f * PI.toFloat() }
    }

    /** Lays the arms out for time [t], in seconds. */
    fun pose(t: Float) {
        val ct = cos(TILT)
        val st = sin(TILT)
        val focal = 720f * unit
        val core = coreRadius
        for (i in 0 until ARMS) {
            val around = i * 2f * PI.toFloat() / ARMS + t * 0.13f + sin(t * 0.37f) * 0.18f
            var px = cos(around) * core * 0.7f
            var py = -core * 0.35f
            var pz = sin(around) * core * 0.7f
            val step = length[i] * unit / POINTS * (1f + flare * 0.12f)
            var sum = 0f
            for (k in 0 until POINTS) {
                val s = k / (POINTS - 1f)
                val curl = (0.6f + flare * 0.5f) * sin(s * 3.3f - t * 1.25f + phase[i]) * s
                val lift = -0.32f + flare * 0.55f * s + (0.85f + flare * 0.4f) * sin(s * 2.5f - t * 0.85f + phase[i] * 1.3f) * s.pow(1.25f)
                val a = around + curl
                px += step * cos(lift) * cos(a)
                py += step * sin(lift)
                pz += step * cos(lift) * sin(a)
                val up = py * ct + pz * st
                val far = pz * ct - py * st
                val scale = focal / (focal + far)
                val idx = i * POINTS + k
                baseX[idx] = centerX + px * scale
                baseY[idx] = centerY - up * scale
                depth[idx] = far
                radius[idx] = (21f * (1f - s).pow(0.8f) + 2.6f) * unit * scale
                x[idx] = baseX[idx] + ox[idx]
                y[idx] = baseY[idx] + oy[idx]
                sum += far
            }
            armDepth[i] = sum / POINTS
        }
        // Few elements: an insertion sort, without allocating.
        for (a in 1 until ARMS) {
            val arm = order[a]
            var b = a - 1
            while (b >= 0 && armDepth[order[b]] < armDepth[arm]) { order[b + 1] = order[b]; b-- }
            order[b + 1] = arm
        }
    }

    /** A finger came down at [at]. Returns true if it poked the body. */
    fun poke(at: Offset): Boolean {
        if (hypot(at.x - centerX, at.y - centerY) > coreRadius * 1.15f) return false
        squishV += 9f
        flareV += 5f
        return true
    }

    /**
     * Moves everything on by [dt] seconds. [finger] is where the finger is (null when lifted),
     * [fingerVelocity] how fast it moves, in pixels per second. Returns how many arms the finger
     * reached in this step, for a haptic tick.
     */
    fun step(dt: Float, finger: Offset?, fingerVelocity: Offset): Int {
        val reach = 96f * unit
        val stiffness = 120f
        val damping = 9f
        var entered = 0
        for (i in 0 until ARMS) {
            var touch = 0f
            for (k in 0 until POINTS) {
                val idx = i * POINTS + k
                val give = 0.2f + 0.8f * k / (POINTS - 1f)
                var tx = 0f
                var ty = 0f
                if (finger != null) {
                    val px = x[idx] - finger.x
                    val py = y[idx] - finger.y
                    val d = max(1f, hypot(px, py))
                    if (d < reach) {
                        val f = 1f - d / reach
                        val push = f * f * give
                        // Away from the finger, and a little around it: arms swirl as well.
                        val side = if (px * fingerVelocity.y - py * fingerVelocity.x >= 0f) 1f else -1f
                        tx = (px / d * 0.6f - py / d * 0.35f * side) * push * reach
                        ty = (py / d * 0.6f + px / d * 0.35f * side) * push * reach
                        vx[idx] += fingerVelocity.x * 0.02f * f * give
                        vy[idx] += fingerVelocity.y * 0.02f * f * give
                    }
                    if (d < radius[idx] + 14f * unit) touch = 1f
                }
                vx[idx] += (stiffness * (tx - ox[idx]) - damping * vx[idx]) * dt
                vy[idx] += (stiffness * (ty - oy[idx]) - damping * vy[idx]) * dt
                ox[idx] += vx[idx] * dt
                oy[idx] += vy[idx] * dt
                x[idx] = baseX[idx] + ox[idx]
                y[idx] = baseY[idx] + oy[idx]
            }
            if (touch > 0f && armTouch[i] == 0f) entered++
            armTouch[i] = if (touch > 0f) 1f else max(0f, armTouch[i] - dt * 3f)
        }
        squishV += (-300f * squish - 11f * squishV) * dt
        squish += squishV * dt
        flareV += (-55f * flare - 7f * flareV) * dt
        flare += flareV * dt
        return entered
    }

    /** True when the finger's push and the poke have settled. */
    fun resting(): Boolean {
        if (abs(squish) > 0.005f || abs(flare) > 0.005f) return false
        for (i in 0 until n) if (abs(ox[i]) > 0.5f || abs(oy[i]) > 0.5f) return false
        return true
    }
}

/**
 * The creature on the welcome screen: lit like a 3D object, it turns, curls its arms, follows
 * the finger with its eyes and gets out of the way. The first thing people see, so it is
 * playful on purpose. With reduced motion it only moves when touched; with motion off it is
 * a still picture.
 */
@Composable
fun TentacleScene(modifier: Modifier = Modifier, centerFraction: Float = 0.34f, onTouched: () -> Unit = {}) {
    val level = LocalSettings.current.motion
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(IntSize.Zero) }
    val creature = remember(size) {
        if (size == IntSize.Zero) null else Tentacles(density).apply {
            centerX = size.width / 2f
            centerY = size.height * centerFraction
            pose(0f)
        }
    }
    val touch = remember { SceneTouch() }
    val bubbles = remember(size) { if (size == IntSize.Zero) null else Bubbles(size.width.toFloat(), size.height.toFloat(), density) }
    var frame by remember { mutableLongStateOf(0L) }
    var seconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(creature, level) {
        val body = creature ?: return@LaunchedEffect
        if (level == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        var lastTick = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                if (level == MotionLevel.FULL) seconds += dt
                body.pose(seconds)
                if (level == MotionLevel.FULL) bubbles?.step(dt, touch.at)
                val entered = body.step(dt, touch.at, touch.velocity)
                touch.velocity = touch.velocity * 0.85f
                if (entered > 0 && now - lastTick > 45_000_000L) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    lastTick = now
                }
                frame = now
            }
        }
    }

    Canvas(
        modifier.onSizeChanged { size = it }.pointerInput(level, creature) {
            if (level == MotionLevel.OFF) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                onTouched()
                touch.at = down.position
                touch.time = down.uptimeMillis
                val poked = creature?.poke(down.position) == true
                haptics.performHapticFeedback(if (poked) HapticFeedbackType.LongPress else HapticFeedbackType.ContextClick)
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
        val body = creature ?: return@Canvas
        val center = Offset(body.centerX, body.centerY)
        drawCircle(
            Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.26f), colors.tertiary.copy(alpha = 0.08f), Color.Transparent), center, 330f * density),
            330f * density, center,
        )
        bubbles?.let { drawBubbles(it, colors.primary, colors.tertiary, density) }
        var coreDrawn = false
        for (arm in body.order) {
            if (!coreDrawn && body.armDepth[arm] <= 0f) {
                drawCore(body, colors.primary, colors.tertiary, touch.at, seconds, density)
                coreDrawn = true
            }
            drawArm(body, arm, colors.primary, colors.tertiary, colors.background, density)
        }
        if (!coreDrawn) drawCore(body, colors.primary, colors.tertiary, touch.at, seconds, density)
    }
}

/** One arm as overlapping discs in three passes: shade, lit body, suckers and a highlight. */
private fun DrawScope.drawArm(body: Tentacles, arm: Int, primary: Color, tertiary: Color, background: Color, density: Float) {
    val start = arm * Tentacles.POINTS
    val end = start + Tentacles.POINTS
    val fogDistance = 200f * density
    fun tone(idx: Int): Color {
        val s = (idx - start) / (Tentacles.POINTS - 1f)
        val lit = lerp(lerp(primary, tertiary, s.pow(0.8f)), Color.White, body.armTouch[arm] * 0.25f)
        return lerp(lit, background, (body.depth[idx] / fogDistance).coerceIn(0f, 1f) * 0.5f)
    }
    for (idx in start until end) {
        drawCircle(lerp(tone(idx), Color.Black, 0.55f), body.radius[idx], Offset(body.x[idx], body.y[idx]))
    }
    for (idx in start until end) {
        val r = body.radius[idx]
        drawCircle(tone(idx), r * 0.8f, Offset(body.x[idx] - r * 0.14f, body.y[idx] - r * 0.16f))
    }
    for (idx in start + 5 until end - 12 step 5) {
        val r = body.radius[idx]
        val c = Offset(body.x[idx] + r * 0.18f, body.y[idx] + r * 0.5f)
        drawCircle(lerp(tone(idx), Color.Black, 0.3f), r * 0.27f, c)
        drawCircle(lerp(tone(idx), Color.White, 0.35f), r * 0.17f, c)
    }
    for (idx in start until end) {
        val r = body.radius[idx]
        drawCircle(Color.White.copy(alpha = 0.22f), r * 0.26f, Offset(body.x[idx] - r * 0.32f, body.y[idx] - r * 0.42f))
    }
}

/** The body: a lit sphere that squishes when poked, with eyes that follow the finger and blink. */
private fun DrawScope.drawCore(body: Tentacles, primary: Color, tertiary: Color, finger: Offset?, seconds: Float, density: Float) {
    val c = Offset(body.centerX, body.centerY)
    val r = body.coreRadius
    scale(1f + body.squish * 0.22f, 1f - body.squish * 0.22f, c) {
        drawCircle(lerp(primary, Color.Black, 0.6f), r * 1.03f, c)
        drawCircle(
            Brush.radialGradient(
                listOf(lerp(primary, Color.White, 0.45f), primary, lerp(primary, tertiary, 0.4f), lerp(primary, Color.Black, 0.5f)),
                Offset(c.x - r * 0.35f, c.y - r * 0.45f), r * 1.55f,
            ),
            r, c,
        )
        drawCircle(Color.White.copy(alpha = 0.35f), r * 0.16f, Offset(c.x - r * 0.42f, c.y - r * 0.5f))

        val look = finger ?: Offset(c.x + sin(seconds * 0.6f) * r, c.y + r * 0.6f + cos(seconds * 0.45f) * r * 0.4f)
        val blinkPhase = seconds % 4.6f
        val open = if (blinkPhase < 0.16f) abs(blinkPhase - 0.08f) / 0.08f else 1f
        for (side in listOf(-1f, 1f)) {
            val eye = Offset(c.x + side * r * 0.36f, c.y - r * 0.06f)
            val dx = look.x - eye.x
            val dy = look.y - eye.y
            val d = max(1f, hypot(dx, dy))
            val shift = min(1f, d / (60f * density)) * r * 0.09f
            scale(1f, max(0.08f, open), eye) {
                drawCircle(Color(0xFFF4F1FA), r * 0.22f, eye)
                val pupil = Offset(eye.x + dx / d * shift, eye.y + dy / d * shift)
                drawCircle(Color(0xFF16131F), r * 0.12f, pupil)
                drawCircle(Color.White, r * 0.04f, Offset(pupil.x - r * 0.04f, pupil.y - r * 0.04f))
            }
        }
    }
}

/** Small bubbles rising behind the creature, for depth; the finger scatters them. */
private class Bubbles(private val width: Float, private val height: Float, private val unit: Float) {
    val count = 26
    val x = FloatArray(count)
    val y = FloatArray(count)
    val r = FloatArray(count)
    val tone = FloatArray(count)
    private val speed = FloatArray(count)
    private val vx = FloatArray(count)
    private val wobble = FloatArray(count)
    private val random = Random(11)

    init { for (i in 0 until count) reset(i, random.nextFloat() * height) }

    private fun reset(i: Int, startY: Float) {
        x[i] = random.nextFloat() * width
        y[i] = startY
        r[i] = (2f + random.nextFloat().pow(2) * 9f) * unit
        tone[i] = random.nextFloat()
        speed[i] = (10f + r[i] / unit * 3f) * unit
        wobble[i] = random.nextFloat() * 6.28f
        vx[i] = 0f
    }

    fun step(dt: Float, finger: Offset?) {
        for (i in 0 until count) {
            wobble[i] += dt * 1.3f
            y[i] -= speed[i] * dt
            x[i] += (sin(wobble[i]) * 6f * unit + vx[i]) * dt
            vx[i] *= 1f - min(1f, dt * 2f)
            if (finger != null) {
                val dx = x[i] - finger.x
                val dy = y[i] - finger.y
                val d = max(1f, hypot(dx, dy))
                if (d < 70f * unit) { x[i] += dx / d * 140f * unit * dt; y[i] += dy / d * 140f * unit * dt; vx[i] += dx / d * 30f * unit }
            }
            if (y[i] < -20f * unit) reset(i, height + 20f * unit)
        }
    }
}

private fun DrawScope.drawBubbles(bubbles: Bubbles, primary: Color, tertiary: Color, density: Float) {
    for (i in 0 until bubbles.count) {
        val c = Offset(bubbles.x[i], bubbles.y[i])
        val r = bubbles.r[i]
        val color = lerp(primary, tertiary, bubbles.tone[i])
        drawCircle(color.copy(alpha = 0.10f), r, c)
        drawCircle(color.copy(alpha = 0.35f), r, c, style = Stroke(width = max(1f, density)))
        drawCircle(Color.White.copy(alpha = 0.35f), r * 0.22f, Offset(c.x - r * 0.35f, c.y - r * 0.35f))
    }
}

/** Where the finger is, shared between the touch handler and the frame loop. */
private class SceneTouch {
    var at: Offset? = null
    var velocity: Offset = Offset.Zero
    var time: Long = 0L
}
