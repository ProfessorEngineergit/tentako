package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.WinterEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/**
 * What's under a swiped row: a contribution-graph grid in a colour gradient. Next to the card the cells are
 * whole squares in four strengths that sway a little with the drag; towards the outer edge they grow, cell by
 * cell and not on one straight line, until they touch and become one surface. The further you pull, the further
 * the solid part reaches; armed, it takes nearly all of it and leaves a fringe at the card.
 *
 * [offset] is the card's offset in px (negative when swiped left), [progress] 0..1 up to the threshold, [armed] 0..1,
 * [palette] three colours for the gradient, outer edge first.
 */
@Composable
fun SwipeField(offset: () -> Float, progress: () -> Float, armed: Float, palette: List<Color>, modifier: Modifier = Modifier) {
    // snoozing stays warm
    val colors = if (winterHas(WinterEffect.SWIPES)) (if (winter().festive) PartySwipes else IceSwipes)[palette] ?: palette else palette
    val settings = LocalSettings.current
    val motion = settings.motion
    var time by remember { mutableFloatStateOf(0f) }
    val moving by rememberUpdatedState(progress() > 0f)
    LaunchedEffect(moving, motion) {
        if (!moving || motion == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) time += min(0.05f, (now - last) / 1e9f)
            last = now
        }
    }
    val crumble = settings.swipeCrumble
    val blend = settings.swipeBlend
    val reachSetting = settings.swipeReach
    val swaySetting = settings.swipeSway
    Canvas(modifier) {
        val o = offset()
        if (o == 0f || colors.isEmpty()) return@Canvas
        val pitch = round(6.dp.toPx())
        val cell = round(4.4.dp.toPx())
        val corner = 1.2.dp.toPx()
        val toRight = o > 0f
        val revealed = abs(o)
        val p = progress().coerceIn(0f, 1f)
        // how much of the revealed part is solid, measured from the outer edge
        val reach = (0.1f + 0.8f * reachSetting) * (0.35f + 0.65f * p) + 0.1f * armed
        val ramp = 0.15f + blend
        val sway = if (motion == MotionLevel.OFF) 0f else 2.5.dp.toPx() * swaySetting
        // keeps going under the card, so its rounded corners show the field and not a gap
        val under = 24.dp.toPx()
        val cols = floor(size.width / pitch).toInt() + 1
        val rows = floor(size.height / pitch).toInt()
        val top = round((size.height - rows * pitch) / 2f)
        // the grid hangs off the outer edge so the solid end lines up with it
        val anchor = if (toRight) 0f else size.width - cols * pitch
        for (c in 0 until cols) {
            val left = anchor + c * pitch
            val mid = left + pitch / 2f
            val fromEdge = if (toRight) mid else size.width - mid
            if (fromEdge - pitch > revealed + under) continue
            // 1 at the outer edge, 0 at the card (and under it)
            val v = 1f - (fromEdge / revealed.coerceAtLeast(1f)).coerceIn(0f, 1f)
            for (r in 0 until rows) {
                val id = hash(c, r)
                val noise = (id - 0.5f) * 0.3f
                val t = ((v - (1f - reach) + noise) / ramp + 1f).coerceIn(0f, 1f)
                val solid = t * t * (3f - 2f * t)
                // first they light up to full strength in place, then they grow shut
                val glow = (solid * 2f).coerceAtMost(1f)
                val grow = ((solid - 0.5f) * 2f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                val loose = 1f - glow
                // crumbling: gaps, cells knocked out of line, some smaller
                val broken = loose * crumble
                if (hash(c + 31, r + 17) < broken * 0.6f) continue
                val y = top + r * pitch
                val strength = 0.45f + 0.55f * (floor(hash(r, c) * 4f) / 3f)
                val alpha = (strength + (1f - strength) * glow) * (1f - broken * 0.35f)
                val s = (cell + (pitch + 1f - cell) * grow) * (1f - broken * 0.5f * hash(c + 5, r + 11))
                val knockX = (hash(c + 3, r + 41) - 0.5f) * pitch * 0.9f * broken
                val knockY = (hash(c + 13, r + 23) - 0.5f) * pitch * 0.9f * broken
                val phase = o * 0.05f + time * 4f + id * 12f
                val dx = sin(phase + r * 0.6f) * sway * loose + knockX
                val dy = sin(phase * 1.27f + c * 0.45f) * sway * loose + knockY
                // diagonal gradient over the field, a little sparkle in the loose cells
                val g = ((v * 0.75f + (y / size.height) * 0.25f) + (hash(c + 7, r + 3) - 0.5f) * 0.18f * loose).coerceIn(0f, 1f)
                val color = sample(colors, 1f - g)
                val x0 = round(mid - s / 2f + dx)
                val y0 = round(y + pitch / 2f - s / 2f + dy)
                val rad = corner * (1f - grow)
                drawRoundRect(color.copy(alpha = alpha), Offset(x0, y0), Size(s, s), CornerRadius(rad, rad))
            }
        }
    }
}

