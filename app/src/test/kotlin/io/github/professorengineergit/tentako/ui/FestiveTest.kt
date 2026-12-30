package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FestiveTest {
    private fun Sky.wait(seconds: Float): Int = (1..(seconds * 20).toInt()).count { step(0.05f, every = 1000f) }

    @Test fun byItselfInSlowMotion() {
        val sky = Sky()
        assertEquals(1, sky.wait(1f))
        assertEquals(0, sky.wait(8f))
        assertEquals(1, sky.burning)
        sky.wait(3f)
        assertEquals(0, sky.burning)
    }

    @Test fun lightedByHandAtFullSpeed() {
        val sky = Sky()
        sky.wait(12f)
        sky.light(0.5f, 0.5f)
        sky.wait(3f)
        assertEquals(1, sky.burning)
        sky.wait(1f)
        assertEquals(0, sky.burning)
    }
}
