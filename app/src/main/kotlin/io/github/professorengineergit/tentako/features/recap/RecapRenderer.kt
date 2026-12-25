package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.opengl.GLES30.*
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import io.github.professorengineergit.tentako.R
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private class V(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
}
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun mix(a: V, b: V, t: Float) = V(mix(a.x, b.x, t), mix(a.y, b.y, t), mix(a.z, b.z, t))
private fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * it * (it * (it * 6 - 15) + 10) }
private fun out(t: Float): Float = 1f - (1f - t.coerceIn(0f, 1f)).pow(4)

/**
 * Draws the video at any point in time, the preview and the file come from the same pictures.
 * The scene is computed at [detail] of the full size, words are always sharp.
 */
internal class RecapRenderer(
    private val context: Context,
    private val recap: Recap,
    private val look: RecapLook,
    private val track: RecapTrack,
    private val avatar: Bitmap?,
    private val width: Int,
    private val height: Int,
    detail: Float,
    /** pictures that make up one, for the blur of speed and depth */
    var shots: Int,
) {
    private val words = RecapWords(context, recap, track)
    private val wide = glGetString(GL_EXTENSIONS).orEmpty().let { "GL_EXT_color_buffer_float" in it || "GL_EXT_color_buffer_half_float" in it }
    private val scene = GlTarget((width * detail).roundToInt(), (height * detail).roundToInt(), wide)
    private val small = List(2) { GlTarget(width / 4, height / 4, wide) }
    private val tiny = List(2) { GlTarget(width / 12, height / 12, wide) }
    private val programs = HashMap<List<Int>, GlProgram>()
    private val labels = HashMap<Triple<String, Int, Boolean>, Label>()
    private val sea = look == RecapLook.SEA
    private val lightA = if (sea) floatArrayOf(0.22f, 0.40f, 0.40f) else floatArrayOf(0.30f, 0.36f, 0.46f)
    private val lightB = floatArrayOf(0.86f, 0.40f, 0.10f)
    private val graph: Int
    private val days: Int
    private val face = avatar?.let { Label(texture(round(it)), 1f, 1f) }
    private val font = ResourcesCompat.getFont(context, R.font.familjen_grotesk)
    private val tiles = if (look == RecapLook.TILES) TileFilm(context, recap, scene, wide) else null
    private var room = 0
    private val calendar by lazy { calendar() }
    private val mark by lazy { mark() }

    init {
        val vertex = IntArray(1).also { glGenVertexArrays(1, it, 0) }
        room = vertex[0]
        glBindVertexArray(room)
        glDisable(GL_DEPTH_TEST)
        val top = max(1, recap.best?.count ?: 1).toFloat()
        // the tallest day should not flatten all others
        fun tall(n: Int) = if (n == 0) 0f else mix(sqrt(n / top), n / top, 0.45f)
        val cells = FloatArray(WEEKS * 7 * 4)
        val line = FloatArray(366 * 4)
        val offset = recap.days.firstOrNull()?.date?.dayOfWeek?.value?.rem(7) ?: 0
        recap.days.take(366).forEachIndexed { i, day ->
            val best = if (day === recap.best) 1f else 0f
            val week = (i + offset) / 7
            if (week < WEEKS) floatArrayOf(tall(day.count), day.level.toFloat(), best, 1f).copyInto(cells, (((i + offset) % 7) * WEEKS + week) * 4)
            floatArrayOf(tall(day.count), if (i in recap.streak) 1f else 0f, best, 1f).copyInto(line, i * 4)
        }
        graph = texture(WEEKS, 7, cells)
        days = texture(366, 1, line)
    }

    fun draw(time: Float) {
        val (now, bars) = track.at(time)
        val beat = exp(-5.5f * ((bars * 4f) % 1f)) * if (now == RecapScene.OPENING && bars < 3f) 0.25f else 1f
        if (tiles != null) tiles.draw(now, bars, beat, track.bar, shots, room) else {
            scene.bind()
            glDisable(GL_BLEND)
            val p = program(now)
            p["uClock"] = time
            p["uBar"] = bars
            p["uBeat"] = beat
            p["uSea"] = if (sea) 1f else 0f
            p["uA"] = lightA
            p["uB"] = lightB
            p.set("uRes", scene.width.toFloat(), scene.height.toFloat())
            p.texture("uGraph", graph)
            p.texture("uDays", days)
            p["uCount"] = recap.days.size.coerceAtLeast(1).toFloat()
            setUp(now, bars, time, p)
            p.draw()
        }
        glow()

        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glViewport(0, 0, width, height)
        val end = RecapTrack.BARS_PER_SCENE.toFloat()
        val into = (1f - bars / 0.22f).coerceIn(0f, 1f)
        val away = if (now == RecapScene.FINALE) 0f else ((bars - end + 0.3f) / 0.3f).coerceIn(0f, 1f)
        val finish = program(R.raw.recap_finish)
        finish.texture("uTex", scene.texture)
        finish.texture("uGlowA", small[0].texture)
        finish.texture("uGlowB", tiny[0].texture)
        finish["uClock"] = time
        finish["uBloom"] = if (tiles != null) 0.18f else 0.05f
        finish["uWarp"] = max(if (now == RecapScene.OPENING) 0f else into * into, away * away)
        finish["uShade"] = when (now) { RecapScene.WORK -> 0.6f; RecapScene.LANGUAGES, RecapScene.SKYLINE -> 0.2f; else -> 0.35f }
        finish["uFoot"] = if (now == RecapScene.FINALE) 0.75f * ease((bars - 2.3f) / 0.5f) else 0f
        finish["uFade"] = min((time / 0.5f).coerceIn(0f, 1f), ((track.length - time) / 0.9f).coerceIn(0f, 1f))
        finish.draw()

        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        fade = min(1f, (track.length - time) / 0.9f).coerceAtLeast(0f)
        write(now, bars, beat)
        fade = 1f
    }

    private fun program(now: RecapScene): GlProgram = when (now) {
        RecapScene.OPENING -> program(R.raw.recap_common, R.raw.recap_octopus, R.raw.recap_opening)
        RecapScene.SKYLINE -> program(R.raw.recap_common, R.raw.recap_skyline)
        RecapScene.LANGUAGES -> program(R.raw.recap_common, R.raw.recap_languages)
        RecapScene.YEAR -> program(R.raw.recap_common, R.raw.recap_year)
        RecapScene.WORK -> program(R.raw.recap_common, R.raw.recap_octopus, R.raw.recap_work)
        RecapScene.REPOS, RecapScene.FINALE -> program(R.raw.recap_common, R.raw.recap_octopus, R.raw.recap_horizon)
    }

    private fun program(vararg parts: Int): GlProgram = programs.getOrPut(parts.toList()) { GlProgram(context, parts) }.use()

    // cameras and movement

    private fun setUp(now: RecapScene, bars: Float, time: Float, p: GlProgram) {
        when (now) {
            RecapScene.OPENING -> {
                val rush = ((bars - 3f) / 1f).coerceIn(0f, 1f).pow(2.2f)
                val y = mix(-8.5f, -1.75f, out(bars / 1.7f)) + 0.14f * sin(time * 1.4f) - 0.5f * sin(rush * PI.toFloat()) + 11f * rush * rush
                p.set("uOcto", 0.15f * sin(time * 0.9f), y, 0f, 0.92f)
                p.set("uOctoTurn", -0.06f + 0.1f * sin(time * 0.7f), mix(-1.1f, 0.35f, ease(bars / 3f)) + 0.12f * sin(time * 0.8f), 0.07f * sin(time * 1.1f))
                p["uSwim"] = max(1f - ease(bars / 1.5f), rush)
                p["uRush"] = rush
            }
            RecapScene.SKYLINE -> {
                val low = mix(V(6.5f, 2.6f, -10f), V(-4.6f, 5.6f, 23f), ease(bars / 5f) * 1.6f)
                val high = V(-6.5f, 17f, -11f)
                val up = ease((bars - 2.35f) / 1.35f)
                val eye = mix(low, high, up)
                val aim = mix(low + V(-low.x * 0.95f, -0.2f, 15f), V(0.4f, 5.5f, 17f), up)
                p.set("uEye", eye.x, eye.y, eye.z)
                p.set("uAim", aim.x, aim.y, aim.z)
                p["uGrow"] = (bars / 2.7f).coerceIn(0f, 1f)
            }
            RecapScene.LANGUAGES -> {
                val n = recap.languages.size
                val at = bars.toInt().coerceAtMost(3)
                val eyes = (0..3).map { b -> if (b == 3 && n > 1) V(-1.5f, 2.4f, 20f) else world((n - 1 - b).coerceAtLeast(0)).let { (w, r) -> w + V(0.5f * r, 0.55f * r, 4.6f * r) } }
                val aims = (0..3).map { b -> if (b == 3 && n > 1) V(-0.6f, 2.4f, -10f) else world((n - 1 - b).coerceAtLeast(0)).let { (w, r) -> w + V(0f, 0.5f * r, 0f) } }
                val go = if (at == 0) 1f else ease((bars - at + 0.12f) / 0.5f)
                val from = (at - 1).coerceAtLeast(0)
                val creep = (bars - at) * 0.35f
                val eye = mix(eyes[from], eyes[at], go) + V(creep * 0.6f, 0f, -creep)
                val aim = mix(aims[from], aims[at], go)
                p.set("uEye", eye.x, eye.y, eye.z)
                p.set("uAim", aim.x, aim.y, aim.z)
                p["uRoll"] = 0.14f * sin(go * PI.toFloat()) * if (at % 2 == 0) 1f else -1f
                p["uLangs"] = n.toFloat()
                val colours = FloatArray(12)
                val worlds = FloatArray(12)
                recap.languages.forEachIndexed { i, l ->
                    vivid(l.color).copyInto(colours, i * 4)
                    val (w, r) = world(i)
                    floatArrayOf(w.x, w.y, w.z, r).copyInto(worlds, i * 4)
                }
                p["uLang"] = colours
                p["uWorld"] = worlds
            }
            RecapScene.YEAR -> {
                p["uTilt"] = mix(1.38f, 0.72f, ease(bars / 3.6f))
                p["uSpin"] = spin(bars)
                p["uShow"] = out(bars / 1.35f)
                p["uFlare"] = window(bars, 1f, 2.45f)
                p["uMark"] = ease((bars - 2.4f) / 0.3f)
                p["uZoom"] = mix(1.6f, 1.42f, out(bars / 2f))
            }
            RecapScene.WORK -> {
                p.set("uOcto", 0.5f * sin(time * 0.9f), -1.5f + 0.25f * sin(time * 1.3f), 0f, 0.62f)
                p.set("uOctoTurn", -1.02f + 0.08f * sin(time), PI.toFloat() + 0.25f * sin(time * 0.9f + 1f), 0.16f * cos(time * 0.9f))
                p["uSwim"] = 1f
                p["uRush"] = 0.25f * exp(-3f * (bars % 1f))
            }
            RecapScene.REPOS -> {
                p["uRise"] = 0.45f * ease(bars / 4f)
                p["uVisit"] = bars - 0.5f
                p.set("uOcto", 0f, 0f, 0f, 0f)
            }
            RecapScene.FINALE -> {
                p["uRise"] = 0.45f + 0.55f * out(bars / 3f)
                p["uVisit"] = if (sea) bars + 3.5f else -1f
                p.set("uOcto", 0.1f * sin(time * 0.7f), mix(-7f, -1.2f, out((bars - 0.15f) / 1.3f)) + 0.12f * sin(time * 1.3f), 0f, 0.56f)
                p.set("uOctoTurn", 0.05f * sin(time * 0.9f), 0.35f * sin(time * 0.6f), 0.06f * sin(time * 1.1f))
                p["uSwim"] = 1f - out(bars / 2f)
            }
        }
    }

    /** turns the best day towards the viewer first, then the middle of the longest streak */
    private fun spin(bars: Float): Float {
        fun front(day: Float) = day / recap.days.size.coerceAtLeast(1) * TURN - TURN / 2
        val best = front(recap.days.indexOf(recap.best).coerceAtLeast(0) + 0.5f)
        val streak = if (recap.streakDays > 0) front((recap.streak.first + recap.streak.last + 1) / 2f) else best
        val way = ((streak - best) % TURN + TURN * 1.5f) % TURN - TURN / 2
        return best + way * ease((bars - 2.2f) / 0.7f) + 0.35f - bars * 0.14f
    }

    private fun world(i: Int): Pair<V, Float> = when (i) {
        0 -> V(0f, 0f, 0f) to 2.2f
        1 -> V(-7.6f, 3.6f, -14f) to 1.75f
        else -> V(6.6f, -1.6f, -26f) to 1.5f
    }

    /** GitHub's colours are made for small dots. Dark ones would vanish in the dark */
    private fun vivid(color: Int): FloatArray {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color or (0xFF shl 24), hsv)
        if (hsv[1] > 0.12f) hsv[1] = hsv[1].coerceIn(0.45f, 0.72f)
        hsv[2] = hsv[2].coerceIn(0.66f, 0.86f)
        val c = android.graphics.Color.HSVToColor(hsv)
        return floatArrayOf(((c shr 16 and 255) / 255f).pow(2.2f), ((c shr 8 and 255) / 255f).pow(2.2f), ((c and 255) / 255f).pow(2.2f), 1f)
    }

    /** 1 between [from] and [to], with soft ends */
    private fun window(t: Float, from: Float, to: Float, soft: Float = 0.18f) = ease((t - from) / soft) * (1f - ease((t - to + soft) / soft))

    private fun glow() {
        fun pass(from: Int, to: GlTarget, x: Float, y: Float, cut: Float) {
            to.bind()
            val blur = program(R.raw.recap_blur)
            blur.texture("uTex", from)
            blur.set("uStep", x, y)
            blur["uCut"] = cut
            blur.draw()
        }
        pass(scene.texture, small[0], 2f / scene.width, 2f / scene.height, if (tiles != null) 0.5f else if (wide) 0.85f else 0.65f)
        for (set in listOf(small, tiny)) {
            if (set === tiny) pass(small[0].texture, tiny[0], 0f, 0f, 0f)
            pass(set[0].texture, set[1], 1f / set[0].width, 0f, 0f)
            pass(set[1].texture, set[0], 0f, 1f / set[0].height, 0f)
        }
    }

    // words. Positions are in 1080 x 1920, down from the top

    private var fade = 1f

    private fun write(now: RecapScene, bars: Float, beat: Float) {
        when (now) {
            RecapScene.OPENING -> {
                val gone = 1f - ease((bars - 3.35f) / 0.4f)
                line(words.opening, 50, 226f, bars - 0.4f, gone, bold = false)
                if (tiles == null) line(words.year, 330, 430f, bars - 0.9f, gone, scale = 1f + 0.06f * ((bars - 0.9f) / 3f).coerceIn(0f, 1f))
                val name = label(words.login, 58, true)
                val on = ease((bars - 1.6f) / 0.35f)
                val foot = if (tiles != null) 1744f else 680f
                if (face != null) put(face, LEFT + 44f, foot, 88f, 88f, on * gone)
                put(name, LEFT - PAD + (if (face != null) 112f else 0f) + name.w / 2f, foot + 20f * (1 - on), name.w, name.h, on * gone, reveal = on)
            }
            RecapScene.SKYLINE -> {
                val count = ease(bars / 2.35f + 0.02f)
                val done = bars >= 2.35f
                val hit = if (done) exp(-(bars - 2.35f) * 5f) else 0f
                number((recap.total * count).roundToInt(), 250f, 372f, 1f + 0.16f * hit, ease(bars / 0.2f), widest = recap.total)
                line(words.contributions, 74, 530f, bars - 0.25f, 1f)
                line(words.activeDays, 48, 622f, bars - 2.6f, 1f, bold = false, color = SOFT)
            }
            RecapScene.LANGUAGES -> {
                val n = recap.languages.size
                if (n == 0) { line(words.repositories, 84, 430f, bars - 0.2f, 1f); return }
                val focus = (n - 1 - bars.toInt()).coerceAtLeast(0)
                if (bars < 3f || n == 1) {
                    val t = if (n - 1 - bars.toInt() < 0) 9f else bars % 1f
                    val leave = if (focus == 0 && n == 1) 1f else 1f - ease((t.coerceAtMost(1f) - 0.86f) / 0.14f)
                    line(words.languages, 46, 262f, bars - 0.05f, 1f - ease((bars - 2.86f) / 0.14f) * if (n > 1) 1f else 0f, bold = false, color = SOFT)
                    val l = recap.languages[focus]
                    line((if (n > 1) "${focus + 1}  " else "") + l.name, 150, 402f, t - 0.1f, leave)
                    line(words.shares[focus], 84, 540f, t - 0.24f, leave, color = pale(l.color))
                } else {
                    recap.languages.forEachIndexed { i, l ->
                        line("${i + 1}  ${l.name}", if (i == 0) 118 else 84, 290f + i * 128f + if (i > 0) 14f else 0f, bars - 3.1f - i * 0.125f, 1f, color = pale(l.color))
                    }
                }
            }
            RecapScene.YEAR -> {
                val first = window(bars, 0.1f, 1f)
                line(words.days, 72, 330f, bars - 0.1f, first)
                if (words.best != null) {
                    val on = window(bars, 1f, 2.45f)
                    line(words.bestTitle, 48, 250f, bars - 1f, on, bold = false, color = SOFT)
                    line(words.best, 128, 362f, bars - 1.06f, on)
                    line(words.bestCount.orEmpty(), 60, 478f, bars - 1.2f, on, color = GOLD)
                }
                if (recap.streakDays > 0) {
                    line(words.streakTitle, 48, 250f, bars - 2.5f, 1f, bold = false, color = SOFT)
                    line(words.streak, 150, 370f, bars - 2.56f, 1f, color = GOLD)
                    words.weekday?.let { line(it, 48, 492f, bars - 3f, 1f, bold = false) }
                }
            }
            RecapScene.WORK -> {
                val n = recap.work.size
                if (n == 0) return
                // one per bar, the biggest stays
                val start = (0 until n).map { it.toFloat() }
                val at = start.indexOfLast { it <= bars }.coerceAtLeast(0)
                val t = bars - start[at]
                val leave = if (at == n - 1) 1f else 1f - ease((t - 0.86f) / 0.14f)
                val (_, value) = recap.work[at]
                number((value * ease(t / 0.42f + 0.05f)).roundToInt(), 260f, 380f, 1f + 0.12f * exp(-t * 6f), ease(t / 0.12f) * leave, widest = value)
                line(words.work[at], 84, 545f, t - 0.08f, leave)
            }
            RecapScene.REPOS -> {
                line(if (words.repos.isEmpty()) words.repositories else words.reposTitle, if (words.repos.isEmpty()) 84 else 48, 300f, bars - 0.1f, 1f, bold = words.repos.isEmpty(), color = if (words.repos.isEmpty()) WHITE else SOFT)
                words.repos.forEachIndexed { i, (name, commits) ->
                    val y = 452f + i * 232f
                    line(name, if (i == 0) 124 else 96, y, bars - 0.5f - i * 0.5f, 1f)
                    line(commits, 50, y + if (i == 0) 98f else 80f, bars - 0.62f - i * 0.5f, 1f, bold = false, color = if (tiles != null) light(TileFilm.REPOS[i]) else if (i == 0) GOLD else SOFT)
                }
                if (words.repos.isNotEmpty()) line(words.repositories, 46, 452f + words.repos.size * 232f + 10f, bars - 2.5f, 1f, bold = false, color = SOFT)
            }
            RecapScene.FINALE -> {
                val sum = 1f - ease((bars - 1.8f) / 0.2f)
                if (sum > 0f) {
                    line("${words.login}  ${words.year}", 54, 262f, bars - 0.1f, sum, bold = false, color = SOFT)
                    line(words.number(recap.total), 190, 400f, bars - 0.15f, sum)
                    line(words.contributions, 58, 520f, bars - 0.25f, sum)
                    val on = ease((bars - 0.4f) / 0.5f)
                    if (tiles == null) put(calendar, 540f, 676f, 1080f - 2 * LEFT, (1080f - 2 * LEFT) * 7f / 53f, on * sum, reveal = on, sideways = true)
                }
                val last = bars - 2f
                if (tiles == null) put(mark, LEFT + 62f, 318f, 150f, 150f, ease(last / 0.25f))
                line("Tentako", 150, if (tiles != null) 300f else 520f, last - 0.12f, 1f)
                if (words.goodbye.isNotEmpty()) line(words.goodbye, 60, if (tiles != null) 420f else 640f, last - 0.4f, 1f)
                line(words.made, 40, 1742f, last - 0.6f, 1f, bold = false, color = SOFT)
                line(words.music, 34, 1800f, last - 0.6f, 1f, bold = false, color = SOFT)
            }
        }
    }

    /** rises into place out of a cut edge, [t] is in bars */
    private fun line(text: String, size: Int, y: Float, t: Float, alpha: Float, bold: Boolean = true, color: Int = WHITE, scale: Float = 1f) {
        if (t <= 0f || alpha <= 0f || text.isEmpty()) return
        val on = out(t / 0.42f)
        val l = label(text, size, bold)
        val fit = min(1f, (1080f - 2 * LEFT) / l.w)
        put(l, LEFT - PAD * fit * scale + l.w * fit * scale / 2f, y + (1f - on) * l.h * 0.55f, l.w * fit * scale, l.h * fit * scale, alpha * min(1f, on * 1.4f), color, reveal = on)
    }

    /** counts without wobbling: every digit has the same room, sized for the [widest] value */
    private fun number(value: Int, size: Float, y: Float, scale: Float, alpha: Float, widest: Int) {
        if (alpha <= 0f) return
        val text = words.number(value)
        val digit = (0..9).maxOf { label(words.number(it), DIGITS, true).w } - 2 * PAD
        fun room(c: Char) = if (c.isDigit()) digit else label(c.toString(), DIGITS, true).w - 2 * PAD
        val fit = min(1f, (1080f - 2 * LEFT) / (words.number(widest).sumOf { room(it).toDouble() }.toFloat() * size / DIGITS)) * size / DIGITS * scale
        var x = LEFT
        text.forEach { c ->
            val l = label(c.toString(), DIGITS, true)
            put(l, x + room(c) * fit / 2f, y, l.w * fit, l.h * fit, alpha)
            x += room(c) * fit
        }
    }

    private class Label(val texture: Int, val w: Float, val h: Float)

    private fun put(l: Label, x: Float, y: Float, w: Float, h: Float, alpha: Float, color: Int = WHITE, reveal: Float = 1f, sideways: Boolean = false) {
        if (alpha <= 0.003f) return
        val p = program(R.raw.recap_label)
        val u = 2f / 1080f
        // the same room in every format, words stay in the middle
        val v = 2f / (1080f * height / width)
        val cy = 1f - y * v
        p.set("uArea", x * u - 1f - w * u / 2f, cy - h * v / 2f, x * u - 1f + w * u / 2f, cy + h * v / 2f)
        p.texture("uTex", l.texture)
        p.set("uInk", (color shr 16 and 255) / 255f, (color shr 8 and 255) / 255f, (color and 255) / 255f, alpha.coerceAtMost(1f) * fade)
        if (reveal >= 1f) p.set("uShow", -1f, -1f, 2f, 2f)
        else if (sideways) p.set("uShow", -1f, -1f, reveal * 1.04f, 2f)
        else p.set("uShow", -1f, (1f - reveal) * 0.6f - 0.03f, 2f, 2f)
        p.draw()
    }

    private fun label(text: String, size: Int, bold: Boolean): Label = labels.getOrPut(Triple(text, size, bold)) {
        val k = max(width / 1080f, 0.5f)
        val paint = paint(size * k, bold)
        val m = paint.fontMetrics
        val pad = PAD * k
        val w = ceil(paint.measureText(text) + 2 * pad).toInt()
        val h = ceil(m.descent - m.ascent + 2 * pad).toInt()
        val bitmap = Bitmap.createBitmap(w.coerceAtMost(4096), h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (w > 4096) canvas.scale(4096f / w, 1f)
        canvas.drawText(text, pad, pad - m.ascent, paint)
        // centred on the letters, not on the line
        Label(texture(bitmap), w / k, h / k).also { bitmap.recycle() }
    }

    private fun paint(size: Float, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = size
        typeface = font
        if (Build.VERSION.SDK_INT >= 26) fontVariationSettings = if (bold) "'wght' 560" else "'wght' 450"
        else isFakeBoldText = bold
        letterSpacing = if (bold) -0.025f else 0f
    }

    private fun round(of: Bitmap): Bitmap {
        val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val s = 192f / min(of.width, of.height)
        paint.shader = BitmapShader(of, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(s, s) }) }
        Canvas(bitmap).drawCircle(96f, 96f, 95f, paint)
        return bitmap
    }

    /** the whole year, flat, as everybody knows it */
    private fun calendar(): Label {
        val cell = 30
        val bitmap = Bitmap.createBitmap(WEEKS * cell, 7 * cell, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val levels = if (sea) intArrayOf(0x24FFFFFF, 0xFF6B3226.toInt(), 0xFF9C4A30.toInt(), 0xFFCB7A4E.toInt(), 0xFFEBC9A0.toInt())
        else intArrayOf(0x24FFFFFF, 0xFF0E4429.toInt(), 0xFF006D32.toInt(), 0xFF26A641.toInt(), 0xFF39D353.toInt())
        val offset = recap.days.firstOrNull()?.date?.dayOfWeek?.value?.rem(7) ?: 0
        recap.days.forEachIndexed { i, day ->
            val c = (i + offset) / 7 * cell + 3f
            val r = (i + offset) % 7 * cell + 3f
            paint.color = levels[day.level.coerceIn(0, 4)]
            canvas.drawRoundRect(RectF(c, r, c + cell - 6f, r + cell - 6f), 6f, 6f, paint)
        }
        return Label(texture(bitmap), bitmap.width.toFloat(), bitmap.height.toFloat()).also { bitmap.recycle() }
    }

    private fun mark(): Label {
        val bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_stat_tentako)?.mutate()?.apply {
            setTint(WHITE)
            setBounds(0, 0, 400, 400)
            draw(Canvas(bitmap))
        }
        return Label(texture(bitmap), 400f, 400f).also { bitmap.recycle() }
    }

    private fun light(c: FloatArray): Int {
        fun part(i: Int) = (mix(c[i].pow(1 / 2.2f), 1f, 0.3f) * 255).roundToInt()
        return (0xFF shl 24) or (part(0) shl 16) or (part(1) shl 8) or part(2)
    }

    private fun pale(color: Int): Int {
        val c = vivid(color)
        fun part(i: Int) = (mix(c[i].pow(1 / 2.2f), 1f, 0.35f) * 255).roundToInt()
        return (0xFF shl 24) or (part(0) shl 16) or (part(1) shl 8) or part(2)
    }

    private companion object {
        const val TURN = 2 * PI.toFloat()
        const val WEEKS = 53
        const val DIGITS = 250
        const val PAD = 12
        const val LEFT = 84f
        const val WHITE = 0xFFF5F2EB.toInt()
        const val SOFT = 0xFFB9B6AE.toInt()
        const val GOLD = 0xFFF0A45C.toInt()
    }
}
