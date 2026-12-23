package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Test

class ExploreTest {
    private val day = 24 * 3_600_000L
    private fun visit(name: String, at: Long) = VisitedRepo(name, null, null, at)

    @Test fun theHeaderSaysWhetherThereIsMore() {
        assertEquals(Counted(10, 312), countOf(10, 312))
        assertEquals(Counted(4, 4), countOf(4, null))
        assertEquals(Counted(10, null), countOf(10, null))
        // one more was starred since the total was asked for
        assertEquals(Counted(5, 5), countOf(5, 4))
    }

    @Test fun clearedCanBeBroughtBack() {
        val before = ReposHistory.State(visited = listOf(visit("o/b", 2), visit("o/a", 1)))
        val cleared = ReposHistory.clearVisited(before, 100)
        assertEquals(emptyList<VisitedRepo>(), cleared.visited)
        assertEquals(before, ReposHistory.restoreVisited(cleared))
        // what was opened since stays, once
        val since = cleared.copy(visited = listOf(visit("o/a", 9)))
        assertEquals(listOf("o/a" to 9L, "o/b" to 2L), ReposHistory.restoreVisited(since).visited.map { it.fullName to it.at })
    }

    @Test fun clearingTwiceKeepsBoth() {
        val first = ReposHistory.clearVisited(ReposHistory.State(visited = listOf(visit("o/a", 1))), 100)
        val second = ReposHistory.clearVisited(first.copy(visited = listOf(visit("o/b", 2))), 200)
        assertEquals(listOf("o/b", "o/a"), second.cleared.map { it.fullName })
        assertEquals(second, ReposHistory.clearVisited(second, 300))
    }

    @Test fun afterThirtyDaysItIsGone() {
        val cleared = ReposHistory.clearVisited(ReposHistory.State(visited = listOf(visit("o/a", 1))), 0)
        assertEquals(cleared, ReposHistory.expired(cleared, 30 * day - 1))
        assertEquals(ReposHistory.State(), ReposHistory.expired(cleared, 30 * day))
    }

    @Test fun theArrowLeavesTheCodeOrGoesUpOneFolder() {
        assertEquals(RepoPaths.repo("o/r"), codeUp("o/r", "main", "a/b/c.kt", leaves = true))
        assertEquals(RepoPaths.parent("o/r", "main", "a/b/c.kt"), codeUp("o/r", "main", "a/b/c.kt", leaves = false))
    }

    @Test fun pinsMove() {
        val pins = listOf("a/a", "b/b", "c/c")
        assertEquals(listOf("b/b", "a/a", "c/c"), ReposHistory.moved(pins, "b/b", -1))
        assertEquals(listOf("a/a", "c/c", "b/b"), ReposHistory.moved(pins, "b/b", 1))
        assertEquals(pins, ReposHistory.moved(pins, "a/a", -1))
        assertEquals(pins, ReposHistory.moved(pins, "x/x", 1))
    }

    @Test fun clearedSearchesComeBackBelowNewOnes() {
        fun search(q: String) = RecentSearch(SearchScope.CODE, q)
        assertEquals(listOf("new", "a", "b"), ReposHistory.restored(listOf(search("new"), search("a")), listOf(search("a"), search("b"))).map { it.query })
    }
}
