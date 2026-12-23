package io.github.professorengineergit.tentako.features.pulls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiffResumeTest {
    @Test
    fun savesTheSpot() {
        val spot = DiffResume.Spot("docs/a b.md", 12, 40)
        assertEquals(spot, DiffResume.read(DiffResume.write(spot, 5)))
        assertNull(DiffResume.read("docs"))
    }

    @Test
    fun theOldestGoFirst() {
        fun at(time: Long) = DiffResume.write(DiffResume.Spot("a", 1, 0), time)
        val all = mapOf("new" to at(30), "old" to at(10), "from before" to "a\u00001\u00000", "middle" to at(20))
        assertEquals(listOf("old", "from before"), DiffResume.tooOld(all, 2))
        assertEquals(emptyList<String>(), DiffResume.tooOld(all, 4))
    }
}
