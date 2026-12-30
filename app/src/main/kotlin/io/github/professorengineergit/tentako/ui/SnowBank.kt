package io.github.professorengineergit.tentako.ui

import android.graphics.Bitmap
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** paints a [SnowField] pixel by pixel. The grain is worked out once, so a few columns can be redone in a frame */
internal class SnowBank(val width: Int, private val density: Float, private val dark: Boolean, private val gold: Boolean = false) {
    val height = ((UP + DOWN) * density).roundToInt()
    val picture: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val lumps = FloatArray(width * height)
    private val crumbs = FloatArray(width * height)
    private val patches = FloatArray(width) { noise(it / density / 7f, 31f) - 0.5f }
    private var pixels = IntArray(0)

    init {
        for (y in 0 until height) for (x in 0 until width) {
            val u = x / density
            val v = UP - y / density
            lumps[y * width + x] = 1.1f * noise(u / 6.5f, v / 5f + 20f) + 0.35f * noise(u / 2.3f, v / 2.3f + 50f) + 0.1f * noise(u * 1.4f, v * 1.4f + 90f)
            crumbs[y * width + x] = (noise(u * 1.5f, v * 1.5f) - 0.5f) * 1.5f + (noise(u * 3.4f + 40f, v * 3.4f) - 0.5f) * 1.2f
        }
    }

    /** the columns [from] until [to] */
    fun paint(field: SnowField, from: Int, to: Int) {
        val start = from.coerceIn(0, width)
        val wide = to.coerceIn(0, width) - start
        if (wide <= 0) return
        if (pixels.size < wide * height) pixels = IntArray(wide * height)
        for (c in 0 until wide) {
            val x = start + c
            val tall = tall(field, x)
            val steep = (tall(field, x + 3) - tall(field, x - 3)) * density / 6f
            // a thin layer has holes
            val closed = smooth(0.1f, 1.7f, tall + patches[x] * 1.6f)
            val loose = min(1f, 0.35f + tall / 4f)
            for (y in 0 until height) pixels[y * wide + c] = pixel(x, y, tall, steep, closed, loose)
        }
        picture.setPixels(pixels, 0, wide, start, 0, wide, height)
    }

    private fun pixel(x: Int, y: Int, tall: Float, steep: Float, closed: Float, loose: Float): Int {
        val v = UP - y / density
        val at = y * width + x
        val inside = tall - v + crumbs[at] * loose
        val cover = closed * smooth(-0.6f, 1.1f, inside) * smooth(-1.4f, 0.5f, v + crumbs[at] * 0.5f)
        if (cover <= 0.004f) return 0
        val right = lumps[y * width + min(x + 1, width - 1)]
        val down = lumps[min(y + 1, height - 1) * width + x]
        val dx = (right - lumps[at]) * density * 0.7f + steep * 0.5f * smooth(5f, 0f, inside)
        val dy = (down - lumps[at]) * density * 0.7f + 0.6f * smooth(3.5f, 0f, inside)
        val lit = ((-0.5f * dx + 0.7f * dy + 0.62f) / sqrt(1f + dx * dx + dy * dy)).coerceIn(0f, 1f)
        val deep = smooth(0f, 10f, inside) * 0.1f
        val bright = ((if (dark) 0.62f else 0.74f) + (if (dark) 0.24f else 0.28f) * lit - deep + (hash(x, y) - 0.5f) * 0.03f).coerceIn(0f, 1f)
        if (gold) return glitter(x, y, bright, cover)
        val cool = (1f - bright) * (if (dark) 0.14f else 0.7f)
        val r = ((bright - cool) * 253).roundToInt().coerceIn(0, 255)
        val g = ((bright - cool * 0.58f) * 254).roundToInt().coerceIn(0, 255)
        val b = (bright * 255).roundToInt().coerceIn(0, 255)
        return ((cover * 246).roundToInt() shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** gold dust, a few coloured pieces in it */
    private fun glitter(x: Int, y: Int, bright: Float, cover: Float): Int {
        val piece = 1.2f * density
        val pick = hash((x / piece).toInt() + 11, (y / piece).toInt() + 5)
        val color = when { pick > 0.96f -> 0xFFFFFF; pick > 0.9f -> 0xF6B4DC; pick > 0.84f -> 0xB3B4FF; pick > 0.55f -> 0xFFE2A8; pick > 0.25f -> 0xF6BE62; else -> 0xDB9234 }
        val light = (bright * if (dark) 1.08f else 1f).coerceIn(0f, 1f)
        fun part(shift: Int) = ((color shr shift and 0xFF) * light).roundToInt().coerceIn(0, 255) shl shift
        return ((cover * 250).roundToInt() shl 24) or part(16) or part(8) or part(0)
    }

    private fun tall(field: SnowField, x: Int): Float {
        val u = (x / density).coerceIn(0f, field.width - 1f)
        val i = u.toInt()
        val a = field.depth[i]
        return a + (field.depth[min(i + 1, field.width - 1)] - a) * (u - i)
    }

    companion object {
        /** dp above and below the edge it lies on */
        const val UP = 18f
        const val DOWN = 2f

        fun crest(u: Float): Float = 1.6f + 5.6f * smooth(0.2f, 0.85f, noise(u / 58f + 3f, 1f)) + 2.2f * noise(u / 19f, 7f) + 0.7f * noise(u / 5.5f, 11f)

        private fun smooth(from: Float, to: Float, x: Float): Float = ((x - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

        private fun hash(x: Int, y: Int): Float {
            var h = x * 374761393 + y * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFFFF) / 16777215f
        }

        private fun noise(x: Float, y: Float): Float {
            val i = floor(x).toInt()
            val j = floor(y).toInt()
            val s = smooth(0f, 1f, x - i)
            val t = smooth(0f, 1f, y - j)
            val a = hash(i, j) + (hash(i + 1, j) - hash(i, j)) * s
            val b = hash(i, j + 1) + (hash(i + 1, j + 1) - hash(i, j + 1)) * s
            return a + (b - a) * t
        }
    }
}
