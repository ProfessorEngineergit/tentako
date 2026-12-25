package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlinx.coroutines.flow.first
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A rigid lattice of small state icons behind a status, e.g. merge marks once a pull request is merged.
 * Where the finger is, the lattice comes loose: icons lift, turn and glow; everywhere else it stays locked.
 * Let go and they snap back. [celebrate] plays a wave out of [origin] that you can feel, once.
 */
@Composable
fun StateField(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    celebrate: Boolean = false,
    /** the wave throws up snow, so it is felt coming down as well */
    snow: Boolean = false,
    origin: Offset = Offset(0.08f, 0.5f),
) {
    val motion = LocalSettings.current.motion
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val painter = rememberVectorPainter(icon)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val field = remember(size) { if (size == IntSize.Zero) null else Lattice(size.width.toFloat(), size.height.toFloat(), density, origin, appeared = !celebrate || motion == MotionLevel.OFF) }
    var frame by remember { mutableLongStateOf(0L) }
    var finger by remember { mutableStateOf<Offset?>(null) }

    // with the wave, and also when nothing moves
    val feel = rememberFeel()
    LaunchedEffect(celebrate) { if (celebrate) feel.play(if (snow) Moments.merged + Moments.flurry else Moments.merged) }
    LaunchedEffect(field, celebrate) {
        val f = field ?: return@LaunchedEffect
        if (motion == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        var lastTick = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else min(0.033f, (now - last) / 1e9f)
                last = now
                f.step(dt, finger)
                if (f.loosened > 0 && now - lastTick > 38_000_000L) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    lastTick = now
                }
                frame = now
            }
            if (f.settled && finger == null) {
                // nothing moves: stop drawing frames until the next touch
                androidx.compose.runtime.snapshotFlow { finger }.first { it != null }
                last = 0L
            }
        }
    }

    Canvas(
        modifier.clipToBounds().onSizeChanged { size = it }.pointerInput(field) {
            if (motion == MotionLevel.OFF) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                finger = down.position
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    finger = change.position
                }
                finger = null
            }
        },
    ) {
        frame
        val f = field ?: return@Canvas
        val appeared = f.appear.average().toFloat()
        // a wash of the state colour from the right, like GitHub's tinted merge box
        drawRect(
            Brush.horizontalGradient(0.25f to Color.Transparent, 1f to color.copy(alpha = 0.16f * appeared)),
        )
        val iconSize = f.cell * 0.44f
        for (i in 0 until f.count) {
            val a = f.appear[i]
            if (a <= 0.01f) continue
            val x = f.homeX[i] + f.dx[i]
            val y = f.homeY[i] + f.dy[i]
            // kept away from the text on the left, fully there on the right; a touched one shows anywhere
            val u = ((f.homeX[i] / f.width - 0.42f) / 0.4f).coerceIn(0f, 1f)
            val fade = u * u * (3f - 2f * u)
            val glow = f.lift[i]
            val depth = f.depth[i]
            val alpha = ((0.12f + 0.22f * depth) * fade + 0.6f * glow) * min(1f, a)
            val s = iconSize * (0.8f + 0.3f * depth) * a * (1f + 0.45f * glow)
            translate(x - s / 2, y - s / 2) {
                rotate(f.rot[i] * 57.3f, Offset(s / 2, s / 2)) {
                    with(painter) { draw(Size(s, s), alpha = alpha.coerceIn(0f, 1f), colorFilter = ColorFilter.tint(color)) }
                }
            }
        }
    }
}

private class Lattice(val width: Float, val height: Float, unit: Float, origin: Offset, appeared: Boolean) {
    val cell = 32f * unit
    val count: Int
    val homeX: FloatArray
    val homeY: FloatArray
    val dx: FloatArray
    val dy: FloatArray
    val rot: FloatArray
    val lift: FloatArray
    val appear: FloatArray
    /** two planes: near marks a touch bigger and brighter */
    val depth: FloatArray
    private val vx: FloatArray
    private val vy: FloatArray
    private val vr: FloatArray
    private val delay: FloatArray
    private val ring: IntArray
    private val reach = 62f * unit
    private var time = 0f
    var waveRing = 0
        private set
    var waveDone = false
        private set
    var loosened = 0
        private set
    var settled = false
        private set
    private val wasLoose: BooleanArray

