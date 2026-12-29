package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarAskTest {
    private val today = 20_000L
    private fun due(installed: Long, vararg ago: Int, updated: Long = 3) = StarAsk.due(today, today - installed, today - updated, ago.map { today - it })

    @Test fun notInTheFirstWeek() {
        assertFalse(due(6, 0, 1, 2, 3, 4, 5, 6))
        assertTrue(due(7, 0, 1, 2, 3, 4))
    }

    @Test fun onlyWhoComesBack() {
        assertFalse(due(300, 0))
        assertFalse(due(300, 0, 5, 9, 13))
        assertTrue(due(300, 0, 3, 6, 9, 13))
        assertFalse(due(300, 0, 3, 6, 9, 14))
    }

    @Test fun nowAndThenTakesLonger() {
        assertFalse(due(300, 0, 8, 16, 24, 32, 40, 48))
        assertTrue(due(300, 0, 8, 16, 24, 32, 40, 48, 56))
        assertFalse(due(300, 0, 8, 16, 24, 32, 40, 48, 60))
    }

    @Test fun notOnTheDayOfAnUpdate() = assertFalse(due(300, 0, 1, 2, 3, 4, 5, updated = 0))

    @Test fun threeDaysWithoutAnAnswerAreANo() {
        assertFalse(StarAsk.ignored(listOf(today - 2, today - 1), today))
        assertFalse(StarAsk.ignored(listOf(today - 2, today - 1, today), today))
        assertTrue(StarAsk.ignored(listOf(today - 3, today - 2, today - 1), today))
    }
}
