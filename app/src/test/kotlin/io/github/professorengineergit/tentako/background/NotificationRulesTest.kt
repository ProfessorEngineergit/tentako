package io.github.professorengineergit.tentako.background

import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {
    private val all = Reason.entries.toSet()

    private fun item(
        id: String,
        updatedAt: Long = 1_000,
        reason: Reason = Reason.REVIEW_REQUESTED,
        unread: Boolean = true,
        kind: SubjectKind = SubjectKind.PULL_REQUEST,
        number: Int? = 7,
    ) = Notification(id, "octo/repo", "Title $id", kind, reason, unread, updatedAt, number, "https://github.com/octo/repo")

    @Test
    fun quietHoursWithinOneDay() {
        assertTrue(NotificationRules.isQuiet(13, 12, 14))
        assertFalse(NotificationRules.isQuiet(14, 12, 14))
        assertFalse(NotificationRules.isQuiet(11, 12, 14))
    }

    @Test
    fun quietHoursWrapMidnight() {
        assertTrue(NotificationRules.isQuiet(22, 22, 7))
        assertTrue(NotificationRules.isQuiet(23, 22, 7))
        assertTrue(NotificationRules.isQuiet(0, 22, 7))
        assertTrue(NotificationRules.isQuiet(6, 22, 7))
        assertFalse(NotificationRules.isQuiet(7, 22, 7))
        assertFalse(NotificationRules.isQuiet(12, 22, 7))
        assertFalse(NotificationRules.isQuiet(21, 22, 7))
    }

    @Test
    fun equalHoursMeanNoQuietHours() {
        for (hour in 0..23) assertFalse(NotificationRules.isQuiet(hour, 5, 5))
    }

    @Test
    fun newThreadIsPostedAndRecorded() {
        val d = NotificationRules.decide(listOf(item("1", 500)), emptyMap(), all, firstCheck = false)
        assertEquals(listOf("1"), d.post.map { it.id })
        assertEquals(mapOf("1" to 500L), d.notified)
    }

    @Test
    fun sameUpdateIsNotPostedTwice() {
        val d = NotificationRules.decide(listOf(item("1", 500)), mapOf("1" to 500L), all, firstCheck = false)
        assertTrue(d.post.isEmpty())
        assertEquals(mapOf("1" to 500L), d.notified)
    }

    @Test
    fun newActivityIsPostedAgain() {
        val d = NotificationRules.decide(listOf(item("1", 900)), mapOf("1" to 500L), all, firstCheck = false)
        assertEquals(listOf("1"), d.post.map { it.id })
        assertEquals(mapOf("1" to 900L), d.notified)
    }

    @Test
    fun readAndMissingThreadsArePrunedAndReportedGone() {
        val items = listOf(item("1"), item("2", unread = false))
        val d = NotificationRules.decide(items, mapOf("1" to 1_000L, "2" to 1_000L, "3" to 1_000L), all, firstCheck = false)
        assertTrue(d.post.isEmpty())
        assertEquals(mapOf("1" to 1_000L), d.notified)
        assertEquals(setOf("2", "3"), d.gone)
    }

    @Test
    fun onlyChosenReasons() {
        val items = listOf(item("1", reason = Reason.MENTION), item("2", reason = Reason.SUBSCRIBED))
        val d = NotificationRules.decide(items, emptyMap(), setOf(Reason.MENTION), firstCheck = false)
        assertEquals(listOf("1"), d.post.map { it.id })
        // other one counts as seen, so adding reasons later won't resurface it
        assertEquals(setOf("1", "2"), d.notified.keys)
    }

    @Test
    fun snoozedThreadsAreSkipped() {
        val items = listOf(item("1"), item("2"))
        val d = NotificationRules.decide(items, emptyMap(), all, firstCheck = false, skip = { it.id == "2" })
        assertEquals(listOf("1"), d.post.map { it.id })
    }

    @Test
    fun snoozedThreadComesBackWithNewActivityOnceSnoozeEnds() {
        val first = NotificationRules.decide(listOf(item("1", 500)), emptyMap(), all, firstCheck = false, skip = { true })
        assertTrue(first.post.isEmpty())
        val later = NotificationRules.decide(listOf(item("1", 800)), first.notified, all, firstCheck = false)
        assertEquals(listOf("1"), later.post.map { it.id })
    }

    @Test
    fun firstCheckOnlyRecords() {
        val d = NotificationRules.decide(listOf(item("1"), item("2")), emptyMap(), all, firstCheck = true)
        assertTrue(d.post.isEmpty())
        assertEquals(setOf("1", "2"), d.notified.keys)
    }

    @Test
    fun postsAreCappedNewestFirst() {
        val items = (1..30).map { item("$it", updatedAt = it.toLong()) }
        val d = NotificationRules.decide(items, emptyMap(), all, firstCheck = false)
        assertEquals(NotificationRules.MAX_PER_CHECK, d.post.size)
        assertEquals("30", d.post.first().id)
        assertEquals(30, d.notified.size)
    }

    @Test
    fun links() {
        assertEquals("https://github.com/octo/repo/pull/7", NotificationRules.link(item("1")))
        assertEquals("https://github.com/octo/repo/issues/7", NotificationRules.link(item("1", kind = SubjectKind.ISSUE)))
        val answered = item("1", kind = SubjectKind.ISSUE).copy(latestCommentUrl = "https://api.github.com/repos/octo/repo/issues/comments/99")
        assertEquals("https://github.com/octo/repo/issues/7#issuecomment-99", NotificationRules.link(answered))
        // without an answer GitHub names the issue itself
        assertEquals("https://github.com/octo/repo/issues/7", NotificationRules.link(answered.copy(latestCommentUrl = "https://api.github.com/repos/octo/repo/issues/7")))
        assertEquals("https://github.com/octo/repo", NotificationRules.link(item("1", kind = SubjectKind.RELEASE, number = null)))
    }

    @Test
    fun pollInterval() {
        assertTrue(NotificationRules.tooSoon(now = 100_000, lastCheck = 50_000, pollIntervalSeconds = 60))
        assertFalse(NotificationRules.tooSoon(now = 200_000, lastCheck = 50_000, pollIntervalSeconds = 60))
        assertFalse(NotificationRules.tooSoon(now = 100_000, lastCheck = 0, pollIntervalSeconds = 60))
    }

    @Test
    fun reasonGroups() {
        assertEquals(ReasonGroup.WATCHING, NotificationRules.group(Reason.OTHER))
        assertEquals(ReasonGroup.YOURS, NotificationRules.group(Reason.AUTHOR))
        assertEquals(ReasonGroup.CHECKS, NotificationRules.group(Reason.CI))
    }

    @Test
    fun newIssueInOwnRepoIsWanted() {
        val issue = item("1", reason = Reason.SUBSCRIBED, kind = SubjectKind.ISSUE)
        val base = setOf(Reason.MENTION)
        assertTrue(NotificationRules.wanted(issue, base, "octo", ownRepos = true, quietBots = true))
        assertFalse(NotificationRules.wanted(issue, base, "someone", ownRepos = true, quietBots = true))
        assertFalse(NotificationRules.wanted(issue, base, "octo", ownRepos = false, quietBots = true))
        assertEquals(ReasonGroup.YOURS, NotificationRules.group(issue, "octo"))
        assertEquals(ReasonGroup.WATCHING, NotificationRules.group(issue, "someone"))
    }

    @Test
    fun botsAreQuietEvenWhenTheyAskForReview() {
        val bump = item("1").copy(title = "Bump okhttp from 4.12.0 to 5.0.0")
        assertFalse(NotificationRules.wanted(bump, all, "octo", ownRepos = true, quietBots = true))
        assertTrue(NotificationRules.wanted(bump, all, "octo", ownRepos = true, quietBots = false))
    }

    @Test
    fun linksLeadToTheServerOfTheAccount() {
        val web = "https://ghe.example.com"
        assertEquals("$web/octo/repo/pull/7", NotificationRules.link(item("1"), web))
        assertEquals("$web/octo/repo", NotificationRules.link(item("1", kind = SubjectKind.RELEASE, number = null), web))
    }

    @Test fun onlyAMarkOnItsWayKeepsAThreadQuiet() {
        val item = io.github.professorengineergit.tentako.core.GitHubApi.parseNotifications(
            """[{"id":"7","unread":true,"reason":"comment","updated_at":"2026-12-30T14:00:00Z","last_read_at":null,
            "subject":{"title":"Talk","url":null,"latest_comment_url":null,"type":"Issue"},"repository":{"full_name":"o/r","html_url":"https://github.com/o/r"}}]""",
        ).single()
        val mark = io.github.professorengineergit.tentako.data.Outbox.Pending(
            "a", io.github.professorengineergit.tentako.data.Outbox.Kind.READ, threadId = "7", createdAt = item.updatedAt + 1, notBefore = 0,
        )
        assertTrue(NotificationRules.handled(item, listOf(mark)))
        assertFalse(NotificationRules.handled(item, listOf(mark.copy(threadId = "8"))))
        // somebody wrote again after it was read
        assertFalse(NotificationRules.handled(item, listOf(mark.copy(createdAt = item.updatedAt - 1))))
        assertFalse(NotificationRules.handled(item, listOf(mark.copy(error = "refused"))))
    }
}
