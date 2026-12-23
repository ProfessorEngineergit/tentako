package io.github.professorengineergit.tentako.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** what WCAG asks for text */
const val READABLE = 4.5f

/** WCAG contrast, 1..21 */
fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return if (x > y) x / y else y / x
}

/** black or white, whichever reads better on this */
fun inkOn(color: Color): Color = if (contrast(Color.Black, color) >= contrast(Color.White, color)) Color.Black else Color.White

/** as it is when it can be read on [back], otherwise only as much lighter or darker as it takes */
fun Color.readableOn(back: Color): Color {
    if (contrast(this, back) >= READABLE) return this
    val ink = inkOn(back)
    for (step in 1..20) lerp(this, ink, step / 20f).let { if (contrast(it, back) >= READABLE) return it }
    return ink
}

/** Some phones hand out glaring containers. They lie behind text, so they step back towards the page. */
private fun Color.calmOn(surface: Color, dark: Boolean): Color {
    val loud = if (dark) luminance() > 0.18f else luminance() < 0.45f
    return if (loud) lerp(this, surface, 0.7f) else this
}

/** colours from the wallpaper and the accents are not ours, this makes sure every text on them can be read */
internal fun ColorScheme.legible(dark: Boolean): ColorScheme {
    val main = primary.readableOn(surface)
    val first = primaryContainer.calmOn(surface, dark)
    val second = secondaryContainer.calmOn(surface, dark)
    val third = tertiaryContainer.calmOn(surface, dark)
    return copy(
        primaryContainer = first, onPrimaryContainer = onPrimaryContainer.readableOn(first),
        secondaryContainer = second, onSecondaryContainer = onSecondaryContainer.readableOn(second),
        tertiaryContainer = third, onTertiaryContainer = onTertiaryContainer.readableOn(third),
        primary = main, onPrimary = onPrimary.readableOn(main), onSecondary = onSecondary.readableOn(secondary), onTertiary = onTertiary.readableOn(tertiary),
        onSurfaceVariant = onSurfaceVariant.readableOn(surfaceContainerHigh),
        error = error.readableOn(surface),
    )
}
