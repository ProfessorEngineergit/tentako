package io.github.professorengineergit.tentako.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigTest {
    @Test fun settingsSurviveARoundTrip() {
        val config = WidgetConfig(
            style = WidgetStyle(textScale = 1.15f, density = Density.COMPACT, corners = 12, backdrop = Backdrop.TONAL, opacity = 80, accent = Accent.PURPLE, theme = ThemeMode.DARK, title = "Mine"),
            fields = setOf(Field.REPO, Field.LABELS),
            rows = 5,
            refreshMinutes = 30,
            headerTap = Tap.REFRESH,
            bodyTap = Tap.CONFIGURE,
            unreadOnly = false,
            filters = setOf(InboxFilter.MENTION),
            pulls = PullsScope.CREATED,
            repos = listOf("octo/hello"),
            searchType = SearchType.REPOSITORIES,
            query = "user:@me",
            actions = listOf(QuickAction.SEARCH, QuickAction.INBOX),
            issueRepo = "octo/hello",
        )
        val text = WidgetStore.encodeSettings(mapOf(7 to config))
        assertEquals(mapOf(7 to config), WidgetStore.decodeSettings(text))
    }

    @Test fun defaultsAreNotWrittenAndMissingKeysTakeDefaults() {
        assertEquals("""{"3":{}}""", WidgetStore.encodeSettings(mapOf(3 to WidgetConfig())))
        assertEquals(mapOf(3 to WidgetConfig()), WidgetStore.decodeSettings("""{"3":{}}"""))
    }

    @Test fun unknownKeysFromNewerVersionsAreIgnored() {
        val decoded = WidgetStore.decodeSettings("""{"1":{"rows":4,"sparkles":true,"style":{"glow":1}}}""")
        assertEquals(4, decoded[1]?.rows)
    }

    @Test fun graphSettingsKeepTheirOldShape() {
        val old = """{"5":{"logins":["","octocat"],"weeks":12,"colors":"MONOCHROME"}}"""
        val decoded = WidgetStore.decodeGraph(old)[5]!!
        assertEquals(listOf("", "octocat"), decoded.logins)
        assertEquals(12, decoded.weeks)
        assertEquals(GraphColors.MONOCHROME, decoded.colors)
        assertEquals(mapOf(5 to decoded), WidgetStore.decodeGraph(WidgetStore.encodeGraph(mapOf(5 to decoded))))
    }

    @Test fun normalizingKeepsValuesInRange() {
        val wild = WidgetConfig(
            style = WidgetStyle(textScale = 4f, corners = 99, opacity = 140, title = "  " + "x".repeat(80)),
            rows = 300,
            refreshMinutes = 7,
            repos = listOf("octo/hello", "OCTO/hello", "not a repo", "a/b"),
            query = "  is:open  ",
            actions = listOf(QuickAction.INBOX, QuickAction.INBOX, QuickAction.SEARCH),
            issueRepo = "../etc",
        ).normalized()
        assertEquals(WidgetStyle.MAX_SCALE, wild.style.textScale)
        assertEquals(WidgetStyle.MAX_CORNERS, wild.style.corners)
        assertEquals(100, wild.style.opacity)
        assertEquals(WidgetStyle.MAX_TITLE, wild.style.title.length)
        assertEquals(WidgetConfig.MAX_ROWS, wild.rows)
        assertEquals(15, wild.refreshMinutes)
        assertEquals(listOf("octo/hello", "a/b"), wild.repos)
        assertEquals("is:open", wild.query)
        assertEquals(listOf(QuickAction.INBOX, QuickAction.SEARCH), wild.actions)
        assertEquals("", wild.issueRepo)
    }

    @Test fun systemCornersSurviveNormalizing() {
        assertEquals(WidgetStyle.SYSTEM_CORNERS, WidgetStyle().normalized().corners)
    }

    @Test fun onlyThePlainLookFollowsTheWallpaperLive() {
        assertTrue(WidgetStyle().isSystemLook)
        assertFalse(WidgetStyle(opacity = 90).isSystemLook)
        assertFalse(WidgetStyle(theme = ThemeMode.DARK).isSystemLook)
        assertFalse(WidgetStyle(accent = Accent.GREEN).isSystemLook)
    }

    @Test fun kindsStartSensibly() {
        assertTrue(WidgetConfig.defaultFor(WidgetKind.SEARCH).query.isNotBlank())
        assertFalse(WidgetConfig.defaultFor(WidgetKind.ACTIONS).style.showHeader)
        assertEquals(Backdrop.ACCENT, WidgetConfig.defaultFor(WidgetKind.BADGE).style.backdrop)
        assertTrue(WidgetKind.CI.needsSetup)
        assertFalse(WidgetKind.INBOX.needsSetup)
    }

    @Test fun whatIsWrittenButNotAddedCounts() {
        assertEquals("octo/ink", typedRepository(" https://github.com/octo/ink/ ", emptyList()))
        assertNull(typedRepository("Octo/Ink", listOf("octo/ink")))
        assertNull(typedRepository("octo", emptyList()))
        assertEquals("coral", typedLogin("@coral", listOf(GraphConfig.ME)))
        assertNull(typedLogin("Coral", listOf("coral")))
        assertNull(typedLogin("", emptyList()))
    }

    @Test fun suggestionsAreNewAndFitTheText() {
        val known = listOf("octo/ink", "octo/reef", "Octo/Ink", "coral/kelp")
        assertEquals(listOf("octo/ink", "coral/kelp"), suggestedRepos(known, listOf("Octo/Reef"), ""))
        assertEquals(listOf("coral/kelp"), suggestedRepos(known, emptyList(), "KEL"))
        assertEquals(emptyList<String>(), suggestedRepos(known, emptyList(), "octo/ink"))
    }
}
