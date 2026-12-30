package io.github.professorengineergit.tentako.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleViewTest {
    private val own = Settings(layout = LayoutMode.MINIMAL, tabs = listOf(TabId.PULLS, TabId.INBOX), startTab = TabId.INBOX)

    @Test fun theSimpleViewStartsWithApps() {
        val simple = own.copy(simple = true)
        for (guest in listOf(true, false)) assertEquals(TabId.APPS, simple.firstTab(guest))
        assertEquals(LayoutMode.DEFAULT, simple.shell)
        assertTrue(TabId.FEED in simple.shownTabs(guest = false))
        assertFalse(TabId.FEED in simple.shownTabs(guest = true))
    }

    @Test fun goingBackBringsTheOwnTabsBack() {
        val back = own.copy(simple = true).copy(simple = false)
        assertEquals(own.shownTabs(false), back.shownTabs(false))
        assertEquals(own.firstTab(false), back.firstTab(false))
        assertEquals(own.layout, back.shell)
        assertEquals(listOf(TabId.EXPLORE), back.shownTabs(true))
    }
}
