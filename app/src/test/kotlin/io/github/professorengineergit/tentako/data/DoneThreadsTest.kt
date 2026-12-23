package io.github.professorengineergit.tentako.data

import io.github.professorengineergit.tentako.core.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoneThreadsTest {
    private fun thread(updatedAt: Long): Notification = Demo.notifications().first().copy(id = "7", updatedAt = updatedAt)

    @Test
    fun staysAwayUntilSomethingNewHappens() {
        val done = mapOf("7" to 100L)
        assertTrue(DoneThreads.isDone(done, thread(100)))
        assertTrue(DoneThreads.isDone(done, thread(90)))
        assertFalse(DoneThreads.isDone(done, thread(101)))
        assertFalse(DoneThreads.isDone(emptyMap(), thread(100)))
    }

    @Test
    fun forgetsTheOldestFirst() {
        assertEquals(setOf("b", "c"), DoneThreads.trim(mapOf("a" to 1L, "b" to 2L, "c" to 3L), max = 2).keys)
    }
}
