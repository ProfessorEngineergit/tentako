package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The welcome screen's swarm, kept apart from Compose so it can be tested. Rounded strokes drift
 * over the screen; every few seconds the nearest ones fly together, like a school of fish, and
 * line up into a GitHub symbol, hold it, and let go. A finger stirs up the strokes around it and
 * pauses the cycle; when it lifts, they line up again.
 *
 * Distances are pixels; [unit] is pixels per dp.
 */
class Swarm(private val fieldWidth: Float, private val fieldHeight: Float, private val unit: Float, seed: Int = 5) {
    enum class Phase { DRIFT, GATHER, HOLD }

    val count: Int
    val x: FloatArray
    val y: FloatArray
    val angle: FloatArray
    val length: FloatArray
    /** 0.55 (far) to 1 (near): far strokes are thinner and dimmer. */
    val depth: FloatArray
    /** How much each stroke is part of the symbol right now, 0 to 1. */
    val formed: FloatArray
    private val vx: FloatArray
    private val vy: FloatArray
    private val va: FloatArray
    private val homeX: FloatArray
    private val homeY: FloatArray
    private val restLength: FloatArray
    private val wiggle: FloatArray
    private val target: IntArray
    private val wait: FloatArray
    private val arrived: BooleanArray
    private val touched: BooleanArray
    private val random: Random

    var centerX = fieldWidth / 2f
    var centerY = fieldHeight * 0.3f
    var size = min(fieldWidth * 0.62f, 270f * unit)

    var phase = Phase.DRIFT
        private set
    var shape = -1
        private set
    private var clock = 0f
    private var time = 0f
    private var targets = Targets(FloatArray(0), FloatArray(0), FloatArray(0), 0f)
    private var arrivedCount = 0

    /** What happened in the last [step], for haptics. */
    var arrivals = 0
        private set
    var completed = false
        private set
    var released = false
        private set
    var stirred = 0
        private set

    init {
        random = Random(seed)
        // Many small particles, so the symbols come out finely; capped for large screens.
        val spacing = max(8.5f * unit, sqrt(fieldWidth * fieldHeight / 6000f))
        val cols = max(1, (fieldWidth / spacing).toInt() + 1)
        val rows = max(1, (fieldHeight / spacing).toInt() + 1)
        count = cols * rows
        x = FloatArray(count); y = FloatArray(count); angle = FloatArray(count); length = FloatArray(count)
        depth = FloatArray(count); formed = FloatArray(count); vx = FloatArray(count); vy = FloatArray(count)
        va = FloatArray(count); homeX = FloatArray(count); homeY = FloatArray(count); restLength = FloatArray(count)
        wiggle = FloatArray(count); target = IntArray(count) { -1 }; wait = FloatArray(count)
        arrived = BooleanArray(count); touched = BooleanArray(count)
        for (i in 0 until count) {
            val c = i % cols
            val r = i / cols
            homeX[i] = (c + 0.5f + if (r % 2 == 0) 0f else 0.5f) * spacing - spacing * 0.25f + (random.nextFloat() - 0.5f) * spacing * 0.5f
            homeY[i] = (r + 0.5f) * spacing + (random.nextFloat() - 0.5f) * spacing * 0.5f
            x[i] = homeX[i]; y[i] = homeY[i]
            restLength[i] = (2.5f + random.nextFloat() * 3f) * unit
            length[i] = restLength[i]
            depth[i] = 0.55f + random.nextFloat() * 0.45f
            wiggle[i] = random.nextFloat() * 2f * PI.toFloat()
            angle[i] = flow(homeX[i], homeY[i], 0f)
        }
    }

    /** The drifting field's direction at a point, in radians. */
    fun flow(px: Float, py: Float, t: Float): Float =
        sin(px / unit * 0.010f + t * 0.3f) * 1.2f + cos(py / unit * 0.008f - t * 0.2f) * 1.0f

    /** Lines up into [index] at once and keeps it: for reduced motion, or a still picture. */
    fun hold(index: Int, settle: Boolean) {
        gather(index)
        phase = Phase.HOLD
        clock = Float.NEGATIVE_INFINITY
        if (settle) for (i in 0 until count) {
            val t = target[i]
            if (t < 0) continue
            x[i] = targets.x[t]; y[i] = targets.y[t]; angle[i] = targets.angle[t]; length[i] = targets.spacing * 0.45f
            formed[i] = 1f; wait[i] = 0f
        }
    }

