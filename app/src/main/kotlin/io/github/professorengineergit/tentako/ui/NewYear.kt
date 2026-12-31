package io.github.professorengineergit.tentako.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.professorengineergit.tentako.data.Today
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.isYoungYear
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.delay

internal fun newYearOf(date: LocalDate): Int = if (date.monthValue == 12) date.year + 1 else date.year

/** what is left until midnight as the eve shows it: hours and minutes, in the last minute only seconds */
internal fun countdown(secondsLeft: Int): String =
    if (secondsLeft <= 60) secondsLeft.toString()
    else "%02d:%02d".format(Locale.ROOT, secondsLeft / 3600, secondsLeft / 60 % 60)

/** [EVE] shows the old year and what is left of it, [LAST] the last ten seconds, [DAY] the new year, [FLIGHT] the greeting for those who come later */
private enum class Act { EVE, LAST, DAY, FLIGHT }

object NewYearShow {
    /** counts up when somebody wants to see it without waiting for the day */
    internal var asked by mutableIntStateOf(0)
        private set
    internal var flying = false
        private set

    /** the snow in the app rests meanwhile */
    var playing by mutableStateOf(false)
        internal set

    /** how close the app is, 1 when the flight has arrived in it */
    var arrival by mutableFloatStateOf(1f)
        internal set

    fun preview(flight: Boolean) { flying = flight; asked++ }
}

private fun rightNow(): LocalDateTime = Today.fixed?.atTime(12, 0) ?: LocalDateTime.now()

/** once a day on the two days, and at midnight itself. A tap ends it */
@Composable
fun NewYear(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(rightNow()) }
    val today = now.toLocalDate()
    val party = LocalSettings.current.winter.party(today)
    LaunchedEffect(party) {
        while (party) {
            delay(1000L - System.currentTimeMillis() % 1000L)
            now = rightNow()
        }
    }
    val context = LocalContext.current
    val still = LocalSettings.current.motion == MotionLevel.OFF
    val eve = today.monthValue == 12
    val left = if (party && eve) Duration.between(now, today.plusDays(1).atStartOfDay()).seconds.toInt() + 1 else Int.MAX_VALUE
    var act by remember { mutableStateOf<Act?>(null) }
    var rehearsal by remember { mutableStateOf<Int?>(null) }
    // GitHub's own Octoverse names 1 January as its quietest day
    var greeting by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(party, today) {
        if (!party || !Onboarding.greet(today)) return@LaunchedEffect
        greeting = if (eve) R.string.newyear_eve else R.string.newyear_day
        if (!still) act = if (eve) Act.EVE else Act.DAY
    }
    val greets = LocalSettings.current.winter.newYear
    LaunchedEffect(greets, today) {
        if (greets && !still && isYoungYear(today) && Onboarding.greetLate(today)) act = Act.FLIGHT
    }
    LaunchedEffect(left <= 10) { if (left <= 10 && !still) act = Act.LAST }
    val seen = remember { NewYearShow.asked }
    LaunchedEffect(NewYearShow.asked) {
        if (NewYearShow.asked == seen) return@LaunchedEffect
        if (NewYearShow.flying) { act = Act.FLIGHT; return@LaunchedEffect }
        act = Act.LAST
        for (s in 5 downTo 1) { rehearsal = s; delay(1000) }
        rehearsal = null
        if (act != null) act = Act.DAY
    }
    LaunchedEffect(greeting, act) {
        val text = greeting ?: return@LaunchedEffect
        if (act != null) return@LaunchedEffect
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        greeting = null
    }
    LaunchedEffect(act != null) { NewYearShow.playing = act != null }
    act?.let { playing ->
        val year = if (today.dayOfYear <= 14) today.year else today.year + 1
        if (playing == Act.FLIGHT) NewYearFlight(year, modifier) { act = null }
        else Show(playing, year, rehearsal ?: left, modifier) { act = null }
    }
}

internal val Gold = listOf(Color(0xFFFFF1CC), Color(0xFFFFDD94), Color(0xFFF6BE62), Color(0xFFE39A45), Color(0xFFFFE2A8))
internal val Dawn = listOf(Color(0xFF9CC4FF), Color(0xFFB3B4FF), Color(0xFFD3AFFA), Color(0xFFF6B4DC), Color(0xFFFFCDB4))
internal const val HUES = 5

/** particles that can stand as a figure, fly apart and gather again */
private class Glitter(val width: Float, val height: Float, val unit: Float) {
    val count = 1900
    val x = FloatArray(count)
    val y = FloatArray(count)
    val vx = FloatArray(count)
    val vy = FloatArray(count)
    val seed = FloatArray(count)
    private val tx = FloatArray(count)
    private val ty = FloatArray(count)
    private val wait = FloatArray(count)
    private val random = Random(2027)
    private var formed = false
    val centre = Offset(width / 2f, height * 0.42f)

