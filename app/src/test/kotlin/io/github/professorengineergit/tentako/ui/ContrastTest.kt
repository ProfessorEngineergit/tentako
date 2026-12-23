package io.github.professorengineergit.tentako.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.Accent
import io.github.professorengineergit.tentako.data.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    private fun readable(what: String, text: Color, back: Color) =
        assertTrue("$what: ${contrast(text, back)}", contrast(text, back) >= READABLE - 0.01f)

    private fun check(name: String, c: ColorScheme) {
        readable("$name primary", c.onPrimary, c.primary)
        readable("$name primaryContainer", c.onPrimaryContainer, c.primaryContainer)
        readable("$name secondaryContainer", c.onSecondaryContainer, c.secondaryContainer)
        readable("$name tertiaryContainer", c.onTertiaryContainer, c.tertiaryContainer)
        readable("$name quiet text", c.onSurfaceVariant, c.surfaceContainerHigh)
        readable("$name link", c.primary, c.surface)
    }

    @Test fun everyPaletteAndAccentCanBeRead() {
        for (palette in Palette.entries.filter { it != Palette.WALLPAPER }) for (dark in listOf(true, false)) for (accent in Accent.entries)
            check("$palette dark=$dark $accent", schemeOf(null, palette, dark).withAccent(accent, dark).legible(dark))
    }

    @Test fun pillsCanBeRead() {
        for (palette in Palette.entries) for (dark in listOf(true, false)) for (state in ItemState.entries) for (pull in listOf(true, false))
            stateColors(palette, dark).of(state, pull).let { readable("$palette dark=$dark $state", inkOn(it), it) }
    }

    // what one phone made of a dark wallpaper
    @Test fun glaringContainersStepBack() {
        val loud = darkColorScheme(
            surface = Color(0xFF001113), secondaryContainer = Color(0xFF00FBFD), onSecondaryContainer = Color(0xFF00696E), primary = Color(0xFF6FF6FA),
        )
        val calm = loud.legible(dark = true)
        assertTrue(calm.secondaryContainer.luminance() < 0.18f)
        check("wallpaper", calm)
    }

    @Test fun finishedIssuesAreNotRed() {
        val c = stateColors(Palette.GITHUB, true)
        assertEquals(c.merged, c.of(ItemState.CLOSED, isPullRequest = false))
        assertEquals(c.closed, c.of(ItemState.CLOSED, isPullRequest = true))
        assertNotEquals(c.closed, c.of(ItemState.NOT_PLANNED, isPullRequest = false))
    }
}
