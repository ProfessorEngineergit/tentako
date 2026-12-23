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

    @Test fun onlyWholeRowsAreDrawnInAPreview() {
        assertEquals(1, WidgetLayout.rowsThatFit(10f, listOf(50f, 50f)))
        assertEquals(4, WidgetLayout.rowsThatFit(200f, List(9) { 50f }))
        assertEquals(2, WidgetLayout.rowsThatFit(120f, listOf(50f, 70f, 50f)))
        assertEquals(1, WidgetLayout.rowsThatFit(119f, listOf(50f, 70f, 1f)))
    }

    @Test fun rowsGrowWithTextAndDensity() {
        fun height(style: WidgetStyle, zoom: Float = style.textScale, title: String = "Short", meta: Boolean = true, labels: Boolean = false) =
            WidgetLayout.rowHeight(style, zoom, title, 150f, meta, labels)
        val normal = height(WidgetStyle())
        assertTrue(height(WidgetStyle(textScale = 0.88f, density = Density.COMPACT)) < normal)
        assertTrue(height(WidgetStyle(), zoom = 2f) > normal)
        assertTrue(height(WidgetStyle(), meta = false) < normal)
        assertTrue(height(WidgetStyle(), labels = true) > normal)
        assertTrue(height(WidgetStyle(), title = "A title that needs a second line") > normal)
        assertEquals(0f, WidgetLayout.headerHeight(WidgetStyle(showHeader = false), buttons = false))
    }

    @Test fun aHeaderDropsWhatWouldBeCut() {
        fun parts(width: Float, zoom: Float, title: String, pill: String?, buttons: Int) = WidgetLayout.headerParts(width, zoom, title, pill, buttons)
        assertEquals(WidgetLayout.HeaderParts(pill = true, title = true), parts(280f, 1f, "Inbox", "5", 2))
        assertEquals(WidgetLayout.HeaderParts(pill = true, title = false), parts(120f, 1f, "Inbox", "5", 1))
        // the state is a word, and must not push the button out
        assertEquals(WidgetLayout.HeaderParts(pill = false, title = true), parts(200f, 2f, "CI", "Abgebrochen", 1))
        assertEquals(WidgetLayout.HeaderParts(pill = false, title = true), parts(280f, 1f, "Inbox", null, 0))
    }

    @Test fun textShrinksOnlyWhenAWordDoesNotFit() {
        assertEquals(24f, WidgetLayout.fittingSize("5", 24f, 1f, 52f))
        assertTrue(WidgetLayout.fittingSize("150+", 24f, 1.5f, 52f) < 24f)
        assertEquals(12f, WidgetLayout.fittingSize("two short words", 12f, 1f, 60f))
        // 207 dp when drawn
        assertTrue(WidgetLayout.textWidth("Swipe gestures feel too sensitive", 14f, 1f) in 200f..215f)
        assertTrue(WidgetLayout.textWidth("收件箱", 12f, 1f) > WidgetLayout.textWidth("abc", 12f, 1f))
    }

    @Test fun actionButtonsFormAGrid() {
        assertEquals(4 to 1, WidgetLayout.actionGrid(282f, 70f, 4))
        assertEquals(2 to 2, WidgetLayout.actionGrid(134f, 160f, 4))
        assertEquals(1 to 1, WidgetLayout.actionGrid(50f, 50f, 4))
        assertEquals(3 to 2, WidgetLayout.actionGrid(200f, 160f, 5))
        assertEquals(2 to 2, WidgetLayout.actionGrid(200f, 130f, 4))
        // a large widget gets squares, not columns
        assertEquals(2 to 2, WidgetLayout.actionGrid(288f, 268f, 4))
        assertEquals(1 to 3, WidgetLayout.actionGrid(288f, 268f, 3))
    }

    @Test fun actionNamesAreWholeOrNotThere() {
        val names = listOf("Posteingang", "Neues Issue")
        assertEquals(1, WidgetLayout.actionLabelLines(288f, 70f, 2, 1, names, 1f))
        assertEquals(2, WidgetLayout.actionLabelLines(180f, 100f, 2, 1, names + "Neues Repository", 1.1f))
        assertEquals(0, WidgetLayout.actionLabelLines(288f, 70f, 4, 1, names, 2f))
        assertEquals(0, WidgetLayout.actionLabelLines(288f, 40f, 2, 1, names, 1f))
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

        // read up to 3h ago: only the two newer threads stay unread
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
        // a run somebody stopped says nothing about the code
        assertEquals(CiState.SUCCESS, worstState(listOf(CiState.CANCELLED, CiState.SUCCESS)))
        assertNull(worstState(emptyList()))
    }

    @Test fun aButtonInTheHeaderNeedsAFullTouchTarget() {
        assertEquals(48f, WidgetLayout.headerHeight(WidgetStyle(), buttons = true))
        assertEquals(0f, WidgetLayout.headerHeight(WidgetStyle(showHeader = false), buttons = true))
    }
}
