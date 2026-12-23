package io.github.professorengineergit.tentako.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentsTest {
    @Test fun plainMotorsGetTheSameRhythm() {
        listOf(Moments.star, Moments.starSweep, Moments.unstar, Moments.sneak, Moments.forked, Moments.born, Moments.merged).forEach { beats ->
            val (times, strengths) = Moments.wave(beats)
            assertEquals(times.size, strengths.size)
            assertTrue(times.isNotEmpty() && times.all { it > 0 })
            assertTrue(strengths.all { it in 0..255 } && strengths.any { it > 0 })
            // a feeling, not an alarm
            assertTrue("${times.sum()} ms", times.sum() < 1_500)
        }
    }

    @Test fun takingAStarBackIsQuieterThanGivingIt() {
        assertTrue(Moments.wave(Moments.unstar).second.max() < Moments.wave(Moments.star).second.max())
    }
}
