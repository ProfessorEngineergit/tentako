package io.github.professorengineergit.tentako.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.data.MotionLevel

/** FULL = springs, REDUCED = short fades, OFF = nothing. No bounce on content people read */
object Motion {
    /** lively but settles fast */
    private val screenSpring = spring<IntOffset>(dampingRatio = 1f, stiffness = 500f)
    private val fadeSpring = spring<Float>(stiffness = Spring.StiffnessMediumLow)
    private val scaleSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
    private val quickFade = tween<Float>(140)
    val sizeSpring = spring(dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = IntSize.VisibilityThreshold)

    /** [forward] = new tab is further right */
    fun tabs(level: MotionLevel, forward: Boolean): ContentTransform = when (level) {
        MotionLevel.OFF -> none()
        MotionLevel.REDUCED -> fadeIn(quickFade) togetherWith fadeOut(quickFade)
        MotionLevel.FULL -> {
            val shift = { width: Int -> (width / 10) * if (forward) 1 else -1 }
            (slideInHorizontally(screenSpring) { shift(it) } + fadeIn(fadeSpring)) togetherWith
                (slideOutHorizontally(screenSpring) { -shift(it) } + fadeOut(tween(90)))
        }
    }

    /** with a shared element the container transform does the work, screens just fade */
    fun push(level: MotionLevel, shared: Boolean): ContentTransform = when (level) {
        MotionLevel.OFF -> none()
        MotionLevel.REDUCED -> fadeIn(quickFade) togetherWith fadeOut(quickFade)
        MotionLevel.FULL -> if (shared) {
            fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120))
        } else {
            (slideInHorizontally(screenSpring) { it / 12 } + fadeIn(tween(180))) togetherWith
                (slideOutHorizontally(screenSpring) { -it / 24 } + fadeOut(tween(100)))
        }
    }

    fun pop(level: MotionLevel, shared: Boolean): ContentTransform = when (level) {
        MotionLevel.OFF -> none()
        MotionLevel.REDUCED -> fadeIn(quickFade) togetherWith fadeOut(quickFade)
        MotionLevel.FULL -> if (shared) {
            fadeIn(tween(200)) togetherWith fadeOut(tween(160))
        } else {
            (slideInHorizontally(screenSpring) { -it / 24 } + fadeIn(tween(160))) togetherWith
                (slideOutHorizontally(screenSpring) { it / 12 } + fadeOut(tween(120)))
        }
    }

    fun swap(level: MotionLevel): ContentTransform = when (level) {
        MotionLevel.OFF -> none()
        MotionLevel.REDUCED -> fadeIn(quickFade) togetherWith fadeOut(quickFade)
        MotionLevel.FULL -> (fadeIn(tween(200, delayMillis = 40)) + scaleIn(scaleSpring, initialScale = 0.98f)) togetherWith fadeOut(tween(100))
    }

    private fun none() = EnterTransition.None togetherWith ExitTransition.None

    fun itemPlacement(level: MotionLevel): FiniteAnimationSpec<IntOffset>? = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = 0.8f, stiffness = 500f, visibilityThreshold = IntOffset(1, 1))
        MotionLevel.REDUCED -> tween(150)
        MotionLevel.OFF -> null
    }

    fun itemFade(level: MotionLevel): FiniteAnimationSpec<Float>? = when (level) {
        MotionLevel.FULL -> spring(stiffness = Spring.StiffnessMediumLow)
        MotionLevel.REDUCED -> tween(120)
        MotionLevel.OFF -> null
    }

    /** may overshoot a little */
    fun <T> bouncy(level: MotionLevel): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(dampingRatio = 0.5f, stiffness = 600f)
        MotionLevel.REDUCED -> tween(120)
        MotionLevel.OFF -> tween(0)
    }

    fun threadKey(repository: String, number: Int) = "thread:$repository#$number"
}

private object ContainerBounds : BoundsTransform {
    override fun createAnimationSpec(initialBounds: Rect, targetBounds: Rect): FiniteAnimationSpec<Rect> =
        spring(dampingRatio = 0.9f, stiffness = 380f, visibilityThreshold = Rect.VisibilityThreshold)
}

/** only present while screens animate as a whole */
@OptIn(ExperimentalSharedTransitionApi::class)
class SharedScopes(val transition: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

val LocalSharedScopes = compositionLocalOf<SharedScopes?> { null }

/** row -> screen container transform. No-op without shared scopes (two panes, reduced motion) */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.containerTransform(key: String?): Modifier {
    val scopes = LocalSharedScopes.current ?: return this
    if (key == null) return this
    return with(scopes.transition) {
        this@containerTransform.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = scopes.visibility,
            enter = fadeIn(tween(200, delayMillis = 60)),
            exit = fadeOut(tween(100)),
            boundsTransform = ContainerBounds,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(16.dp)),
        )
    }
}
