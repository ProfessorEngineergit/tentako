package io.github.professorengineergit.tentako.data

/** MEDIUM = Material default */
enum class CornerStyle { SHARP, MEDIUM, ROUND }

/** system "remove animations" always wins, see [effectiveMotion] */
enum class MotionLevel { FULL, REDUCED, OFF }

/** PALETTE = keep the palette's own main colour */
enum class Accent(val light: Long, val dark: Long) {
    PALETTE(0, 0),
    BLUE(0xFF0969DA, 0xFF79C0FF),
    GREEN(0xFF1A7F37, 0xFF56D364),
    PURPLE(0xFF8250DF, 0xFFD2A8FF),
    ORANGE(0xFFBC4C00, 0xFFFFA657),
    PINK(0xFFBF3989, 0xFFFF9BCE),
    TEAL(0xFF00696E, 0xFF4CD9E0),
}

/** factor of system font size */
val TEXT_SCALES = 0.85f..1.3f
const val TEXT_SCALE_STEP = 0.05f

/** never more than the system allows. [systemAnimatorScale] 0 = animations off */
fun effectiveMotion(level: MotionLevel, systemAnimatorScale: Float): MotionLevel =
    if (systemAnimatorScale <= 0f) MotionLevel.OFF else level

fun snapTextScale(value: Float): Float {
    val steps = Math.round((value - TEXT_SCALES.start) / TEXT_SCALE_STEP)
    return (TEXT_SCALES.start + steps * TEXT_SCALE_STEP).coerceIn(TEXT_SCALES.start, TEXT_SCALES.endInclusive)
}
