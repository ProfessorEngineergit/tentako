package io.github.professorengineergit.tentako.ui

import android.content.Context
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
import androidx.compose.ui.platform.LocalConfiguration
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
    /** a finished issue is purple like merged work, red is left for what was turned down */
    fun of(state: ItemState, isPullRequest: Boolean = true) = when (state) {
        ItemState.OPEN -> open
        ItemState.MERGED -> merged
        ItemState.CLOSED -> if (isPullRequest) closed else merged
        ItemState.DRAFT, ItemState.NOT_PLANNED, ItemState.UNKNOWN -> neutral
    }
}

private val LightStates = StateColors(Color(0xFF1A7F37), Color(0xFF8250DF), Color(0xFFCF222E), Color(0xFF59636E))
private val DarkStates = StateColors(Color(0xFF3FB950), Color(0xFFAB7DF8), Color(0xFFF85149), Color(0xFF9198A1))

private val DimmedStates = StateColors(Color(0xFF57AB5A), Color(0xFF986EE2), Color(0xFFE5534B), Color(0xFF909DAB))
private val ContrastDarkStates = StateColors(Color(0xFF26CD4D), Color(0xFFCB9EFF), Color(0xFFFF6A69), Color(0xFFB7BDC8))
private val ContrastLightStates = StateColors(Color(0xFF055D20), Color(0xFF622CBC), Color(0xFFA0111F), Color(0xFF4B535D))
// protanopia and deuteranopia: green becomes blue, red becomes orange
private val ColorblindDarkStates = StateColors(Color(0xFF4493F8), Color(0xFFAB7DF8), Color(0xFFF0883E), Color(0xFF9198A1))
private val ColorblindLightStates = StateColors(Color(0xFF0969DA), Color(0xFF8250DF), Color(0xFFBC4C00), Color(0xFF59636E))
// tritanopia keeps red, green becomes blue
private val TritanDarkStates = StateColors(Color(0xFF4493F8), Color(0xFFAB7DF8), Color(0xFFF85149), Color(0xFF9198A1))
private val TritanLightStates = StateColors(Color(0xFF0969DA), Color(0xFF8250DF), Color(0xFFCF222E), Color(0xFF59636E))

fun stateColors(palette: Palette, dark: Boolean) = when (palette) {
    Palette.GITHUB_DIMMED -> if (dark) DimmedStates else LightStates
    Palette.GITHUB_CONTRAST -> if (dark) ContrastDarkStates else ContrastLightStates
    Palette.GITHUB_COLORBLIND -> if (dark) ColorblindDarkStates else ColorblindLightStates
    Palette.GITHUB_TRITANOPIA -> if (dark) TritanDarkStates else TritanLightStates
    else -> if (dark) DarkStates else LightStates
}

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

private val GitHubDimmed = darkColorScheme(
    primary = Color(0xFF539BF5), onPrimary = Color(0xFF0F2D5C),
    primaryContainer = Color(0xFF1B3A66), onPrimaryContainer = Color(0xFFC6E6FF),
    secondary = Color(0xFF909DAB), onSecondary = Color(0xFF22272E),
    secondaryContainer = Color(0xFF373E47), onSecondaryContainer = Color(0xFFCDD9E5),
    tertiary = Color(0xFF986EE2), tertiaryContainer = Color(0xFF3D2A63), onTertiaryContainer = Color(0xFFE6D6FF),
    background = Color(0xFF22272E), onBackground = Color(0xFFADBAC7),
    surface = Color(0xFF22272E), onSurface = Color(0xFFADBAC7), onSurfaceVariant = Color(0xFF909DAB),
    surfaceVariant = Color(0xFF2D333B),
    surfaceContainerLowest = Color(0xFF1C2128), surfaceContainerLow = Color(0xFF282E36),
    surfaceContainer = Color(0xFF2D333B), surfaceContainerHigh = Color(0xFF333A43), surfaceContainerHighest = Color(0xFF373E47),
    outline = Color(0xFF545D68), outlineVariant = Color(0xFF444C56),
    error = Color(0xFFE5534B),
)

