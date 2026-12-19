package io.github.professorengineergit.tentako.ui

import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Accent
import io.github.professorengineergit.tentako.data.CornerStyle
import io.github.professorengineergit.tentako.data.MotionLevel
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.data.Settings
import io.github.professorengineergit.tentako.data.ThemeMode
import io.github.professorengineergit.tentako.data.effectiveMotion

/** match the website's open/merged/closed */
data class StateColors(val open: Color, val merged: Color, val closed: Color, val neutral: Color) {
    fun of(state: ItemState) = when (state) {
        ItemState.OPEN -> open
        ItemState.MERGED -> merged
        ItemState.CLOSED -> closed
        ItemState.DRAFT, ItemState.NOT_PLANNED, ItemState.UNKNOWN -> neutral
    }
}

private val LightStates = StateColors(Color(0xFF1A7F37), Color(0xFF8250DF), Color(0xFFCF222E), Color(0xFF59636E))
private val DarkStates = StateColors(Color(0xFF3FB950), Color(0xFFAB7DF8), Color(0xFFF85149), Color(0xFF9198A1))

val LocalStateColors = staticCompositionLocalOf { LightStates }
val LocalSettings = staticCompositionLocalOf { Settings() }

private val GitHubLight = lightColorScheme(
    primary = Color(0xFF0969DA), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDF4FF), onPrimaryContainer = Color(0xFF0A3069),
    secondary = Color(0xFF59636E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAEEF2), onSecondaryContainer = Color(0xFF1F2328),
    tertiary = Color(0xFF8250DF), tertiaryContainer = Color(0xFFFBEFFF), onTertiaryContainer = Color(0xFF3E1F79),
    background = Color.White, onBackground = Color(0xFF1F2328),
    surface = Color.White, onSurface = Color(0xFF1F2328), onSurfaceVariant = Color(0xFF59636E),
    surfaceVariant = Color(0xFFF0F3F6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F8FA),
    surfaceContainer = Color(0xFFF0F3F6), surfaceContainerHigh = Color(0xFFEAEEF2), surfaceContainerHighest = Color(0xFFE6EAEF),
    outline = Color(0xFFD1D9E0), outlineVariant = Color(0xFFE1E6EB),
    error = Color(0xFFCF222E),
)

private val GitHubDark = darkColorScheme(
    primary = Color(0xFF4493F8), onPrimary = Color(0xFF051D4D),
    primaryContainer = Color(0xFF0C2D6B), onPrimaryContainer = Color(0xFFCAE8FF),
    secondary = Color(0xFF9198A1), onSecondary = Color(0xFF0D1117),
    secondaryContainer = Color(0xFF262C36), onSecondaryContainer = Color(0xFFF0F6FC),
    tertiary = Color(0xFFAB7DF8), tertiaryContainer = Color(0xFF3C1E70), onTertiaryContainer = Color(0xFFEBDCFF),
    background = Color(0xFF0D1117), onBackground = Color(0xFFF0F6FC),
    surface = Color(0xFF0D1117), onSurface = Color(0xFFF0F6FC), onSurfaceVariant = Color(0xFF9198A1),
    surfaceVariant = Color(0xFF212830),
    surfaceContainerLowest = Color(0xFF010409), surfaceContainerLow = Color(0xFF151B23),
    surfaceContainer = Color(0xFF1A2029), surfaceContainerHigh = Color(0xFF212830), surfaceContainerHighest = Color(0xFF262C36),
    outline = Color(0xFF3D444D), outlineVariant = Color(0xFF2F353D),
    error = Color(0xFFF85149),
)

private val TentakoLight = lightColorScheme(
    primary = Color(0xFF4B3FBF), primaryContainer = Color(0xFFE3DFFF), onPrimaryContainer = Color(0xFF140067),
    secondary = Color(0xFF00696E), secondaryContainer = Color(0xFF9CF0F5), onSecondaryContainer = Color(0xFF002022),
    tertiary = Color(0xFF7D5260), tertiaryContainer = Color(0xFFFFD8E4), onTertiaryContainer = Color(0xFF31111D),
)

