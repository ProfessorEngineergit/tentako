package io.github.professorengineergit.tentako.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabsTest {
    @Test
    fun savedOrderSurvivesARoundTrip() {
        val tabs = listOf(TabId.PULLS, TabId.INBOX, TabId.ACTIONS)
        assertEquals(tabs, Tabs.decode(Tabs.encode(tabs)))
    }

    @Test
    fun nothingSavedMeansTheDefault() {
        assertEquals(Tabs.DEFAULT, Tabs.decode(null))
        assertEquals(Tabs.DEFAULT, Tabs.decode(""))
        assertEquals(Tabs.DEFAULT, Tabs.decode("GONE,ALSO_GONE"))
    }

    @Test
    fun decodeSkipsUnknownRepeatedAndUnchoosable() {
        assertEquals(listOf(TabId.WORK, TabId.INBOX), Tabs.decode("WORK, OLD_TAB,INBOX,WORK,DASHBOARD"))
    }

    @Test
    fun encodeLeavesOutTheDashboard() {
        assertEquals("INBOX,YOU", Tabs.encode(listOf(TabId.DASHBOARD, TabId.INBOX, TabId.YOU, TabId.INBOX)))
    }

    @Test
    fun moveStaysInsideTheList() {
        val tabs = listOf(TabId.INBOX, TabId.WORK, TabId.YOU)
        assertEquals(listOf(TabId.WORK, TabId.INBOX, TabId.YOU), Tabs.move(tabs, TabId.WORK, -1))
        assertEquals(listOf(TabId.INBOX, TabId.YOU, TabId.WORK), Tabs.move(tabs, TabId.WORK, 1))
        assertEquals(tabs, Tabs.move(tabs, TabId.INBOX, -1))
        assertEquals(tabs, Tabs.move(tabs, TabId.YOU, 1))
        assertEquals(tabs, Tabs.move(tabs, TabId.PULLS, 1))
    }

    @Test
    fun toggleAddsAtTheEndAndKeepsOneTab() {
        assertEquals(listOf(TabId.INBOX, TabId.PULLS), Tabs.toggle(listOf(TabId.INBOX), TabId.PULLS))
        assertEquals(listOf(TabId.INBOX), Tabs.toggle(listOf(TabId.INBOX, TabId.PULLS), TabId.PULLS))
        assertEquals(listOf(TabId.INBOX), Tabs.toggle(listOf(TabId.INBOX), TabId.INBOX))
        assertEquals(listOf(TabId.INBOX), Tabs.toggle(listOf(TabId.INBOX), TabId.DASHBOARD))
    }

    @Test
    fun aFullBarTakesNoMoreTabs() {
        val full = Tabs.CHOOSABLE.take(Tabs.MAX)
        assertEquals(full, Tabs.toggle(full, Tabs.CHOOSABLE.last()))
        assertEquals(full.dropLast(1), Tabs.toggle(full, full.last()))
    }

    @Test
    fun lowMeansShortNotWide() {
        assertTrue(WindowShape(860, 390).low)
        assertTrue(WindowShape(412, 400).low)
        assertFalse(WindowShape(360, 780).low)
        assertFalse(WindowShape(1280, 760).low)
    }

    @Test
    fun onlyATabletOnItsSideGetsLarger() {
        assertTrue(WindowShape(1280, 760).wide)
        assertTrue(WindowShape(1113, 660).wide)
        for (shape in listOf(WindowShape(800, 1240), WindowShape(411, 850), WindowShape(891, 380), WindowShape(840, 760))) {
            assertFalse(shape.wide)
            assertEquals(1f, Tabs.zoom(shape))
        }
        assertEquals(1.15f, Tabs.zoom(WindowShape(1280, 760)))
    }

    @Test
    fun maintainerLayoutStartsOnTheDashboard() {
        val chosen = listOf(TabId.INBOX, TabId.PULLS)
        assertEquals(listOf(TabId.DASHBOARD, TabId.INBOX, TabId.PULLS), Tabs.visible(LayoutMode.MAINTAINER, chosen))
        assertEquals(TabId.DASHBOARD, Tabs.start(LayoutMode.MAINTAINER, chosen, TabId.WORK))
        assertEquals(chosen, Tabs.visible(LayoutMode.DEFAULT, chosen))
    }

    @Test
    fun startFallsBackWhenThePreferredTabIsHidden() {
        assertEquals(TabId.WORK, Tabs.start(LayoutMode.DEFAULT, Tabs.DEFAULT, TabId.WORK))
        assertEquals(TabId.PULLS, Tabs.start(LayoutMode.TOP_TABS, listOf(TabId.PULLS, TabId.YOU), TabId.INBOX))
        assertEquals(TabId.WORK, Tabs.start(LayoutMode.MINIMAL, Tabs.DEFAULT, TabId.WORK))
        assertEquals(TabId.PULLS, Tabs.start(LayoutMode.MINIMAL, listOf(TabId.PULLS, TabId.YOU), TabId.INBOX))
        assertEquals(TabId.STARRED, Tabs.start(LayoutMode.DEFAULT, listOf(TabId.INBOX, TabId.STARRED), TabId.STARRED))
        assertEquals(TabId.INBOX, Tabs.start(LayoutMode.DEFAULT, Tabs.DEFAULT, TabId.STARRED))
    }

    @Test
    fun navigationFollowsLayoutAndWindow() {
        // phone portrait, landscape, tablet
        assertEquals(NavKind.BAR, Tabs.navigation(LayoutMode.DEFAULT, WindowShape(411, 891)))
        assertEquals(NavKind.RAIL, Tabs.navigation(LayoutMode.DEFAULT, WindowShape(891, 411)))
        assertEquals(NavKind.RAIL, Tabs.navigation(LayoutMode.DEFAULT, WindowShape(800, 1280)))
        assertEquals(NavKind.TOP_TABS, Tabs.navigation(LayoutMode.TOP_TABS, WindowShape(411, 891)))
        assertEquals(NavKind.RAIL, Tabs.navigation(LayoutMode.TOP_TABS, WindowShape(891, 411)))
        assertEquals(NavKind.BAR, Tabs.navigation(LayoutMode.MAINTAINER, WindowShape(411, 891)))
        // small phone on its side, small split screens
        assertEquals(NavKind.RAIL, Tabs.navigation(LayoutMode.DEFAULT, WindowShape(590, 336)))
        assertEquals(NavKind.BAR, Tabs.navigation(LayoutMode.DEFAULT, WindowShape(412, 400)))
        assertEquals(NavKind.BAR, Tabs.navigation(LayoutMode.DEFAULT, WindowShape(360, 350)))
        assertEquals(NavKind.TOP_TABS, Tabs.navigation(LayoutMode.TOP_TABS, WindowShape(412, 400)))
        assertEquals(NavKind.DRAWER, Tabs.navigation(LayoutMode.MINIMAL, WindowShape(1280, 800)))
    }

    @Test
    fun twoPanesNeedRoom() {
        assertFalse(Tabs.twoPane(411))
        assertFalse(Tabs.twoPane(600))
        assertTrue(Tabs.twoPane(811))
        // upright tablet beside the rail, unfolded foldable
        assertTrue(Tabs.twoPane(800 - Tabs.RAIL))
        assertFalse(Tabs.twoPane(670 - Tabs.RAIL))
        for (room in Tabs.TWO_PANE..1400) assertTrue(room - Tabs.listPane(room) >= 420)
    }

    @Test fun placeMovesAddsAndClamps() {
        val tabs = listOf(TabId.INBOX, TabId.WORK, TabId.EXPLORE)
        assertEquals(listOf(TabId.WORK, TabId.EXPLORE, TabId.INBOX), Tabs.place(tabs, TabId.INBOX, 2))
        assertEquals(listOf(TabId.INBOX, TabId.FEED, TabId.WORK, TabId.EXPLORE), Tabs.place(tabs, TabId.FEED, 1))
        assertEquals(listOf(TabId.INBOX, TabId.WORK, TabId.EXPLORE, TabId.FEED), Tabs.place(tabs, TabId.FEED, 99))
        assertEquals(tabs, Tabs.place(tabs, TabId.DASHBOARD, 0))
    }

    @Test fun slotUnderFinger() {
        assertEquals(0, Tabs.slotAt(10f, 0f, 400f, 4))
        assertEquals(2, Tabs.slotAt(250f, 0f, 400f, 4))
        assertEquals(3, Tabs.slotAt(900f, 0f, 400f, 4))
        assertEquals(0, Tabs.slotAt(-50f, 0f, 400f, 4))
    }
}
