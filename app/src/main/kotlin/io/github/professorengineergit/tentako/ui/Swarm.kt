package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.WinterEffect
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Welcome-screen swarm, outside Compose so it's testable. Distances in px, [unit] = px per dp */
class Swarm(private val fieldWidth: Float, private val fieldHeight: Float, private val unit: Float, seed: Int = 5) {
    enum class Phase { DRIFT, GATHER, HOLD }

    val count: Int
    val x: FloatArray
    val y: FloatArray
    val angle: FloatArray
    val length: FloatArray
    /** 0.55 far .. 1 near; far strokes thinner and dimmer */
    val depth: FloatArray
    /** 0..1 */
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

    /** first symbol to form, e.g. [Symbols.LOGO]; -1 starts the cycle */
    var startWith = -1

    var phase = Phase.DRIFT
        private set
    var shape = -1
        private set
    /** snowfall instead of a current: most rest unseen until a symbol needs them */
    var snow = false
    /** 0..1, how much of a flake is there */
    val seen: FloatArray
    /** 0..1, the same for a flake all along */
    val luck: FloatArray
    private var clock = 0f
    private var time = 0f
    private var targets = Targets(FloatArray(0), FloatArray(0), FloatArray(0), 0f)
    private var arrivedCount = 0

    // for haptics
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
        // lots of small particles so symbols come out fine; capped on big screens
        val spacing = max(8.5f * unit, sqrt(fieldWidth * fieldHeight / 6000f))
        val cols = max(1, (fieldWidth / spacing).toInt() + 1)
        val rows = max(1, (fieldHeight / spacing).toInt() + 1)
        count = cols * rows
        x = FloatArray(count); y = FloatArray(count); angle = FloatArray(count); length = FloatArray(count)
        depth = FloatArray(count); formed = FloatArray(count); vx = FloatArray(count); vy = FloatArray(count)
        va = FloatArray(count); homeX = FloatArray(count); homeY = FloatArray(count); restLength = FloatArray(count)
        wiggle = FloatArray(count); target = IntArray(count) { -1 }; wait = FloatArray(count)
        arrived = BooleanArray(count); touched = BooleanArray(count)
        seen = FloatArray(count)
        luck = Random(seed + 1).let { r -> FloatArray(count) { r.nextFloat() } }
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

    fun flow(px: Float, py: Float, t: Float): Float =
        sin(px / unit * 0.010f + t * 0.3f) * 1.2f + cos(py / unit * 0.008f - t * 0.2f) * 1.0f

