package io.github.professorengineergit.tentako.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Winter
import kotlin.math.min
import kotlin.random.Random

// Around New Year everything that is snow turns to gold, and fireworks go up behind it

internal val PartyBurst = listOf(Color(0xFF7C3AED), Color(0xFFD8589F), Color(0xFFF08A4B), Color(0xFFF6BE62), Color(0xFFFFE9B8))
internal val PartyPull = listOf(Color(0xFF4C3AA8), Color(0xFF8B4FB8), Color(0xFFD9568F), Color(0xFFF08A4B), Color(0xFFF6BE62))

private val SparksDark = listOf(Color(0xFFFFE2A8), Color(0xFFF6BE62), Color(0xFFFFF1CC), Color(0xFFF6B4DC), Color(0xFFFFD27A), Color(0xFFB3B4FF))
private val SparksLight = listOf(Color(0xFFD9930F), Color(0xFFC2700C), Color(0xFFE0A526), Color(0xFFD8589F), Color(0xFFCF8410), Color(0xFF6C6CE0))

/** the colours of the glitter, empty while it snows */
@Composable
internal fun sparks(): List<Color> = if (winter().festive) (if (onDark()) SparksDark else SparksLight) else emptyList()

val IceLevelsLight = listOf(0xFFEFF2F5, 0xFFBFE3FA, 0xFF6FB6EC, 0xFF2F7FD0, 0xFF12467F)
val IceLevelsDark = listOf(0xFF151B23, 0xFF0C2D52, 0xFF17568F, 0xFF2F8FD6, 0xFF9AD8F0)
private val GoldLevelsLight = listOf(0xFFEFF2F5, 0xFFFFE5A3, 0xFFF5BC4C, 0xFFD18716, 0xFF85490A)
private val GoldLevelsDark = listOf(0xFF151B23, 0xFF4A3412, 0xFF8C5E1A, 0xFFD69C36, 0xFFFFE2A0)

/** the contribution graph: ice in winter, gold around New Year */
fun Winter.levels(dark: Boolean): List<Long> = when {
    festive -> if (dark) GoldLevelsDark else GoldLevelsLight
    else -> if (dark) IceLevelsDark else IceLevelsLight
}

/** the fireworks that are up right now. Places are parts of the width and height */
internal class Sky {
    private val up = ArrayList<Willow>()
    private val random = Random(System.nanoTime())
    private var time = 0f
    private var next = 0.4f

    fun light(x: Float, y: Float, reach: Float = 110f + 70f * random.nextFloat(), wait: Float = 0f) {
        if (up.size >= MOST) up.removeAt(0)
        up += Willow(time + wait, x, y, random.nextInt(HUES), reach, random.nextInt())
    }

    /** [every] so many seconds one goes up by itself, 0: only when asked. [low]: how far down */
    fun step(dt: Float, every: Float = 0f, low: Float = 0.38f, reach: Float = 1f) {
        time += dt
        up.removeAll { time - it.born > BURNS }
        if (every == 0f || time < next) return
        light(0.12f + 0.76f * random.nextFloat(), 0.07f + (low - 0.07f) * random.nextFloat(), (110f + 70f * random.nextFloat()) * reach)
        next = time + every * (0.7f + 0.6f * random.nextFloat())
    }

    fun draw(scope: DrawScope, night: Boolean, alpha: Float = 1f) = with(scope) {
        val hues = if (night) NightHues else DayHues
        up.forEach { willow(it, time, hues, alpha * if (night) 0.9f else 0.75f, if (night) Color.White else hues[it.hue]) }
    }

    private companion object {
        const val MOST = 14
        const val BURNS = 3.2f
    }
}

private val NightHues = Gold.take(2) + Dawn.drop(2)
/** the pale ones would vanish on a light screen */
private val DayHues = listOf(Color(0xFFD97706), Color(0xFFE11D48), Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFFC2410C))

/** over the whole app: now and then a small one near the top, and more from where something was merged */
@Composable
internal fun Fireworks(modifier: Modifier = Modifier) {
    val level = LocalSettings.current.motion
    if (level == MotionLevel.OFF) return
    val sky = remember { Sky() }
    val night = onDark()
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(level) {
        var last = 0L
        while (true) withFrameNanos { now ->
            sky.step(if (last == 0L) 0f else min(0.05f, (now - last) / 1e9f), if (level == MotionLevel.FULL) 4.5f else 9f, low = 0.24f, reach = 0.6f)
            last = now
            frame = now
        }
    }
    Canvas(modifier) {
        frame
        sky.draw(this, night, 0.42f)
    }
}

/** three from one place, a moment apart */
internal fun Sky.salute(at: Offset, width: Float, height: Float) {
    val x = at.x / width
    val y = at.y / height
    light(x, y, 190f)
    light((x - 0.24f).coerceAtLeast(0.1f), (y - 0.12f).coerceAtLeast(0.08f), 140f, 0.35f)
    light((x + 0.24f).coerceAtMost(0.9f), (y - 0.16f).coerceAtLeast(0.06f), 150f, 0.6f)
}
