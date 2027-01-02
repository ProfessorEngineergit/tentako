package io.github.professorengineergit.tentako.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/** what a beat feels like. [curve] is the same as strengths over [ms], for motors without the primitives */
enum class Touch(val primitive: Int, val since: Int, val ms: Int, val curve: List<Float>) {
    LOW_TICK(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 31, 12, listOf(0.25f)),
    TICK(VibrationEffect.Composition.PRIMITIVE_TICK, 30, 10, listOf(0.45f)),
    CLICK(VibrationEffect.Composition.PRIMITIVE_CLICK, 30, 14, listOf(0.9f)),
    THUD(VibrationEffect.Composition.PRIMITIVE_THUD, 31, 60, listOf(1f, 0.55f, 0.2f)),
    SPIN(VibrationEffect.Composition.PRIMITIVE_SPIN, 31, 120, listOf(0.2f, 0.5f, 0.25f, 0.55f, 0.2f)),
    QUICK_RISE(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 30, 90, listOf(0.15f, 0.4f, 0.75f)),
    SLOW_RISE(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 30, 400, listOf(0.06f, 0.12f, 0.2f, 0.3f, 0.42f, 0.55f)),
    QUICK_FALL(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 30, 80, listOf(0.6f, 0.3f, 0.1f)),
}

/** [touch] at [strength] 0..1, [after] ms of quiet since the one before ended */
data class Beat(val touch: Touch, val strength: Float, val after: Int = 0)

/** the moments worth a feeling of their own. What each should feel like is in the comment */
object Moments {
    /** a bright pop, then it glitters away */
    val star = listOf(
        Beat(Touch.CLICK, 0.85f), Beat(Touch.TICK, 0.6f, 55), Beat(Touch.TICK, 0.42f, 60), Beat(Touch.LOW_TICK, 0.5f, 70), Beat(Touch.LOW_TICK, 0.25f, 85),
    )

    /** the same with the button's sweep: a bright pop, then glitter runs across and fades */
    val starSweep = listOf(
        Beat(Touch.CLICK, 0.85f), Beat(Touch.LOW_TICK, 0.35f, 90), Beat(Touch.LOW_TICK, 0.45f, 95), Beat(Touch.LOW_TICK, 0.55f, 95),
        Beat(Touch.LOW_TICK, 0.65f, 95), Beat(Touch.TICK, 0.5f, 95), Beat(Touch.TICK, 0.38f, 95),
        Beat(Touch.LOW_TICK, 0.35f, 95), Beat(Touch.LOW_TICK, 0.2f, 105),
    )

    /** lets go, no reproach */
    val unstar = listOf(Beat(Touch.QUICK_FALL, 0.3f))

    /** on tiptoe while the copy is made */
    val sneak = listOf(Beat(Touch.LOW_TICK, 0.45f), Beat(Touch.LOW_TICK, 0.3f, 110))

    /** snatched: a quick grab and it is ours, with a little chuckle after it */
    val forked = listOf(
        Beat(Touch.QUICK_RISE, 0.6f), Beat(Touch.CLICK, 0.9f), Beat(Touch.TICK, 0.5f, 110), Beat(Touch.TICK, 0.35f, 60), Beat(Touch.TICK, 0.5f, 60),
    )

    /** something new comes to life: it gathers, is there, and the heart starts to beat */
    val born = listOf(
        Beat(Touch.SLOW_RISE, 0.55f), Beat(Touch.THUD, 0.9f), Beat(Touch.LOW_TICK, 0.7f, 190), Beat(Touch.TICK, 0.6f, 90), Beat(Touch.LOW_TICK, 0.45f, 320), Beat(Touch.TICK, 0.35f, 90),
    )

    /** two lines run towards each other, faster and faster, and lock together */
    val merged = listOf(
        Beat(Touch.LOW_TICK, 0.4f), Beat(Touch.TICK, 0.35f, 130), Beat(Touch.LOW_TICK, 0.5f, 100), Beat(Touch.TICK, 0.5f, 75), Beat(Touch.LOW_TICK, 0.65f, 52),
        Beat(Touch.TICK, 0.65f, 36), Beat(Touch.THUD, 1f, 24), Beat(Touch.CLICK, 0.55f, 60), Beat(Touch.LOW_TICK, 0.3f, 120),
    )

    /** after [merged] in winter: the snow that was thrown up comes down, ever lighter */
    val flurry = listOf(
        Beat(Touch.TICK, 0.45f, 160), Beat(Touch.LOW_TICK, 0.55f, 90), Beat(Touch.LOW_TICK, 0.4f, 130), Beat(Touch.TICK, 0.22f, 110),
        Beat(Touch.LOW_TICK, 0.3f, 190), Beat(Touch.LOW_TICK, 0.18f, 240),
    )

