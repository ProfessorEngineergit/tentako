package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import android.opengl.GLES30.*
import io.github.professorengineergit.tentako.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** blocks of one moment, written as plain numbers so that thousands cost nothing */
internal class Tiles(capacity: Int) {
    val data = FloatArray(capacity * STRIDE)
    var count = 0
        private set
    private var qx = 0f
    private var qy = 0f
    private var qz = 0f
    private var qw = 1f

    fun clear() { count = 0; straight() }
    fun straight() { qx = 0f; qy = 0f; qz = 0f; qw = 1f }

    /** for the blocks that follow, [angle] in radians around an axis of length 1 */
    fun turn(x: Float, y: Float, z: Float, angle: Float) {
        val s = sin(angle / 2f)
        qx = x * s; qy = y * s; qz = z * s; qw = cos(angle / 2f)
    }

    fun put(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: FloatArray, glow: Float, spill: FloatArray = NONE, lit: Float = 1f, tone: Float = 1f) {
        var i = count * STRIDE
        if (i >= data.size) return
        data[i++] = x; data[i++] = y; data[i++] = z
        i += 3
        data[i++] = sx; data[i++] = sy; data[i++] = sz
        data[i++] = qx; data[i++] = qy; data[i++] = qz; data[i++] = qw
        data[i++] = color[0] * tone; data[i++] = color[1] * tone; data[i++] = color[2] * tone; data[i++] = glow
        data[i++] = spill[0] * lit; data[i++] = spill[1] * lit; data[i] = spill[2] * lit
        count++
    }

    /** both hold the same blocks, [later] a moment on */
    fun moveTo(later: Tiles) {
        for (n in 0 until minOf(count, later.count)) {
            val i = n * STRIDE
            for (k in 0..2) data[i + 3 + k] = later.data[i + k] - data[i + k]
        }
    }

    companion object {
        const val STRIDE = 20
        private val NONE = FloatArray(3)
    }
}

internal class Camera {
    var x = 0f; var y = 0f; var z = 0f
    var toX = 0f; var toY = 0f; var toZ = 0f
    var zoom = 2f; var focus = 10f; var blur = 0f; var roll = 0f
    fun at(x: Float, y: Float, z: Float) { this.x = x; this.y = y; this.z = z }
    fun look(x: Float, y: Float, z: Float) { toX = x; toY = y; toZ = z }
}

/**
 * Photographs blocks: every picture is the mean of several, spread over the time the shutter is open and over the
 * opening of the lens. Blur from speed and depth come out of that on their own.
 */
