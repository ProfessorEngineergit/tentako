package io.github.professorengineergit.tentako.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class GraphStripsTest {
    private fun weeks(n: Int) = List(n) { i -> listOf(StoredDay("2026-01-01", i, 0)) }

    @Test fun wideAndLowStaysOneStrip() = assertEquals(1, ContributionGraph.strips(360f, 60f, 53))

    @Test fun squareWidgetStacksTheYear() = assertEquals(3, ContributionGraph.strips(200f, 200f, 53))

    @Test fun tinyWidgetKeepsOneStrip() = assertEquals(1, ContributionGraph.strips(50f, 70f, 8))

    @Test fun stripsAreEqualAndNewestLast() {
        val parts = ContributionGraph.split(weeks(53), 2)
        assertEquals(listOf(26, 26), parts.map { it.size })
        assertEquals(52, parts.last().last().first().count)
    }
}
