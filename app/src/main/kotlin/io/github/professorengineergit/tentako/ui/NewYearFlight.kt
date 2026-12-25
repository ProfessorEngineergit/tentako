package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** 5 by 7, as tall as a week in the contribution graph */
private val Digits = listOf(
    "01110100011000110001100011000101110", "00100011000010000100001000010001110", "01110100010000100110010001000011111",
    "11110000010000101110000010000111110", "00010001100101010010111110001000010", "11111100001111000001000011000101110",
    "00110010001000011110100011000101110", "11111000010001000100010000100001000", "01110100011000101110100011000101110",
    "01110100011000101111000010001001100",
)

/** column and row of every dot of [figure], digits six columns apart */
internal fun dots(figure: String): Set<Pair<Int, Int>> = buildSet {
    figure.forEachIndexed { d, digit ->
        Digits[digit - '0'].forEachIndexed { n, bit -> if (bit == '1') add(d * 6 + n % 5 to n / 5) }
    }
}

private val Levels = listOf(Color(0xFF1B222C), Color(0xFF0E4429), Color(0xFF006D32), Color(0xFF26A641), Color(0xFF39D353))

private class Cell(val x: Float, val y: Float, val z: Float, val level: Int, val digit: Boolean, val hole: Boolean, val born: Float, val lit: Float)

internal val FlightSky = Color(0xFF0B0F16)

private const val WEEKS = 53
private const val READ = 2.5f
private const val FLY = 3.5f
private const val THROUGH = 5.1f
private const val END = 5.9f

/** a year of contributions with the [year] in it, and the stray days behind it */
private fun cells(year: Int): List<Cell> {
    val random = Random(year)
    val dots = dots(year.toString())
    val first = (WEEKS - 23) / 2
    val strip = List(WEEKS * 7) { i ->
        val c = i / 7
        val r = i % 7
        val digit = (c - first) to r in dots
        // the camera leaves through the zero
        val hole = c - first in 7..9 && r in 1..5
        val level = if (random.nextFloat() < 0.45f) 0 else 1 + (random.nextFloat() * random.nextFloat() * 3f).toInt()
        Cell(c - (WEEKS - 1) / 2f, r - 3f, 0f, level, digit, hole, 0.15f + 1.1f * c / WEEKS + 0.2f * random.nextFloat(), 1.5f + (c - first) / 23f * 0.7f + 0.15f * random.nextFloat())
    }
    val stray = List(460) {
        Cell(
            -3f + (random.nextFloat() - 0.5f) * 46f, (random.nextFloat() - 0.5f) * 64f, 3f + 60f * random.nextFloat(),
            1 + random.nextInt(4), digit = false, hole = false, born = random.nextFloat() * 1.6f, lit = 0f,
        )
    }.sortedByDescending { it.z }
    return stray + strip
}

