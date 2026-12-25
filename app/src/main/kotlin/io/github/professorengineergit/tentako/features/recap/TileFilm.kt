package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import io.github.professorengineergit.tentako.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val STEP = 1.06f
private const val TURN = 2 * PI.toFloat()

/** the whole film out of one thing, the tiles of a contribution graph. y is up, the viewer sits at positive z */
internal class TileFilm(context: Context, private val recap: Recap, target: GlTarget, wide: Boolean) {
    private val stage = TileStage(context, target, wide, MOST)
    private val now = Tiles(MOST)
    private val soon = Tiles(MOST)
    private val eye = Camera()
    private val days = recap.days.ifEmpty { listOf(RecapDay(java.time.LocalDate.of(recap.year, 1, 1), 0, 0)) }
    private val top = max(1, recap.best?.count ?: 1).toFloat()
    private val best = recap.days.indexOf(recap.best).coerceAtLeast(0)
    private val tongues = recap.languages.map { rgb(it.color, 1.15f) }
    private val octopus = OCTOPUS.split(' ').flatMapIndexed { y, row ->
        row.split(',').filter { it.isNotEmpty() }.flatMap { run -> run.split('-').let { (a, b) -> (a.toInt()..b.toInt()).map { it - 14.5f to 14.5f - y } } }
    }

    fun draw(scene: RecapScene, bars: Float, beat: Float, perBar: Float, shots: Int, empty: Int) {
        // half of a 30th of a second, as film cameras do
        val open = 1f / 60f / perBar
        for ((tiles, at) in listOf(now to bars, soon to bars + open)) {
            tiles.clear()
            when (scene) {
                RecapScene.OPENING -> opening(tiles, at)
                RecapScene.SKYLINE -> canyon(tiles, at, beat)
                RecapScene.LANGUAGES -> languages(tiles, at, beat)
                RecapScene.YEAR -> year(tiles, at)
                RecapScene.WORK -> tunnel(tiles, at, beat)
                RecapScene.REPOS -> towers(tiles, at)
                RecapScene.FINALE -> finale(tiles, at, beat)
            }
        }
        now.moveTo(soon)
        val fog = when (scene) { RecapScene.SKYLINE -> 0.0011f * (1f - ease((bars - 2.4f) / 0.8f)) + 0.00006f; RecapScene.WORK -> 0.0009f; else -> 0.00005f }
        stage.shoot(now, shots, AIR, fog, KEY, RIM, empty) { moment -> eye.also { camera(it, scene, bars + open * moment) } }
    }

