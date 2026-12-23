package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A toggle icon that celebrates being switched on (star, subscribe…): it ducks, spins up past full size and
 * throws a ring of sparks, and [feels] like it. Switching off just deflates. Nothing plays on first show, nor when
 * the answer arrives ([on] is null until then).
 */
@Composable
fun PopIcon(
    on: Boolean?,
    onIcon: ImageVector,
    offIcon: ImageVector,
    onColor: Color,
    offColor: Color,
    contentDescription: String?,
    size: Dp = 24.dp,
    feels: List<Beat> = Moments.star,
) {
    val motion = LocalSettings.current.motion
    val feel = rememberFeel()
    val scale = remember { Animatable(1f) }
    val turn = remember { Animatable(0f) }
    val sparks = remember { Animatable(1f) }
    val last = remember { arrayOfNulls<Boolean>(1) }
    val tint by animateColorAsState(if (on == true) onColor else offColor, label = "pop")
    LaunchedEffect(on) {
        val before = last[0]
        last[0] = on
        if (on == null || before == null || before == on) return@LaunchedEffect
        if (on) feel.play(feels) else feel.play(Moments.unstar, HapticFeedbackType.SegmentTick)
        if (motion == MotionLevel.OFF) return@LaunchedEffect
        if (on) {
            launch { scale.snapTo(0.55f); scale.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 520f)) }
            launch { turn.snapTo(-0.2f); turn.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 260f)) }
            launch { sparks.snapTo(0f); sparks.animateTo(1f, tween(480)) }
        } else {
            launch { scale.snapTo(0.8f); scale.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 600f)) }
        }
    }
    Icon(
        if (on == true) onIcon else offIcon, contentDescription,
        Modifier.size(size)
            .drawBehind {
                val p = sparks.value
                if (p >= 1f) return@drawBehind
                val c = Offset(this.size.width / 2, this.size.height / 2)
                repeat(8) { k ->
                    val a = k * 2 * PI.toFloat() / 8 + 0.2f
                    val d = this.size.width * (0.45f + 0.65f * p)
                    val r = this.size.width * 0.07f * (1f - p)
                    drawCircle(onColor.copy(alpha = 1f - p), r, c + Offset(cos(a) * d, sin(a) * d))
                }
            }
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value; rotationZ = turn.value * 360f },
        tint = tint,
    )
}