private val GitHubContrastDark = darkColorScheme(
    primary = Color(0xFF71B7FF), onPrimary = Color(0xFF0A0C10),
    primaryContainer = Color(0xFF194FB1), onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFB7BDC8), onSecondary = Color(0xFF0A0C10),
    secondaryContainer = Color(0xFF272B33), onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFFCB9EFF), tertiaryContainer = Color(0xFF4F2A8F), onTertiaryContainer = Color(0xFFFFFFFF),
    background = Color(0xFF0A0C10), onBackground = Color(0xFFF0F3F6),
    surface = Color(0xFF0A0C10), onSurface = Color(0xFFF0F3F6), onSurfaceVariant = Color(0xFFD1D7E0),
    surfaceVariant = Color(0xFF272B33),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF151A21),
    surfaceContainer = Color(0xFF1C2128), surfaceContainerHigh = Color(0xFF272B33), surfaceContainerHighest = Color(0xFF30363F),
    outline = Color(0xFF9EA7B3), outlineVariant = Color(0xFF7A828E),
    error = Color(0xFFFF6A69),
)

private val GitHubContrastLight = lightColorScheme(
    primary = Color(0xFF0349B4), onPrimary = Color.White,
    primaryContainer = Color(0xFFDFF7FF), onPrimaryContainer = Color(0xFF021A4A),
    secondary = Color(0xFF4B535D), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7ECF0), onSecondaryContainer = Color(0xFF0E1116),
    tertiary = Color(0xFF622CBC), tertiaryContainer = Color(0xFFFAF0FE), onTertiaryContainer = Color(0xFF2E1068),
    background = Color.White, onBackground = Color(0xFF0E1116),
    surface = Color.White, onSurface = Color(0xFF0E1116), onSurfaceVariant = Color(0xFF2F3540),
    surfaceVariant = Color(0xFFE7ECF0),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF2F5F8),
    surfaceContainer = Color(0xFFE7ECF0), surfaceContainerHigh = Color(0xFFDDE3E9), surfaceContainerHighest = Color(0xFFD3DAE1),
    outline = Color(0xFF20252C), outlineVariant = Color(0xFF88929D),
    error = Color(0xFFA0111F),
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
    // the wallpaper's colours come with the configuration, looking them up takes dozens of resources
    return remember(context, LocalConfiguration.current, palette, dark) { schemeOf(context, palette, dark) }
}

/** before android 12 there are no wallpaper colours, GitHub's stand in */
internal val Settings.shownPalette: Palette get() = palette.takeIf { it != Palette.WALLPAPER || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S } ?: Palette.GITHUB

internal fun schemeOf(context: Context?, palette: Palette, dark: Boolean): ColorScheme = when {
    palette == Palette.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        requireNotNull(context).let { if (dark) dynamicDarkColorScheme(it) else dynamicLightColorScheme(it) }
    palette == Palette.TENTAKO -> if (dark) TentakoDark else TentakoLight
    palette >= Palette.DRACULA -> editorScheme(palette, dark) ?: if (dark) GitHubDark else GitHubLight
    palette == Palette.GITHUB_DIMMED -> if (dark) GitHubDimmed else GitHubLight
    palette == Palette.GITHUB_CONTRAST -> if (dark) GitHubContrastDark else GitHubContrastLight
    palette == Palette.GITHUB_COLORBLIND || palette == Palette.GITHUB_TRITANOPIA -> {
        val base = if (dark) GitHubDark else GitHubLight
        val st = stateColors(palette, dark)
        base.copy(error = st.closed)
    }
    else -> if (dark) GitHubDark else GitHubLight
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
    // text fields and menus use the smallest, 4 dp looks odd next to round buttons
    CornerStyle.MEDIUM -> Shapes(extraSmall = RoundedCornerShape(12.dp))
    CornerStyle.ROUND -> Shapes(
        extraSmall = RoundedCornerShape(16.dp), small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(20.dp),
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

private fun ColorScheme.onBlack() = copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0B), surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A), surfaceContainerHighest = Color(0xFF222222),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TentakoTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = isDark(settings, isSystemInDarkTheme())
    val base = paletteScheme(settings.palette, dark)
    val black = dark && settings.pureBlack
    val colors = remember(base, settings.accent, dark, black) { base.withAccent(settings.accent, dark).let { if (black) it.onBlack() else it }.legible(dark) }
    val states = remember(settings.palette, dark) { stateColors(settings.palette, dark) }
    val shapes = remember(settings.corners) { shapesFor(settings.corners) }
    // "remove animations" in android also stops the swarm and other endless loops
    val effective = effectiveMotion(settings.motion, systemAnimatorScale())
    val motion = when (effective) {
        MotionLevel.FULL -> MotionScheme.expressive()
        MotionLevel.REDUCED -> MotionScheme.standard()
        MotionLevel.OFF -> NoMotion
    }
    val density = LocalDensity.current
    val scaled = remember(density, settings.textScale) { Density(density.density, density.fontScale * settings.textScale) }
    val haptics = if (settings.haptics) LocalHapticFeedback.current else NoHaptics
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = motion, shapes = shapes) {
        CompositionLocalProvider(
            LocalStateColors provides states,
            LocalSettings provides if (effective == settings.motion) settings else settings.copy(motion = effective),
            LocalDensity provides scaled,
            LocalHapticFeedback provides haptics,
            content = content,
        )
    }
}