    private fun camera(c: Camera, scene: RecapScene, bars: Float) {
        c.roll = 0f
        c.blur = 0f
        c.zoom = 1.8f
        when (scene) {
            RecapScene.OPENING -> {
                val up = ease(bars / 1.7f)
                val dive = ((bars - 3.25f) / 0.75f).coerceIn(0f, 1f).pow(3)
                c.at(mix(-9f, -1.5f + 0.7f * bars, up), mix(-33f, -2.5f, up), mix(5.5f, 44f, up) - 36f * dive)
                c.look(mix(3f, 0f, up), mix(-9f, -0.5f, up), 0f)
                c.roll = mix(-0.32f, 0f, up)
                c.focus = mix(17f, dist(c), up)
                c.blur = mix(0.30f, 0.05f, up)
            }
            RecapScene.SKYLINE -> {
                val go = bars / 2.4f
                val up = ease((bars - 2.3f) / 1.25f)
                val z = 9f - 62f * (0.55f * go + 0.45f * go * go).coerceAtMost(1.1f)
                c.at(mix(1.1f * sin(bars * 2.1f), -13f, up), mix(5.2f + 0.7f * sin(bars * 2.6f), 30f, up), mix(z, 13f + 1.2f * bars, up))
                c.look(mix(0.4f * sin(bars * 2.1f + 0.8f), 0f, up), mix(4.4f, 5f, up), mix(z - 14f, -24f, up))
                c.roll = 0.16f * sin(bars * 2.1f + 0.5f) * (1f - up)
                c.zoom = mix(1.25f, 1.8f, up)
                c.focus = mix(15f, 42f, up)
                c.blur = mix(0.07f, 0.22f, up)
            }
            RecapScene.LANGUAGES -> {
                val b = bars.toInt().coerceIn(0, 3)
                val side = if (b % 2 == 0) -1f else 1f
                val t = bars - b
                val calm = if (b == 3) 0.35f else 1f
                c.at(side * calm * (13f - 2.5f * t), -13f + 1.5f * t, 38f + 2f * t)
                c.look(0f, 0.5f, 0f)
                c.roll = side * calm * 0.05f
                c.focus = dist(c) - 3f
                c.blur = 0.55f
            }
            RecapScene.YEAR -> {
                val near = window(bars, 0.95f, 2.45f, 0.42f)
                val y = height(best)
                c.at(mix(3.5f, 3.2f, near), mix(6.5f - 2f * bars, y + 5.2f, near), mix(31f, 21f, near))
                c.look(0f, mix(1.5f, y + 2.6f, near), 0f)
                c.focus = mix(26f, 13.5f, near)
                c.blur = mix(0.18f, 0.16f, near)
            }
            RecapScene.WORK -> {
                val z = -travel(bars)
                c.at(1.3f * sin(bars * 1.9f), 0.9f * cos(bars * 1.5f), z)
                c.look(1.3f * sin(bars * 1.9f + 0.9f), 1.6f + 0.9f * cos(bars * 1.5f + 0.9f), z - 16f)
                c.roll = 0.35f * sin(bars * 1.1f)
                c.zoom = 1.1f
                c.focus = 14f
                c.blur = 0.05f
            }
            RecapScene.REPOS -> {
                c.at(-9f + 2.4f * bars, 17.8f - 0.6f * bars, 40f)
                c.look(0f, 15f, 0f)
                c.focus = 39f
                c.blur = 0.5f
            }
            RecapScene.FINALE -> {
                val t = ease((bars - 1.8f) / 0.9f)
                c.at(mix(-15f + 3f * bars, -7f + 2.2f * bars, t), mix(-12f, -7f, t), mix(43f, 55f, t))
                c.look(0f, mix(1.5f, 0f, t), 0f)
                c.focus = dist(c)
                c.blur = 0.35f
            }
        }
    }

    // scenes

    private fun opening(out: Tiles, bars: Float) {
        val text = recap.year.toString()
        val burst = ((bars - 3.2f) / 0.8f).coerceIn(0f, 1.2f)
        wall(out, 38, 70) { c, r, cell ->
            val x = c - 8
            val row = 49 - r
            val part = if (row in 0..13) 0 else if (row in 16..29) 1 else -1
            var on = 0f
            if (part >= 0 && x in 0..21 && x !in 10..11) {
                val digit = (if (x < 10) text[part * 2] else text[part * 2 + 1]) - '0'
                if (DIGITS[digit][(row % 16) / 2][(if (x < 10) x else x - 12) / 2] == '#') {
                    val t = ((bars - 0.95f - 0.016f * (x + row * 0.7f) - 0.12f * hash(c, r)) / 0.24f).coerceIn(0f, 1f)
                    on = 1f - (1f - t).pow(3) * cos(t * 7f)
                }
            }
            val sweep = exp(-((r * 0.8f + c * 0.35f - bars * 34f + 6f) / 5f).pow(2))
            val level = quiet(c, r)
            cell.color = if (on > 0.02f) GREENS[4] else GREENS[level]
            cell.glow = mix(DIM[level] * 0.55f + 0.5f * sweep * DIM[4] * hash(c + 9, r), 0.42f + 0.30f * hash(c, r + 40), on.coerceIn(0f, 1f))
            val away = burst * burst * (if (on > 0f) 30f + 34f * hash(r, c) else -7f * hash(r, c))
            cell.z = ripple(c, r, bars) + 0.95f * on + 0.8f * sweep + away
            cell.x = (c - 18.5f) * burst * burst * (if (on > 0f) 0.4f else 0.15f)
            cell.tumble = if (on > 0f) burst * 2.4f * (hash(c, r + 5) - 0.5f) else 0f
        }
    }

