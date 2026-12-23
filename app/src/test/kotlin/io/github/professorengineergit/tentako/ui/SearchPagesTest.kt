package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.core.GitHubApi
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Loaded
import io.github.professorengineergit.tentako.core.WorkItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPagesTest {
    private fun page(numbers: IntRange, at: Long) = Loaded(numbers.map { WorkItem("o/r", it, "t", ItemState.OPEN, false, "a", 0, 0, "") }, at, null)
    private val size = GitHubApi.SEARCH_PAGE

    @Test fun aFullPageMayHaveAnother() {
        assertFalse(found(listOf(page(1..size, 5))).end)
        assertTrue(found(listOf(page(1..3, 5))).end)
        assertTrue(found(listOf(page(IntRange.EMPTY, 5))).end)
    }

    @Test fun repeatedEntriesAreListedOnce() {
        val all = found(listOf(page(1..size, 5))).with(page(size..size + 1, 3))
        assertEquals(size + 1, all.loaded.value.size)
        assertEquals(3L, all.loaded.fetchedAt)
        assertEquals(2, all.pages)
        assertTrue(all.end)
    }

    @Test fun theSearchEndsAtAThousand() {
        var all = found(listOf(page(1..size, 5)))
        while (!all.end) all = all.with(page(all.pages * size + 1..(all.pages + 1) * size, 5))
        assertEquals(1_000, all.pages * size)
    }
}
