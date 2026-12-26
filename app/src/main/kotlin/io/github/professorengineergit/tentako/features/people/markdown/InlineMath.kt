package io.github.professorengineergit.tentako.features.people.markdown

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import kotlin.io.encoding.Base64
import kotlin.math.ceil
import kotlin.math.max

/** Formulas inside a sentence. They travel through the markdown as pictures with a `math:` address */
object InlineMath {
    private const val SCHEME = "math:"
    private const val LONGEST = 1200

    fun isFormula(link: String) = link.startsWith(SCHEME)

    /** [heading] = level of the heading it stands in, 0 in a text */
    fun markdown(tex: String, heading: Int = 0, display: Boolean = false): String {
        val spoken = MathText.toUnicode(tex)
        if (tex.isBlank() || tex.length > LONGEST) return RichMarkdown.escape(spoken)
        val alt = spoken.replace('[', '(').replace(']', ')').take(200)
        val code = Base64.UrlSafe.encode(tex.trim().encodeToByteArray())
        return "![${RichMarkdown.escape(alt)}]($SCHEME${heading.coerceIn(0, 6)}${if (display) 'd' else 't'}$code)"
    }

    fun tex(link: String): String = runCatching { Base64.UrlSafe.decode(link.substring(SCHEME.length + 2)).decodeToString() }.getOrDefault("")
    fun isDisplay(link: String) = link.getOrNull(SCHEME.length + 1) == 'd'

    /** font size in sp, as the headings of a text have it */
    fun fontSize(link: String): Float = when (link.getOrNull(SCHEME.length)) { '1' -> 22f; '2' -> 20f; '3' -> 18f; else -> 16f }

    private const val MAX = 400
    private val sizes = mutableStateMapOf<String, Pair<Float, Float>>()
    private val order = ArrayDeque<String>()
    private val drawn = android.util.LruCache<Triple<String, Int, Float>, InlineFormula>(200)

    /** in dp. A guess until the formula was drawn once */
    fun size(link: String): Pair<Float, Float> = sizes[link] ?: (MathText.toUnicode(tex(link)).length * fontSize(link) * 0.5f to fontSize(link))

    fun cached(link: String, color: Int, textSize: Float): InlineFormula? = drawn.get(Triple(link, color, textSize))

    fun draw(context: Context, link: String, color: Int, textSize: Float): InlineFormula =
        cached(link, color, textSize) ?: InlineFormula.of(context, tex(link), isDisplay(link), color, textSize).also { drawn.put(Triple(link, color, textSize), it) }

    /** on the main thread */
    fun measured(link: String, size: Pair<Float, Float>) {
        if (sizes[link] == size) return
        if (link !in sizes) order.addLast(link)
        sizes[link] = size
        while (order.size > MAX) sizes.remove(order.removeFirst())
    }
}

/** [top] leaves room above, so the baseline is the one of the words when the middle of both is level */
class InlineFormula private constructor(val width: Float, val height: Float, private val top: Float, private val paint: (Canvas) -> Unit) : Painter() {
    override val intrinsicSize get() = Size(width, height)

    override fun DrawScope.onDraw() = drawIntoCanvas {
        val canvas = it.nativeCanvas
        val at = canvas.save()
        canvas.scale(size.width / width, size.height / height)
        canvas.translate(0f, top)
        paint(canvas)
        canvas.restoreToCount(at)
    }

    companion object {
        /** from the baseline up to the middle between ascent and descent, in em */
        private const val MIDDLE = 0.342f

        /** the letters of TeX are smaller than those of the app */
        private const val SIZE = 1.12f

        private fun placed(width: Float, above: Float, below: Float, textSize: Float, paint: (Canvas) -> Unit): InlineFormula {
            val middle = textSize * MIDDLE
            val half = max(above - middle, below + middle)
            return InlineFormula(ceil(width).coerceAtLeast(1f), (half * 2).coerceAtLeast(1f), half + middle - above, paint)
        }

        fun of(context: Context, tex: String, display: Boolean, color: Int, textSize: Float): InlineFormula = runCatching {
            val formula = Latex.draw(context, if (display) tex else "\\textstyle $tex", color, textSize * SIZE)
            placed(formula.width.toFloat(), formula.baseline, formula.height - formula.baseline, textSize, formula.draw)
        }.getOrElse {
            val text = MathText.toUnicode(tex)
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; this.textSize = textSize }
            val font = pen.fontMetrics
            placed(pen.measureText(text), -font.ascent, font.descent, textSize) { it.drawText(text, 0f, -font.ascent, pen) }
        }
    }
}