    private fun gather(index: Int) {
        shape = index
        targets = Symbols.targets(index, centerX, centerY, size, 5.5f * unit, (count * 0.45f).toInt(), lanes = 3, laneGap = 3.6f * unit)
        target.fill(-1)
        arrived.fill(false)
        arrivedCount = 0
        // Nearest free particle for each spot, so paths stay short and rarely cross. Particles
        // are sorted into a grid first, so this stays quick with thousands of them.
        val cell = 24f * unit
        val gridW = (fieldWidth / cell).toInt() + 3
        val gridH = (fieldHeight / cell).toInt() + 3
        fun cellX(v: Float) = ((v / cell).toInt() + 1).coerceIn(0, gridW - 1)
        fun cellY(v: Float) = ((v / cell).toInt() + 1).coerceIn(0, gridH - 1)
        val head = IntArray(gridW * gridH) { -1 }
        val next = IntArray(count)
        for (i in 0 until count) {
            val c = cellY(y[i]) * gridW + cellX(x[i])
            next[i] = head[c]
            head[c] = i
        }
        val taken = BooleanArray(count)
        val order = targets.x.indices.shuffled(random)
        var far = 1f
        val maxRing = max(gridW, gridH)
        for (t in order) {
            val tx = targets.x[t]
            val ty = targets.y[t]
            val cx = cellX(tx)
            val cy = cellY(ty)
            var best = -1
            var bestD = Float.MAX_VALUE
            var foundAt = -1
            var ring = 0
            while (ring <= maxRing && (foundAt < 0 || ring <= foundAt + 1)) {
                for (gy in cy - ring..cy + ring) {
                    if (gy !in 0 until gridH) continue
                    val edge = gy == cy - ring || gy == cy + ring
                    var gx = cx - ring
                    while (gx <= cx + ring) {
                        if (gx in 0 until gridW) {
                            var i = head[gy * gridW + gx]
                            while (i >= 0) {
                                if (!taken[i]) {
                                    val d = (x[i] - tx) * (x[i] - tx) + (y[i] - ty) * (y[i] - ty)
                                    if (d < bestD) { bestD = d; best = i }
                                }
                                i = next[i]
                            }
                        }
                        gx += if (edge || ring == 0) 1 else 2 * ring
                    }
                }
                if (best >= 0 && foundAt < 0) foundAt = ring
                ring++
            }
            if (best < 0) break
            taken[best] = true
            target[best] = t
            far = max(far, sqrt(bestD))
        }
        // Closer ones set off first, so it starts as a ripple from the symbol outwards.
        for (i in 0 until count) {
            val t = target[i]
            if (t >= 0) wait[i] = hypot(x[i] - targets.x[t], y[i] - targets.y[t]) / far * 0.35f + random.nextFloat() * 0.12f
        }
        phase = Phase.GATHER
        clock = 0f
    }

    private fun release() {
        target.fill(-1)
        phase = Phase.DRIFT
        clock = 0f
        released = true
        // A little push outwards, as if the symbol breathed out.
        for (i in 0 until count) {
            if (formed[i] < 0.5f) continue
            val dx = x[i] - centerX
            val dy = y[i] - centerY
            val d = max(1f, hypot(dx, dy))
            vx[i] += dx / d * 90f * unit
            vy[i] += dy / d * 90f * unit
        }
    }

