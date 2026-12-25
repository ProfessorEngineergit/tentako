package io.github.professorengineergit.tentako.ui

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** how high the snow lies on a bar, one number per dp. It falls, slides and can be pushed around */
internal class SnowField(val width: Int) {
    private val crest = FloatArray(width) { SnowBank.crest(it.toFloat()) }
    /** a first dusting, so that the bar is never quite bare */
    val depth = FloatArray(width) { crest[it] * DUSTING }

    /** quick at first, slower the more there is. Heaps beside a swept spot sink back the same way */
    fun grow(seconds: Float) {
        val part = 1f - exp(-seconds / SETTLE)
        for (i in depth.indices) depth[i] += (crest[i] - depth[i]) * part
    }

    /**
     * a finger at [at], [above] the bar. Most of what it hits is pushed to the side it moves to ([push] < 0: left, 0: both).
     * Gives back what flies off instead
     */
    fun sweep(at: Float, above: Float, push: Float): Float {
        val low = max(0f, above - TIP)
        var hit = 0f
        for (i in reach(at, FINGER)) {
            val d = (i - at) / FINGER
            val left = low + FINGER * (1f - sqrt(max(0f, 1f - d * d)))
            if (depth[i] > left) { hit += depth[i] - left; depth[i] = left }
        }
        if (hit <= 0f) return 0f
        var lost = hit * (1f - PUSHED)
        val sides = if (push == 0f) listOf(-1f, 1f) else listOf(if (push < 0f) -1f else 1f)
        for (side in sides) {
            val share = hit * PUSHED / sides.size
            repeat(HEAP) { n ->
                val i = (at + side * (FINGER * 0.8f + n)).toInt()
                val more = share * 2f * (HEAP - n) / (HEAP * (HEAP + 1))
                val room = if (i in depth.indices) max(0f, HIGHEST - depth[i]) else 0f
                val put = min(room, more)
                if (put > 0f) depth[i] += put
                lost += more - put
            }
        }
        return lost
    }

    /** too steep slides down. False once everything lies still */
    fun slide(range: IntRange): Boolean {
        var moved = false
        for (i in max(0, range.first) until min(width - 1, range.last)) {
            val over = abs(depth[i] - depth[i + 1]) - STEEP
            if (over <= 0.02f) continue
            val m = over * 0.3f * if (depth[i] > depth[i + 1]) 1f else -1f
            depth[i] -= m
            depth[i + 1] += m
            moved = true
        }
        return moved
    }

    private fun reach(at: Float, by: Float) = max(0, (at - by).toInt())..min(width - 1, (at + by).toInt() + 1)

    companion object {
        const val FINGER = 16f
        const val HIGHEST = 14f
        const val HEAP = 12
        private const val SETTLE = 50f
        private const val DUSTING = 0.14f
        private const val TIP = 9f
        private const val PUSHED = 0.6f
        private const val STEEP = 0.8f
    }
}