private val TentakoDark = darkColorScheme(
    primary = Color(0xFFC4BFFF), onPrimary = Color(0xFF25129A), primaryContainer = Color(0xFF3A2DA8),
    onPrimaryContainer = Color(0xFFE3DFFF), secondary = Color(0xFF4CD9E0), secondaryContainer = Color(0xFF004F53),
    tertiary = Color(0xFFEFB8C8), tertiaryContainer = Color(0xFF633B48),
)

fun isDark(settings: Settings, system: Boolean) = when (settings.theme) {
    ThemeMode.SYSTEM -> system
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** no accent; also used for the settings previews */
@Composable
fun paletteScheme(palette: Palette, dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return when {
        palette == Palette.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        palette == Palette.TENTAKO -> if (dark) TentakoDark else TentakoLight
        else -> if (dark) GitHubDark else GitHubLight
    }
}

/** readable text on it, soft container */
fun ColorScheme.withAccent(accent: Accent, dark: Boolean): ColorScheme {
    if (accent == Accent.PALETTE) return this
    val main = Color(if (dark) accent.dark else accent.light)
    val surface = if (dark) Color.Black else Color.White
    val container = lerp(main, surface, if (dark) 0.6f else 0.82f)
    val ink = if (dark) Color(0xFF0D1117) else Color.White
    return copy(
        primary = main, onPrimary = ink,
        primaryContainer = container, onPrimaryContainer = lerp(main, if (dark) Color.White else Color.Black, 0.55f),
        surfaceTint = main, inversePrimary = lerp(main, surface, 0.4f),
    )
}

/** MEDIUM is Material's own scale */
fun shapesFor(style: CornerStyle): Shapes = when (style) {
    CornerStyle.SHARP -> Shapes(
        extraSmall = RoundedCornerShape(2.dp), small = RoundedCornerShape(4.dp), medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(8.dp), extraLarge = RoundedCornerShape(12.dp),
    )
    CornerStyle.MEDIUM -> Shapes()
    CornerStyle.ROUND -> Shapes(
        extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(36.dp),
    )
}

fun groupCorner(style: CornerStyle) = when (style) {
    CornerStyle.SHARP -> 8.dp
    CornerStyle.MEDIUM -> 24.dp
    CornerStyle.ROUND -> 32.dp
}

/** everything jumps to its end */
private object NoMotion : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

/** when haptics are off */
private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/** 0 when animations are removed in accessibility settings */
@Composable
fun systemAnimatorScale(): Float {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        runCatching { AndroidSettings.Global.getFloat(resolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TentakoTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = isDark(settings, isSystemInDarkTheme())
    var colors: ColorScheme = paletteScheme(settings.palette, dark).withAccent(settings.accent, dark)
    if (dark && settings.pureBlack) {
        colors = colors.copy(
            background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0B0B0B), surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1A1A1A), surfaceContainerHighest = Color(0xFF222222),
        )
    }
    val motion = when (effectiveMotion(settings.motion, systemAnimatorScale())) {
        MotionLevel.FULL -> MotionScheme.expressive()
        MotionLevel.REDUCED -> MotionScheme.standard()
        MotionLevel.OFF -> NoMotion
    }
    val density = LocalDensity.current
    val scaled = remember(density, settings.textScale) { Density(density.density, density.fontScale * settings.textScale) }
    val haptics = if (settings.haptics) LocalHapticFeedback.current else NoHaptics
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = motion, shapes = shapesFor(settings.corners)) {
        CompositionLocalProvider(
            LocalStateColors provides if (dark) DarkStates else LightStates,
            LocalSettings provides settings,
            LocalDensity provides scaled,
            LocalHapticFeedback provides haptics,
            content = content,
        )
    }
}