    /**
     * Moves everything on by [dt] seconds. [finger] is where the finger is (null when lifted),
     * [fingerVelocity] how fast it moves, in pixels per second. With [cycle] off the swarm keeps
     * the symbol it has and only the finger moves strokes.
     */
    fun step(dt: Float, finger: Offset?, fingerVelocity: Offset, cycle: Boolean = true) {
        arrivals = 0; completed = false; released = false; stirred = 0
        time += dt
        if (cycle && finger == null) {
            clock += dt
            when (phase) {
                Phase.DRIFT -> if (clock > 1.1f) gather((shape + 1) % Symbols.COUNT)
                Phase.GATHER -> if (clock > 2.2f) { phase = Phase.HOLD; clock = 0f }
                Phase.HOLD -> if (clock > 1.3f) release()
            }
        }
        val reach = 70f * unit
        val maxSpeed = 1100f * unit
        for (i in 0 until count) {
            val t = target[i]
            val going = t >= 0 && wait[i] <= 0f
            if (t >= 0 && wait[i] > 0f) wait[i] -= dt
            val tx: Float
            val ty: Float
            val k: Float
            val c: Float
            if (going) {
                tx = targets.x[t]; ty = targets.y[t]; k = 75f; c = 12f
            } else {
                tx = homeX[i] + sin(time * 0.5f + wiggle[i]) * 9f * unit
                ty = homeY[i] + cos(time * 0.4f + wiggle[i] * 1.3f) * 9f * unit
                k = 7f; c = 4f
            }
            var ax = k * (tx - x[i]) - c * vx[i]
            var ay = k * (ty - y[i]) - c * vy[i]
            // Alive: each stroke wanders a little on its own, less so once it is in place.
            val calm = 1f - formed[i] * 0.85f
            ax += sin(time * 1.7f + wiggle[i] * 3f) * 40f * unit * calm
            ay += cos(time * 1.3f + wiggle[i] * 5f) * 40f * unit * calm
            var push = 0f
            if (finger != null) {
                val px = x[i] - finger.x
                val py = y[i] - finger.y
                val d = max(1f, hypot(px, py))
                if (d < reach) {
                    val f = 1f - d / reach
                    push = f * f
                    val side = if (px * fingerVelocity.y - py * fingerVelocity.x >= 0f) 1f else -1f
                    ax += (px / d * 0.7f - py / d * 0.45f * side) * push * 6000f * unit
                    ay += (py / d * 0.7f + px / d * 0.45f * side) * push * 6000f * unit
                    ax += fingerVelocity.x * f * 1.2f
                    ay += fingerVelocity.y * f * 1.2f
                }
            }
            if (push > 0.1f && !touched[i]) stirred++
            touched[i] = push > 0.1f
            vx[i] += ax * dt
            vy[i] += ay * dt
            val speed = hypot(vx[i], vy[i])
            if (speed > maxSpeed) { vx[i] *= maxSpeed / speed; vy[i] *= maxSpeed / speed }
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt

            val dist = if (going) hypot(targets.x[t] - x[i], targets.y[t] - y[i]) else Float.MAX_VALUE
            // Facing: along the symbol once close, along the way while flying fast, like fish;
            // otherwise along the drifting field.
            val wanted = when {
                going && dist < 26f * unit -> targets.angle[t]
                speed > 70f * unit -> atan2(vy[i], vx[i])
                else -> flow(homeX[i], homeY[i], time)
            }
            var diff = (wanted - angle[i]) % PI.toFloat()
            if (diff > PI / 2) diff -= PI.toFloat()
            if (diff < -PI / 2) diff += PI.toFloat()
            va[i] += (110f * diff - 15f * va[i]) * dt
            angle[i] += va[i] * dt

            val inPlace = going && dist < 3f * unit
            val goal = if (inPlace) 1f else 0f
            formed[i] += (goal - formed[i]) * min(1f, dt * if (inPlace) 6f else 2.5f)
            val wantLength = if (going && dist < 40f * unit) targets.spacing * 0.45f else restLength[i]
            length[i] += (wantLength - length[i]) * min(1f, dt * 8f)
            if (going && !arrived[i] && dist < 2.5f * unit) {
                arrived[i] = true
                arrivedCount++
                arrivals++
            }
        }
        if (phase == Phase.GATHER && arrivedCount >= targets.x.size * 0.85f && finger == null) {
            phase = Phase.HOLD
            clock = 0f
            completed = true
        }
    }

    /** Whether stroke [i] belongs to the symbol being formed. */
    fun assigned(i: Int) = target[i] >= 0
}

/** Spots along a symbol: positions and the direction of the line there. */
class Targets(val x: FloatArray, val y: FloatArray, val angle: FloatArray, val spacing: Float)

