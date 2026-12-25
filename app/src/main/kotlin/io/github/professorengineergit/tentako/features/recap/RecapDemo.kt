package io.github.professorengineergit.tentako.features.recap

import java.time.LocalDate
import kotlin.math.pow
import kotlin.random.Random

/** a made-up year for the demo account */
internal object RecapDemo {
    fun recap(year: Int, who: String? = null): Recap {
        val random = Random(year + (who?.hashCode() ?: 0))
        val first = LocalDate.of(year, 1, 1)
        val days = (0 until first.lengthOfYear()).map { i ->
            val date = first.plusDays(i.toLong())
            val busy = 0.35f + 0.65f * ((i % 97) / 97f)
            val rest = if (date.dayOfWeek.value >= 6) 0.55f else 0.86f
            val holiday = i in 196..212
            val n = if (holiday || random.nextFloat() > rest + if (i in 260..291) 1f else 0f) 0 else 1 + (random.nextFloat().pow(2.6f) * 34 * busy).toInt()
            val count = if (i == 281) 61 else n
            RecapDay(date, count, when { count == 0 -> 0; count < 5 -> 1; count < 12 -> 2; count < 20 -> 3; else -> 4 })
        }
        val total = days.sumOf { it.count }
        return Recap(
            year, who ?: "you", null, total, commits = total * 7 / 10, pulls = 184, issues = 73, reviews = 129, repositories = 21, days = days,
            languages = listOf(RecapLanguage("Kotlin", 0xA97BFF, 0.58f), RecapLanguage("TypeScript", 0x3178C6, 0.24f), RecapLanguage("Rust", 0xDEA584, 0.11f)),
            repos = listOf(RecapRepo("you/tidepool", 612, 1280), RecapRepo("example/ink", 341, 5400), RecapRepo("you/kelp-notes", 97, 42)),
            since = 2021, own = who == null,
        )
    }
}
