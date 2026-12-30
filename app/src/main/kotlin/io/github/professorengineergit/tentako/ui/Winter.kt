package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.graphics.Path
import io.github.professorengineergit.tentako.data.Today
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as BitmapCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Winter
import io.github.professorengineergit.tentako.data.WinterEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun winter(): Winter {
    val setting = LocalSettings.current.winter
    val today = Today()
    return remember(setting, today) { setting.on(today) }
}

@Composable
fun winterHas(effect: WinterEffect): Boolean = effect in winter().effects

@Composable
fun flakes(base: Int): Int {
    val amount = (base * winter().amount.factor * if (winter().festive) 0.5f else 1f).roundToInt()
    return if (LocalSettings.current.motion == MotionLevel.FULL) amount else amount / 2
}

/** white does not show on a light screen, so it gets a pale blue there */
@Composable
fun snowColor(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFF1F7FF) else Color(0xFF6FA3DC)

/** how far the phone leans to the right, -1..1 */
val LocalTilt = staticCompositionLocalOf<() -> Float> { { 0f } }

/** listens only while the app is in front and only when it is wanted */
@Composable
fun rememberTilt(on: Boolean): () -> Float {
    val context = LocalContext.current
    val view = LocalView.current
    val tilt = remember { floatArrayOf(0f) }
    LifecycleResumeEffect(on) {
        val manager = if (on) context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager else null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val lean = when (view.display?.rotation) {
                    Surface.ROTATION_90 -> event.values[1]
                    Surface.ROTATION_180 -> event.values[0]
                    Surface.ROTATION_270 -> -event.values[1]
                    else -> -event.values[0]
                } / SensorManager.GRAVITY_EARTH
                tilt[0] += (lean.coerceIn(-1f, 1f) - tilt[0]) * 0.12f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onPauseOrDispose { manager?.unregisterListener(listener); tilt[0] = 0f }
    }
    return remember { { tilt[0] } }
}

/** seconds, and how far the wind has carried things in dp. Read it while drawing, not while composing */
@Stable
class SnowClock {
    var time by mutableFloatStateOf(0f)
        internal set
    var drift by mutableFloatStateOf(0f)
        internal set
}

/** stands still with animations off, and never asks for more than 60 pictures a second */
@Composable
fun rememberSnowClock(): SnowClock {
    val clock = remember { SnowClock() }
    val motion = LocalSettings.current.motion
    val tilt = LocalTilt.current
    LaunchedEffect(motion, tilt) {
        if (motion == MotionLevel.OFF) { clock.time = 12f; return@LaunchedEffect }
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last == 0L) last = now
            if (now - last < 15_000_000L) return@withFrameNanos
            val dt = min(0.05f, (now - last) / 1e9f)
            last = now
            clock.time += dt
            val breeze = 7f * sin(clock.time * 0.23f) + 5f * sin(clock.time * 0.61f + 1f)
            clock.drift += (breeze + tilt() * 150f) * dt
        }
    }
    return clock
}

private const val ART = 96

private fun art(draw: DrawScope.() -> Unit): ImageBitmap = ImageBitmap(ART, ART).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, BitmapCanvas(it), Size(ART.toFloat(), ART.toFloat()), draw)
}

/** white, tinted when drawn. One picture each is a lot cheaper than drawing twenty lines per flake and frame */
internal object SnowArt {
    val soft by lazy {
        art { drawCircle(Brush.radialGradient(0f to Color.White, 0.3f to Color.White.copy(alpha = 0.9f), 0.62f to Color.White.copy(alpha = 0.28f), 1f to Color.Transparent)) }
    }

    /** a four-pointed sparkle, for New Year */
    val glint by lazy {
        art {
            val m = ART / 2f
            val path = Path().apply {
                moveTo(m, 2f)
                for ((x, y) in listOf(ART - 2f to m, m to ART - 2f, 2f to m, m to 2f)) quadraticTo(m, m, x, y)
            }
            drawPath(path, Color.White)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), radius = m * 0.6f), m * 0.6f)
        }
    }

    val crystals by lazy {
        listOf(
            art { arms(listOf(0.34f to 0.34f, 0.56f to 0.27f, 0.77f to 0.15f), core = 0f) },
            art { arms(listOf(0.72f to 0.26f), core = 0.36f) },
            art { arms(listOf(0.3f to 0.2f, 0.62f to 0.32f), core = 0.16f) },
        )
    }

    private fun DrawScope.arms(needles: List<Pair<Float, Float>>, core: Float) {
        val r = ART / 2f - 4f
        val middle = Offset(ART / 2f, ART / 2f)
        fun at(angle: Float, far: Float) = Offset(cos(angle) * far, sin(angle) * far)
        val third = PI.toFloat() / 3f
        for (k in 0 until 6) {
            val a = k * third - PI.toFloat() / 2f
            drawLine(Color.White, middle, middle + at(a, r), 4.5f, StrokeCap.Round)
            needles.forEach { (where, long) ->
                val knee = middle + at(a, r * where)
                for (side in listOf(-1f, 1f)) drawLine(Color.White, knee, knee + at(a + side * third, r * long), 3.4f, StrokeCap.Round)
            }
            if (core > 0f) drawLine(Color.White, middle + at(a, r * core), middle + at(a + third, r * core), 3.4f, StrokeCap.Round)
        }
    }
}