    private fun canyon(out: Tiles, bars: Float, beat: Float) {
        val seen = (bars / 2.35f + 0.42f) * 53f
        val down = ease((bars - 2.15f) / 0.9f)
        val first = days.first().date.dayOfWeek.value % 7
        for (week in -9 until 76) {
            val z = -week * STEP
            for (d in 0 until 7) {
                val i = week * 7 + d - first
                val day = days.getOrNull(i)
                val t = ((seen - week - hash(week, d) * 3f) / 7f).coerceIn(0f, 1f)
                val up = 1f - (1f - t).pow(3) * cos(t * 8f)
                val level = day?.level ?: 0
                val tall = 0.35f + (if (day == null) 0f else 3.6f * tall(day.count)) * up
                val gold = day != null && i == best && recap.best != null
                val spill = spill(week, d, first, up)
                out.put(
                    (d - 3) * STEP, tall / 2f, z, 1f, tall, 1f, if (gold) GOLD else GREENS[level],
                    (if (gold) 0.9f else GLOW[level] * (0.85f + 0.4f * beat * (level / 4f))) * up, spill,
                )
            }
            if (down < 1f) for (side in -1..1 step 2) for (r in 0 until 13) {
                val i = ((week + 60) * 13 + r * 5 + side) % days.size
                val level = if (hash(week * 2 + side, r) > 0.45f) days[i].level else 0
                val n = noise(week * 0.21f + side * 9f, r * 0.24f)
                val x = side * (4.75f + 0.10f * r + 1.5f * n - 0.18f * level)
                out.put(x, 0.5f + r * STEP - 17f * down, z, 1f, 1f, 1f, GREENS[level], GLOW[level] * (1f - down) * 0.9f, NONE)
            }
        }
    }

    private fun languages(out: Tiles, bars: Float, beat: Float) {
        val n = tongues.size
        val b = bars.toInt().coerceIn(0, 3)
        val t = bars - b
        val all = b == 3 && n > 1
        val k = (n - 1 - b).coerceAtLeast(0)
        val still = b > n - 1 && !all
        wall(out, 46, 66) { c, r, cell ->
            val row = r - 12f + 1.1f * sin(c * 0.35f + bars * 2f) + 0.8f * hash(c, 3)
            var color: FloatArray? = null
            var crest = 0f
            if (n > 0) {
                if (all) {
                    var from = 0f
                    for (i in n - 1 downTo 0) {
                        val size = recap.languages[i].share * ROWS * 0.8f * ease((t - 0.08f * (n - 1 - i)) / 0.45f)
                        if (row >= from && row < from + size) color = tongues[i]
                        from += size + 0.6f
                    }
                    crest = exp(-((row - from) / 1.6f).pow(2)) * 0.5f
                } else {
                    val full = recap.languages[k].share * ROWS
                    val rise = if (still) full else full * (1f - (1f - (t / 0.55f).coerceIn(0f, 1f)).pow(3))
                    if (row < rise) color = tongues[k]
                    crest = exp(-((row - rise) / 1.8f).pow(2))
                }
            }
            val h = hash(c, r)
            val level = quiet(c, r)
            cell.color = color ?: GREENS[0]
            cell.glow = if (color != null) (0.06f + 0.5f * h * h * h + 0.45f * crest) * (0.85f + 0.3f * beat) else DIM[level] * 0.25f
            cell.tone = if (color != null) 0.35f + 0.65f * h else 1f
            cell.z = ripple(c, r, bars) + (if (color != null) 0.5f + 0.9f * h * h else 0f) + 1.5f * crest * (if (color != null) 1f else 0f)
        }
    }

    private fun height(day: Int) = 3.5f - day / 30.4f * 1.42f

