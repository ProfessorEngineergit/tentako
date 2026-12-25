package io.github.professorengineergit.tentako.features.recap

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapTest {
    private fun days(vararg counts: Int) = counts.mapIndexed { i, n -> RecapDay(LocalDate.of(2026, 1, 1).plusDays(i.toLong()), n, 0) }

    private val answer = """{"data":{"viewer":{"login":"sam","avatarUrl":"https://example.com/a.png","contributionsCollection":{
        "totalCommitContributions":12,"totalPullRequestContributions":0,"totalIssueContributions":3,"totalPullRequestReviewContributions":1,"totalRepositoriesWithContributedCommits":2,
        "contributionCalendar":{"totalContributions":16,"weeks":[{"contributionDays":[
            {"date":"2025-12-31","contributionCount":9,"contributionLevel":"FOURTH_QUARTILE"},
            {"date":"2026-01-01","contributionCount":4,"contributionLevel":"SECOND_QUARTILE"},
            {"date":"2026-01-02","contributionCount":0,"contributionLevel":"NONE"}]}]},
        "commitContributionsByRepository":[
            {"contributions":{"totalCount":8},"repository":{"nameWithOwner":"sam/secret","isPrivate":true,"stargazerCount":0,"primaryLanguage":{"name":"Rust","color":"#dea584"}}},
            {"contributions":{"totalCount":4},"repository":{"nameWithOwner":"sam/open","isPrivate":false,"stargazerCount":7,"primaryLanguage":null}}]}}}}"""

    @Test fun `private names never get into the video`() {
        val recap = Recap.parse(answer, 2026)!!
        assertEquals(listOf("sam/open"), recap.repos.map { it.name })
        assertEquals("Rust", recap.languages.single().name)
        assertEquals(0xDEA584, recap.languages.single().color)
    }

    @Test fun `only days of the year count`() {
        val recap = Recap.parse(answer, 2026)!!
        assertEquals(2, recap.days.size)
        assertEquals(LocalDate.of(2026, 1, 1), recap.best?.date)
        assertEquals(2, recap.best?.level)
        assertEquals(1, recap.activeDays)
    }

    @Test fun `what never happened is left out`() = assertEquals(listOf(1, 3, 12), Recap.parse(answer, 2026)!!.work.map { it.second })

    @Test fun `an answer without a viewer is nothing`() = assertNull(Recap.parse("""{"data":{"viewer":null}}""", 2026))

    @Test fun `longest streak`() {
        assertEquals(3..5, Recap.longestStreak(days(1, 1, 0, 2, 3, 1, 0, 1)))
        assertEquals(0..0, Recap.longestStreak(days(1, 0, 0)))
        assertTrue(Recap.longestStreak(days(0, 0)).isEmpty())
    }

    @Test fun `card around new year only`() {
        assertFalse(Recap.season(LocalDate.of(2026, 12, 24)))
        assertTrue(Recap.season(LocalDate.of(2026, 12, 31)))
        assertTrue(Recap.season(LocalDate.of(2027, 1, 15)))
        assertFalse(Recap.season(LocalDate.of(2027, 1, 16)))
        assertEquals(2026, Recap.year(LocalDate.of(2026, 12, 31)))
        assertEquals(2026, Recap.year(LocalDate.of(2027, 1, 5)))
    }

    @Test fun `every track runs through all scenes`() {
        for (track in RecapTrack.entries) {
            assertEquals(RecapScene.OPENING, track.at(0f).first)
            assertEquals(RecapScene.SKYLINE, track.at(track.bar * 4.01f).first)
            assertEquals(RecapScene.FINALE, track.at(track.length).first)
        }
    }

    private val order = RecapOrder("sam-w", 2026, 812, RecapLook.SPACE, RecapTrack.BORN_OF_THE_SKY, RecapTongue.DE, names = false, own = false)

    @Test fun `a folder name says everything about its video`() {
        assertEquals(order, RecapOrder.parse(order.key, RecapTongue.EN))
        val before = RecapOrder.parse("sam-w-2026-812-tiles-night_owl", RecapTongue.ZH)!!
        assertEquals(RecapOrder("sam-w", 2026, 812, RecapLook.TILES, RecapTrack.NIGHT_OWL, RecapTongue.ZH), before)
        assertNull(RecapOrder.parse("something", RecapTongue.EN))
    }

    @Test fun `only the same video with other numbers is replaced`() {
        assertTrue(order.copy(total = 900).replaces(order))
        assertFalse(order.replaces(order))
        assertFalse(order.copy(total = 900, tongue = RecapTongue.EN).replaces(order))
    }

    @Test fun `somebody else is asked for by name and nothing else gets in`() {
        assertTrue("user(login: \"sam-w\")" in Recap.query(2026, "sam-w"))
        assertTrue("{ viewer {" in Recap.query(2026))
        assertEquals("sam-w", Recap.login(" https://github.com/sam-w/ "))
        assertEquals("sam", Recap.login("@sam"))
        assertNull(Recap.login("sam\") { x }"))
        assertNull(Recap.login(""))
    }

    @Test fun `an answer about somebody else is not my year`() {
        val other = Recap.parse(answer.replace("\"viewer\"", "\"user\""), 2026)!!
        assertFalse(other.own)
        assertTrue(Recap.parse(answer, 2026)!!.own)
        assertTrue(other.shown(names = false).repos.isEmpty())
    }
}
