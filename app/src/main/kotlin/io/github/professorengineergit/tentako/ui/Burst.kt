package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.WinterEffect

/** the swipe field's blue to violet to pink, the app's own colours */
val BrandBurst = listOf(Color(0xFF3B82F6), Color(0xFF4F6EF7), Color(0xFF8B5CF6), Color(0xFFDB4FD0), Color(0xFF14A3A3))

/** a wave of the app's pixels rolls through a button when [key] changes. Nothing on first show or with motion off, the haptic still plays */
@Composable
fun Modifier.particleBurst(key: Any?, palette: List<Color> = BrandBurst, haptic: Boolean = true): Modifier {
    val motion = LocalSettings.current.motion
    // stars keep their gold, only the app's own wave turns to ice
    val colors = if (palette == BrandBurst && winterHas(WinterEffect.BUTTONS)) (if (winter().festive) PartyBurst else IceBurst) else palette
    val feel = rememberFeel()
    val density = LocalDensity.current.density
    val progress = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(key) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        if (haptic) feel.spark()
        if (motion == MotionLevel.OFF) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(if (motion == MotionLevel.REDUCED) 900 else 1500, easing = LinearEasing))
    }
    return drawWithContent {
        drawContent()
        if (progress.value < 1f) drawSweep(progress.value, colors, density)
    }
}

private fun hash(a: Int, b: Int): Float {
    var h = a * 374761393 + b * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xffff) / 65535f
}

// inside the button: a wave of pixels rolls across it, and burns out behind it. the icon has its own moment
private fun DrawScope.drawSweep(p: Float, palette: List<Color>, density: Float) {
    val w = size.width
    // the button is 40dp tall inside its 48dp touch area, the pixels stay in the visible part
    val h = if (size.height > 48.5f * density) size.height else minOf(size.height, 40f * density)
    val top = (size.height - h) / 2f
    val pitch = 4f * density
    val cell = 3f * density
    val corner = CornerRadius(1f * density)
    val cols = (w / pitch).toInt() + 1
    val rows = (h / pitch).toInt() + 1
    // far enough that the last ones at the edge burn out too
    val front = (p / 0.7f).coerceIn(0f, 1f) * (w + 114f * density) - 20f * density
    val out = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, top, w, top + h, CornerRadius(minOf(h / 2f, 20f * density))))
    }
    clipPath(out) {
        val gap = 12f * density
        for (c in 0 until cols) for (r in 0 until rows) {
            val x = c * pitch + pitch / 2f
            val y = top + r * pitch + pitch / 2f
            val color = sample(palette, (x / w).coerceIn(0f, 1f))
            val d = front - x
            if (d <= 0f) continue
            val appear = (d / gap).coerceIn(0f, 1f)
            val burn = ((d - 30f * density) / (60f * density)).coerceIn(0f, 1f)
            val a = appear * (1f - burn) * (0.45f + 0.55f * hash(r, c))
            val jitter = (1f - appear) * pitch * (hash(c, r + 9) - 0.5f)
            square(color, a, x + jitter, y, cell * (0.55f + 0.45f * appear) * (1f - 0.4f * burn), corner)
        }
    }
}

private fun DrawScope.square(color: Color, alpha: Float, x: Float, y: Float, side: Float, corner: CornerRadius) {
    if (alpha <= 0f || side <= 0.5f) return
    drawRoundRect(color.copy(alpha = alpha.coerceIn(0f, 1f)), Offset(x - side / 2f, y - side / 2f), Size(side, side), corner)
}

private fun sample(palette: List<Color>, at: Float): Color {
    if (palette.size == 1) return palette[0]
    val f = at * (palette.size - 1)
    val i = f.toInt().coerceIn(0, palette.size - 2)
    return lerp(palette[i], palette[i + 1], f - i)
}

/** bursts only when [on] turns true after the first show, not when it turns off */
@Composable
fun Modifier.burstWhenOn(on: Boolean?, palette: List<Color> = BrandBurst, haptic: Boolean = true): Modifier {
    val last = remember { arrayOfNulls<Boolean>(1) }
    val count = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(on) {
        if (on == true && last[0] == false) count.intValue++
        if (on != null) last[0] = on
    }
    return particleBurst(count.intValue, palette, haptic)
}
