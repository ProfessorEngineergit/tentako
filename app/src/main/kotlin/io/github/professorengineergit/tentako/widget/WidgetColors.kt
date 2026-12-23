package io.github.professorengineergit.tentako.widget

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.glance.color.ColorProviders as GlanceColors
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Palette
import io.github.professorengineergit.tentako.ui.stateColors
import androidx.glance.color.ColorProvider as DayNight

internal object WidgetColors {
    private val githubLight = lightColorScheme(
        primary = Color(0xFF0969DA), onPrimary = Color.White, primaryContainer = Color(0xFFDDF4FF),
        onPrimaryContainer = Color(0xFF0A3069), secondaryContainer = Color(0xFFEAEEF2),
        surface = Color.White, onSurface = Color(0xFF1F2328), onSurfaceVariant = Color(0xFF59636E),
        surfaceVariant = Color(0xFFF6F8FA), background = Color.White, surfaceContainer = Color(0xFFF6F8FA),
    )
    private val githubDark = darkColorScheme(
        primary = Color(0xFF4493F8), onPrimary = Color(0xFF051D4D), primaryContainer = Color(0xFF0C2D6B),
        onPrimaryContainer = Color(0xFFCAE8FF), secondaryContainer = Color(0xFF262C36),
        surface = Color(0xFF151B23), onSurface = Color(0xFFF0F6FC), onSurfaceVariant = Color(0xFF9198A1),
        surfaceVariant = Color(0xFF212830), background = Color(0xFF0D1117), surfaceContainer = Color(0xFF0D1117),
    )

    /** no wallpaper colours before 12 */
    val fallback = ColorProviders(light = githubLight, dark = githubDark)

    /** from GitHub's Primer palette */
    fun accentColors(accent: Accent): Pair<Color, Color>? = when (accent) {
        Accent.WALLPAPER, Accent.MONO -> null
        Accent.GITHUB -> Color(0xFF0969DA) to Color(0xFF4493F8)
        Accent.GREEN -> Color(0xFF1A7F37) to Color(0xFF3FB950)
        Accent.PURPLE -> Color(0xFF8250DF) to Color(0xFFAB7DF8)
        Accent.ORANGE -> Color(0xFFBC4C00) to Color(0xFFF0883E)
        Accent.PINK -> Color(0xFFBF3989) to Color(0xFFDB61A2)
    }

    private fun base(context: Context): Pair<ColorScheme, ColorScheme> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicLightColorScheme(context) to dynamicDarkColorScheme(context)
        else githubLight to githubDark

    private fun ColorScheme.withAccent(accent: Accent, dark: Boolean): ColorScheme {
        val color = if (accent == Accent.MONO) onSurface else accentColors(accent)?.let { if (dark) it.second else it.first } ?: return this
        val onColor = readableOn(color, dark = Color.Black)
        return copy(
            primary = color, onPrimary = onColor,
            primaryContainer = lerp(surface, color, if (dark) 0.3f else 0.16f),
            onPrimaryContainer = if (dark) lerp(color, Color.White, 0.6f) else lerp(color, Color.Black, 0.45f),
        )
    }

    /** also used for builder previews */
    fun schemes(context: Context, style: WidgetStyle): Pair<ColorScheme, ColorScheme> {
        val (light, dark) = base(context)
        return light.withAccent(style.accent, false) to dark.withAccent(style.accent, true)
    }

    fun providers(context: Context, style: WidgetStyle): GlanceColors {
        val (light, dark) = schemes(context, style)
        return when (style.theme) {
            ThemeMode.SYSTEM -> ColorProviders(light = light, dark = dark)
            ThemeMode.LIGHT -> ColorProviders(light)
            ThemeMode.DARK -> ColorProviders(dark)
        }
    }

    private fun backdropColor(scheme: ColorScheme, backdrop: Backdrop): Color = when (backdrop) {
        Backdrop.SURFACE -> scheme.surfaceContainer
        Backdrop.TONAL -> scheme.secondaryContainer
        Backdrop.ACCENT -> scheme.primaryContainer
        Backdrop.TRANSPARENT -> Color.Transparent
    }