    /** a tower with one floor for every month */
    private fun year(out: Tiles, bars: Float) {
        backdrop(out, bars, 0.16f)
        val spin = front(best) + turnTo() * ease((bars - 2.35f) / 0.6f) + 0.45f - 0.16f * bars
        val streak = recap.streak
        val marked = ease((bars - 2.45f) / 0.3f)
        val flash = window(bars, 1.05f, 2.4f, 0.2f)
        days.forEachIndexed { i, day ->
            val t = ((bars * 330f + 40f - i) / 60f).coerceIn(0f, 1f)
            if (t <= 0f) return@forEachIndexed
            val up = 1f - (1f - t).pow(3) * cos(t * 7f)
            val a = i * TURN / 30.4f + spin
            val v = if (day.count == 0) 0f else tall(day.count)
            val isBest = i == best && recap.best != null
            var long = (0.45f + 2.5f * v) * up
            var glow = GLOW[day.level]
            var color = GREENS[day.level]
            var tone = 1f
            if (isBest) { long += 1.6f * flash; glow = mix(glow, 0.95f, flash); if (flash > 0.02f || marked > 0f) color = GOLD }
            val lit = if (i in streak) ease((bars - 2.5f - 0.55f * (i - streak.first) / max(1, recap.streakDays)) / 0.14f) else 0f
            if (lit > 0f) { color = GOLD; glow = mix(glow, 0.75f, lit); long += 0.55f * lit }
            else { tone = 1f - 0.55f * marked; glow *= 1f - 0.75f * marked }
            val r = 4.6f + long / 2f
            out.turn(0f, 1f, 0f, a)
            out.put(r * sin(a), height(i), r * cos(a), 0.94f, 1.02f, long, color, glow, NONE, tone = tone)
        }
        out.straight()
        // the best day goes off
        if (bars > 1.05f && bars < 2.7f && recap.best != null) for (i in 0 until 90) {
            val t = (bars - 1.05f) * 1.1f
            val a = front(best) + best * TURN / 30.4f + 0.45f - 0.16f * bars + (hash(i, 1) - 0.5f) * 1.6f
            val far = 8.4f + 7f * hash(i, 2) * (1f - exp(-t * 3f))
            val size = (0.10f + 0.26f * hash(i, 3)) * (1f - t / 1.8f).coerceAtLeast(0f)
            out.turn(AXIS[0], AXIS[1], AXIS[2], i + t * 3f * (hash(i, 4) - 0.5f))
            out.put(far * sin(a), height(best) + (hash(i, 5) - 0.42f) * 9f * (1f - exp(-t * 3f)) - 1.6f * t * t, far * cos(a), size, size, size, if (hash(i, 6) > 0.4f) GOLD else GREENS[4], 0.9f, NONE)
        }
        out.straight()
    }

    private fun front(day: Int) = -day * TURN / 30.4f

    private fun turnTo(): Float {
        if (recap.streakDays == 0) return 0f
        val way = front((recap.streak.first + recap.streak.last) / 2) - front(best)
        return ((way % TURN) + TURN * 1.5f) % TURN - TURN / 2
    }

    private fun travel(bars: Float) = 52f * bars + 5f * (1f - cos((bars % 1f) * PI.toFloat())) / 2f + 5f * floor(bars)

    private fun tunnel(out: Tiles, bars: Float, beat: Float) {
        val at = travel(bars)
        val from = floor(at / STEP).toInt() - 3
        val n = recap.work.size
        val b = bars.toInt().coerceIn(0, 3)
        val tint = if (n == 0) GREENS[4] else tint(recap.work[b.coerceAtMost(n - 1)].first)
        val old = if (n == 0) GREENS[4] else tint(recap.work[(b - 1).coerceIn(0, n - 1)].first)
        for (ring in from until from + 78) {
            val z = -ring * STEP
            // the new colour comes from ahead
            val color = if ((ring - from) > 78 * (1f - (bars - b) * 4f)) tint else old
            for (k in 0 until AROUND) {
                val a = k * TURN / AROUND
                val h = hash(ring, k)
                val lit = h > 0.80f
                val r = 5.5f + 1.1f * noise(ring * 0.16f, k * 0.4f + 3f) - (if (lit) 0.35f else 0f)
                out.turn(0f, 0f, 1f, a)
                out.put(r * cos(a), r * sin(a), z, 1f, 1f, 1f, if (lit) color else GREENS[0], if (lit) (0.10f + 0.85f * hash(k, ring)) * (0.75f + 0.5f * beat) else 0.01f, color, lit = 0.05f)
            }
        }
        for (i in 0 until 90) {
            val z = -(at + 78f * ((hash(i, 11) + 1f - (bars * 0.9f) % 1f) % 1f))
            val a = hash(i, 12) * TURN
            val r = 1.6f + 2.6f * hash(i, 13)
            val size = 0.12f + 0.30f * hash(i, 14)
            out.turn(AXIS[0], AXIS[1], AXIS[2], i + bars * 6f * (hash(i, 15) - 0.5f))
            out.put(r * cos(a), r * sin(a), z, size, size, size, tint, 0.55f, NONE)
        }
        out.straight()
    }

