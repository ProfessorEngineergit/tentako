package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import io.github.professorengineergit.tentako.data.WinterMode
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Stable
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

// On New Year's Eve everything that is snow turns to gold, and fireworks go up behind it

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

/** the contribution graph: ice in winter, gold on New Year's Eve */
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
    val burning get() = up.size

    fun light(x: Float, y: Float, reach: Float = 110f + 70f * random.nextFloat(), wait: Float = 0f, pace: Float = 1f) {
        if (up.size >= MOST) up.removeAt(0)
        up += Willow(time + wait, x, y, random.nextInt(HUES), reach, random.nextInt(), pace)
    }

    fun pass(dt: Float) {
        time += dt
        up.removeAll { (time - it.born) * it.pace > BURNS }
    }

    /** [every] so many seconds one goes up by itself, in slow motion. [low]: how far down. True when one just did */
    fun step(dt: Float, every: Float, low: Float = 0.38f, reach: Float = 1f): Boolean {
        pass(dt)
        if (time < next) return false
        light(0.12f + 0.76f * random.nextFloat(), 0.07f + (low - 0.07f) * random.nextFloat(), (110f + 70f * random.nextFloat()) * reach, pace = SLOW)
        next = time + every * (0.7f + 0.6f * random.nextFloat())
        return true
    }

    fun draw(scope: DrawScope, night: Boolean, alpha: Float = 1f) = with(scope) {
        val hues = if (night) NightHues else DayHues
        up.forEach { willow(it, time, hues, alpha * if (night) 0.9f else 0.75f, if (night) Color.White else hues[it.hue]) }
    }

    private companion object {
        const val MOST = 14
        const val BURNS = 3.2f
        const val SLOW = 0.3f
    }
}

private val NightHues = Gold.take(2) + Dawn.drop(2)
/** the pale ones would vanish on a light screen */
private val DayHues = listOf(Color(0xFFD97706), Color(0xFFE11D48), Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFFC2410C))

/** what goes on behind the pages of the app. All of them show a part of the same sky, so it goes on from pane to pane */
@Stable
internal class Backdrop {
    val sky = Sky()
    val clock = SnowClock()
    var area by mutableStateOf(IntSize.Zero)
}

/** fireworks can be felt by those who chose everything */
@Composable
internal fun feltFireworks(): Boolean = LocalSettings.current.winter.mode == WinterMode.ULTRA

/** null while there is nothing behind the pages */
internal val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

/** a small firework near the top when the app opens, then one about every half minute */
@Composable
internal fun rememberBackdrop(on: Boolean): Backdrop? {
    val level = LocalSettings.current.motion
    if (!on || level == MotionLevel.OFF) return null
    val backdrop = remember { Backdrop() }
    val feel = rememberFeel()
    val felt = feltFireworks()
    LaunchedEffect(level, feel, felt) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last == 0L) last = now
            if (now - last < 15_000_000L) return@withFrameNanos
            val dt = min(0.05f, (now - last) / 1e9f)
            last = now
            val lit = backdrop.sky.step(dt, if (level == MotionLevel.FULL) 30f else 60f, low = 0.24f, reach = 0.6f)
            if (lit && felt) feel.play(Moments.farFirework, HapticFeedbackType.SegmentFrequentTick)
            backdrop.clock.time += dt * 0.6f
        }
    }
    return backdrop
}

/** the colour of the page with whatever is up in the sky, for everything that would cover it with a plain colour */
@Composable
internal fun Modifier.ground(color: Color = MaterialTheme.colorScheme.background): Modifier {
    val backdrop = LocalBackdrop.current ?: return background(color)
    val night = onDark()
    val sparks = sparks()
    val count = flakes(62)
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInWindow() }.drawBehind {
        drawRect(color)
        val time = backdrop.clock.time
        val area = backdrop.area.toSize()
        if (area.isEmpty()) return@drawBehind
        clipRect {
            withTransform({ translate(-origin.x, -origin.y); inset(0f, 0f, size.width - area.width, size.height - area.height) }) {
                snow(time, count, Color.White, 0.8f, fade = 1f, sparks = sparks)
                backdrop.sky.draw(this, night, 0.7f)
            }
        }
    }
}

/** a Scaffold that lets the sky behind it through */
@Composable
internal fun PageScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Box(propagateMinConstraints = true) {
    val open = LocalBackdrop.current != null
    // a layer of its own, or the whole page would be drawn again with every picture
    Box(Modifier.matchParentSize().graphicsLayer().then(if (open) Modifier.ground() else Modifier))
    Scaffold(
        modifier, topBar, bottomBar, floatingActionButton = floatingActionButton,
        containerColor = if (open) Color.Transparent else MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, content = content,
    )
}

/** three from one place, a moment apart */
internal fun Sky.salute(at: Offset, width: Float, height: Float) {
    val x = at.x / width
    val y = at.y / height
    light(x, y, 190f)
    light((x - 0.24f).coerceAtLeast(0.1f), (y - 0.12f).coerceAtLeast(0.08f), 140f, 0.35f)
    light((x + 0.24f).coerceAtMost(0.9f), (y - 0.16f).coerceAtLeast(0.06f), 150f, 0.6f)
}
