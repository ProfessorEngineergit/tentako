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
import io.github.professorengineergit.tentako.ui.IceLevelsDark
import io.github.professorengineergit.tentako.ui.IceLevelsLight
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Widgets can't draw, so the squares go into bitmaps. Each one is only an alpha mask the
 * widget tints, so light/dark and wallpaper colours need no redraw. Same colour = same mask.
 */
internal object ContributionGraph {
    /** alphas: opacity for levels 0..4, 0 = not in this mask */
    class Layer(val color: ColorProvider, val alphas: FloatArray)

    // GitHub's level colours, light and dark
    private val githubLight = listOf(0xFFEFF2F5, 0xFFACEEBB, 0xFF4AC26B, 0xFF2DA44E, 0xFF116329)
    private val githubDark = listOf(0xFF151B23, 0xFF033A16, 0xFF196C2E, 0xFF2EA043, 0xFF56D364)

    fun layers(colors: GraphColors, theme: ColorProviders, winter: Boolean = false): List<Layer> = when (colors) {
        GraphColors.GITHUB -> (0..4).map { level ->
            Layer(
                ColorProvider(
                    day = Color((if (winter) IceLevelsLight else githubLight)[level]),
                    night = Color((if (winter) IceLevelsDark else githubDark)[level]),
                ),
                FloatArray(5) { if (it == level) 1f else 0f },
            )
        }
        GraphColors.DYNAMIC -> listOf(
            Layer(theme.onSurface, floatArrayOf(0.1f, 0f, 0f, 0f, 0f)),
            Layer(theme.primary, floatArrayOf(0f, 0.3f, 0.5f, 0.75f, 1f)),
        )
        GraphColors.MONOCHROME -> listOf(Layer(theme.onSurface, floatArrayOf(0.1f, 0.3f, 0.5f, 0.72f, 1f)))
    }

    /** partial weeks at both ends kept, like GitHub */
    fun lastWeeks(weeks: List<List<StoredDay>>, count: Int): List<List<StoredDay>> = weeks.takeLast(count)

    fun wholeYear(entry: CalendarEntry, chosen: Int): Boolean = chosen >= 52 && entry.weeks.size >= 52

    /** with the whole year [chosen] all of it counts, also when the widget is too narrow to draw it */
    fun total(entry: CalendarEntry, chosen: Int, drawn: List<List<StoredDay>>): Int =
        if (wholeYear(entry, chosen)) entry.total else drawn.sumOf { week -> week.sumOf { it.count } }

    // snap widths: whole steps, fewer bitmaps
    private val steps = listOf(4, 8, 12, 16, 20, 26, 39, 53)

    fun weeksThatFit(widthDp: Float, wanted: Int, minPitchDp: Float = 5.5f): Int {
        val fit = (widthDp / minPitchDp).toInt()
        if (wanted <= fit) return wanted
        return steps.lastOrNull { it <= fit } ?: 4
    }

    /** Tall widgets get the year as 2-3 rows, but only if the squares grow noticeably. */
    fun strips(widthDp: Float, heightDp: Float, weeks: Int, max: Int = 4): Int {
        fun pitch(s: Int): Float {
            val columns = ((weeks + s - 1) / s).coerceAtLeast(1)
            val byWidth = (widthDp + GAP) / columns
            val byHeight = (heightDp - STRIP_GAP * (s - 1)) / s / (7 - GAP)
            return minOf(byWidth, byHeight, MAX_PITCH)
        }
        var best = 1
        // less than a quarter per strip isn't a graph anymore
        for (s in 2..max) if (weeks / s >= 13 && pitch(s) > pitch(best) * 1.15f) best = s
        return best
    }

    /** Oldest leftover weeks get dropped so the strips line up. */
    fun split(weeks: List<List<StoredDay>>, strips: Int): List<List<List<StoredDay>>> {
        if (strips <= 1 || weeks.size < strips) return listOf(weeks)
        val per = weeks.size / strips
        return weeks.takeLast(per * strips).chunked(per)
    }

    // dp
    const val STRIP_GAP = 8f

    // cap, otherwise a short period on a wide widget turns into tiles
    const val MAX_PITCH = 24f

    // ~1000px wide, sharp on any widget
    fun pitchPx(columns: Int): Int = (1000 / columns.coerceAtLeast(1)).coerceIn(16, 64)

    // fraction of the pitch, same in bitmap and on screen
    const val GAP = 0.2f

    private val cache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>) = size > 48
    }

    // same instance for same input: RemoteViews sends a bitmap used at several sizes only once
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
