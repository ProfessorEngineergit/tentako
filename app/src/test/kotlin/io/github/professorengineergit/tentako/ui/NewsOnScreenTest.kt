package io.github.professorengineergit.tentako.ui

import io.github.professorengineergit.tentako.core.Notification
import io.github.professorengineergit.tentako.core.RateLimit
import io.github.professorengineergit.tentako.core.Reason
import io.github.professorengineergit.tentako.core.SubjectKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsOnScreenTest {
    private fun entry(at: Long, unread: Boolean = true) =
        Notification("1", "o/r", "Title", SubjectKind.DISCUSSION, Reason.COMMENT, unread, at, null, "https://github.com/o/r/discussions/7")

    @Test fun `a page that is open gets what came after it`() {
        assertTrue(isBehind(entry(101), 100))
        assertFalse(isBehind(entry(100), 100))
        assertFalse(isBehind(entry(101, unread = false), 100))
    }

    @Test fun `what is there when the app starts counts as new`() {
        assertTrue(Arrivals.any(emptyList(), listOf(entry(5))))
        assertTrue(Arrivals.any(listOf(entry(5)), listOf(entry(6))))
        assertFalse(Arrivals.any(listOf(entry(5)), listOf(entry(5))))
        assertFalse(Arrivals.any(emptyList(), listOf(entry(5, unread = false))))
    }

    @Test fun `a busy hour does not stop the inbox`() {
        fun core(left: Int) = RateLimit("core", 5000, left, resetAt = 1_000)
        assertTrue(Background.enough(null, 0))
        assertTrue(Background.enough(core(250), 0))
        assertFalse(Background.enough(core(5), 0))
        // the hour is over, nobody has asked since
        assertTrue(Background.enough(core(5), 1_000))
    }
}
