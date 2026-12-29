package io.github.professorengineergit.tentako.features.people

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContributionStatsTest {
    private fun day(date: String, n: Int) = """{"date":"$date","contributionCount":$n,"contributionLevel":"${if (n == 0) "NONE" else "FOURTH_QUARTILE"}"}"""

    private val answer = """{"data":{"user":{"login":"sam","contributionsCollection":{"contributionYears":[2025,2026],"restrictedContributionsCount":4,
        "totalCommitContributions":9,"totalPullRequestContributions":2,"totalIssueContributions":1,"totalPullRequestReviewContributions":0,
        "contributionCalendar":{"totalContributions":12,"weeks":[
            {"contributionDays":[${day("2026-11-28", 3)}]},
            {"contributionDays":[${day("2026-11-29", 1)},${day("2026-11-30", 1)},${day("2026-12-01", 0)},${day("2026-12-02", 5)},${day("2026-12-03", 2)},${day("2026-12-04", 0)},${day("2026-12-05", 0)}]}]},
        "commitContributionsByRepository":[
            {"contributions":{"totalCount":2},"repository":{"nameWithOwner":"sam/b","primaryLanguage":{"name":"Rust","color":"#DEA584"}}},
            {"contributions":{"totalCount":6},"repository":{"nameWithOwner":"sam/a","primaryLanguage":{"name":"Kotlin","color":null}}},
            {"contributions":{"totalCount":1},"repository":{"nameWithOwner":"sam/c","primaryLanguage":null}}]}}}}"""

    private val stats = ContributionStats.parse(answer, LocalDate.of(2026, 12, 4))!!

    @Test fun `streaks, with today still empty`() {
        assertEquals(3, stats.longest)
        assertEquals(2, stats.current)
        assertEquals(5, stats.activeDays)
        assertEquals(LocalDate.of(2026, 12, 2) to 5, stats.best)
    }

    @Test fun `days to come are left out`() = assertEquals(7, stats.calendar.weeks.sumOf { it.size })

    @Test fun `by month and weekday`() {
        assertEquals(listOf(5, 7), stats.months.map { it.second })
        assertEquals(5, stats.weekdays[DayOfWeek.WEDNESDAY])
        assertEquals(3, stats.weekdays[DayOfWeek.SATURDAY])
    }

    @Test fun `languages by commits, repositories with the most first`() {
        assertEquals(listOf("Kotlin" to 0.75f, "Rust" to 0.25f), stats.languages.map { it.name to it.share })
        assertEquals(listOf("sam/a", "sam/b", "sam/c"), stats.repositories.map { it.name })
        assertEquals(listOf(2026, 2025), stats.years)
    }

    @Test fun `nobody there`() = assertNull(ContributionStats.parse("""{"data":{"user":null}}""", LocalDate.of(2026, 12, 4)))
}