    init {
        // dust below the edge, it rises from there
        for (i in 0 until count) {
            seed[i] = random.nextFloat()
            x[i] = random.nextFloat() * width
            y[i] = height * (1.02f + 0.5f * random.nextFloat())
        }
    }

    fun form(figure: String, spread: Float) {
        val spots = spots(figure)
        for (i in 0 until count) {
            val s = spots[i * spots.size / count]
            tx[i] = s.x; ty[i] = s.y
            wait[i] = seed[i] * spread
        }
        formed = true
    }

    /** the ink of [figure] as evenly spread points in random order */
    private fun spots(figure: String): List<Offset> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); textSize = 200f }
        val box = Rect().also { paint.getTextBounds(figure, 0, figure.length, it) }
        val picture = Bitmap.createBitmap(box.width() + 2, box.height() + 2, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(picture).drawText(figure, 1f - box.left, 1f - box.top, paint)
        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        val step = sqrt(pixels.count { it ushr 24 > 127 } / count.toFloat()).coerceAtLeast(1f)
        val scale = min(min(width * 0.8f, 420f * unit) / picture.width, min(height * 0.3f, 190f * unit) / picture.height)
        val left = centre.x - picture.width * scale / 2f
        val top = centre.y - picture.height * scale / 2f
        val out = ArrayList<Offset>(count + 200)
        var row = step / 2f
        while (row < picture.height) {
            var column = step / 2f
            while (column < picture.width) {
                val px = (column + (random.nextFloat() - 0.5f) * step * 0.5f).coerceIn(0f, picture.width - 1f)
                val py = (row + (random.nextFloat() - 0.5f) * step * 0.5f).coerceIn(0f, picture.height - 1f)
                if (pixels[py.toInt() * picture.width + px.toInt()] ushr 24 > 127) out += Offset(left + px * scale, top + py * scale)
                column += step
            }
            row += step
        }
        picture.recycle()
        out.shuffle(random)
        return out.ifEmpty { listOf(centre) }
    }

    /** everything out of one point, as a sphere seen from the front */
    fun burst() {
        formed = false
        val reach = min(width, height) * 2.3f
        for (i in 0 until count) {
            val a = random.nextFloat() * 2f * PI.toFloat()
            val z = random.nextFloat() * 2f - 1f
            val out = sqrt(1f - z * z) * reach * (0.8f + 0.25f * seed[i])
            x[i] = centre.x; y[i] = centre.y
            vx[i] = cos(a) * out; vy[i] = sin(a) * out
        }
    }

    fun scatter() {
        formed = false
        for (i in 0 until count) {
            vx[i] += (random.nextFloat() - 0.5f) * 70f * unit
            vy[i] -= random.nextFloat() * 60f * unit
        }
    }

    fun step(dt: Float, time: Float) {
        for (i in 0 until count) {
            if (formed && wait[i] > 0f) wait[i] -= dt
            if (formed && wait[i] <= 0f) {
                vx[i] += (62f * (tx[i] - x[i]) - 13.5f * vx[i]) * dt
                vy[i] += (62f * (ty[i] - y[i]) - 13.5f * vy[i]) * dt
            } else {
                val drag = exp(-2.6f * dt)
                vx[i] = vx[i] * drag + sin(time * 1.1f + seed[i] * 40f) * 14f * unit * dt
                vy[i] = vy[i] * drag + (if (formed) 0f else 70f * unit * dt)
            }
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
        }
    }
}

/** one long, slow firework far behind the figure. [pace] below 1 is slow motion */
internal class Willow(val born: Float, val x: Float, val y: Float, val hue: Int, val reach: Float, seed: Int, val pace: Float = 1f) {
    val ways = Random(seed).let { r ->
        List(74) {
            val a = r.nextFloat() * 2f * PI.toFloat()
            val z = r.nextFloat() * 2f - 1f
            Offset(cos(a), sin(a)) * (sqrt(1f - z * z) * (0.85f + 0.15f * r.nextFloat()))
        }
    }
}

private val Willows = listOf(
    Willow(1.5f, 0.2f, 0.2f, 0, 150f, 1), Willow(2.3f, 0.82f, 0.15f, 3, 170f, 2), Willow(3.2f, 0.5f, 0.12f, 2, 140f, 3),
    Willow(4.1f, 0.14f, 0.66f, 4, 130f, 4), Willow(4.7f, 0.86f, 0.62f, 1, 150f, 5), Willow(5.6f, 0.36f, 0.16f, 3, 160f, 6),
)