    init {
        val cols = (width / cell).toInt() + 2
        // whole rows only, centred: no half-cut marks along the edges
        val rows = max(1, kotlin.math.round(height / cell).toInt())
        val top = (height - (rows - 1) * cell) / 2f
        count = cols * rows
        homeX = FloatArray(count); homeY = FloatArray(count); dx = FloatArray(count); dy = FloatArray(count)
        rot = FloatArray(count); lift = FloatArray(count); appear = FloatArray(count) { if (appeared) 1f else 0f }
        vx = FloatArray(count); vy = FloatArray(count); vr = FloatArray(count); delay = FloatArray(count); ring = IntArray(count)
        wasLoose = BooleanArray(count)
        depth = FloatArray(count) { if ((it * 7919) % 3 == 0) 1f else 0f }
        val ox = origin.x * width
        val oy = origin.y * height
        for (i in 0 until count) {
            val c = i % cols
            val r = i / cols
            // brick pattern reads as woven rather than a spreadsheet
            homeX[i] = (c + if (r % 2 == 0) 0.25f else 0.75f) * cell - cell * 0.5f
            homeY[i] = top + r * cell
            val d = hypot(homeX[i] - ox, homeY[i] - oy)
            delay[i] = d / (900f * unit)
            ring[i] = (d / cell).toInt() + 1
        }
        if (appeared) waveDone = true
    }

    fun step(dt: Float, finger: Offset?) {
        time += dt
        loosened = 0
        var moving = false
        var reached = 0
        for (i in 0 until count) {
            // the wave in
            if (appear[i] < 1f || delay[i] > -1f) {
                delay[i] -= dt
                if (delay[i] <= 0f) {
                    val before = appear[i]
                    // overshoot a little, then settle: springy pop
                    val t = -delay[i]
                    appear[i] = if (t > 0.9f) 1f else 1f + exp(-7f * t) * sin(t * 14f - 1.57f) * 1f
                    if (before == 0f) reached = max(reached, ring[i])
                    if (appear[i] != 1f) moving = true
                }
            }
            var loose = 0f
            if (finger != null) {
                val px = homeX[i] - finger.x
                val py = homeY[i] - finger.y
                val d = max(1f, hypot(px, py))
                if (d < reach) {
                    val f = 1f - d / reach
                    loose = f * f * (3f - 2f * f)
                    // lifted away from the finger and turned a little, as if loosened from the weave
                    val tx = px / d * loose * cell * 0.55f
                    val ty = py / d * loose * cell * 0.55f
                    vx[i] += (220f * (tx - dx[i]) - 18f * vx[i]) * dt
                    vy[i] += (220f * (ty - dy[i]) - 18f * vy[i]) * dt
                    vr[i] += (160f * (loose * 0.9f * if (px > 0) 1f else -1f - rot[i]) - 12f * vr[i]) * dt
                }
            }
            if (loose == 0f) {
                // locked: stiff spring home
                vx[i] += (-420f * dx[i] - 26f * vx[i]) * dt
                vy[i] += (-420f * dy[i] - 26f * vy[i]) * dt
                vr[i] += (-300f * rot[i] - 22f * vr[i]) * dt
            }
            dx[i] += vx[i] * dt; dy[i] += vy[i] * dt; rot[i] += vr[i] * dt
            lift[i] += (loose - lift[i]) * min(1f, dt * 14f)
            if (loose > 0.4f && !wasLoose[i]) loosened++
            wasLoose[i] = loose > 0.4f
            if (kotlin.math.abs(dx[i]) + kotlin.math.abs(dy[i]) + kotlin.math.abs(rot[i]) * cell + lift[i] * cell > 0.05f) moving = true
        }
        if (reached > waveRing) waveRing = reached
        if (!waveDone && appear.all { it == 1f }) { waveDone = true; waveRing++ }
        settled = !moving && waveDone
    }
}
