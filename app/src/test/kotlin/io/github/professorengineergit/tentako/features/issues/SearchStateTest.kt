package io.github.professorengineergit.tentako.features.issues

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.Staleness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchStateTest {
    private val filter = IssueFilter()
    private fun rows(vararg numbers: Int) = numbers.map { IssueRow("o/r", it, "t$it", ItemState.OPEN, "ann", emptyList(), emptyList(), null, 0, 0, 0, "") }
    private fun page(total: Int, vararg numbers: Int, at: Long = 100, stale: Staleness? = null) = Loaded(SearchPage(total, rows(*numbers)), at, stale)
    private val SearchState.numbers get() = rows.map { it.number }

    @Test fun firstPageGoesOnTopOfTheRest() {
        fun merge(old: List<Int>, first: List<Int>) = mergeFirst(old, first, 3) { "$it" }
        assertEquals(listOf(9, 8, 7, 6, 5), merge(listOf(9, 8, 7, 6, 5), listOf(9, 8, 7)))
        // a new one pushes 7 down, it is still there
        assertEquals(listOf(10, 9, 8, 7, 6, 5), merge(listOf(9, 8, 7, 6, 5), listOf(10, 9, 8)))
        // 8 was closed, 6 moved up
        assertEquals(listOf(9, 7, 6, 5), merge(listOf(9, 8, 7, 6, 5), listOf(9, 7, 6)))
    }

    @Test fun pagesAddUpUntilTheEnd() {
        val one = SearchState().with(page(5, 9, 8, 7), filter, 1, size = 3)
        assertFalse(one.end)
        // something new came in between, so 7 is on both pages
        val two = one.with(page(5, 7, 6), filter, 2, size = 3)
        assertEquals(listOf(9, 8, 7, 6), two.numbers)
        assertTrue(two.end)
        assertEquals(2, two.page)
    }

    @Test fun refreshKeepsLoadedPages() {
        val two = SearchState().with(page(6, 9, 8, 7), filter, 1, size = 3).with(page(6, 6, 5, 4), filter, 2, size = 3)
        val again = two.with(page(7, 10, 9, 8, at = 200), filter, 1, size = 3)
        assertEquals(listOf(10, 9, 8, 7, 6, 5, 4), again.numbers)
        assertEquals(2, again.page)
        assertEquals(200L, again.fetchedAt)
        // another search starts over
        val other = IssueFilter(text = "x")
        assertEquals(listOf(8), again.with(page(1, 8), other, 1, size = 3).numbers)
    }

    @Test fun savedCopyDoesNotReplaceRows() {
        val fresh = SearchState().with(page(3, 9, 8, 7), filter, 1, size = 3)
        val offline = fresh.with(page(2, 8, 7, at = 50, stale = Staleness.OFFLINE), filter, 1, size = 3)
        assertEquals(listOf(9, 8, 7), offline.numbers)
        assertEquals(Staleness.OFFLINE, offline.stale)
        assertEquals(100L, offline.fetchedAt)
    }

    @Test fun gitHubStopsAtAThousand() {
        assertTrue(SearchState(page = 9, loaded = true, filter = filter).with(page(5000, *IntArray(100) { it }), filter, 10, size = 100).end)
        assertFalse(SearchState(page = 8, loaded = true, filter = filter).with(page(5000, *IntArray(100) { it }), filter, 9, size = 100).end)
    }
}