private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** the first look at the app in a new year: the graph fills, the year lights up in it, and through the zero it goes into the app */
@Composable
internal fun NewYearFlight(year: Int, modifier: Modifier, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val still = LocalSettings.current.motion != MotionLevel.FULL
    val cells = remember(year) { cells(year) }
    val feel = rememberFeel()
    var time by remember { mutableFloatStateOf(0f) }
    var veil by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    LaunchedEffect(Unit) {
        var last = 0L
        var ticks = 0
        var flown = false
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) time += min(0.25f, (now - last) / 1e9f)
                last = now
            }
            val end = if (still) 3.6f else END
            val out = maxOf((time - (end - 0.8f)) / 0.8f, (time - leaving) / 0.35f).coerceIn(0f, 1f)
            veil = smooth(time / 0.4f) * (1f - smooth(out))
            // hidden behind the flight until then
            NewYearShow.arrival = if (still || time < FLY || leaving < FLY) 1f else 0.9f + 0.1f * smooth((time - THROUGH + 0.2f) / (END - THROUGH + 0.2f))
            if (ticks < 4 && time > 1.6f + ticks * 0.18f) { feel.tick(0.3f + 0.15f * ticks); ticks++ }
            if (!still && !flown && time > FLY + 0.55f) { flown = true; feel.play(listOf(Beat(Touch.SLOW_RISE, 0.6f), Beat(Touch.QUICK_RISE, 0.8f), Beat(Touch.LOW_TICK, 0.5f, 60), Beat(Touch.LOW_TICK, 0.25f, 120))) }
            if (out >= 1f) break
        }
        NewYearShow.arrival = 1f
        done()
    }
    Box(modifier.graphicsLayer { alpha = veil }.clickable(null, null) { if (leaving == Float.MAX_VALUE) leaving = time }) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(FlightSky)
            flight(cells, if (still) READ + 0.6f else time)
        }
        Text(
            stringResource(R.string.newyear_happy), color = Color.White.copy(alpha = 0.88f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 0.5.sp),
            modifier = Modifier.align(Alignment.Center).fillMaxWidth().graphicsLayer {
                translationY = size.width * 0.13f + 52.dp.toPx()
                alpha = smooth((time - 2.2f) / 0.6f) * if (still) 1f else 1f - smooth((time - FLY) / 0.5f)
            },
        )
    }
}

private fun DrawScope.flight(cells: List<Cell>, time: Float) {
    val arrive = 1f - (1f - (time / READ).coerceIn(0f, 1f)).let { it * it * it }
    val dive = ((time - FLY) / (THROUGH - FLY)).coerceAtLeast(0f)
    // digits as wide as four fifths of the screen, or lower than half of it
    val focus = min(size.width, size.height * 1.4f)
    val rest = 23f / 0.82f
    val far = rest + 26f * (1f - arrive) - (rest + 2f) * dive * dive * dive - 0.5f * smooth((time - READ) / 1f)
    val turn = 0.62f * (1f - arrive)
    val aim = -3f * smooth(dive * 1.15f)
    val glide = -7f * (1f - arrive)
    val c = cos(turn)
    val s = sin(turn)
    val middle = Offset(size.width / 2f, size.height / 2f)
    for (cell in cells) {
        val age = time - cell.born
        if (age <= 0f) continue
        val depth = cell.x * s + cell.z * c + far
        if (depth < 0.2f) continue
        val pop = min(1f, age / 0.35f).let { 1f + 2.2f * (it - 1f) * (it - 1f) * (it - 1f) + 1.2f * (it - 1f) * (it - 1f) }
        val scale = focus / depth
        val across = scale * 0.78f * pop
        val at = middle + Offset(cell.x * c - cell.z * s - aim, cell.y - glide * 0.35f) * scale
        if (at.x < -across || at.y < -across || at.x > size.width + across || at.y > size.height + across) continue
        val lit = if (cell.digit) smooth((time - cell.lit) / 0.35f) else 0f
        val dim = if (cell.digit || cell.z > 0f) 1f else 1f - 0.62f * smooth((time - 1.5f) / 0.7f)
        // what comes too close goes out of the way of the eyes
        val near = ((depth - 0.2f) / 2.2f).coerceIn(0f, 1f)
        val haze = if (cell.z > 0f) ((66f - depth) / 60f).coerceIn(0f, 1f) * 0.8f else 1f
        val open = if (cell.hole) 1f - smooth(dive * 2.2f) else 1f
        val alpha = near * haze * dim * open
        if (alpha <= 0.01f) continue
        val flare = lit * (1f - smooth((time - cell.lit - 0.2f) / 0.5f))
        if (lit > 0f) sprite(SnowArt.soft, at, across * (2.6f + 1.4f * flare), ColorFilter.tint(Levels[4]), alpha * (0.16f * lit + 0.3f * flare))
        drawRoundRect(
            lerp(lerp(Levels[cell.level], Levels[4], lit), Color.White, 0.55f * flare).copy(alpha = alpha),
            at - Offset(across / 2f, across / 2f), Size(across, across), CornerRadius(across * 0.24f),
        )
    }
}