    /** reduced motion / still picture */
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
        targets = if (snow) Symbols.targets(index, centerX, centerY, size, 3.1f * unit, (count * 0.6f).toInt(), lanes = 6, laneGap = 2.1f * unit)
        else Symbols.targets(index, centerX, centerY, size, 5.5f * unit, (count * 0.45f).toInt(), lanes = 3, laneGap = 3.6f * unit)
        target.fill(-1)
        arrived.fill(false)
        arrivedCount = 0
        // nearest free particle per spot keeps paths short. grid first, otherwise too slow with thousands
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
        // closer ones go first -> ripple outwards
        for (i in 0 until count) {
            val t = target[i]
            if (t >= 0) wait[i] = hypot(x[i] - targets.x[t], y[i] - targets.y[t]) / far * 0.35f + random.nextFloat() * 0.12f
        }
        phase = Phase.GATHER
        clock = 0f
    }

    /** lets a formed symbol go, the strokes only drift from here */
    fun scatter() {
        if (phase != Phase.DRIFT) release()
    }

    private fun release() {
        target.fill(-1)
        phase = Phase.DRIFT
        clock = 0f
        released = true
        for (i in 0 until count) {
            if (formed[i] < 0.5f) continue
            val dx = x[i] - centerX
            val dy = y[i] - centerY
            val d = max(1f, hypot(dx, dy))
            vx[i] += dx / d * 90f * unit
            vy[i] += dy / d * 90f * unit
        }
    }

    /** [fingerVelocity] in px/s. cycle=false keeps the current symbol, only the finger moves strokes */
    fun step(dt: Float, finger: Offset?, fingerVelocity: Offset, cycle: Boolean = true) {
        arrivals = 0; completed = false; released = false; stirred = 0
        time += dt
        if (cycle && finger == null) {
            clock += dt
            when (phase) {
                Phase.DRIFT -> if (clock > (if (shape < 0) 0.5f else 1.1f)) gather(if (shape < 0 && startWith >= 0) startWith else (shape + 1) % Symbols.COUNT)
                Phase.GATHER -> if (clock > 2.2f) { phase = Phase.HOLD; clock = 0f }
                // the logo stays a little longer, it's the hello
                Phase.HOLD -> if (clock > if (shape == Symbols.LOGO) 2.6f else 1.3f) release()
            }
        }
        val reach = 70f * unit
        val maxSpeed = 1100f * unit
        for (i in 0 until count) {
            if (snow) fall(i, dt)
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
            // along the symbol when close, along the path when fast, else follow the field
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
            // fish-like: stretch while flying, settle short in the symbol
            val wantLength = if (going && dist < 40f * unit) targets.spacing * 0.45f else restLength[i] + min(speed * 0.02f, 12f * unit)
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

    fun free(i: Int) = luck[i] < 0.36f

    /** a flake in the air, for a picture that stands still */
    fun showAll() { for (i in 0 until count) seen[i] = if (assigned(i) || free(i)) 1f else 0f }

    private fun fall(i: Int, dt: Float) {
        val goal = if (assigned(i) || free(i)) 1f else 0f
        seen[i] += (goal - seen[i]) * min(1f, dt * 2.5f)
        homeY[i] += (14f + 62f * (depth[i] - 0.55f)) * unit * dt
        val margin = 12f * unit
        if (homeY[i] > fieldHeight + margin) {
            homeY[i] -= fieldHeight + 2 * margin
            if (!assigned(i)) { x[i] = homeX[i]; y[i] = homeY[i] }
        }
    }

    fun assigned(i: Int) = target[i] >= 0
}

class Targets(val x: FloatArray, val y: FloatArray, val angle: FloatArray, val spacing: Float)

// square -1..1, y down, roughly Octicons
object Symbols {
    /** cycled ones */
    const val COUNT = 5
    /** the Tentako octopus, sampled from the launcher icon; formed first, not part of the cycle */
    const val LOGO = 5
    private val octopus = listOf(Offset(0.000f, -0.950f), Offset(-0.199f, -0.926f), Offset(-0.373f, -0.856f), Offset(-0.518f, -0.746f), Offset(-0.628f, -0.601f), Offset(-0.698f, -0.427f), Offset(-0.722f, -0.228f), Offset(-0.716f, -0.120f), Offset(-0.698f, -0.024f), Offset(-0.670f, 0.062f), Offset(-0.632f, 0.138f), Offset(-0.586f, 0.206f), Offset(-0.532f, 0.266f), Offset(-0.557f, 0.355f), Offset(-0.594f, 0.431f), Offset(-0.641f, 0.494f), Offset(-0.698f, 0.545f), Offset(-0.763f, 0.583f), Offset(-0.836f, 0.608f), Offset(-0.752f, 0.668f), Offset(-0.656f, 0.695f), Offset(-0.556f, 0.689f), Offset(-0.459f, 0.647f), Offset(-0.372f, 0.570f), Offset(-0.304f, 0.456f), Offset(-0.307f, 0.564f), Offset(-0.318f, 0.660f), Offset(-0.337f, 0.746f), Offset(-0.366f, 0.822f), Offset(-0.405f, 0.890f), Offset(-0.456f, 0.950f), Offset(-0.349f, 0.938f), Offset(-0.255f, 0.901f), Offset(-0.176f, 0.841f), Offset(-0.113f, 0.759f), Offset(-0.066f, 0.655f), Offset(-0.038f, 0.532f), Offset(0.038f, 0.532f), Offset(0.066f, 0.655f), Offset(0.113f, 0.759f), Offset(0.176f, 0.841f), Offset(0.255f, 0.901f), Offset(0.349f, 0.938f), Offset(0.456f, 0.950f), Offset(0.405f, 0.890f), Offset(0.366f, 0.822f), Offset(0.337f, 0.746f), Offset(0.318f, 0.660f), Offset(0.307f, 0.564f), Offset(0.304f, 0.456f), Offset(0.372f, 0.570f), Offset(0.459f, 0.647f), Offset(0.556f, 0.689f), Offset(0.656f, 0.695f), Offset(0.752f, 0.668f), Offset(0.836f, 0.608f), Offset(0.763f, 0.583f), Offset(0.698f, 0.545f), Offset(0.641f, 0.494f), Offset(0.594f, 0.431f), Offset(0.557f, 0.355f), Offset(0.532f, 0.266f), Offset(0.586f, 0.206f), Offset(0.632f, 0.138f), Offset(0.670f, 0.062f), Offset(0.698f, -0.024f), Offset(0.716f, -0.120f), Offset(0.722f, -0.228f), Offset(0.698f, -0.427f), Offset(0.628f, -0.601f), Offset(0.518f, -0.746f), Offset(0.373f, -0.856f), Offset(0.199f, -0.926f), Offset(0.000f, -0.950f), Offset(0.000f, -0.950f))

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
        LOGO -> listOf(octopus, circle(-0.24f, -0.3f, 0.11f, 12), circle(0.24f, -0.3f, 0.11f, 12))
        else -> listOf((0..10).map { k ->
            val a = -PI.toFloat() / 2 + k * PI.toFloat() / 5
            val r = if (k % 2 == 0) 0.95f else 0.4f
            Offset(cos(a) * r, sin(a) * r)
        })
    }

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

// reduced motion: one symbol, finger only. motion off: still picture
@Composable
fun SwarmScene(
    modifier: Modifier = Modifier,
    centerFraction: Float = 0.3f,
    centerXFraction: Float = 0.5f,
    /** form just this symbol, flying in from the field, instead of cycling */
    only: Int? = null,
    sizeFraction: Float = 0.62f,
    tint: androidx.compose.ui.graphics.Color? = null,
    /** the first symbol; the cycle through the others follows */
    start: Int = Symbols.LOGO,
    /** false: the strokes only drift, where text covers the scene */
    symbols: Boolean = true,
    /** snow falls to the very bottom instead of melting into what comes below */
    toFloor: Boolean = false,
    onTouched: () -> Unit = {},
) {
    val forming by rememberUpdatedState(symbols)
    val level = LocalSettings.current.motion
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val feel = rememberFeel()
    val felt = feltFireworks()
    val colors = MaterialTheme.colorScheme
    var size by remember { mutableStateOf(IntSize.Zero) }
    val snow = winterHas(WinterEffect.INBOX)
    val festive = snow && winter().festive
    val sky = remember(festive, level) { if (festive && level != MotionLevel.OFF) Sky() else null }
    val swarm = remember(size, level, centerFraction, centerXFraction, snow) {
        if (size == IntSize.Zero) null else Swarm(size.width.toFloat(), size.height.toFloat(), density).apply {
            centerX = size.width * centerXFraction
            centerY = size.height * centerFraction
            this.snow = snow
            this.size = min(min(size.width * sizeFraction, 270f * density), size.height * 0.7f)
            when {
                only != null -> hold(only, settle = level == MotionLevel.OFF)
                level != MotionLevel.FULL -> if (symbols) hold(start, settle = true)
                else -> startWith = start
            }
            if (level == MotionLevel.OFF) showAll()
        }
    }
    val touch = remember { SwarmTouch() }
    // each symbol in its GitHub colour, eased over as the next one forms
    val states = LocalStateColors.current
    val palette = remember(colors, states) {
        listOf(states.open, states.of(io.github.professorengineergit.tentako.core.ItemState.MERGED), colors.primary, states.open, androidx.compose.ui.graphics.Color(0xFFE3B341), colors.primary)
    }
    var shown by remember { mutableStateOf(colors.primary) }
    val paint = remember(swarm) { SwarmPaint(swarm?.count ?: 0) }
    var frame by remember { mutableLongStateOf(0L) }
    val dark = onDark()

    // bumped by a touch after the frames have stopped
    var wake by remember { mutableIntStateOf(0) }
    LaunchedEffect(swarm, wake, sky) {
        val field = swarm ?: return@LaunchedEffect
        if (level == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        var lastTick = 0L
        // one symbol that stands still needs no more frames
        val cycling = level == MotionLevel.FULL && only == null
        var calm = 0f
        while (cycling || sky != null || (snow && level == MotionLevel.FULL) || touch.at != null || calm < CALM_SECONDS) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                calm = if (touch.at != null) 0f else calm + dt
                if (cycling && !forming) field.scatter()
                sky?.step(dt, if (level == MotionLevel.FULL) 3f else 6f)
                field.step(dt, touch.at, touch.velocity, cycle = cycling && forming)
                val want = tint ?: palette.getOrElse(field.shape) { colors.primary }
                shown = lerp(shown, want, min(1f, dt * 3f))
                touch.velocity = touch.velocity * 0.85f
                if (now > touch.busy) when {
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
        modifier.onSizeChanged { size = it }.pointerInput(level, swarm, sky, feel, felt) {
            if (level == MotionLevel.OFF) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                onTouched()
                touch.at = down.position
                var lit = down.position
                fun light() {
                    sky?.light(lit.x / size.width, lit.y / size.height)
                    if (sky != null && felt) {
                        feel.play(Moments.firework, HapticFeedbackType.ContextClick)
                        touch.busy = System.nanoTime() + 500_000_000L
                    }
                }
                light()
                if (level != MotionLevel.FULL || only != null) wake++
                touch.time = down.uptimeMillis
                if (sky == null || !felt) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dtMs = max(1L, change.uptimeMillis - touch.time)
                    touch.velocity = change.positionChange() * (1000f / dtMs)
                    touch.time = change.uptimeMillis
                    touch.at = change.position
                    if ((change.position - lit).getDistance() > 64.dp.toPx()) { lit = change.position; light() }
                }
                touch.at = null
            }
        },
    ) {
        frame
        val field = swarm ?: return@Canvas
        sky?.draw(this, dark)
        if (snow) return@Canvas flakes(field, paint.snow, dark, toFloor, festive)
        val idle = lerp(colors.onSurfaceVariant, colors.background, 0.55f)
        // one draw call per look bucket, thousands of particles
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
                p.color = lerp(idle, if (level == MotionLevel.FULL) shown else tint ?: palette.getOrElse(field.shape) { colors.primary }, f).copy(alpha = (0.4f + 0.45f * z + 0.15f * f).coerceAtMost(1f)).toArgb()
                p.strokeWidth = (1.5f + 1.3f * z + 0.7f * f) * density
                canvas.nativeCanvas.drawLines(paint.lines[b], 0, n * 4, p)
            }
        }
    }
}

