package io.github.professorengineergit.tentako.data

import java.time.LocalDate

enum class WinterEffect {
    // while using the app
    PULL, LOADING, INBOX, BUTTONS, SWIPES, MERGE, TOUCH,
    // around it
    AIR, FROST, DRIFT, TILT,
    // contribution graph, home screen
    GRAPH, WIDGETS,
}

enum class SnowAmount(val factor: Float) { LIGHT(0.6f), MEDIUM(1f), HEAVY(2.6f) }

/** the southern half has its winter in June */
enum class WinterSeason { NORTH, SOUTH, ALWAYS;
    fun covers(date: LocalDate): Boolean = when (this) {
        NORTH -> date.monthValue == 12 || date.monthValue <= 2
        SOUTH -> date.monthValue in 6..8
        ALWAYS -> true
    }
}

enum class WinterMode(val effects: Set<WinterEffect>, val amount: SnowAmount) {
    OFF(emptySet(), SnowAmount.MEDIUM),
    NORMAL(
        setOf(WinterEffect.PULL, WinterEffect.LOADING, WinterEffect.INBOX, WinterEffect.BUTTONS, WinterEffect.MERGE, WinterEffect.GRAPH),
        SnowAmount.LIGHT,
    ),
    LOTS(NORMAL.effects + setOf(WinterEffect.SWIPES, WinterEffect.FROST, WinterEffect.DRIFT, WinterEffect.AIR), SnowAmount.MEDIUM),
    ULTRA(WinterEffect.entries.toSet(), SnowAmount.HEAVY),
}

data class Winter(
    val effects: Set<WinterEffect> = WinterMode.NORMAL.effects,
    val amount: SnowAmount = WinterMode.NORMAL.amount,
    val season: WinterSeason = WinterSeason.NORTH,
    /** gold and fireworks around New Year, whatever else is on */
    val newYear: Boolean = true,
    /** only set by [on], never saved */
    val festive: Boolean = false,
) {
    /** null once something was changed by hand */
    val mode: WinterMode? get() = if (effects.isEmpty()) WinterMode.OFF else WinterMode.entries.firstOrNull { it.effects == effects && it.amount == amount }

    fun with(mode: WinterMode): Winter = copy(effects = mode.effects, amount = mode.amount)
    fun with(effect: WinterEffect, on: Boolean): Winter = copy(effects = if (on) effects + effect else effects - effect)

    fun party(date: LocalDate): Boolean = newYear && isNewYear(date)

    /** what really happens on [date]: nothing out of season, everything around New Year */
    fun on(date: LocalDate): Winter = when {
        newYear && isFestive(date) -> with(WinterMode.ULTRA).copy(festive = true)
        season.covers(date) -> this
        else -> with(WinterMode.OFF)
    }
}

/** for people who open the app only after the holidays */
fun isYoungYear(date: LocalDate): Boolean = date.dayOfYear in 2..14

/** the days on which pulling to refresh shows the year */
fun isFirstWeek(date: LocalDate): Boolean = date.dayOfYear <= 5

/** the look stays a day longer than the show */
fun isFestive(date: LocalDate): Boolean = isNewYear(date) || date.dayOfYear == 2

fun isNewYear(date: LocalDate): Boolean = (date.monthValue == 12 && date.dayOfMonth == 31) || (date.monthValue == 1 && date.dayOfMonth == 1)

/** the day the look goes by. Pictures of other days are taken by setting it */
object Today {
    var fixed: LocalDate? = null
    operator fun invoke(): LocalDate = fixed ?: LocalDate.now()
}
