package io.github.professorengineergit.tentako.features.actions

sealed interface AnsiColor {
    data class Indexed(val index: Int) : AnsiColor
    data class Rgb(val rgb: Int) : AnsiColor
}

/** indices into the plain text */
data class AnsiSpan(
    val start: Int,
    val end: Int,
    val foreground: AnsiColor? = null,
    val background: AnsiColor? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
)

data class AnsiText(val text: String, val spans: List<AnsiSpan>)

/** SGR only (colours, bold, italic, underline); other escapes like cursor moves get dropped */
object Ansi {
    private const val ESC = '\u001B'

    private data class Style(
        val fg: AnsiColor? = null,
        val bg: AnsiColor? = null,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
    )

    fun parse(input: String): AnsiText {
        if (input.indexOf(ESC) < 0) return AnsiText(input, emptyList())
        val out = StringBuilder(input.length)
        val spans = mutableListOf<AnsiSpan>()
        var style = Style()
        var spanStart = 0
        fun close() {
            if (out.length > spanStart && style != Style()) {
                spans += AnsiSpan(spanStart, out.length, style.fg, style.bg, style.bold, style.italic, style.underline)
            }
            spanStart = out.length
        }
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c != ESC) {
                out.append(c)
                i++
                continue
            }
            if (input.getOrNull(i + 1) != '[') {
                i += 2 // a two-character escape; drop it
                continue
            }
            // CSI: params, then a final byte in @..~
            var j = i + 2
            while (j < input.length && input[j] !in '@'..'~') j++
            if (j >= input.length) break
            if (input[j] == 'm') {
                close()
                style = apply(style, input.substring(i + 2, j))
            }
            i = j + 1
        }
        close()
        return AnsiText(out.toString(), spans)
    }

    fun strip(input: String): String = parse(input).text

    private fun apply(start: Style, params: String): Style {
        val codes = if (params.isEmpty()) listOf(0) else params.split(';', ':').map { it.toIntOrNull() ?: 0 }
        var s = start
        var k = 0
        while (k < codes.size) {
            when (val code = codes[k]) {
                0 -> s = Style()
                1 -> s = s.copy(bold = true)
                3 -> s = s.copy(italic = true)
                4 -> s = s.copy(underline = true)
                22 -> s = s.copy(bold = false)
                23 -> s = s.copy(italic = false)
                24 -> s = s.copy(underline = false)
                in 30..37 -> s = s.copy(fg = AnsiColor.Indexed(code - 30))
                39 -> s = s.copy(fg = null)
                in 40..47 -> s = s.copy(bg = AnsiColor.Indexed(code - 40))
                49 -> s = s.copy(bg = null)
                in 90..97 -> s = s.copy(fg = AnsiColor.Indexed(code - 90 + 8))
                in 100..107 -> s = s.copy(bg = AnsiColor.Indexed(code - 100 + 8))
                38, 48 -> {
                    val (color, used) = extended(codes, k + 1)
                    if (color != null) s = if (code == 38) s.copy(fg = color) else s.copy(bg = color)
                    k += used
                }
            }
            k++
        }
        return s
    }

    /** `5;n` or `2;r;g;b` after 38/48. Returns colour + codes consumed */
    private fun extended(codes: List<Int>, at: Int): Pair<AnsiColor?, Int> = when (codes.getOrNull(at)) {
        5 -> codes.getOrNull(at + 1)?.takeIf { it in 0..255 }?.let { AnsiColor.Indexed(it) to 2 } ?: (null to 2)
        2 -> {
            val r = codes.getOrNull(at + 1)
            val g = codes.getOrNull(at + 2)
            val b = codes.getOrNull(at + 3)
            if (r == null || g == null || b == null) null to 4
            else AnsiColor.Rgb(((r.coerceIn(0, 255)) shl 16) or ((g.coerceIn(0, 255)) shl 8) or b.coerceIn(0, 255)) to 4
        }
        else -> null to 0
    }

    /** 16..255 only (cube + grey ramp); 0..15 depend on the theme */
    fun paletteRgb(index: Int): Int? = when (index) {
        in 16..231 -> {
            val n = index - 16
            val steps = intArrayOf(0, 95, 135, 175, 215, 255)
            (steps[n / 36] shl 16) or (steps[(n / 6) % 6] shl 8) or steps[n % 6]
        }
        in 232..255 -> {
            val v = 8 + (index - 232) * 10
            (v shl 16) or (v shl 8) or v
        }
        else -> null
    }
}