    private fun towers(out: Tiles, bars: Float) {
        for (x in -21..21) for (z in -30..14) {
            val level = quiet(x + 50, z + 50)
            out.put(x * STEP, -0.5f + 0.35f * noise(x * 0.2f + 5f, z * 0.2f + bars * 0.3f), z * STEP, 1f, 1f, 1f, GREENS[level], DIM[level] * 0.5f, NONE)
        }
        val most = (recap.repos.firstOrNull()?.commits ?: return).coerceAtLeast(1).toFloat()
        recap.repos.forEachIndexed { i, repo ->
            val floors = max(1f, 9f * repo.commits / most)
            val color = REPOS[i]
            for (f in 0 until floors.toInt().coerceAtLeast(1)) for (x in 0..3) for (z in 0..3) {
                val t = ((bars - 0.5f - i * 0.5f - f * 0.035f - 0.10f * hash(x + f * 4, z + i * 9)) / 0.26f).coerceIn(0f, 1f)
                if (t <= 0f) continue
                val fall = (1f - t * t) * 26f
                val h = hash(x + f * 7, z + i * 31)
                out.put((i - 1) * 6.6f + (x - 1.5f) * STEP, 0.6f + f * STEP + fall, (z - 1.5f) * STEP + 2f, 1f, 1f, 1f, color, 0.03f + 0.55f * h * h * h, color, 0.05f, 0.35f + 0.65f * h)
            }
        }
    }

    private fun finale(out: Tiles, bars: Float, beat: Float) {
        backdrop(out, bars, 0.10f + 0.16f * ease((bars - 2f) / 0.8f))
        val go = bars - 1.8f
        val first = days.first().date.dayOfWeek.value % 7
        octopus.forEachIndexed { i, (ox, oy) ->
            // spread the days over the figure, or a corner of the year would fly alone
            val i2 = (i * 367) % octopus.size
            val day = days.getOrNull(i2)
            val cell = i2 + first
            val week = cell / 7
            val half = if (week >= 27) 1 else 0
            val level = day?.level ?: 0
            val t = ((go - 0.35f * hash(i, 7)) / 0.62f).coerceIn(0f, 1f)
            val s = ease(t)
            val swirl = sin(s * PI.toFloat())
            val ax = (week - half * 27 - 13f) * STEP
            val ay = 6.5f - (cell % 7) * STEP - half * 9.3f
            val a = 2.6f * swirl * (0.5f + hash(i, 8))
            var x = mix(ax, ox * 0.84f, s) * (1f + 0.35f * swirl)
            var y = mix(ay, oy * 0.84f - 5.2f, s)
            val x2 = x * cos(a) - (y + 4f) * sin(a)
            y = x * sin(a) + (y + 4f) * cos(a) - 4f
            x = x2
            val size = if (day == null) s.coerceAtLeast(0.001f) * 0.8f else mix(1f, 0.8f, s)
            val show = ease((bars - 0.10f - week * 0.007f) / 0.18f)
            val mix = gradient(1f - ((ox + 15f) / 30f * 0.5f + (oy + 15f) / 30f * 0.5f))
            for (k in 0..2) blend[k] = mix(GREENS[level][k], mix[k], s)
            out.turn(AXIS[0], AXIS[1], AXIS[2], swirl * 5f * (hash(i, 9) - 0.5f))
            out.put(
                x, y, swirl * 15f * hash(i, 10) + 0.25f * sin(bars * 2.4f + ox * 0.3f + oy * 0.2f) * s + (1f - show) * 8f,
                size * show, size * show, size * show, blend, mix(GLOW[level] * 1.3f, 0.34f + 0.20f * hash(i, 3) + 0.10f * beat, s), NONE,
            )
        }
        out.straight()
    }