/**
 * GitHub's everyday symbols as lines, in a square from -1 to 1 with y pointing down, roughly
 * like the Octicons: an open issue, a pull request, a commit, a check, a star.
 */
object Symbols {
    const val COUNT = 5

    private fun circle(cx: Float, cy: Float, r: Float, steps: Int = 28): List<Offset> =
        (0..steps).map { val a = it * 2f * PI.toFloat() / steps; Offset(cx + cos(a) * r, cy + sin(a) * r) }

    private fun arc(cx: Float, cy: Float, r: Float, from: Float, to: Float, steps: Int = 10): List<Offset> =
        (0..steps).map { val a = from + (to - from) * it / steps; Offset(cx + cos(a) * r, cy + sin(a) * r) }

    fun lines(index: Int): List<List<Offset>> = when (index) {
        0 -> listOf(circle(0f, 0f, 0.92f, 40), circle(0f, 0f, 0.24f, 12))
        1 -> listOf(
            circle(-0.55f, -0.7f, 0.25f, 16),
            listOf(Offset(-0.55f, -0.4f), Offset(-0.55f, 0.4f)),
            circle(-0.55f, 0.7f, 0.25f, 16),
            circle(0.55f, 0.7f, 0.25f, 16),
            listOf(Offset(0.55f, 0.4f), Offset(0.55f, -0.35f)) + arc(0.2f, -0.35f, 0.35f, 0f, -PI.toFloat() / 2).drop(1),
            listOf(Offset(0.36f, -0.9f), Offset(0.16f, -0.7f), Offset(0.36f, -0.5f)),
        )
        2 -> listOf(circle(0f, 0f, 0.36f, 22), listOf(Offset(-1f, 0f), Offset(-0.42f, 0f)), listOf(Offset(0.42f, 0f), Offset(1f, 0f)))
        3 -> listOf(listOf(Offset(-0.8f, 0.02f), Offset(-0.28f, 0.54f), Offset(0.82f, -0.56f)))
        else -> listOf((0..10).map { k ->
            val a = -PI.toFloat() / 2 + k * PI.toFloat() / 5
            val r = if (k % 2 == 0) 0.95f else 0.4f
            Offset(cos(a) * r, sin(a) * r)
        })
    }

    /**
     * Spots every [spacing] pixels along symbol [index], drawn [size] pixels wide around
     * ([cx], [cy]), in [lanes] lanes [laneGap] apart; at most [max] of them, spaced wider if needed.
     */
    fun targets(index: Int, cx: Float, cy: Float, size: Float, spacing: Float, max: Int, lanes: Int = 1, laneGap: Float = 0f): Targets {
        val lines = lines(index).map { line -> line.map { Offset(cx + it.x * size / 2f, cy + it.y * size / 2f) } }
        val total = lines.sumOf { line -> line.zipWithNext { a, b -> (b - a).getDistance().toDouble() }.sum() }.toFloat()
        val step = max(spacing, total * lanes / max)
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); val angles = ArrayList<Float>()
        for (line in lines) {
            val length = line.zipWithNext { a, b -> (b - a).getDistance() }.sum()
            val n = max(1, (length / step).toInt())
            val closed = (line.first() - line.last()).getDistance() < 1f
            val gap = length / n
            var walked = 0f
            var at = if (closed) 0f else (length - gap * (n - 1)) / 2f
            var seg = 0
            repeat(if (closed) n else n) {
                while (seg < line.size - 2 && walked + (line[seg + 1] - line[seg]).getDistance() < at) {
                    walked += (line[seg + 1] - line[seg]).getDistance(); seg++
                }
                val a = line[seg]
                val b = line[seg + 1]
                val segLength = max(0.001f, (b - a).getDistance())
                val f = ((at - walked) / segLength).coerceIn(0f, 1f)
                val nx = -(b.y - a.y) / segLength
                val ny = (b.x - a.x) / segLength
                // Several lanes side by side, so a line has some body.
                for (lane in 0 until lanes) {
                    val off = (lane - (lanes - 1) / 2f) * laneGap
                    xs += a.x + (b.x - a.x) * f + nx * off
                    ys += a.y + (b.y - a.y) * f + ny * off
                    angles += atan2(b.y - a.y, b.x - a.x)
                }
                at += gap
            }
        }
        return Targets(xs.toFloatArray(), ys.toFloatArray(), angles.toFloatArray(), step)
    }
}

