package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.Today
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.data.isFirstWeek
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pull to refresh that moves the whole screen. The content slides down with the finger, its top edge
 * crumbles into the contribution grid behind it: solid at the top, loose and swaying towards the content,
 * pushed aside around the finger. In the middle the cells part for the octopus, which gathers as you pull,
 * clicks into place at the threshold and streams while loading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val haptics = LocalHapticFeedback.current
    val feel = rememberFeel()
    // only show it for a real pull, not tab opens or quiet reloads
    var pulled by remember { mutableStateOf(false) }
    var seenLoading by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing, pulled) {
        if (!pulled) return@LaunchedEffect
        if (isRefreshing) {
            seenLoading = true
            // the rest goes on loading and shows when it is here
            kotlinx.coroutines.delay(LONGEST_SHOWN)
            pulled = false
            seenLoading = false
        } else if (seenLoading) {
            pulled = false
            seenLoading = false
        } else {
            // done before loading ever showed
            kotlinx.coroutines.delay(300)
            pulled = false
        }
    }
    val showing = isRefreshing && pulled
    val refreshing by rememberUpdatedState(showing)
    var finger by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(state) {
        // three soft ticks while it forms, then the threshold
        snapshotFlow { (state.distanceFraction * 4f).toInt().coerceAtMost(4) }.distinctUntilChanged().collect { step ->
            if (refreshing) return@collect
            when (step) {
                1, 2, 3 -> feel.tick(step * 0.18f)
                4 -> haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
        }
    }
    val threshold = with(LocalDensity.current) { PullToRefreshDefaults.PositionalThreshold.toPx() }
    // how far the content has moved, with resistance past the threshold
    val depth = {
        val pulled = state.distanceFraction
        val travel = if (pulled <= 1f) pulled else 1f + (pulled - 1f) * 0.4f
        travel * threshold * 1.15f
    }
    PullToRefreshBox(
        isRefreshing = showing, onRefresh = { pulled = true; seenLoading = false; onRefresh() }, state = state, contentAlignment = contentAlignment,
        modifier = modifier.pointerInput(Unit) {
            // only watches the finger, the list still gets every event
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    finger = event.changes.firstOrNull { it.pressed }?.position
                }
            }
        },
        indicator = { PullField(state, depth, { finger }, showing, Modifier.fillMaxWidth()) },
    ) {
        val lift = { (state.distanceFraction * 3f).coerceIn(0f, 1f) }
        val screen = MaterialTheme.colorScheme.background
        Box(
            Modifier.matchParentSize().graphicsLayer {
                val d = depth()
                translationY = d
                if (d > 0.5f) {
                    val l = lift()
                    shape = RoundedCornerShape(topStart = 28.dp * l, topEnd = 28.dp * l)
                    clip = true
                    shadowElevation = 8.dp.toPx() * l
                }
            }.drawBehind { if (state.distanceFraction > 0f) drawRect(screen) },
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}

private const val LONGEST_SHOWN = 1_200L

/** where the fireworks go up in the first days of the year */
private val Salute = listOf(0.14f to 0.24f, 0.86f to 0.2f, 0.34f to 0.12f, 0.66f to 0.34f)

private val PullPalette = listOf(Color(0xFF2DA44E), Color(0xFF14A3A3), Color(0xFF4F6EF7), Color(0xFF8B5CF6), Color(0xFFDB4FD0))
// ice: deep blue over glacier to frost
private val IcePalette = listOf(Color(0xFF3D63C9), Color(0xFF4F8FE0), Color(0xFF63B7E8), Color(0xFF9AD8F0), Color(0xFF8AA8EE))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullField(state: PullToRefreshState, depth: () -> Float, finger: () -> Offset?, busy: Boolean, modifier: Modifier) {
    val settings = LocalSettings.current
    val motion = settings.motion
    val today = Today()
    // in the first days the year stands in the grid, two digits on each side of the octopus
    val year = remember(today, settings.winter.newYear) {
        if (settings.winter.newYear && isFirstWeek(today)) today.year.toString().chunked(2).map(::dots) else null
    }
    val sky = remember(year, motion) { if (year != null && motion != MotionLevel.OFF) Sky() else null }
    val ready by remember { androidx.compose.runtime.derivedStateOf { state.distanceFraction >= 1f } }
    LaunchedEffect(ready, sky) {
        if (ready) Salute.forEachIndexed { i, (x, y) -> sky?.light(x, y, reach = 56f, wait = i * 0.18f) }
    }
    var time by remember { mutableFloatStateOf(0f) }
    val visible by remember { androidx.compose.runtime.derivedStateOf { state.distanceFraction > 0f } }
    LaunchedEffect(visible, motion, sky) {
        if (!visible || motion == MotionLevel.OFF) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else min(0.05f, (now - last) / 1e9f)
            time += dt
            sky?.pass(dt)
            last = now
        }
    }
    val crumble = settings.swipeCrumble
    val blend = settings.swipeBlend
    val swaySetting = settings.swipeSway
    val density = LocalDensity.current
    val markSize = 34.dp
    val heightDp = with(density) { (PullToRefreshDefaults.PositionalThreshold.toPx() * 1.15f * 1.8f).toDp() }
    val surface = MaterialTheme.colorScheme.background
    val winter = winterHas(WinterEffect.PULL)
    val snowflakes = flakes(48)
    val sparks = sparks()
    val palette = if (sparks.isNotEmpty()) PartyPull else if (winter) IcePalette else PullPalette
    val flake = snowColor()
    val ink = MaterialTheme.colorScheme.onBackground
    val night = onDark()
    Box(modifier.height(heightDp)) {
        Canvas(Modifier.matchParentSize()) {
            val gap = depth()
            if (gap < 1f) return@Canvas
            val p = state.distanceFraction.coerceIn(0f, 1f)
            val armed = if (busy || state.distanceFraction >= 1f) 1f else 0f
            val pitch = round(6.dp.toPx())
            val cell = round(4.4.dp.toPx())
            val corner = 1.2.dp.toPx()
            val sway = if (motion == MotionLevel.OFF) 0f else 2.5.dp.toPx() * swaySetting
            // under the content's rounded corners too
            val cornerPx = 28.dp.toPx() * (state.distanceFraction * 3f).coerceIn(0f, 1f)
            val under = cornerPx
            val cols = floor(size.width / pitch).toInt() + 1
            val left0 = round((size.width - cols * pitch) / 2f)
            val rows = floor((gap + under) / pitch).toInt() + 1
            val reach = (0.25f + 0.35f * p) + 0.15f * armed
            val ramp = 0.15f + blend
            val f = finger()
            val clearing = (markSize.toPx() * 0.85f) * (0.4f + 0.6f * p)
            val markX = size.width / 2f
            val markY = gap / 2f
            val wave = if (busy && motion != MotionLevel.OFF) time * 1.6f else -10f
            val middle = ((markX - left0) / pitch).toInt()
            val top = round(PullToRefreshDefaults.PositionalThreshold.toPx() * 1.15f / 2f / pitch - 3.5f).toInt()
            val aside = ((markSize.toPx() * 0.85f) / pitch).toInt() + 2
            val written = ((p - 0.35f) / 0.5f).coerceIn(0f, 1f)
            val digits = year?.flatMapIndexed { i, half -> half.map { (c, r) -> c + (if (i == 0) middle - aside - 12 else middle + aside + 1) to r + top } }.orEmpty().toSet()
            for (r in 0 until rows) {
                val y = r * pitch
                // 1 at the top edge, 0 at the content
                val v = 1f - (y + pitch / 2f) / gap.coerceAtLeast(1f)
                for (c in 0 until cols) {
                    val x = left0 + c * pitch + pitch / 2f
                    // the indicator draws over the content: below its top edge only the rounded corners show the field
                    if (y + pitch / 2f > gap) {
                        val cy = gap + cornerPx
                        val cx = if (x < size.width / 2f) cornerPx else size.width - cornerPx
                        val inCorner = (x < cornerPx || x > size.width - cornerPx) && y + pitch / 2f < cy
                        if (!inCorner) continue
                        val ddx = x - cx
                        val ddy = y + pitch / 2f - cy
                        if (ddx * ddx + ddy * ddy < cornerPx * cornerPx) continue
                    }
                    if (written > 0.5f && y + pitch < gap && c to r in digits) continue
                    val id = hash(c, r)
                    // near the finger it falls apart further
                    val near = f?.let { exp(-((it.x - x) * (it.x - x)) / (2f * 70.dp.toPx() * 70.dp.toPx())) } ?: 0f
                    val noise = (id - 0.5f) * 0.3f
                    val t = ((v.coerceAtLeast(-1f) - (1f - reach) - near * 0.35f + noise) / ramp + 1f).coerceIn(0f, 1f)
                    val solid = t * t * (3f - 2f * t)
                    val glow = (solid * 2f).coerceAtMost(1f)
                    val grow = ((solid - 0.5f) * 2f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                    val loose = 1f - glow
                    val broken = (loose * crumble + near * loose * 0.5f).coerceAtMost(1f)
                    if (hash(c + 31, r + 17) < broken * 0.6f) continue
                    // parts around the octopus, pushed out of the way, not cut
                    var px = x
                    var py = y + pitch / 2f
                    val dxm = px - markX
                    val dym = py - markY
                    val dm = sqrt(dxm * dxm + dym * dym)
                    if (dm < clearing * 1.6f) {
                        if (dm < clearing) continue
                        val push = (1f - (dm - clearing) / (clearing * 0.6f)) * pitch * 1.2f
                        px += dxm / dm * push
                        py += dym / dm * push
                    }
                    // and away from the finger
                    if (f != null && near > 0.05f) {
                        val dx = px - f.x
                        val dy = py - f.y.coerceAtMost(gap)
                        val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                        val shove = near * loose * pitch * 2.2f * exp(-d / 60.dp.toPx())
                        px += dx / d * shove
                        py += dy / d * shove
                    }
                    // quieter around the digits, without an edge
                    val calm = if (year == null) 1f else {
                        val across = (kotlin.math.abs(c - middle) - aside - 11) / 7f
                        val down = (kotlin.math.abs(r - top - 3) - 2.5f) / 5f
                        1f - 0.6f * written * (1f - across.coerceIn(0f, 1f)) * (1f - down.coerceIn(0f, 1f))
                    }
                    val strength = 0.45f + 0.55f * (floor(hash(r, c) * 4f) / 3f)
                    // while loading a bright band runs across the grid
                    val band = (1f - kotlin.math.abs(((c * 0.04f - r * 0.02f) - wave) % 2.4f - 1.2f) * 2.5f).coerceIn(0f, 1f)
                    val alpha = ((strength + (1f - strength) * glow) * (1f - broken * 0.35f) * (0.55f + 0.45f * p) + band * 0.3f).coerceAtMost(1f) * calm
                    val s = (cell + (pitch + 1f - cell) * grow) * (1f - broken * 0.5f * hash(c + 5, r + 11))
                    val knockX = (hash(c + 3, r + 41) - 0.5f) * pitch * 0.9f * broken
                    val knockY = (hash(c + 13, r + 23) - 0.5f) * pitch * 0.9f * broken
                    val phase = gap * 0.05f + time * 4f + id * 12f
                    val dx = sin(phase + r * 0.6f) * sway * loose + knockX
                    val dy = sin(phase * 1.27f + c * 0.45f) * sway * loose + knockY
                    val g = (x / size.width * 0.8f + v.coerceIn(0f, 1f) * 0.2f + (hash(c + 7, r + 3) - 0.5f) * 0.18f * loose).coerceIn(0f, 1f)
                    val color = sample(palette, g)
                    val rad = corner * (1f - grow)
                    drawRoundRect(
                        color.copy(alpha = alpha),
                        Offset(round(px - s / 2f + dx), round(py - s / 2f + dy)),
                        Size(s, s), CornerRadius(rad, rad),
                    )
                }
            }
            // flakes fall through the grid, only as far as the screen has moved
            if (winter) snow(time, snowflakes, flake, alpha = p, bottom = gap, sparks = sparks)
            if (sky != null) clipRect(bottom = gap) { sky.draw(this, night, p) }
            // the year stands in front of them
            val s = cell * (0.6f + 0.5f * written)
            for ((c, r) in digits) if ((r + 1) * pitch < gap) {
                drawRoundRect(ink.copy(alpha = written), Offset(left0 + c * pitch + (pitch - s) / 2f, r * pitch + (pitch - s) / 2f), Size(s, s), CornerRadius(corner, corner))
            }
            // a soft halo so the octopus reads on any part of the gradient
            drawCircle(surface.copy(alpha = 0.85f * p), clearing * 0.95f, Offset(markX, markY))
        }
        val shown = if (busy) 1f else state.distanceFraction.coerceIn(0f, 1f)
        Box(
            Modifier.align(Alignment.TopCenter).graphicsLayer {
                translationY = depth() / 2f - markSize.toPx() / 2f
                alpha = (shown * 2f - 0.3f).coerceIn(0f, 1f)
                val pop = if (state.distanceFraction > 1f && !busy) 1f + (state.distanceFraction - 1f).coerceAtMost(0.5f) * 0.25f else 1f
                scaleX = pop; scaleY = pop
            },
        ) {
            ParticleMark(shown, busy = busy, size = markSize, scatter = 14.dp)
        }
    }
}

private fun sample(palette: List<Color>, at: Float): Color {
    val x = at.coerceIn(0f, 1f) * (palette.size - 1)
    val i = floor(x).toInt().coerceAtMost(palette.size - 2)
    return lerp(palette[i], palette[i + 1], x - i)
}

private fun hash(a: Int, b: Int): Float {
    var h = a * 374761393 + b * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}
