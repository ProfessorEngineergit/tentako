package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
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

    @Test fun theSameTowardsTheEnd() {
        assertTrue(farUp(3, 0, 6, mapOf(4 to 100, 5 to 8000), 170, 3000f))
        assertFalse(farUp(3, 0, 6, mapOf(4 to 100, 5 to 800), 170, 3000f))
        // only the rest of one long comment
        assertTrue(farUp(5, 5000, 6, emptyMap(), 170, 3000f))
        assertFalse(farUp(5, -20, 6, emptyMap(), 170, 3000f))
    }

    @Test fun oneButtonForBothEnds() {
        assertEquals(false, jumpsUp(up = true, down = true, forward = true))
        assertEquals(true, jumpsUp(up = true, down = true, forward = false))
        assertEquals(true, jumpsUp(up = true, down = false, forward = true))
        assertEquals(false, jumpsUp(up = false, down = true, forward = false))
        assertEquals(null, jumpsUp(up = false, down = false, forward = true))
    }
}
