package io.github.professorengineergit.tentako.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** a row that search doesn't know, or a hit without a row, fails here */
class SettingsIndexTest {
    private val source = listOf("SettingsPages.kt", "SettingsMore.kt", "SettingsWidgets.kt", "SettingsWinter.kt").joinToString("\n") {
        File("src/main/kotlin/io/github/professorengineergit/tentako/ui/$it").readText()
    }
    private val rows = Regex("""row\("([A-Za-z_]+)"\)""").findAll(source).map { it.groupValues[1] }.toSet()
    private val spots = Page.entries.flatMap { spots(it) }.map { it.key }.toSet()

    /** nothing to look for: they only say something, or belong to the row next to them */
    private val quiet = setOf("account", "status_permission", "swipeLookReset", "releases_none", "widgets_none", "translateWith", "translateInto", "translateGet")

    /** one per entry of an enum */
    private fun many(key: String) = key.startsWith("reason_") || key.startsWith("widget_") || key.startsWith("winter_") || (key.startsWith("channel_") && key != "channel_releases")

    @Test fun everyRowIsFound() = assertEquals(emptySet<String>(), rows - spots - quiet)

    // the sign-out button stands below the rows
    @Test fun everyHitHasItsRow() = assertEquals(setOf("signOut"), spots.filterNot(::many).toSet() - rows)
}
