package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FlowStrokesTest {
    @Test fun fingerPushesStrokesAwayAndTheySpringBack() {
        val field = FlowStrokes(400f, 800f, unit = 1f)
        val finger = Offset(200f, 400f)
        val near = (0 until field.count).minBy { hypot(field.baseX[it] - finger.x, field.baseY[it] - finger.y) }
        val before = hypot(field.baseX[near] - finger.x, field.baseY[near] - finger.y)
        var entered = 0
        repeat(60) { entered += field.step(1 / 60f, finger, Offset.Zero) }
        val pushedAway = hypot(field.baseX[near] + field.ox[near] - finger.x, field.baseY[near] + field.oy[near] - finger.y)
        assertTrue("moved away: $before -> $pushedAway", pushedAway > before + 5f)
        assertTrue(entered > 0)
        repeat(600) { field.step(1 / 60f, null, Offset.Zero) }
        assertTrue(field.resting())
    }
}
