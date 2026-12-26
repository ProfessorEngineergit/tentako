package io.github.professorengineergit.tentako.features.people.markdown

import android.content.Context
import android.graphics.Typeface
import org.scilab.forge.jlatexmath.FontInfo
import ru.noties.jlatexmath.awt.AndroidGraphics2D
import ru.noties.jlatexmath.awt.Font
import java.io.File
import java.nio.ByteBuffer

/**
 * Omega, otimes and a few more sit on the code of the soft hyphen in the TeX fonts, and Android never draws that one.
 * Those letters come from a copy of the font that has them on another code.
 */
internal class HiddenLetters(private val context: Context) {
    private val copies = HashMap<Typeface, Typeface?>()

    fun graphics() = object : AndroidGraphics2D() {
        override fun drawChars(data: CharArray, offset: Int, length: Int, x: Int, y: Int) {
            val usual = font
            val copy = if (length == 1 && data[offset] == HIDDEN) copy(usual.typeface()) else null
            if (copy == null) return super.drawChars(data, offset, length, x, y)
            font = Font.createFont(copy, usual.size())
            super.drawChars(charArrayOf(SHOWN), 0, 1, x, y)
            font = usual
        }
    }

    @Synchronized
    private fun copy(typeface: Typeface): Typeface? = copies.getOrPut(typeface) {
        runCatching {
            val bytes = context.assets.open("org/scilab/forge/jlatexmath/" + path(typeface)).use { it.readBytes() }
            val file = File.createTempFile("tex", ".ttf", context.cacheDir)
            try {
                file.writeBytes(moved(bytes))
                Typeface.createFromFile(file)
            } finally {
                file.delete()
            }
        }.getOrNull()
    }

    /** the library does not tell which file a font came from */
    private fun path(typeface: Typeface): String {
        fun field(name: String) = FontInfo::class.java.getDeclaredField(name).apply { isAccessible = true }
        val font = field("font")
        val all = (field("fonts").get(null) as Map<*, *>).values
        return field("path").get(all.first { (font.get(it) as Font?)?.typeface() === typeface }) as String
    }

    companion object {
        const val HIDDEN = '\u00AD'
        const val SHOWN = '\uE0AD'

        /** the same font, knowing only the letter on [HIDDEN], now on [SHOWN] */
        fun moved(font: ByteArray): ByteArray {
            val b = ByteBuffer.wrap(font.copyOf())
            fun u16(at: Int) = b.getShort(at).toInt() and 0xFFFF
            val cmap = (0 until u16(4)).map { 12 + 16 * it }.first { b.getInt(it) == 0x636D6170 }.let { b.getInt(it + 8) }
            val records = (0 until u16(cmap + 2)).map { cmap + 4 + 8 * it }
            val table = records.map { cmap + b.getInt(it + 4) }.first { u16(it) == 4 }
            val glyph = glyph(::u16, table)
            require(glyph != 0 && u16(table + 2) >= 32)
            val shown = SHOWN.code
            val small = intArrayOf(4, 32, 0, 4, 4, 1, 0, shown, 0xFFFF, 0, shown, 0xFFFF, glyph - shown, 1, 0, 0)
            small.forEachIndexed { i, v -> b.putShort(table + 2 * i, v.toShort()) }
            records.forEach { b.putInt(it + 4, table - cmap) }
            return b.array()
        }

        private fun glyph(u16: (Int) -> Int, table: Int): Int {
            val code = HIDDEN.code
            val size = u16(table + 6)
            val i = (0 until size step 2).first { u16(table + 14 + it) >= code }
            val start = u16(table + 16 + size + i)
            if (start > code) return 0
            val delta = u16(table + 16 + 2 * size + i)
            val at = table + 16 + 3 * size + i
            val offset = u16(at)
            return (if (offset == 0) code + delta else u16(at + offset + 2 * (code - start)) + delta) and 0xFFFF
        }
    }
}
