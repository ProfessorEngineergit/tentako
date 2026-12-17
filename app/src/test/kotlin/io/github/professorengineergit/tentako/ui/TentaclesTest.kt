package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class TentaclesTest {
    private fun creature() = Tentacles(unit = 1f).apply { centerX = 200f; centerY = 300f; pose(0f) }

    @Test fun fingerPushesArmsAwayAndTheySpringBack() {
        val body = creature()
        val tip = Tentacles.POINTS - 1
        val finger = Offset(body.x[tip] + 8f, body.y[tip])
        val before = hypot(body.x[tip] - finger.x, body.y[tip] - finger.y)
        var entered = 0
        repeat(60) { body.pose(0f); entered += body.step(1 / 60f, finger, Offset.Zero) }
        val after = hypot(body.x[tip] - finger.x, body.y[tip] - finger.y)
        assertTrue("moved away: $before -> $after", after > before + 5f)
        assertTrue(entered > 0)
        repeat(900) { body.pose(0f); body.step(1 / 60f, null, Offset.Zero) }
        assertTrue(body.resting())
    }

    @Test fun pokingTheBodySquishesItAndMissingDoesNot() {
        val body = creature()
        assertTrue(!body.poke(Offset(10f, 10f)))
        assertTrue(body.poke(Offset(205f, 295f)))
        body.step(1 / 60f, null, Offset.Zero)
        assertTrue(body.squish > 0f && body.flare > 0f)
    }

    @Test fun armsAreDrawnFarToNear() {
        val body = creature()
        for (i in 1 until Tentacles.ARMS) assertTrue(body.armDepth[body.order[i - 1]] >= body.armDepth[body.order[i]])
    }
}
