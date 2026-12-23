package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.data.SwipeAction
import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.TabId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutRoutesTest {
    private val a = Route.Thread("o/r", 1)
    private val b = Route.Thread("o/r", 2)

    @Test
    fun everyTabHasARouteAndBack() {
        TabId.entries.forEach { assertEquals(it, Route.of(it).tabId) }
        assertTrue(Route.Dashboard.isTab)
        assertFalse(a.isTab)
    }

    @Test
    fun listsThatStayBesideTheThread() {
        assertTrue(Route.Inbox.isListPane)
        assertTrue(Route.Screen("issues", listOf("o/r", "issues")).isListPane)
        assertTrue(Route.Screen("issues", listOf("o/r", "triage")).isListPane)
        assertFalse(Route.Screen("issues", listOf("o/r", "12", "timeline")).isListPane)
        assertFalse(Route.Explore.isListPane)
    }

    @Test
    fun twoPanesReplaceTheThreadBesideTheList() {
        assertEquals(listOf(Route.Inbox, b), pushRoute(listOf(Route.Inbox, a), b, twoPane = true))
        assertEquals(listOf(Route.Inbox, a, b), pushRoute(listOf(Route.Inbox, a), b, twoPane = false))
        assertEquals(listOf(Route.Inbox, a), pushRoute(listOf(Route.Inbox), a, twoPane = true))
        // deeper in, threads stack as usual
        val deep = listOf(Route.Inbox, a, Route.Screen("pulls", listOf("x")))
        assertEquals(deep + b, pushRoute(deep, b, twoPane = true))
    }

    @Test
    fun panesSplitListAndThread() {
        assertEquals(Route.Inbox to a, panesOf(listOf(Route.Inbox, a), true))
        assertEquals(Route.Inbox to null, panesOf(listOf(Route.Inbox), true))
        assertNull(panesOf(listOf(Route.Inbox, a), false))
        assertNull(panesOf(listOf(Route.Explore, a), true))
    }

    private fun n(id: String, reason: Reason, unread: Boolean = true) =
        Notification(id, "o/r", "t", SubjectKind.ISSUE, reason, unread, 0, 1, "https://github.com/o/r/issues/1")

    @Test
    fun dashboardSortsByReason() {
        val items = listOf(n("1", Reason.REVIEW_REQUESTED), n("2", Reason.CI), n("3", Reason.SUBSCRIBED), n("4", Reason.MENTION))
        val buckets = dashboardBuckets(items)
        assertEquals(listOf("1"), buckets[DashSection.REVIEW]!!.map { it.id })
        assertEquals(listOf("2"), buckets[DashSection.CI]!!.map { it.id })
        assertEquals(emptyList<Notification>(), buckets[DashSection.ASSIGNED])
        assertFalse(DashSection.UNTRIAGED in buckets)
    }

    @Test
    fun dashboardOpensOnUnreadWork() {
        val buckets = dashboardBuckets(listOf(n("1", Reason.REVIEW_REQUESTED, unread = false), n("2", Reason.MENTION)))
        assertEquals(DashSection.MENTIONS, firstSection(buckets))
        assertEquals(DashSection.REVIEW, firstSection(dashboardBuckets(listOf(n("1", Reason.REVIEW_REQUESTED, unread = false)))))
        assertEquals(DashSection.UNTRIAGED, firstSection(dashboardBuckets(emptyList())))
    }

    @Test
    fun actionsTabPutsFailingRepositoriesFirst() {
        val items = listOf(n("1", Reason.MENTION), n("2", Reason.CI).copy(repository = "o/ci"), n("3", Reason.SUBSCRIBED).copy(repository = "o/x"))
        val places = actionRepositories(InboxState(active = items))
        assertEquals(listOf("o/ci"), places.failing)
        assertEquals(listOf("o/r", "o/x"), places.involved)
    }

    @Test
    fun actionsTabListsNoRepositoryTwice() {
        val items = listOf(n("1", Reason.MENTION), n("2", Reason.CI).copy(repository = "o/ci"))
        val places = actionRepositories(InboxState(active = items), work = listOf("O/R", "w/w", "w/w"), own = listOf("me/app", "o/ci"), visited = listOf("me/app", "x/y"))
        assertEquals(RunPlaces(listOf("o/ci"), listOf("o/r", "w/w"), listOf("me/app"), listOf("x/y")), places)
        assertTrue(actionRepositories(InboxState()).none)
    }

    @Test
    fun theEntryOfAThread() {
        val mine = n("1", Reason.MENTION).copy(repository = "o/r", number = 7)
        val state = InboxState(listed = listOf(mine.copy(id = "2", account = "bob"), mine), snoozed = setOf("1"))
        assertEquals("1", state.entryOf("O/R", 7)?.id)
        assertEquals(null, state.entryOf("o/r", 8))
        assertTrue(state.isSnoozed(mine))
    }

    @Test
    fun aSnoozedOneCanAlwaysBeWoken() {
        assertEquals(SwipeAction.DONE to SwipeAction.READ, swipesFor(SwipeAction.DONE, SwipeAction.READ, snoozed = false))
        assertEquals(SwipeAction.DONE to SwipeAction.SNOOZE, swipesFor(SwipeAction.DONE, SwipeAction.READ, snoozed = true))
        assertEquals(SwipeAction.SNOOZE to SwipeAction.DONE, swipesFor(SwipeAction.READ, SwipeAction.DONE, snoozed = true))
        assertEquals(SwipeAction.SNOOZE to SwipeAction.READ, swipesFor(SwipeAction.SNOOZE, SwipeAction.READ, snoozed = true))
    }
}
