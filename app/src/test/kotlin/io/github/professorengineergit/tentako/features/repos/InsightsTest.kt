package io.github.professorengineergit.tentako.features.repos

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InsightsTest {
    @Test fun `lines per week, removed ones without the minus`() = assertEquals(
        listOf(CodeWeek(LocalDate.of(2026, 12, 13), 58218, 5151), CodeWeek(LocalDate.of(2026, 12, 20), 61638, 12148)),
        InsightsSource.code("[[1797120000,58218,-5151],[1797724800,61638,-12148]]"),
    )

    @Test fun `hours of the week, Sunday first`() {
        val hours = InsightsSource.hours("[[0,4,1],[1,0,3],[6,23,2]]")
        assertEquals(168, hours.size)
        assertEquals(listOf(4 to 1, 24 to 3, 167 to 2), hours.withIndex().filter { it.value > 0 }.map { it.index to it.value })
        assertEquals(emptyList<Int>(), InsightsSource.hours("[[0,4,0]]"))
    }

    @Test fun `views with their days`() = assertEquals(
        Traffic(322, 59, listOf(LocalDate.of(2026, 12, 25) to 174, LocalDate.of(2026, 12, 26) to 148)),
        InsightsSource.traffic("""{"count":322,"uniques":59,"views":[{"count":174,"timestamp":"2026-12-25T00:00:00Z"},{"count":148,"timestamp":"2026-12-26T00:00:00Z"}]}"""),
    )

    @Test fun `sources and pages`() {
        assertEquals(listOf(Visited("github.com", 114, 27)), InsightsSource.visited("""[{"referrer":"github.com","count":114,"uniques":27}]"""))
        val pages = InsightsSource.visited("""[{"path":"/a/b","title":"x","count":5,"uniques":1},{"path":"/a/b/issues/7","title":"y","count":2,"uniques":1}]""")
        assertEquals(listOf("/", "/issues/7"), pages.map { it.name })
        assertEquals("/a/b/issues/7", pages[1].path)
    }

    @Test fun `the last seven days`() {
        assertEquals(Pulse(38, 4, 42, 0), InsightsSource.pulseOf("""{"data":{"merged":{"issueCount":38},"proposed":{"issueCount":4},"closed":{"issueCount":42},"opened":{"issueCount":0}}}"""))
        assertNull(InsightsSource.pulseOf("""{"data":null}"""))
    }
}
