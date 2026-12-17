package io.github.professorengineergit.tentako.widget

import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutTest {
    @Test fun layoutFollowsTheSize() {
        assertEquals(ListLayout.BADGE, WidgetLayout.listLayout(60f, 70f))
        assertEquals(ListLayout.STRIP, WidgetLayout.listLayout(134f, 70f))
        assertEquals(ListLayout.STRIP, WidgetLayout.listLayout(400f, 60f))
        assertEquals(ListLayout.COUNT, WidgetLayout.listLayout(134f, 160f))
        assertEquals(ListLayout.LIST, WidgetLayout.listLayout(282f, 160f))
        assertEquals(ListLayout.LIST, WidgetLayout.listLayout(400f, 420f))
    }

    @Test fun rowsFitAndRespectTheSetting() {
        assertEquals(1, WidgetLayout.rowsThatFit(10f, 50f, 0))
        assertEquals(4, WidgetLayout.rowsThatFit(200f, 50f, 0))
        assertEquals(3, WidgetLayout.rowsThatFit(200f, 50f, 3))
        assertEquals(4, WidgetLayout.rowsThatFit(200f, 50f, 10))
    }

    @Test fun rowsGrowWithTextAndDensity() {
        val fields = setOf(Field.REPO, Field.TIME)
        val small = WidgetLayout.rowHeight(WidgetStyle(textScale = 0.88f, density = Density.COMPACT), fields)
        val normal = WidgetLayout.rowHeight(WidgetStyle(), fields)
        val big = WidgetLayout.rowHeight(WidgetStyle(textScale = 1.3f, density = Density.SPACIOUS), fields)
        assertTrue(small < normal && normal < big)
        assertTrue(WidgetLayout.rowHeight(WidgetStyle(), emptySet()) < normal)
        assertEquals(0f, WidgetLayout.headerHeight(WidgetStyle(showHeader = false)))
    }

    @Test fun actionButtonsFormAGrid() {
        assertEquals(4 to 1, WidgetLayout.actionGrid(282f, 70f, 4))
        assertEquals(2 to 2, WidgetLayout.actionGrid(134f, 160f, 4))
        assertEquals(1 to 1, WidgetLayout.actionGrid(50f, 50f, 4))
        assertEquals(3 to 2, WidgetLayout.actionGrid(200f, 160f, 5))
        assertEquals(2 to 2, WidgetLayout.actionGrid(200f, 130f, 4))
        assertTrue(WidgetLayout.actionLabels(282f, 140f, 4, 1))
        assertFalse(WidgetLayout.actionLabels(282f, 50f, 4, 1))
    }

    private fun item(n: Int, reason: Reason, unread: Boolean, hoursAgo: Int, now: Long) = InboxItem(
        "octo/hello", n, "Thread $n", SubjectKind.ISSUE, reason, now - hoursAgo * 3_600_000L, "https://github.com/octo/hello/issues/$n", unread,
    )

    @Test fun inboxRowsFollowUnreadOnlyFiltersAndMarkAllRead() {
        val now = 1_000_000_000_000L
        val entry = InboxEntry(
            unread = 3, more = false, fetchedAt = now, stale = false,
            items = listOf(
                item(1, Reason.SUBSCRIBED, true, 1, now),
                item(2, Reason.MENTION, true, 5, now),
                item(3, Reason.REVIEW_REQUESTED, true, 2, now),
                item(4, Reason.ASSIGN, false, 3, now),
            ),
        )
        val unreadOnly = WidgetLayout.inboxRows(entry, WidgetConfig(), readBefore = 0)
        assertEquals(listOf(3, 2, 1), unreadOnly.map { it.number })

        val all = WidgetLayout.inboxRows(entry, WidgetConfig(unreadOnly = false), readBefore = 0)
        assertEquals(listOf(3, 2, 1, 4), all.map { it.number })

        val mentions = WidgetLayout.inboxRows(entry, WidgetConfig(filters = setOf(InboxFilter.MENTION, InboxFilter.ASSIGN)), readBefore = 0)
        assertEquals(listOf(2), mentions.map { it.number })

        // Marked read up to three hours ago: only the two newer threads stay unread.
        val readBefore = now - 3 * 3_600_000L
        assertEquals(listOf(3, 1), WidgetLayout.inboxRows(entry, WidgetConfig(), readBefore).map { it.number })
        assertEquals(2, WidgetLayout.unreadCount(entry, readBefore))
        assertEquals(3, WidgetLayout.unreadCount(entry, 0))
        assertEquals(1, WidgetLayout.unreadCount(entry, 0, WidgetConfig(filters = setOf(InboxFilter.REVIEW))))
    }

    @Test fun metaLineShowsOnlyTheChosenFields() {
        val age = { _: Long -> "3 h" }
        assertEquals("octo/hello #12 · @coral · 3 h · Draft", WidgetLayout.metaLine(Field.entries.toSet(), "octo/hello", 12, "coral", 5, "Draft", age))
        assertEquals("#12", WidgetLayout.metaLine(setOf(Field.NUMBER), "octo/hello", 12, "coral", 5, null, age))
        assertEquals("octo/hello · 3 h", WidgetLayout.metaLine(setOf(Field.REPO, Field.TIME), "octo/hello", null, null, 5, null, age))
        assertNull(WidgetLayout.metaLine(setOf(Field.LABELS), "octo/hello", 12, "coral", 5, null, age))
        assertNull(WidgetLayout.metaLine(setOf(Field.TIME), "octo/hello", 12, time = 0, age = age))
    }

    @Test fun agesAreShort() {
        val now = 10_000_000_000L
        assertEquals(WidgetLayout.AgeUnit.NOW to 0L, WidgetLayout.age(now, now - 20_000))
        assertEquals(WidgetLayout.AgeUnit.MINUTES to 5L, WidgetLayout.age(now, now - 5 * 60_000))
        assertEquals(WidgetLayout.AgeUnit.HOURS to 3L, WidgetLayout.age(now, now - 3 * 3_600_000))
        assertEquals(WidgetLayout.AgeUnit.DAYS to 2L, WidgetLayout.age(now, now - 2 * 86_400_000L))
        assertEquals(WidgetLayout.AgeUnit.WEEKS to 3L, WidgetLayout.age(now, now - 21 * 86_400_000L))
        assertEquals(WidgetLayout.AgeUnit.NOW to 0L, WidgetLayout.age(now, now + 60_000))
    }

    @Test fun refreshRunsAsOftenAsTheMostEagerWidget() {
        assertEquals(60L, WidgetLayout.refreshMinutes(emptyList()))
        assertEquals(30L, WidgetLayout.refreshMinutes(listOf(WidgetConfig(refreshMinutes = 180), WidgetConfig(refreshMinutes = 30))))
        assertEquals(15L, WidgetLayout.refreshMinutes(listOf(WidgetConfig(refreshMinutes = 5))))
    }

    @Test fun graphTapTargetsCoverStretchesOfWeeks() {
        val start = LocalDate.of(2026, 1, 4)
        val weeks = List(26) { w -> List(7) { d -> StoredDay(start.plusDays(w * 7L + d).toString(), 0, 0) } }
        val segments = ContributionGraph.segments(weeks)
        assertEquals(6, segments.size)
        assertEquals(start, segments.first().first)
        assertEquals(start.plusDays(26 * 7L - 1), segments.last().second)
        segments.zipWithNext().forEach { (a, b) -> assertEquals(a.second.plusDays(1), b.first) }
        assertEquals(1, ContributionGraph.segments(weeks.take(3)).size)
        assertTrue(ContributionGraph.segments(emptyList()).isEmpty())
    }

    @Test fun theWorstRunStateWins() {
        assertEquals(CiState.FAILURE, worstState(listOf(CiState.SUCCESS, CiState.FAILURE, CiState.RUNNING)))
        assertEquals(CiState.RUNNING, worstState(listOf(CiState.SUCCESS, CiState.RUNNING)))
        assertNull(worstState(emptyList()))
    }
}