private const val BUCKETS = 12

/** time to form and to come to rest */
private const val CALM_SECONDS = 5f

private class SwarmPaint(count: Int) {
    val paints = Array(BUCKETS) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
    }
    val lines = Array(BUCKETS) { FloatArray(count * 4) }
    val counts = IntArray(BUCKETS)
    val snow by lazy { SnowPaint(count) }
}

private const val DEPTHS = 3
private const val LEVELS = 4

private class SnowPaint(count: Int) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeCap = android.graphics.Paint.Cap.ROUND }
    val points = Array(DEPTHS * LEVELS) { FloatArray(count * 2) }
    val counts = IntArray(DEPTHS * LEVELS)
    /** a flake that has landed falls apart into [CRUMBS] grains: shaded, plain, lit */
    val crumbs = Array(3) { FloatArray(count * CRUMBS * 2) }
    val fallen = IntArray(3)
}

private const val CRUMBS = 7

/** where the grains of a landed flake lie, in dp. A few roll away from the edge */
private val scatter = Random(11).let { r ->
    List(509) {
        val a = r.nextFloat() * 2f * PI.toFloat()
        val far = if (it % 23 == 0) 4f + 3f * r.nextFloat() else 3f * sqrt(r.nextFloat())
        Offset(cos(a) * far, sin(a) * far)
    }
}