    private val blend = FloatArray(3)

    // what several scenes share

    private class Cell { var color = GREENS[0]; var glow = 0f; var x = 0f; var z = 0f; var tone = 1f; var tumble = 0f }

    private val cell = Cell()
    private val shine = FloatArray(80 * 80 * 3)

    /** the glow of each tile falls on those next to it */
    private inline fun wall(out: Tiles, columns: Int, rows: Int, at: (Int, Int, Cell) -> Unit) {
        val start = out.count
        for (r in 0 until rows) for (c in 0 until columns) {
            cell.x = 0f; cell.tone = 1f; cell.tumble = 0f
            at(c, r, cell)
            val k = (r * columns + c) * 3
            for (j in 0..2) shine[k + j] = cell.color[j] * cell.glow * cell.tone
            if (cell.tumble != 0f) out.turn(AXIS[0], AXIS[1], AXIS[2], cell.tumble) else out.straight()
            out.put((c - (columns - 1) / 2f) * STEP + cell.x, (r - (rows - 1) / 2f) * STEP, cell.z, 1f, 1f, 1f, cell.color, cell.glow, NONE, tone = cell.tone)
        }
        out.straight()
        for (r in 1 until rows - 1) for (c in 1 until columns - 1) {
            val i = (start + r * columns + c) * Tiles.STRIDE + 17
            if (i + 2 >= out.data.size) return
            val k = (r * columns + c) * 3
            for (j in 0..2) out.data[i + j] = 0.22f * (shine[k - 3 + j] + shine[k + 3 + j] + shine[k - columns * 3 + j] + shine[k + columns * 3 + j])
        }
    }

    private fun backdrop(out: Tiles, bars: Float, light: Float) {
        for (r in 0 until 46) for (c in 0 until 42) {
            val level = quiet(c, r)
            val wave = 0.5f + 0.5f * sin(c * 0.21f + r * 0.16f - bars * 1.8f)
            out.put((c - 20.5f) * 1.3f * STEP, (r - 23f) * 1.3f * STEP, -17f + 1.2f * wave + ripple(c, r, bars), 1.3f, 1.3f, 1.3f, GREENS[level], DIM[level] * light * (0.3f + wave), NONE)
        }
    }

    private val near = FloatArray(3)
    private fun spill(week: Int, d: Int, first: Int, up: Float): FloatArray {
        near.fill(0f)
        for (k in 0..3) {
            val w = week + (if (k == 0) -1 else if (k == 1) 1 else 0)
            val e = d + (if (k == 2) -1 else if (k == 3) 1 else 0)
            if (e !in 0..6) continue
            val day = days.getOrNull(w * 7 + e - first) ?: continue
            val g = GLOW[day.level] * 0.24f * up
            for (j in 0..2) near[j] += GREENS[day.level][j] * g
        }
        return near
    }

    private fun tall(count: Int): Float = if (count == 0) 0f else mix(sqrt(count / top), count / top, 0.45f)
    /** mostly dark, green in drifts */
    private fun quiet(c: Int, r: Int): Int = (noise(c * 0.17f, r * 0.17f) + (hash(c, r) - 0.5f) * 0.45f).let { if (it < 0.56f) 0 else if (it < 0.68f) 1 else if (it < 0.80f) 2 else if (it < 0.94f) 3 else 4 }
    private fun ripple(c: Int, r: Int, bars: Float) = 0.55f * noise(c * 0.22f + bars * 0.35f, r * 0.22f - bars * 0.2f) + 0.12f * hash(c, r)
    private fun dist(c: Camera) = sqrt((c.x - c.toX).pow(2) + (c.y - c.toY).pow(2) + (c.z - c.toZ).pow(2))

