package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SwarmTest {
    private fun run(swarm: Swarm, seconds: Float, finger: Offset? = null) {
        repeat((seconds * 60).toInt()) { swarm.step(1 / 60f, finger, Offset.Zero) }
    }

    private fun formed(swarm: Swarm) = (0 until swarm.count).count { swarm.assigned(it) && swarm.formed[it] > 0.8f }

    @Test fun strokesGatherIntoASymbolAndLetGo() {
        val swarm = Swarm(400f, 800f, unit = 1f)
        // a short drift, then the first symbol starts gathering
        run(swarm, 0.3f)
        assertEquals(Swarm.Phase.DRIFT, swarm.phase)
        var completed = false
        var most = 0
        repeat(150) {
            swarm.step(1 / 60f, null, Offset.Zero)
            completed = completed || swarm.completed
            most = maxOf(most, formed(swarm))
        }
        assertTrue(completed)
        assertEquals(0, swarm.shape)
        assertTrue("formed: $most", most > 20)
        run(swarm, 2f)
        assertEquals(1, swarm.shape)
    }

    @Test fun aFingerStirsTheSymbolAndItLinesUpAgain() {
        val swarm = Swarm(400f, 800f, unit = 1f)
        swarm.hold(2, settle = true)
        val before = formed(swarm)
        val finger = Offset(swarm.centerX, swarm.centerY)
        run(swarm, 0.5f, finger)
        assertTrue(formed(swarm) < before)
        val near = (0 until swarm.count).filter { swarm.assigned(it) }.minOf { hypot(swarm.x[it] - finger.x, swarm.y[it] - finger.y) }
        assertTrue("pushed away: $near", near > 30f)
        run(swarm, 3f)
        assertTrue(formed(swarm) >= before * 0.9f)
    }

    @Test fun everySymbolHasSpotsInsideItsSquare() {
        repeat(Symbols.COUNT) { i ->
            val t = Symbols.targets(i, 200f, 200f, 200f, 15f, 120)
            assertTrue(t.x.size in 8..120)
            assertTrue(t.x.all { it in 95f..305f } && t.y.all { it in 95f..305f })
        }
    }

    @Test fun snowKeepsFallingAndStillFormsTheTick() {
        val swarm = Swarm(400f, 800f, unit = 1f)
        swarm.snow = true
        swarm.hold(3, settle = false)
        repeat(60 * 20) { swarm.step(1 / 60f, null, Offset.Zero, cycle = false) }
        val tick = (0 until swarm.count).filter(swarm::assigned)
        assertTrue(tick.count { swarm.formed[it] > 0.9f } > tick.size * 0.9f)
        val free = (0 until swarm.count).filter { !swarm.assigned(it) }
        assertTrue(free.all { swarm.y[it] in -60f..860f })
    }
}