internal class TileStage(context: Context, private val target: GlTarget, private val wide: Boolean, capacity: Int) {
    private val blocks = GlProgram(context, intArrayOf(R.raw.recap_tile), R.raw.recap_tile_vertex)
    private val average = GlProgram(context, R.raw.recap_average)
    private val shot = GlTarget(target.width, target.height, wide, depth = true)
    private val buffer = ByteBuffer.allocateDirect(capacity * Tiles.STRIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val room: Int
    private val instances: Int
    private val corners: Int

    init {
        val names = IntArray(2)
        glGenVertexArrays(1, names, 0)
        room = names[0]
        glBindVertexArray(room)
        glGenBuffers(2, names, 0)
        val mesh = block()
        corners = mesh.size / 6
        glBindBuffer(GL_ARRAY_BUFFER, names[0])
        val data = ByteBuffer.allocateDirect(mesh.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(mesh)
        data.position(0)
        glBufferData(GL_ARRAY_BUFFER, mesh.size * 4, data, GL_STATIC_DRAW)
        for (i in 0..1) { glEnableVertexAttribArray(i); glVertexAttribPointer(i, 3, GL_FLOAT, false, 24, i * 12) }
        instances = names[1]
        glBindBuffer(GL_ARRAY_BUFFER, instances)
        glBufferData(GL_ARRAY_BUFFER, capacity * Tiles.STRIDE * 4, null, GL_DYNAMIC_DRAW)
        var at = 0
        listOf(3, 3, 3, 4, 4, 3).forEachIndexed { i, n ->
            glEnableVertexAttribArray(i + 2)
            glVertexAttribPointer(i + 2, n, GL_FLOAT, false, Tiles.STRIDE * 4, at * 4)
            glVertexAttribDivisor(i + 2, 1)
            at += n
        }
        glBindVertexArray(0)
    }

    /** [camera] is asked where it is at every part of the exposure, 0 to 1 */
    fun shoot(tiles: Tiles, shots: Int, air: FloatArray, fog: Float, key: FloatArray, rim: FloatArray, empty: Int, camera: (Float) -> Camera) {
        val n = if (wide) shots else 1
        glBindBuffer(GL_ARRAY_BUFFER, instances)
        buffer.clear()
        buffer.put(tiles.data, 0, tiles.count * Tiles.STRIDE).position(0)
        glBufferSubData(GL_ARRAY_BUFFER, 0, tiles.count * Tiles.STRIDE * 4, buffer)
        for (i in 0 until n) {
            shot.bind()
            glClearColor(air[0], air[1], air[2], 1f)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            glEnable(GL_DEPTH_TEST)
            glEnable(GL_CULL_FACE)
            glDisable(GL_BLEND)
            val moment = (i + 0.5f) / n
            val c = camera(moment)
            blocks.use()
            var fx = c.toX - c.x; var fy = c.toY - c.y; var fz = c.toZ - c.z
            val l = sqrt(fx * fx + fy * fy + fz * fz)
            fx /= l; fy /= l; fz /= l
            // right = ahead x up, tipped by the roll
            val ux = sin(c.roll); val uy = cos(c.roll)
            var rx = -fz * uy; var ry = fz * ux; var rz = fx * uy - fy * ux
            val s = sqrt(rx * rx + ry * ry + rz * rz)
            rx /= s; ry /= s; rz /= s
            blocks.set("uEye", c.x, c.y, c.z)
            blocks.set("uAhead", fx, fy, fz)
            blocks.set("uRight", rx, ry, rz)
            blocks.set("uUp", ry * fz - rz * fy, rz * fx - rx * fz, rx * fy - ry * fx)
            // golden angle: evenly over the lens, and mixed with the order in time
            val k = (i * 7) % n
            val radius = c.blur * sqrt((k + 0.5f) / n)
            val angle = k * 2.399963f
            blocks.set("uLens", c.zoom, c.focus, radius * cos(angle), radius * sin(angle))
            blocks.set("uShift", (((i * 0.618034f) % 1f) - 0.5f) * 2f / target.width, (((i * 0.381966f + 0.3f) % 1f) - 0.5f) * 2f / target.height)
            blocks["uAspect"] = target.width.toFloat() / target.height
            blocks["uMoment"] = moment
            blocks["uAir"] = air
            blocks["uKey"] = key
            blocks["uRim"] = rim
            blocks["uFog"] = fog
            glBindVertexArray(room)
            glDrawArraysInstanced(GL_TRIANGLES, 0, corners, tiles.count)
            glDisable(GL_DEPTH_TEST)
            glDisable(GL_CULL_FACE)
            glBindVertexArray(empty)
            target.bind()
            if (i > 0) { glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE) }
            average.use()
            average.texture("uTex", shot.texture)
            average["uPart"] = 1f / n
            average.draw()
        }
        glDisable(GL_BLEND)
    }

    /** corner and normal of a cube with soft edges */
    private fun block(): FloatArray {
        val out = ArrayList<Float>()
        val steps = floatArrayOf(-1f, -0.45f, 0f, 0f, 0.45f, 1f)
        fun point(axis: Int, side: Float, i: Int, j: Int) {
            val u = (axis + 1) % 3
            val w = (axis + 2) % 3
            val n = FloatArray(3)
            n[axis] = side; n[u] = steps[i]; n[w] = steps[j]
            val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            val c = FloatArray(3)
            c[axis] = side; c[u] = if (i < 3) -1f else 1f; c[w] = if (j < 3) -1f else 1f
            c.forEach(out::add)
            n.forEach { out.add(it / l) }
        }
        for (axis in 0..2) for (side in listOf(-1f, 1f)) for (i in 0 until 5) for (j in 0 until 5) {
            val a = listOf(i to j, i + 1 to j, i + 1 to j + 1, i to j, i + 1 to j + 1, i to j + 1)
            for ((x, y) in if (side > 0) a else a.reversed()) point(axis, side, x, y)
        }
        return out.toFloatArray()
    }
}
