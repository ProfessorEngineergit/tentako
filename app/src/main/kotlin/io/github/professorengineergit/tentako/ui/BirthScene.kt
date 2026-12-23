package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** how long [BirthScene] wants the page to itself */
const val BIRTH_MS = 1700L

/** A new repository: pixels from everywhere gather, are something, and its heart starts to beat. In step with [Moments.born]. */
@Composable
fun BirthScene(name: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val still = LocalSettings.current.motion == MotionLevel.OFF
    val veil = remember { Animatable(if (still) 1f else 0f) }
    val gather = remember { Animatable(if (still) 1f else 0f) }
    val beat = remember { Animatable(0f) }
    val ring = remember { Animatable(1f) }
    val title = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        launch { veil.animateTo(1f, tween(180)) }
        gather.animateTo(1f, tween(GATHER_MS, easing = FastOutSlowInEasing))
        launch { title.animateTo(1f, tween(260)) }
        launch { ring.snapTo(0f); ring.animateTo(1f, tween(650, easing = LinearOutSlowInEasing)) }
        for (strength in listOf(1f, 0.6f, 0.35f)) {
            beat.animateTo(strength, tween(90))
            beat.animateTo(0f, tween(270, easing = FastOutSlowInEasing))
        }
    }
    val dots = remember { BirthDots() }
    Column(
        // nothing below can be pressed meanwhile
        modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .graphicsLayer { alpha = veil.value }.background(colors.background).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(220.dp)) {
            val c = Offset(size.width / 2, size.height / 2)
            val half = 62.dp.toPx() * (1f + 0.09f * beat.value)
            val far = 150.dp.toPx()
            if (ring.value < 1f) drawCircle(colors.primary.copy(alpha = 0.35f * (1f - ring.value)), half * (0.9f + 0.9f * ring.value), c, style = Stroke(2.dp.toPx()))
            for (i in 0 until dots.count) {
                val own = ((gather.value * 1.35f) - dots.late[i] * 0.35f).coerceIn(0f, 1f)
                if (own <= 0f) continue
                // a slight turn on the way in, so they seem to swim
                val a = dots.angle[i] + (1f - own) * 0.9f
                val x = c.x + cos(a) * far * dots.far[i] * (1f - own) + dots.x[i] * half * own
                val y = c.y + sin(a) * far * dots.far[i] * (1f - own) + dots.y[i] * half * own
                val side = (2.6f + 1.2f * own + 0.5f * beat.value).dp.toPx()
                val tone = BrandBurst[i % BrandBurst.size]
                drawRoundRect(
                    lerp(tone, colors.primary, 0.55f * own).copy(alpha = 0.2f + 0.8f * own), Offset(x - side / 2, y - side / 2), Size(side, side), CornerRadius(1.2.dp.toPx()),
                )
            }
        }
        Text(
            name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = colors.onBackground, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.graphicsLayer {
                alpha = title.value
                translationY = (1f - title.value) * 12.dp.toPx()
            },
        )
    }
}

private const val GATHER_MS = 560

private class BirthDots {
    private val spots = Symbols.targets(Symbols.LOGO, 0f, 0f, 2f, 0.001f, 150, lanes = 1)
    val x = spots.x
    val y = spots.y
    val count = x.size
    val angle = FloatArray(count)
    val far = FloatArray(count)
    val late = FloatArray(count)

    init {
        val random = Random(5)
        for (i in 0 until count) {
            angle[i] = random.nextFloat() * 2f * PI.toFloat()
            far[i] = 0.45f + random.nextFloat() * 0.55f
            late[i] = random.nextFloat()
        }
    }
}