// editor themes: background, text, muted text, then three accents and the error colour
private fun editor(dark: Boolean, bg: Long, fg: Long, muted: Long, primary: Long, secondary: Long, tertiary: Long, error: Long): ColorScheme {
    val back = Color(bg); val text = Color(fg); val main = Color(primary); val second = Color(secondary); val third = Color(tertiary)
    fun level(f: Float) = lerp(back, text, f)
    val ink = if (dark) back else Color.White
    val soft = if (dark) 0.7f else 0.82f
    return if (dark) darkColorScheme(
        primary = main, onPrimary = ink, primaryContainer = lerp(main, back, soft), onPrimaryContainer = lerp(main, text, 0.6f),
        secondary = second, onSecondary = ink, secondaryContainer = lerp(second, back, soft), onSecondaryContainer = lerp(second, text, 0.6f),
        tertiary = third, onTertiary = ink, tertiaryContainer = lerp(third, back, soft), onTertiaryContainer = lerp(third, text, 0.6f),
        background = back, onBackground = text, surface = back, onSurface = text, onSurfaceVariant = Color(muted), surfaceVariant = level(0.10f),
        surfaceContainerLowest = level(-0.04f).copy(alpha = 1f).let { lerp(back, Color.Black, 0.3f) }, surfaceContainerLow = level(0.04f),
        surfaceContainer = level(0.07f), surfaceContainerHigh = level(0.10f), surfaceContainerHighest = level(0.14f),
        outline = Color(muted), outlineVariant = level(0.2f), error = Color(error),
    ) else lightColorScheme(
        primary = main, onPrimary = ink, primaryContainer = lerp(main, back, soft), onPrimaryContainer = lerp(main, text, 0.6f),
        secondary = second, onSecondary = ink, secondaryContainer = lerp(second, back, soft), onSecondaryContainer = lerp(second, text, 0.6f),
        tertiary = third, onTertiary = ink, tertiaryContainer = lerp(third, back, soft), onTertiaryContainer = lerp(third, text, 0.6f),
        background = back, onBackground = text, surface = back, onSurface = text, onSurfaceVariant = Color(muted), surfaceVariant = level(0.07f),
        surfaceContainerLowest = Color.White, surfaceContainerLow = level(0.03f),
        surfaceContainer = level(0.06f), surfaceContainerHigh = level(0.09f), surfaceContainerHighest = level(0.12f),
        outline = Color(muted), outlineVariant = level(0.2f), error = Color(error),
    )
}

