package io.github.professorengineergit.tentako.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private class Grain(var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float, var left: Float)

/** the snow on the tab bar. Lengths are in dp, y counts up from the edge of the bar */
internal class SnowDrift(private val staged: Boolean = false) {
    /** how fast it piles up, for the film */
    var pace = 1f
    private val random = Random(5)
    private var field = SnowField(1)
    private var bank: SnowBank? by mutableStateOf(null)
    private var tick by mutableIntStateOf(0)
    private val grains = ArrayList<Grain>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var loose = IntRange.EMPTY
    private var slice = 0
    private var density = 1f
    var edge = Offset.Zero

    suspend fun lay(width: Int, density: Float, dark: Boolean, still: Boolean, gold: Boolean = false) {
        val across = (width / density).toInt() + 1
        val made = withContext(Dispatchers.Default) { SnowBank(width, density, dark, gold) }
        this.density = density
        // stays while the app is open, whatever the bar does meanwhile
        field = if (staged) SnowField(across) else lying?.takeIf { it.width == across } ?: SnowField(across).also { lying = it }
        if (still) field.grow(STILL)
        made.paint(field, 0, width)
        bank = made
    }

    suspend fun live() {
        var last = 0L
        while (true) {
            // nobody touches it: a few times a second is plenty for snow that piles up
            if (!staged && grains.isEmpty() && loose.isEmpty()) withTimeoutOrNull(REST_MS) { wake.receive() }
            withFrameNanos { now ->
                val seconds = if (last == 0L) 0f else min(1f, (now - last) / 1e9f)
                last = now
                step(seconds)
            }
        }
    }

    private val slices = if (staged) 2 else SLICES

    private fun step(seconds: Float) {
        val bank = bank ?: return
        field.grow(seconds * pace)
        if (!loose.isEmpty()) {
            var moving = false
            repeat(3) { moving = field.slide(loose) || moving }
            paint(loose)
            // slides on into what lies next to it
            loose = if (moving) max(0, loose.first - 1)..min(field.width, loose.last + 1) else IntRange.EMPTY
        }
        val part = bank.width / slices + 1
        bank.paint(field, slice * part, (slice + 1) * part)
        slice = (slice + 1) % slices
        val short = min(seconds, 0.04f)
        grains.forEach { g ->
            g.vy -= 420f * short
            g.vx *= 1f - 1.6f * short
            g.x += g.vx * short
            g.y += g.vy * short
            g.left -= short
        }
        grains.removeAll { it.left <= 0f }
        tick++
    }

    private fun paint(cells: IntRange) = bank?.paint(field, ((cells.first - 1) * density).toInt(), ((cells.last + 2) * density).toInt())

    /** [at] and [from] in window pixels, [speed] in dp per second */
    fun brush(from: Offset, at: Offset, speed: Offset) {
        if (bank == null) return
        val a = (from - edge) / density
        val b = (at - edge) / density
        if (min(-a.y, -b.y) > REACH_UP || max(-a.y, -b.y) < -REACH_DOWN) return
        val steps = (abs(b.x - a.x) / 4f).toInt() + 1
        val push = if (abs(b.x - a.x) < 0.5f) 0f else sign(b.x - a.x)
        var any = false
        for (s in 1..steps) {
            val p = a + (b - a) * (s / steps.toFloat())
            if (-p.y !in -REACH_DOWN..REACH_UP) continue
            val lost = field.sweep(p.x, -p.y, push)
            if (lost <= 0.3f) continue
            any = true
            throwUp(p.x, lost, speed)
        }
        if (!any) return
        val wide = (SnowField.FINGER + SnowField.HEAP + 4).toInt()
        val hit = max(0, (min(a.x, b.x) - wide).toInt())..min(field.width, (max(a.x, b.x) + wide).toInt())
        loose = if (loose.isEmpty()) hit else min(loose.first, hit.first)..max(loose.last, hit.last)
        wake.trySend(Unit)
    }

    /** is there enough snow under the finger to push it, rather than what lies behind it */
    fun holds(at: Offset): Boolean {
        if (bank == null) return false
        val p = (at - edge) / density
        val high = field.depth.getOrElse(p.x.toInt()) { 0f }
        return high > 1f && -p.y in -4f..high + 8f
    }

    private fun throwUp(x: Float, lost: Float, speed: Offset) {
        val along = speed.x.coerceIn(-700f, 700f) * 0.28f
        val up = (-speed.y).coerceIn(0f, 700f) * 0.2f
        repeat(min(14, (lost * 0.9f).toInt() + 1)) {
            if (grains.size >= GRAINS) return
            val u = x + (random.nextFloat() - 0.5f) * 1.6f * SnowField.FINGER
            grains += Grain(
                u, random.nextFloat() * 6f, along * (0.4f + random.nextFloat()) + (random.nextFloat() - 0.5f) * 70f, up + 25f + random.nextFloat() * 95f,
                0.35f + random.nextFloat() * random.nextFloat() * 1.3f, 0.45f + random.nextFloat() * 0.5f,
            )
        }
    }

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, color: Color) = with(scope) {
        tick
        val bank = bank ?: return@with
        drawImage(bank.picture.asImageBitmap(), topLeft = Offset(0f, -SnowBank.UP * density))
        grains.forEach { g -> drawCircle(color, g.size * density, Offset(g.x, -g.y) * density, alpha = min(1f, g.left * 4f) * 0.9f) }
    }

    private companion object {
        const val REST_MS = 250L
        const val SLICES = 8
        const val STILL = 40f
        const val GRAINS = 160
        const val REACH_UP = 24f
        const val REACH_DOWN = 9f
        var lying: SnowField? = null
    }
}

@Composable
internal fun Modifier.snowDrift(drift: SnowDrift): Modifier {
    val dark = onDark()
    val density = LocalDensity.current.density
    val still = LocalSettings.current.motion == MotionLevel.OFF
    val gold = winter().festive
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(drift, size.width, density, dark, still, gold) {
        if (size.width == 0) return@LaunchedEffect
        drift.lay(size.width, density, dark, still, gold)
        if (!still) drift.live()
    }
    val color = if (gold) Color(0xFFF6BE62) else if (dark) Color(0xFFDDE4EE) else Color(0xFFC3CEDC)
    return onSizeChanged { size = it }.onGloballyPositioned { drift.edge = it.positionInWindow() }.drawWithContent {
        drawContent()
        drift.draw(this, color)
    }
}

/** a sideways stroke that starts in the snow only moves snow, every other touch goes on to the list and the tabs */
@Composable
internal fun Modifier.brushes(drift: SnowDrift): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInWindow() }.pointerInput(drift) {
        awaitPointerEventScope {
            var last = Offset.Zero
            var at = 0L
            var start = Offset.Zero
            // null: not clear yet where the finger wants to go
            var pushing: Boolean? = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull() ?: continue
                val now = change.position + origin
                if (change.changedToDown()) {
                    last = now
                    start = now
                    at = change.uptimeMillis
                    pushing = if (drift.holds(now)) null else false
                }
                else if (change.pressed && now != last) {
                    val way = now - start
                    if (pushing == null && way.getDistance() > 3 * density) pushing = abs(way.x) > abs(way.y)
                    if (pushing != false) change.consume()
                    val seconds = max(1L, change.uptimeMillis - at) / 1000f
                    drift.brush(last, now, (now - last) / density / seconds)
                    last = now
                    at = change.uptimeMillis
                }
            }
        }
    }
}
