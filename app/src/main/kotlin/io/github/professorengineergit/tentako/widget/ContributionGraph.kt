package io.github.professorengineergit.tentako.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.glance.color.ColorProvider
import androidx.glance.color.ColorProviders
import androidx.glance.unit.ColorProvider
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Draws contribution graphs for widgets.
 *
 * A widget cannot draw by itself, so the squares are drawn into bitmaps. To follow light and
 * dark mode and the wallpaper colours without being redrawn, each bitmap is only a mask (alpha)
 * and the widget tints it with a theme colour. Levels that share a colour share one mask.
 */
internal object ContributionGraph {
    /** One tinted mask: its colour, and the opacity of each level 0 to 4 (0 = not in this mask). */
    class Layer(val color: ColorProvider, val alphas: FloatArray)

    // GitHub's own level colours, light and dark.
    private val githubLight = listOf(0xFFEFF2F5, 0xFFACEEBB, 0xFF4AC26B, 0xFF2DA44E, 0xFF116329)
    private val githubDark = listOf(0xFF151B23, 0xFF033A16, 0xFF196C2E, 0xFF2EA043, 0xFF56D364)

    fun layers(colors: GraphColors, theme: ColorProviders): List<Layer> = when (colors) {
        GraphColors.GITHUB -> (0..4).map { level ->
            Layer(
                ColorProvider(day = Color(githubLight[level]), night = Color(githubDark[level])),
                FloatArray(5) { if (it == level) 1f else 0f },
            )
        }
        GraphColors.DYNAMIC -> listOf(
            Layer(theme.onSurface, floatArrayOf(0.1f, 0f, 0f, 0f, 0f)),
            Layer(theme.primary, floatArrayOf(0f, 0.3f, 0.5f, 0.75f, 1f)),
        )
        GraphColors.MONOCHROME -> listOf(Layer(theme.onSurface, floatArrayOf(0.1f, 0.3f, 0.5f, 0.72f, 1f)))
    }

    /** The last [count] weeks; partial weeks at both ends are kept as GitHub shows them. */
    fun lastWeeks(weeks: List<List<StoredDay>>, count: Int): List<List<StoredDay>> = weeks.takeLast(count)

    /** Widths the graph snaps to, so a widget shows whole steps and needs few bitmaps. */
    private val steps = listOf(4, 8, 12, 16, 20, 26, 39, 53)

    /** How many weeks fit into [widthDp] with squares no smaller than [minPitchDp]. */
    fun weeksThatFit(widthDp: Float, wanted: Int, minPitchDp: Float = 5.5f): Int {
        val fit = (widthDp / minPitchDp).toInt()
        if (wanted <= fit) return wanted
        return steps.lastOrNull { it <= fit } ?: 4
    }

    /**
     * How many strips stacked on top of each other give the largest squares in [widthDp] by
     * [heightDp]. A tall widget then shows the year as two or three rows of months instead of
     * one thin band. More strips only when the squares grow noticeably.
     */
    fun strips(widthDp: Float, heightDp: Float, weeks: Int, max: Int = 4): Int {
        fun pitch(s: Int): Float {
            val columns = ((weeks + s - 1) / s).coerceAtLeast(1)
            val byWidth = (widthDp + GAP) / columns
            val byHeight = (heightDp - STRIP_GAP * (s - 1)) / s / (7 - GAP)
            return minOf(byWidth, byHeight, MAX_PITCH)
        }
        var best = 1
        // A strip shorter than a quarter is no longer a graph; tiny widgets keep one row.
        for (s in 2..max) if (weeks / s >= 13 && pitch(s) > pitch(best) * 1.15f) best = s
        return best
    }

    /**
     * [weeks] cut into [strips] runs of equal length, oldest first. The oldest week or two that
     * do not fill a whole run are left out, so the strips line up.
     */
    fun split(weeks: List<List<StoredDay>>, strips: Int): List<List<List<StoredDay>>> {
        if (strips <= 1 || weeks.size < strips) return listOf(weeks)
        val per = weeks.size / strips
        return weeks.takeLast(per * strips).chunked(per)
    }

    /** Space between strips, in dp. */
    const val STRIP_GAP = 8f

    /** Squares no larger than this, so a short period on a wide widget stays a graph and not tiles. */
    const val MAX_PITCH = 24f

    /**
     * The graph split into a few stretches of weeks for tapping, each as its first and last day.
     * About a month each, at most six, so the tap targets stay large enough for a finger.
     */
    fun segments(weeks: List<List<StoredDay>>): List<Pair<LocalDate, LocalDate>> {
        if (weeks.isEmpty()) return emptyList()
        val count = ((weeks.size + 3) / 4).coerceIn(1, 6)
        val size = (weeks.size + count - 1) / count
        return weeks.chunked(size).mapNotNull { chunk ->
            val days = chunk.flatten().mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            if (days.isEmpty()) null else days.min() to days.max()
        }
    }

    /** Pixels per square in the bitmap; about 1000 pixels wide, enough to stay sharp on any widget. */
    fun pitchPx(columns: Int): Int = (1000 / columns.coerceAtLeast(1)).coerceIn(16, 64)

    /** The gap between squares as a part of the pitch; the same in the bitmap and on screen. */
    const val GAP = 0.2f

    private val cache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>) = size > 48
    }

    /**
     * The same bitmap object for the same input. Responsive widgets lay out several sizes at
     * once, and RemoteViews sends a bitmap used in several places only once.
     */
    @Synchronized
    fun mask(key: String, weeks: List<List<StoredDay>>, alphas: FloatArray): Bitmap =
        cache.getOrPut(key + alphas.joinToString(",")) { draw(weeks, alphas) }

    private fun draw(weeks: List<List<StoredDay>>, alphas: FloatArray): Bitmap {
        val pitch = pitchPx(weeks.size)
        val gap = (pitch * GAP).roundToInt().coerceAtLeast(1)
        val cell = (pitch - gap).toFloat()
        val radius = cell * 0.24f
        val bitmap = createBitmap(weeks.size * pitch - gap, 7 * pitch - gap, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF()
        weeks.forEachIndexed { column, week ->
            week.forEach { day ->
                val alpha = alphas[day.level.coerceIn(0, 4)]
                if (alpha <= 0f) return@forEach
                val row = runCatching { LocalDate.parse(day.date).dayOfWeek.value % 7 }.getOrDefault(0)
                val x = (column * pitch).toFloat()
                val y = (row * pitch).toFloat()
                rect.set(x, y, x + cell, y + cell)
                paint.alpha = (alpha * 255).roundToInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
        }
        return bitmap
    }
}