private fun editorScheme(p: Palette, dark: Boolean): ColorScheme? = when (p) {
    Palette.DRACULA -> if (dark) editor(true, 0xFF282A36, 0xFFF8F8F2, 0xFF9AA5CE, 0xFFBD93F9, 0xFFFF79C6, 0xFF8BE9FD, 0xFFFF5555)
        else editor(false, 0xFFFFFBEB, 0xFF1F1F1F, 0xFF6C664B, 0xFF644AC9, 0xFFA3144D, 0xFF036A96, 0xFFCB3A2A)
    Palette.CATPPUCCIN -> if (dark) editor(true, 0xFF1E1E2E, 0xFFCDD6F4, 0xFFA6ADC8, 0xFFCBA6F7, 0xFF89B4FA, 0xFFF5C2E7, 0xFFF38BA8)
        else editor(false, 0xFFEFF1F5, 0xFF4C4F69, 0xFF6C6F85, 0xFF8839EF, 0xFF1E66F5, 0xFFEA76CB, 0xFFD20F39)
    Palette.CATPPUCCIN_MACCHIATO -> if (dark) editor(true, 0xFF24273A, 0xFFCAD3F5, 0xFFA5ADCB, 0xFFC6A0F6, 0xFF8AADF4, 0xFFF5BDE6, 0xFFED8796)
        else editor(false, 0xFFEFF1F5, 0xFF4C4F69, 0xFF6C6F85, 0xFF8839EF, 0xFF1E66F5, 0xFFEA76CB, 0xFFD20F39)
    Palette.CATPPUCCIN_FRAPPE -> if (dark) editor(true, 0xFF303446, 0xFFC6D0F5, 0xFFA5ADCE, 0xFFCA9EE6, 0xFF8CAAEE, 0xFFF4B8E4, 0xFFE78284)
        else editor(false, 0xFFEFF1F5, 0xFF4C4F69, 0xFF6C6F85, 0xFF8839EF, 0xFF1E66F5, 0xFFEA76CB, 0xFFD20F39)
    Palette.NORD -> if (dark) editor(true, 0xFF2E3440, 0xFFECEFF4, 0xFFAEB7C7, 0xFF88C0D0, 0xFF81A1C1, 0xFFB48EAD, 0xFFBF616A)
        else editor(false, 0xFFECEFF4, 0xFF2E3440, 0xFF4C566A, 0xFF5E81AC, 0xFF4F94A8, 0xFF9A6F94, 0xFFBF616A)
    Palette.GRUVBOX -> if (dark) editor(true, 0xFF282828, 0xFFEBDBB2, 0xFFA89984, 0xFFFE8019, 0xFF8EC07C, 0xFFD3869B, 0xFFFB4934)
        else editor(false, 0xFFFBF1C7, 0xFF3C3836, 0xFF7C6F64, 0xFFAF3A03, 0xFF427B58, 0xFF8F3F71, 0xFF9D0006)
    Palette.SOLARIZED -> if (dark) editor(true, 0xFF002B36, 0xFF93A1A1, 0xFF839496, 0xFF268BD2, 0xFF2AA198, 0xFFD33682, 0xFFDC322F)
        else editor(false, 0xFFFDF6E3, 0xFF586E75, 0xFF657B83, 0xFF268BD2, 0xFF2AA198, 0xFFD33682, 0xFFDC322F)
    Palette.TOKYO_NIGHT -> if (dark) editor(true, 0xFF1A1B26, 0xFFC0CAF5, 0xFF9AA5CE, 0xFF7AA2F7, 0xFFBB9AF7, 0xFF7DCFFF, 0xFFF7768E)
        else editor(false, 0xFFE1E2E7, 0xFF3760BF, 0xFF6172B0, 0xFF2E7DE9, 0xFF9854F1, 0xFF007197, 0xFFF52A65)
    Palette.ROSE_PINE -> if (dark) editor(true, 0xFF191724, 0xFFE0DEF4, 0xFF908CAA, 0xFFC4A7E7, 0xFFEBBCBA, 0xFF9CCFD8, 0xFFEB6F92)
        else editor(false, 0xFFFAF4ED, 0xFF575279, 0xFF797593, 0xFF907AA9, 0xFFD7827E, 0xFF56949F, 0xFFB4637A)
    Palette.ONE -> if (dark) editor(true, 0xFF282C34, 0xFFABB2BF, 0xFF8B93A3, 0xFF61AFEF, 0xFFC678DD, 0xFF98C379, 0xFFE06C75)
        else editor(false, 0xFFFAFAFA, 0xFF383A42, 0xFF696C77, 0xFF4078F2, 0xFFA626A4, 0xFF50A14F, 0xFFE45649)
    // the classic one has no light side, that is the one of its successor
    Palette.MONOKAI -> if (dark) editor(true, 0xFF272822, 0xFFF8F8F2, 0xFFB0AC98, 0xFFA6E22E, 0xFF66D9EF, 0xFFAE81FF, 0xFFF92672)
        else editor(false, 0xFFFAF4F2, 0xFF29242A, 0xFF706B6E, 0xFF269D69, 0xFF1C8CA8, 0xFF7058BE, 0xFFE14775)
    else -> null
}
