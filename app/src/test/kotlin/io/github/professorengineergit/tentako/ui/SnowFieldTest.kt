package io.github.professorengineergit.tentako.ui

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowFieldTest {
    private fun lying(seconds: Float) = SnowField(400).apply { grow(seconds) }

    @Test fun `it gets more the longer the app is open`() {
        val sums = listOf(10f, 60f, 300f, 1200f).map { lying(it).depth.sum() }
        assertEquals(sums.sorted(), sums)
        assertTrue(sums.first() * 3 < sums.last())
    }

    @Test fun `small steps end up where one big step does`() {
        val field = SnowField(400).apply { repeat(240) { grow(0.25f) } }
        assertEquals(lying(60f).depth.sum(), field.depth.sum(), 0.5f)
    }

    @Test fun `a finger clears its spot and no snow gets lost`() {
        val field = lying(600f)
        val before = field.depth.sum()
        val flown = field.sweep(200f, 0f, 1f)
        assertTrue(field.depth[200] < 0.1f)
        assertTrue(flown > 0f)
        assertEquals(before, field.depth.sum() + flown, 0.05f)
    }

    @Test fun `it is pushed ahead of the finger`() {
        val still = lying(600f).depth
        val field = lying(600f).apply { sweep(200f, 0f, 1f) }
        assertTrue(field.depth[215] > still[215])
        assertEquals(still[185], field.depth[185], 0.001f)
    }

    @Test fun `a finger well above touches nothing`() = assertEquals(0f, lying(600f).sweep(200f, 30f, 0f), 0f)

    @Test fun `it works at both ends`() {
        lying(600f).sweep(0f, 0f, -1f)
        lying(600f).sweep(399f, 0f, 1f)
        lying(600f).sweep(-40f, 0f, 0f)
    }

    @Test fun `steep walls slide until they rest`() {
        val field = lying(600f).apply { sweep(200f, 0f, 1f) }
        val before = field.depth.sum()
        var n = 0
        while (field.slide(0..400)) assertTrue(++n < 2000)
        assertFalse((0 until 399).any { abs(field.depth[it] - field.depth[it + 1]) > 0.9f })
        assertEquals(before, field.depth.sum(), 0.05f)
    }
}