internal fun DrawScope.willow(w: Willow, time: Float, hues: List<Color>, alpha: Float, tip: Color = Color.White) {
    val age = (time - w.born) * w.pace
    if (age < 0f || age > 3.2f) return
    val unit = 1.dp.toPx()
    val from = Offset(w.x * size.width, w.y * size.height)
    fun at(way: Offset, s: Float): Offset = from + way * ((1f - exp(-1.9f * s)) * w.reach * unit) + Offset(0f, 15f * s * s * unit)
    val fade = (1f - age / 3.2f).let { it * it * (3f - 2f * it) } * alpha
    val glow = (1f - age / 0.7f).coerceAtLeast(0f) * alpha
    if (glow > 0f) drawCircle(Brush.radialGradient(listOf(hues[w.hue].copy(alpha = 0.4f * glow), Color.Transparent), from, w.reach * unit), w.reach * unit, from)
    drawIntoCanvas { canvas ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        // from the tail to the head, brighter towards it
        val parts = 6
        val lines = FloatArray(w.ways.size * 4)
        for (k in 0 until parts) {
            val s0 = (age - 0.6f * (parts - k) / parts).coerceAtLeast(0f)
            val s1 = (age - 0.6f * (parts - k - 1) / parts).coerceAtLeast(0f)
            w.ways.forEachIndexed { i, way ->
                val a = at(way, s0); val b = at(way, s1)
                lines[i * 4] = a.x; lines[i * 4 + 1] = a.y; lines[i * 4 + 2] = b.x; lines[i * 4 + 3] = b.y
            }
            val near = (k + 1f) / parts
            paint.color = lerp(hues[w.hue], tip, near * near * 0.55f).copy(alpha = near * near * 0.85f * fade).toArgb()
            paint.strokeWidth = (0.6f + 1.1f * near) * unit
            canvas.nativeCanvas.drawLines(lines, paint)
        }
    }
}

private class Pen(count: Int) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    val lines = Array(HUES * 3) { FloatArray(count * 4) }
    val counts = IntArray(HUES * 3)
    val glow = Array(HUES) { FloatArray(count * 4) }
    val glowing = IntArray(HUES)
}

private fun DrawScope.glitter(g: Glitter, pen: Pen, time: Float, hues: List<Color>, alpha: Float) {
    val unit = 1.dp.toPx()
    pen.counts.fill(0)
    pen.glowing.fill(0)
    for (i in 0 until g.count) {
        // the colours run across the figure, a few sparkle at any time
        val hue = ((g.x[i] / g.width - 0.1f) / 0.8f * HUES + (g.seed[i] - 0.5f) * 0.9f).toInt().coerceIn(0, HUES - 1)
        val shine = sin(time * (1.5f + 2.5f * g.seed[i]) + g.seed[i] * 97f)
        val b = hue * 3 + if (shine > 0.93f) 2 else if (g.seed[i] > 0.45f) 1 else 0
        val n = pen.counts[b]++ * 4
        val line = pen.lines[b]
        line[n] = g.x[i] - g.vx[i] * 0.035f; line[n + 1] = g.y[i] - g.vy[i] * 0.035f
        line[n + 2] = g.x[i]; line[n + 3] = g.y[i] + 0.1f
        if (i % 5 == 0) line.copyInto(pen.glow[hue], pen.glowing[hue]++ * 4, n, n + 4)
    }
    drawIntoCanvas { canvas ->
        fun layer(lines: FloatArray, count: Int, color: Color, across: Float) {
            pen.paint.color = color.toArgb()
            pen.paint.strokeWidth = across * unit
            canvas.nativeCanvas.drawLines(lines, 0, count * 4, pen.paint)
        }
        fun layer(b: Int, color: Color, across: Float) = layer(pen.lines[b], pen.counts[b], color, across)
        for (h in 0 until HUES) for (across in listOf(18f, 10f)) layer(pen.glow[h], pen.glowing[h], hues[h].copy(alpha = 0.075f * alpha), across)
        for (b in pen.lines.indices) when (b % 3) {
            0 -> layer(b, hues[b / 3].copy(alpha = 0.72f * alpha), 1.7f)
            1 -> layer(b, hues[b / 3].copy(alpha = alpha), 2.3f)
            else -> layer(b, Color.White.copy(alpha = alpha), 3f)
        }
    }
}

