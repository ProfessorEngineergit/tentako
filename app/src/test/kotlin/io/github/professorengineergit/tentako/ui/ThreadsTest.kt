package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import io.github.professorengineergit.tentako.data.Demo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadsTest {
    @Test fun codeInTitles() {
        assertEquals(listOf("Fix " to false, "null" to true, " in " to false, "a`b" to true), titleParts("Fix `null` in ``a`b``"))
        assertEquals(listOf("one ` alone" to false), titleParts("one ` alone"))
        assertEquals(listOf("x" to true), titleParts("`x`"))
    }

    @Test fun emojiCodesInTitles() {
        assertEquals(listOf("\uD83D\uDC1B fix " to false, ":bug:" to true), titleParts(":bug: fix `:bug:`"))
        assertEquals(listOf("at 10:30: done" to false), titleParts("at 10:30: done"))
    }

    @Test fun numberIsNeverCut() {
        // everything fits
        assertEquals(Triple(100, 60, 30), repoLabelWidths(300, 100, 60, 30, 40))
        // the owner gives way first, then disappears, then the name shrinks
        assertEquals(Triple(50, 60, 30), repoLabelWidths(140, 100, 60, 30, 40))
        assertEquals(Triple(0, 60, 30), repoLabelWidths(110, 100, 60, 30, 40))
        assertEquals(Triple(0, 40, 30), repoLabelWidths(70, 100, 60, 30, 40))
        assertEquals(Triple(0, 0, 20), repoLabelWidths(20, 100, 60, 30, 40))
    }

    @Test fun readEndsWithNewActivity() {
        val item = Demo.notifications().first().copy(id = "1", updatedAt = 100)
        val read = mapOf("1" to 100L)
        assertTrue(read.covers(item))
        assertFalse(read.covers(item.copy(updatedAt = 101)))
        assertFalse(read.covers(item.copy(id = "2")))
    }

    @Test fun whatIsOnScreenIsRead() {
        val item = Demo.notifications().first().copy(updatedAt = 100, unread = true)
        assertTrue(isReadBy(item, 100, answered = false, openMarksRead = true))
        // came after the page was loaded
        assertFalse(isReadBy(item, 99, answered = true, openMarksRead = true))
        assertFalse(isReadBy(item, 100, answered = false, openMarksRead = false))
        assertTrue(isReadBy(item, 100, answered = true, openMarksRead = false))
        assertFalse(isReadBy(item.copy(unread = false), 100, answered = true, openMarksRead = true))
    }

    @Test fun discussionsAreFoundByTheirTitle() {
        val item = Demo.notifications().first().copy(kind = SubjectKind.DISCUSSION, repository = "a/b", title = "Hello", number = null)
        val state = InboxState(listed = listOf(item))
        assertEquals(item, state.discussionOf("A/b", 5, "Hello "))
        assertEquals(null, state.discussionOf("a/b", 5, "Other"))
        assertEquals(null, state.discussionOf("a/c", 5, "Hello"))
        assertEquals(null, InboxState(listed = listOf(item.copy(number = 6))).discussionOf("a/b", 5, "Hello"))
        assertEquals(null, InboxState(listed = listOf(item.copy(account = "work"))).discussionOf("a/b", 5, "Hello"))
    }

    @Test fun oldReadMentionsDoNotBuryWhatIsNew() {
        fun item(id: String, at: Long, reason: Reason, unread: Boolean) = Demo.notifications().first().copy(id = id, updatedAt = at, reason = reason, unread = unread, kind = SubjectKind.ISSUE)
        val sections = byNeed(
            listOf(item("answer", 9, Reason.COMMENT, true), item("opened", 8, Reason.AUTHOR, false), item("asked", 7, Reason.MENTION, true), item("old", 1, Reason.MENTION, false)), "me",
        ).filter { it.items.isNotEmpty() }
        assertEquals(listOf(listOf("asked"), listOf("answer"), listOf("opened", "old")), sections.map { s -> s.items.map { it.id } })
    }

    @Test fun repeatedThreadsAreThereOnce() {
        val item = Demo.notifications().first().copy(id = "1", updatedAt = 100)
        val other = item.copy(id = "2", updatedAt = 200, account = "work")
        assertEquals(listOf("2", "1"), mergeInbox(listOf(item, item.copy(updatedAt = 90)), listOf(listOf(other))).map { it.id })
    }

    @Test fun statesOfManyThreads() {
        val query = ThreadStates.query(listOf("octo/app" to 1, "octo/app" to 2, "octo/app" to 1, "bad\") { x }/y" to 3))
        assertTrue(query.contains("r0: repository(owner: \"octo\", name: \"app\") { nameWithOwner i1: issueOrPullRequest(number: 1) { ...I ...P } i2:"))
        assertFalse(query.contains("bad"))
        val answer = """{"data":{"r0":{"nameWithOwner":"octo/app",
            "i1":{"__typename":"Issue","number":1,"title":"A","state":"CLOSED","stateReason":"DUPLICATE","author":{"login":"ann"}},
            "i2":{"__typename":"PullRequest","number":2,"title":"B","state":"OPEN","isDraft":true,"author":null},"i3":null},"r1":null}}"""
        assertEquals(
            listOf(("octo/app" to 1) to ThreadSeed("A", ItemState.NOT_PLANNED, false, "ann"), ("octo/app" to 2) to ThreadSeed("B", ItemState.DRAFT, true)),
            ThreadStates.parse(answer),
        )
    }

    @Test fun theTitleSaysHowARunEnded() {
        assertEquals(false, runOutcome("CI workflow run failed for main branch"))
        assertEquals(true, runOutcome("Retry failed jobs workflow run, Attempt #2 succeeded for fix branch"))
        assertEquals(null, runOutcome("CI workflow run cancelled for main branch"))
        assertEquals(null, runOutcome("Failed to load"))
    }
}