    /** a firework under the finger: the bang, then it crackles out */
    val firework = listOf(
        Beat(Touch.CLICK, 0.75f), Beat(Touch.TICK, 0.4f, 90), Beat(Touch.LOW_TICK, 0.45f, 70), Beat(Touch.LOW_TICK, 0.3f, 100), Beat(Touch.LOW_TICK, 0.18f, 140),
    )

    /** one far away in slow motion: soft, and the sparks take their time */
    val farFirework = listOf(
        Beat(Touch.LOW_TICK, 0.6f), Beat(Touch.LOW_TICK, 0.35f, 180), Beat(Touch.LOW_TICK, 0.25f, 260), Beat(Touch.LOW_TICK, 0.15f, 380),
    )

    /** as pauses and strengths for a plain motor: timings in ms, amplitudes 0..255 */
    internal fun wave(beats: List<Beat>): Pair<LongArray, IntArray> {
        val times = ArrayList<Long>()
        val strengths = ArrayList<Int>()
        beats.forEach { beat ->
            if (beat.after > 0) { times += beat.after.toLong(); strengths += 0 }
            val part = (beat.touch.ms / beat.touch.curve.size).coerceAtLeast(1).toLong()
            beat.touch.curve.forEach { times += part; strengths += (it * beat.strength * 255).toInt().coerceIn(1, 255) }
        }
        return times.toLongArray() to strengths.toIntArray()
    }
}

// vibration primitives where the phone has them (11+), view haptics otherwise
class Feel(private val vibrator: Vibrator?, private val fallback: HapticFeedback, private val on: Boolean) {
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    @android.annotation.SuppressLint("WrongConstant")
    private fun supports(vararg ids: Int): Boolean = vibrator != null && vibrator.areAllPrimitivesSupported(*ids)

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun play(effect: VibrationEffect) {
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            else @Suppress("DEPRECATION") v.vibrate(effect, TOUCH)
        }
    }

    /** one of [Moments]. A motor that can only be on or off gets a single firm tap instead of a rattle */
    @android.annotation.SuppressLint("WrongConstant")
    fun play(beats: List<Beat>, plain: HapticFeedbackType = HapticFeedbackType.Confirm) {
        if (!on) return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && beats.all { it.touch.since <= Build.VERSION.SDK_INT } && supports(*beats.map { it.touch.primitive }.distinct().toIntArray()) ->
                play(VibrationEffect.startComposition().apply { beats.forEach { addPrimitive(it.touch.primitive, it.strength, it.after) } }.compose())
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator?.hasAmplitudeControl() == true ->
                Moments.wave(beats).let { (times, strengths) -> play(VibrationEffect.createWaveform(times, strengths, -1)) }
            else -> fallback.performHapticFeedback(plain)
        }
    }

    // level 0..1
    fun tick(level: Float) {
        if (!on) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supports(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, VibrationEffect.Composition.PRIMITIVE_TICK)) {
            val l = level.coerceIn(0f, 1f)
            val primitive = if (l < 0.6f) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_TICK
            play(VibrationEffect.startComposition().addPrimitive(primitive, 0.25f + 0.75f * l).compose())
        } else {
            fallback.performHapticFeedback(if (level > 0.6f) HapticFeedbackType.SegmentTick else HapticFeedbackType.SegmentFrequentTick)
        }
    }

    fun begin() {
        if (!on) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supports(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
            play(VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.35f).compose())
        } else fallback.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    // thud + click
    fun land() {
        if (!on) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return fallback.performHapticFeedback(HapticFeedbackType.Confirm)
        val thud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supports(VibrationEffect.Composition.PRIMITIVE_THUD)
        if (thud || supports(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
            val c = VibrationEffect.startComposition()
            if (thud) c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1f)
            else c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f)
            c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.5f, 90)
            c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.3f, 70)
            play(c.compose())
        } else fallback.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    // sparkle: a light pop and a few ticks running out, for the small happy moments
    fun spark() {
        if (!on) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supports(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
            play(
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.7f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.5f, 60)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.32f, 55)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.18f, 50)
                    .compose(),
            )
        } else fallback.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    fun drop() {
        if (!on) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supports(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)) {
            play(VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.6f).compose())
        } else fallback.performHapticFeedback(HapticFeedbackType.Reject)
    }
}

/** follows the phone's own switch for touch vibration */
private val TOUCH = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

@Composable
fun rememberFeel(): Feel {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val on = LocalSettings.current.haptics
    return remember(context, haptics, on) { Feel(vibrator(context), haptics, on) }
}

private fun vibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