/** [size] across in px, centred on [at], [turn] in radians */
internal fun DrawScope.sprite(image: ImageBitmap, at: Offset, size: Float, tint: ColorFilter, alpha: Float, turn: Float = 0f) {
    if (alpha <= 0.01f) return
    withTransform({
        translate(at.x, at.y)
        if (turn != 0f) rotate(turn * 57.29578f, Offset.Zero)
        scale(size / ART, size / ART, Offset.Zero)
    }) { drawImage(image, Offset(-ART / 2f, -ART / 2f), alpha.coerceAtMost(1f), colorFilter = tint) }
}

/** [depth] 0 far away to 1 right in front of the eyes */
private class Flake(val x: Float, val y: Float, val depth: Float, val pace: Float, val phase: Float, val crystal: Int)

private val field = Random(24).let { r ->
    List(170) { i ->
        val depth = r.nextFloat().let { it * it }
        Flake(r.nextFloat(), r.nextFloat(), depth, 0.85f + r.nextFloat() * 0.3f, r.nextFloat() * 6.28f, if (i % 11 == 3) i / 11 % 3 else -1)
    }
}

/**
 * [count] flakes over the area down to [bottom]. Far ones are small and slow, near ones large and fast, a few are
 * crystals that turn as they fall. [fade] thins them out below the top, crystals first, so that text stays clean, 0..1
 */
fun DrawScope.snow(time: Float, count: Int, color: Color, alpha: Float = 1f, bottom: Float = size.height, scale: Float = 1f, drift: Float = 0f, fade: Float = 0f, sparks: List<Color> = emptyList()) {
    if (bottom <= 0f || alpha <= 0f) return
    val unit = 1.dp.toPx()
    val margin = 14f * unit
    val height = bottom + margin * 2
    val width = size.width + margin * 2
    val tints = sparks.ifEmpty { listOf(color) }.map { ColorFilter.tint(it) }
    val gold = sparks.isNotEmpty()
    for (i in 0 until min(count, field.size)) {
        val tint = tints[i % tints.size]
        val f = field[i]
        val y = (f.y * height + time * f.pace * (16f + 52f * f.depth) * (if (gold) 0.45f else 1f) * unit).mod(height) - margin
        val sway = sin(time * (0.5f + 0.5f * f.pace) + f.phase) * (5f + 7f * f.depth)
        val x = (f.x * width + (drift * (0.35f + f.depth) + sway) * unit).mod(width) - margin
        val down = (y / bottom).coerceIn(0f, 1f)
        val glitter = if (gold) 0.55f + 0.45f * sin(time * (1.4f + 2f * f.pace) + f.phase * 7f) else 1f
        val seen = glitter * alpha * (1f - fade * min(1f, down * if (f.crystal >= 0) 3.2f else 1.8f))
        when {
            f.crystal >= 0 -> sprite(if (gold) SnowArt.glint else SnowArt.crystals[f.crystal], Offset(x, y), (11f + 11f * f.depth) * unit * scale, tint, seen * (0.5f + 0.5f * f.depth), f.phase + time * (0.25f + 0.3f * f.pace) * if (i % 2 == 0) 1f else -1f)
            else -> sprite(SnowArt.soft, Offset(x, y), (2.8f + 5.4f * f.depth) * unit * scale, tint, seen * (0.45f + 0.7f * f.depth))
        }
    }
}

@Composable
fun Snowfall(modifier: Modifier = Modifier, count: Int = 36, alpha: Float = 1f, scale: Float = 1f, fade: Float = 0f) {
    val color = snowColor()
    val clock = rememberSnowClock()
    val shown = flakes(count)
    val sparks = sparks()
    Canvas(modifier) { snow(clock.time, shown, color, alpha, scale = scale, drift = clock.drift, fade = fade, sparks = sparks) }
}

val IceBurst = listOf(Color(0xFF3D63C9), Color(0xFF4F8FE0), Color(0xFF63B7E8), Color(0xFF9AD8F0), Color(0xFFE6F2FF))
