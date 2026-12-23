package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreloadTest {
    private fun row(key: String, seen: Long = 0, whole: Boolean = true) = PreloadPlan.Row(key, seen, whole)
    private val before = listOf("b1", "b2", "b3")
    private val after = listOf("a1", "a2", "a3", "a4", "a5", "a6")

    @Test fun visibleRowsFirstThenWhereTheScrollGoes() {
        val visible = listOf(row("1"), row("2"), row("3", whole = false))
        assertEquals(listOf("1", "2", "3", "a1", "a2", "a3", "a4", "a5", "b1", "b2"), PreloadPlan.order(visible, before, after, down = true, metered = false))
        assertEquals(listOf("1", "2", "3", "b1", "b2", "b3", "a1", "a2"), PreloadPlan.order(visible, before, after, down = false, metered = false))
    }

    @Test fun theLongestLookedAtRowComesFirst() {
        val visible = listOf(row("1", 200), row("2", 4_000), row("3", 300))
        assertEquals(listOf("2", "1", "3"), PreloadPlan.order(visible, emptyList(), emptyList(), null, false))
    }

    @Test fun mobileDataOnlyForWhatWasReallyLookedAt() {
        val visible = listOf(row("1", 1_500), row("2", 300), row("3", 5_000), row("4", 2_600))
        assertEquals(listOf("3", "4"), PreloadPlan.order(visible, before, after, true, metered = true))
        assertEquals(emptyList<Any>(), PreloadPlan.order(listOf(row("1", 400)), before, after, true, metered = true))
    }

    @Test fun theBudgetComesBackAfterAnHour() {
        var now = 0L
        val budget = PreloadBudget(2) { now }
        assertTrue(budget.take()); assertTrue(budget.take()); assertFalse(budget.take())
        now = 3_600_001
        assertTrue(budget.take())
    }
}