val SwipePalettes = mapOf(
    io.github.professorengineergit.tentako.data.SwipeAction.DONE to listOf(Color(0xFF2DA44E), Color(0xFF14A3A3), Color(0xFF3B82F6)),
    io.github.professorengineergit.tentako.data.SwipeAction.READ to listOf(Color(0xFF4F6EF7), Color(0xFF8B5CF6), Color(0xFFDB4FD0)),
    io.github.professorengineergit.tentako.data.SwipeAction.SNOOZE to listOf(Color(0xFFD97706), Color(0xFFEA580C), Color(0xFFDB2777)),
)

/** a row to drag in settings: it stays where you let go, so the look can be tuned with the sliders below */
@Composable
fun SwipePreview(palette: List<Color>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableFloatStateOf(0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var startPos by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(width) { if (width > 0f && drag.value == 0f) drag.snapTo(-width * 0.25f) }
    val progress = { if (width == 0f) 0f else abs(drag.value) / (width * 0.35f) }
    val armedNow = progress() >= 1f
    val armed by androidx.compose.animation.core.animateFloatAsState(if (armedNow) 1f else 0f, label = "armed")
    LaunchedEffect(armedNow) { if (armedNow) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    Box(
        modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerHigh)
            .onSizeChanged { width = it.width.toFloat() }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragStart = { startPos = drag.value }) { change, amount ->
                    change.consume()
                    scope.launch { drag.snapTo((drag.value + amount).coerceIn(-width * 0.9f, width * 0.9f)) }
                }
            },
    ) {
        SwipeField({ drag.value }, progress, armed, palette, Modifier.matchParentSize())
        val lift = progress().coerceAtMost(1f)
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = drag.value
                shape = RoundedCornerShape((18 * lift).dp)
                clip = true
                shadowElevation = 6.dp.toPx() * lift
            }.background(colors.surfaceContainerLow),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("example/reef #17", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(stringResource(R.string.set_swipe_preview), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private fun sample(palette: List<Color>, at: Float): Color {
    if (palette.size == 1) return palette[0]
    val x = at.coerceIn(0f, 1f) * (palette.size - 1)
    val i = floor(x).toInt().coerceAtMost(palette.size - 2)
    return lerp(palette[i], palette[i + 1], x - i)
}

private fun hash(a: Int, b: Int): Float {
    var h = a * 374761393 + b * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}

private val IceSwipes = mapOf(
    SwipePalettes.getValue(io.github.professorengineergit.tentako.data.SwipeAction.DONE) to listOf(Color(0xFF14A3A3), Color(0xFF5CC8E0), Color(0xFFBFEBFF)),
    SwipePalettes.getValue(io.github.professorengineergit.tentako.data.SwipeAction.READ) to listOf(Color(0xFF3D63C9), Color(0xFF6C8CF0), Color(0xFFB9C6FF)),
)

/** the first colour still tells what the swipe does */
private val PartySwipes = mapOf(
    SwipePalettes.getValue(io.github.professorengineergit.tentako.data.SwipeAction.DONE) to listOf(Color(0xFF1F8A4C), Color(0xFFA6A83A), Color(0xFFF6BE62)),
    SwipePalettes.getValue(io.github.professorengineergit.tentako.data.SwipeAction.READ) to listOf(Color(0xFF6D3AE0), Color(0xFFD8589F), Color(0xFFF6BE62)),
)