@Composable
private fun Show(act: Act, year: Int, left: Int, modifier: Modifier, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val density = LocalDensity.current.density
    val feel = rememberFeel()
    val fast = LocalSettings.current.motion == MotionLevel.REDUCED
    var size by remember { mutableStateOf(IntSize.Zero) }
    val glitter = remember(size) { if (size == IntSize.Zero) null else Glitter(size.width.toFloat(), size.height.toFloat(), density) }
    val pen = remember(glitter) { Pen(glitter?.count ?: 0) }
    var frame by remember { mutableLongStateOf(0L) }
    val clock = remember { floatArrayOf(0f, 0f) } // since the act began, overall
    var leaving by remember { mutableStateOf(false) }
    var figure by remember { mutableStateOf("") }
    val playing by rememberUpdatedState(act)
    val remaining by rememberUpdatedState(left)

    LaunchedEffect(act) {
        clock[0] = 0f
        leaving = false
        if (act == Act.DAY && !fast) feel.play(listOf(Beat(Touch.QUICK_RISE, 0.7f), Beat(Touch.THUD, 1f), Beat(Touch.TICK, 0.5f, 110), Beat(Touch.LOW_TICK, 0.5f, 90), Beat(Touch.LOW_TICK, 0.3f, 130), Beat(Touch.LOW_TICK, 0.18f, 190)))
    }
    LaunchedEffect(act, left) { if (act == Act.LAST) feel.tick(1f - left / 14f) }
    LaunchedEffect(glitter) {
        val g = glitter ?: return@LaunchedEffect
        var last = 0L
        var shown: String? = null
        var burst = false
        while (true) withFrameNanos { now ->
            // a slow phone drops pictures, not time
            val dt = if (last == 0L) 0f else min(0.25f, (now - last) / 1e9f)
            last = now
            clock[0] += dt; clock[1] += dt
            val t = clock[0]
            val want = when (playing) {
                Act.EVE -> if (t < 3f) (year - 1).toString() else countdown(remaining)
                Act.LAST -> remaining.coerceAtLeast(1).toString()
                else -> if (t < 1.15f && !fast) "" else year.toString()
            }
            if (playing == Act.DAY && !burst && !fast) { burst = true; g.burst() }
            if (want != shown && !leaving) {
                if (want.isNotEmpty()) g.form(want, if (playing == Act.LAST) 0.12f else 0.7f)
                shown = want
                figure = want
            }
            val end = when (playing) { Act.EVE -> 7f; Act.LAST -> Float.MAX_VALUE; else -> 7.6f }
            if (t > end && !leaving) { leaving = true; g.scatter() }
            val steps = ceil(dt / 0.02f).toInt()
            repeat(steps) { g.step(dt / steps, clock[1]) }
            frame = now
        }
    }
    val veil by animateFloatAsState(if (leaving) 0f else 1f, tween(if (leaving) 1300 else 450), label = "veil", finishedListener = { if (it == 0f) done() })
    var there by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { there = true }
    val rise by animateFloatAsState(if (there) 1f else 0f, tween(600), label = "rise")
    val warm by animateFloatAsState(if (act == Act.DAY) 0f else 1f, tween(500), label = "warm")
    val hues = remember(warm) { List(HUES) { lerp(Dawn[it], Gold[it], warm) } }
    val caption = when {
        act == Act.DAY -> stringResource(R.string.newyear_happy)
        act == Act.EVE && figure == (year - 1).toString() -> stringResource(R.string.newyear_goodbye)
        else -> stringResource(R.string.newyear_until, year)
    }
    Box(modifier.onSizeChanged { size = it }.clickable(null, null) { if (!leaving) { leaving = true; glitter?.scatter() } }) {
        Canvas(Modifier.fillMaxSize()) {
            frame
            val shown = veil * rise
            drawRect(Brush.verticalGradient(listOf(Color(0xFF05060F), lerp(Color(0xFF141538), Color(0xFF17110D), warm), Color(0xFF07070F))), alpha = shown)
            val g = glitter ?: return@Canvas
            drawRect(
                Brush.radialGradient(listOf(hues[2].copy(alpha = 0.16f), Color.Transparent), g.centre, this.size.width * 0.75f),
                Offset.Zero, Size(this.size.width, this.size.height), alpha = shown,
            )
            if (playing == Act.DAY) {
                if (!fast) Willows.forEach { willow(it, clock[0], hues, shown * 0.8f) }
                val flash = (1f - clock[0] / 0.55f).coerceAtLeast(0f)
                if (flash > 0f && !fast) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.75f * flash), hues[2].copy(alpha = 0.25f * flash), Color.Transparent), g.centre, this.size.width * 0.6f), this.size.width * 0.6f, g.centre)
            }
            glitter(g, pen, clock[1], hues, shown)
        }
        val low = with(LocalDensity.current) { ((glitter?.centre?.y ?: 0f) + min(size.height * 0.15f, 95f * density)).toDp() + 28.dp }
        Text(
            caption, color = Color.White.copy(alpha = 0.86f), style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 0.5.sp), textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().graphicsLayer {
                translationY = low.toPx()
                frame
                alpha = veil * if (fast) rise else ((clock[0] - if (playing == Act.DAY) 1.9f else 0.9f) / 0.7f).coerceIn(0f, 1f)
            },
        )
    }
}