/** round flakes with crystals among them. What has gathered lies as packed snow, lit from above */
private fun DrawScope.flakes(field: Swarm, snow: SnowPaint, dark: Boolean, toFloor: Boolean, gold: Boolean) {
    // the greys of the snow on the tab bar
    val grains = if (gold) (if (dark) listOf(Color(0xFFB8812E), Color(0xFFF2C46D), Color(0xFFFFF1CC)) else listOf(Color(0xFF9A5B0B), Color(0xFFD18716), Color(0xFFF2B84B))) else if (dark) listOf(Color(0xFF8E99A6), Color(0xFFCFD6DE), Color(0xFFF4F6F9)) else listOf(Color(0xFF93A9C2), Color(0xFFBCCDDF), Color(0xFFE6EEF6))
    val air = if (gold) (if (dark) Color(0xFFFFDD94) else Color(0xFFD9930F)) else if (dark) Color(0xFFDCE9FB) else Color(0xFF8DB8E8)
    val unit = 1.dp.toPx()
    snow.counts.fill(0)
    snow.fallen.fill(0)
    val tint = ColorFilter.tint(air)
    for (i in 0 until field.count) {
        val seen = field.seen[i]
        if (seen < 0.05f) continue
        val formed = if (field.assigned(i)) field.formed[i] else 0f
        // melts into the page above and below
        val edge = min(if (toFloor) 1f else (size.height - field.y[i]) / (64f * unit), field.y[i] / (36f * unit)).coerceIn(0f, 1f)
        val z = (field.depth[i] - 0.55f) / 0.45f
        if (formed < 0.4f && field.luck[i] < 0.009f) {
            sprite(if (gold) SnowArt.glint else SnowArt.crystals[i % 3], Offset(field.x[i], field.y[i]), (12f + 10f * z) * unit, tint, seen * edge * (0.6f + 0.4f * z) * (1f - formed), field.angle[i])
            continue
        }
        val depth = (z * 2.99f).toInt().coerceIn(0, DEPTHS - 1)
        if (formed > 0.5f) {
            for (k in 0 until CRUMBS) {
                val off = scatter[(i * CRUMBS + k) % scatter.size]
                val light = off.y + 2.2f * sin(i * 5.1f + k * 2.3f)
                val lot = if (light > 1.7f) 0 else if (light > -0.6f) 1 else 2
                val n = snow.fallen[lot]++
                snow.crumbs[lot][n * 2] = field.x[i] + off.x * unit
                snow.crumbs[lot][n * 2 + 1] = field.y[i] + off.y * unit
            }
            continue
        }
        val level = (seen * edge * (LEVELS - 1.01f)).toInt()
        val b = depth * LEVELS + level
        val n = snow.counts[b]++
        snow.points[b][n * 2] = field.x[i]
        snow.points[b][n * 2 + 1] = field.y[i]
    }
    drawIntoCanvas { canvas ->
        fun layer(b: Int, color: Color, across: Float) {
            snow.paint.color = color.toArgb()
            snow.paint.strokeWidth = across * unit
            canvas.nativeCanvas.drawPoints(snow.points[b], 0, snow.counts[b] * 2, snow.paint)
        }
        for (d in 0 until DEPTHS) for (l in 0 until LEVELS - 1) layer(d * LEVELS + l, air.copy(alpha = (l + 1f) / (LEVELS - 1) * (0.34f + 0.26f * d)), 1.1f + 0.75f * d)
        for (lot in 0 until 3) {
            snow.paint.color = grains[lot].toArgb()
            snow.paint.strokeWidth = (1.35f - 0.15f * lot) * unit
            canvas.nativeCanvas.drawPoints(snow.crumbs[lot], 0, snow.fallen[lot] * 2, snow.paint)
        }
    }
}

// shared by touch handler and frame loop
private class SwarmTouch {
    /** a firework is still crackling, nothing else is felt until then */
    var busy = 0L
    var at: Offset? = null
    var velocity: Offset = Offset.Zero
    var time: Long = 0L
}