/**
 * The swarm on the welcome screen. With reduced motion it keeps one symbol and only the finger
 * moves it; with motion off it is a still picture of that symbol.
 */
@Composable
fun SwarmScene(modifier: Modifier = Modifier, centerFraction: Float = 0.3f, onTouched: () -> Unit = {}) {
    val level = LocalSettings.current.motion
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(IntSize.Zero) }
    val swarm = remember(size, level) {
        if (size == IntSize.Zero) null else Swarm(size.width.toFloat(), size.height.toFloat(), density).apply {
            centerY = size.height * centerFraction
            if (level != MotionLevel.FULL) hold(1, settle = true)
        }
    }
    val touch = remember { SwarmTouch() }
    val paint = remember(swarm) { SwarmPaint(swarm?.count ?: 0) }
    var frame by remember { mutableLongStateOf(0L) }

    LaunchedEffect(swarm) {
        val field = swarm ?: return@LaunchedEffect
        if (level == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        var lastTick = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                field.step(dt, touch.at, touch.velocity, cycle = level == MotionLevel.FULL)
                touch.velocity = touch.velocity * 0.85f
                when {
                    field.completed -> haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    field.released -> haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    (field.arrivals > 0 || field.stirred > 0) && now - lastTick > 32_000_000L -> {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        lastTick = now
                    }
                }
                frame = now
            }
        }
    }

    Canvas(
        modifier.onSizeChanged { size = it }.pointerInput(level, swarm) {
            if (level == MotionLevel.OFF) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                onTouched()
                touch.at = down.position
                touch.time = down.uptimeMillis
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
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
        val field = swarm ?: return@Canvas
        val idle = lerp(colors.onSurfaceVariant, colors.background, 0.55f)
        // Thousands of particles: grouped by look, each group drawn in one call.
        for (b in 0 until BUCKETS) paint.counts[b] = 0
        for (i in 0 until field.count) {
            val depthBin = ((field.depth[i] - 0.55f) / 0.45f * 2.99f).toInt().coerceIn(0, 2)
            val formBin = if (field.assigned(i)) (field.formed[i] * 3.99f).toInt().coerceIn(0, 3) else 0
            val b = depthBin * 4 + formBin
            val half = field.length[i] / 2f
            val dx = cos(field.angle[i]) * half
            val dy = sin(field.angle[i]) * half
            val line = paint.lines[b]
            var n = paint.counts[b]
            if (line.size < (n + 1) * 4) continue
            line[n * 4] = field.x[i] - dx; line[n * 4 + 1] = field.y[i] - dy
            line[n * 4 + 2] = field.x[i] + dx; line[n * 4 + 3] = field.y[i] + dy
            paint.counts[b] = ++n
        }
        drawIntoCanvas { canvas ->
            for (b in 0 until BUCKETS) {
                val n = paint.counts[b]
                if (n == 0) continue
                val z = 0.55f + (b / 4 + 0.5f) / 3f * 0.45f
                val f = (b % 4) / 3f
                val p = paint.paints[b]
                p.color = lerp(idle, colors.primary, f).copy(alpha = (0.4f + 0.45f * z + 0.15f * f).coerceAtMost(1f)).toArgb()
                p.strokeWidth = (1.5f + 1.3f * z + 0.7f * f) * density
                canvas.nativeCanvas.drawLines(paint.lines[b], 0, n * 4, p)
            }
        }
    }
}

private const val BUCKETS = 12

/** Reused between frames: one paint and one line buffer per look. */
private class SwarmPaint(count: Int) {
    val paints = Array(BUCKETS) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
    }
    val lines = Array(BUCKETS) { FloatArray(count * 4) }
    val counts = IntArray(BUCKETS)
}

/** Where the finger is, shared between the touch handler and the frame loop. */
private class SwarmTouch {
    var at: Offset? = null
    var velocity: Offset = Offset.Zero
    var time: Long = 0L
}
