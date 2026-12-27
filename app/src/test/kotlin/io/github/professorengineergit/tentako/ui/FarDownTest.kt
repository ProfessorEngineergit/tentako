package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FarDownTest {
    @Test fun oneLongItemCounts() {
        assertTrue(farDown(3, 0, mapOf(0 to 100, 1 to 8000, 2 to 100), 170, 3000f))
        assertFalse(farDown(3, 0, mapOf(0 to 100, 1 to 800, 2 to 100), 170, 3000f))
    }

    @Test fun unseenOnesAreGuessed() {
        assertTrue(farDown(20, 0, emptyMap(), 170, 3000f))
        assertFalse(farDown(10, 50, emptyMap(), 170, 3000f))
        assertFalse(farDown(0, 0, emptyMap(), 0, 0f))
    }
}
