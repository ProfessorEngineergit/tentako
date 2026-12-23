package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreKeysTest {
    private val kinds = listOf("review:", "viewed:")

    @Test
    fun everyAccountHasItsOwn() {
        val name = StoreKeys.of("review:", "octocat", "o/r#1")
        assertEquals("o/r#1", StoreKeys.parse("review:", "octocat", name))
        assertNull(StoreKeys.parse("review:", "hubot", name))
        assertNull(StoreKeys.parse("viewed:", "octocat", name))
        // one name is the start of the other
        assertNull(StoreKeys.parse("review:", "octo", name))
    }

    @Test
    fun entriesFromBeforeAccountsMoveOnce() {
        val moves = StoreKeys.adopt(listOf("review:o/r#1", "viewed:?|o/r#2", "review:hubot|o/r#3", "read:o/r#4"), kinds, "octocat", "?")
        assertEquals(mapOf("review:o/r#1" to "review:octocat|o/r#1", "viewed:?|o/r#2" to "viewed:octocat|o/r#2"), moves)
        // never over something newer
        assertTrue(StoreKeys.adopt(listOf("review:o/r#1", "review:octocat|o/r#1"), kinds, "octocat", "?").isEmpty())
        // still unknown: its own entries stay
        assertTrue(StoreKeys.adopt(listOf("viewed:?|o/r#2"), kinds, "?", "?").isEmpty())
    }

    @Test
    fun outboxTagsMatchTheirPullRequestOnly() {
        val tag = PullsOutbox.tag(Change.MERGE, "o/r#1")
        assertTrue(PullsOutbox.isFor(tag, "o/r#1"))
        assertFalse(PullsOutbox.isFor(tag, "o/r#12"))
        assertFalse(PullsOutbox.isFor(tag, "o/r"))
        assertFalse(PullsOutbox.isFor("labels:o/r#1", "o/r#1"))
        assertFalse(PullsOutbox.isFor(null, "o/r#1"))
    }
}