    private fun tint(word: Int): FloatArray = when (word) {
        R.plurals.recap_pulls -> PURPLE
        R.plurals.recap_reviews -> BLUE
        R.plurals.recap_issues -> TEAL
        else -> GREENS[4]
    }

    private fun gradient(t: Float): FloatArray {
        val x = t.coerceIn(0f, 0.999f) * (STOPS.size - 1)
        val i = x.toInt()
        for (k in 0..2) shade[k] = mix(STOPS[i][k], STOPS[i + 1][k], x - i)
        return shade
    }
    private val shade = FloatArray(3)

    companion object {
        private const val MOST = 5200
        private const val AROUND = 32
        private const val ROWS = 33f
        private val NONE = FloatArray(3)
        private val AXIS = floatArrayOf(0.48f, 0.62f, 0.62f)
        private val AIR = floatArrayOf(0.0035f, 0.005f, 0.011f)
        private val KEY = floatArrayOf(-0.55f, 0.62f, 0.56f)
        private val RIM = floatArrayOf(0.80f, 0.10f, 0.35f)
        private val GREENS = listOf(0x1A212C, 0x0E4429, 0x006D32, 0x26A641, 0x39D353).map { rgb(it) }
        private val DIM = floatArrayOf(0.004f, 0.05f, 0.14f, 0.32f, 0.6f)
        private val GLOW = floatArrayOf(0.004f, 0.10f, 0.20f, 0.42f, 0.75f)
        private val GOLD = rgb(0xFFC25C)
        private val PURPLE = rgb(0xA371F7)
        private val BLUE = rgb(0x4C7DFF)
        private val TEAL = rgb(0x2DD4A8)
        val REPOS = listOf(GREENS[4], TEAL, BLUE)
        private val STOPS = listOf(0x2DD4A8, 0x4C7DFF, 0x7A5CF5, 0xB95BDC, 0xFF6FAE).map { rgb(it) }

        private fun rgb(hex: Int, more: Float = 1f): FloatArray = FloatArray(3) { ((hex shr (16 - 8 * it) and 255) / 255f).pow(2.2f) * more }
        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
        private fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * it * (it * (it * 6 - 15) + 10) }
        private fun window(t: Float, from: Float, to: Float, soft: Float) = ease((t - from) / soft) * (1f - ease((t - to + soft) / soft))

        private fun hash(x: Int, y: Int): Float {
            var h = x * 374761393 + y * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFFFF) / 16777215f
        }

        private fun noise(x: Float, y: Float): Float {
            val i = floor(x).toInt()
            val j = floor(y).toInt()
            val s = ease(x - i)
            val t = ease(y - j)
            return mix(mix(hash(i, j), hash(i + 1, j), s), mix(hash(i, j + 1), hash(i + 1, j + 1), s), t)
        }

        val DIGITS = listOf(
            "#####|#...#|#...#|#...#|#...#|#...#|#####", "..#..|.##..|..#..|..#..|..#..|..#..|.###.", "#####|....#|....#|#####|#....|#....|#####",
            "#####|....#|....#|.####|....#|....#|#####", "#...#|#...#|#...#|#####|....#|....#|....#", "#####|#....|#....|#####|....#|....#|#####",
            "#####|#....|#....|#####|#...#|#...#|#####", "#####|....#|....#|...#.|..#..|..#..|..#..", "#####|#...#|#...#|#####|#...#|#...#|#####",
            "#####|#...#|#...#|#####|....#|....#|#####",
        ).map { it.split('|') }

        /** the mark as runs of tiles, row by row */
        private const val OCTOPUS = "11-18 8-21 7-22 6-23 5-24 4-25 4-25 3-26 " +
            "3-26 2-27 2-27 2-27 2-27 2-27 2-27 2-27 " +
            "2-27 3-26 3-26 4-25 4-25 5-24 5-24 5-24 " +
            "4-25 4-25 3-26 1-7,9-13,16-20,22-28 1-6,9-13,16-20,23-28 3-4,9-13,16-20,25-26"
    }
}