    /** null when there is none */
    fun background(context: Context, style: WidgetStyle): ColorProvider? {
        if (style.backdrop == Backdrop.TRANSPARENT || style.opacity <= 0) return null
        val alpha = style.opacity / 100f
        return pick(context, style) { backdropColor(it, style.backdrop).copy(alpha = alpha) }
    }

    /** for text right on a coloured background. measured, some phones have the same colour for both. null = the usual one */
    fun ink(context: Context, style: WidgetStyle): ColorProvider? {
        if (style.opacity < 60 || (style.backdrop != Backdrop.ACCENT && style.backdrop != Backdrop.TONAL)) return null
        return pick(context, style) { inkOn(backdropColor(it, style.backdrop), if (style.backdrop == Backdrop.ACCENT) it.onPrimaryContainer else it.onSecondaryContainer) }
    }

    /** solid on solid, slightly translucent on translucent */
    fun card(context: Context, style: WidgetStyle): ColorProvider {
        val alpha = if (style.backdrop == Backdrop.TRANSPARENT || style.opacity < 60) 0.82f else 1f
        return pick(context, style) { (if (style.backdrop == Backdrop.SURFACE) it.surface else it.surfaceContainerLowest).copy(alpha = alpha) }
    }

    private fun pick(context: Context, style: WidgetStyle, color: (ColorScheme) -> Color): ColorProvider {
        val (light, dark) = schemes(context, style)
        return when (style.theme) {
            ThemeMode.SYSTEM -> DayNight(day = color(light), night = color(dark))
            ThemeMode.LIGHT -> androidx.glance.unit.ColorProvider(color(light))
            ThemeMode.DARK -> androidx.glance.unit.ColorProvider(color(dark))
        }
    }

    /** the app has no colour of its own for this, same as its runs list */
    private val amber = Color(0xFF9A6700) to Color(0xFFD29922)

    /** the widget's own light or dark theme wins over the phone's */
    private fun themed(colors: Pair<Color, Color>, theme: ThemeMode): ColorProvider = when (theme) {
        ThemeMode.SYSTEM -> DayNight(day = colors.first, night = colors.second)
        ThemeMode.LIGHT -> androidx.glance.unit.ColorProvider(colors.first)
        ThemeMode.DARK -> androidx.glance.unit.ColorProvider(colors.second)
    }

    fun state(state: ItemState?, pull: Boolean, theme: ThemeMode, palette: Palette): ColorProvider =
        themed(stateTint(state, pull, palette, dark = false) to stateTint(state, pull, palette, dark = true), theme)

    fun ci(state: CiState, theme: ThemeMode, palette: Palette): ColorProvider {
        fun of(dark: Boolean) = stateColors(palette, dark).let {
            when (state) {
                CiState.SUCCESS -> it.open
                CiState.FAILURE -> it.closed
                CiState.RUNNING, CiState.QUEUED, CiState.APPROVAL -> if (dark) amber.second else amber.first
                CiState.CANCELLED, CiState.SKIPPED, CiState.NEUTRAL -> it.neutral
            }
        }
        return themed(of(dark = false) to of(dark = true), theme)
    }

    fun label(hex: String): Pair<ColorProvider, ColorProvider> {
        val color = runCatching { Color(0xFF000000 or hex.removePrefix("#").take(6).toLong(16)) }.getOrDefault(Color.Gray)
        val text = readableOn(color, dark = Color(0xFF1F2328))
        return androidx.glance.unit.ColorProvider(color) to androidx.glance.unit.ColorProvider(text)
    }
}

/** the app's colours, so its palettes for colour blindness count here too. A finished issue is purple like a merge */
internal fun stateTint(state: ItemState?, pull: Boolean, palette: Palette, dark: Boolean): Color {
    val colors = stateColors(palette, dark)
    return if (state == ItemState.CLOSED && !pull) colors.merged else colors.of(state ?: ItemState.UNKNOWN)
}

private fun contrast(a: Color, b: Color): Float {
    val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
    return (high + 0.05f) / (low + 0.05f)
}

/** [wanted] when it can be read there */
internal fun inkOn(background: Color, wanted: Color): Color = if (contrast(wanted, background) >= 4.5f) wanted else readableOn(background, dark = Color.Black)

/** white or [dark], whichever is easier to read on [background] */
internal fun readableOn(background: Color, dark: Color): Color = if (contrast(dark, background) >= contrast(Color.White, background)) dark else Color.White
