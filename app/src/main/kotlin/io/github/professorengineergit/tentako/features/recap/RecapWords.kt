package io.github.professorengineergit.tentako.features.recap

import java.time.LocalDate
import android.content.Context
import android.text.format.DateFormat
import io.github.professorengineergit.tentako.R
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** everything the video says, ready to draw */
internal class RecapWords(context: Context, recap: Recap, track: RecapTrack) {
    private val locale: Locale = context.resources.configuration.locales()
    private val numbers = NumberFormat.getIntegerInstance(locale)
    fun number(n: Int): String = numbers.format(n)

    val year = recap.year.toString()
    val login = "@" + recap.login
    val opening = context.getString(if (recap.own) R.string.recap_opening else R.string.recap_opening_other)
    val contributions = context.resources.getQuantityString(R.plurals.recap_contributions, recap.total)
    val activeDays = context.resources.getQuantityString(R.plurals.recap_active_days, recap.activeDays, number(recap.activeDays))
    val languages = context.getString(
        if (recap.languages.size > 1) if (recap.own) R.string.recap_languages else R.string.recap_languages_other
        else if (recap.own) R.string.recap_language else R.string.recap_language_other,
    )
    val shares = recap.languages.map { NumberFormat.getPercentInstance(locale).format(it.share.toDouble()) }
    val days = context.getString(R.string.recap_every_day)
    val bestTitle = context.getString(R.string.recap_best_day)
    val best = recap.best?.let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale).format(it.date) }
    val bestCount = recap.best?.let { number(it.count) + " " + context.resources.getQuantityString(R.plurals.recap_contributions, it.count) }
    val streakTitle = context.getString(R.string.recap_streak)
    val streak = context.resources.getQuantityString(R.plurals.recap_days, recap.streakDays, number(recap.streakDays))
    val weekday = recap.weekday?.let { context.getString(R.string.recap_weekday, it.getDisplayName(TextStyle.FULL_STANDALONE, locale)) }
    val work = recap.work.map { (word, n) -> context.resources.getQuantityString(word, n) }
    val repositories = context.resources.getQuantityString(R.plurals.recap_repositories, recap.repositories, number(recap.repositories))
    val reposTitle = context.getString(R.string.recap_repos)
    val repos = recap.repos.map { it.name.substringAfter('/') to context.resources.getQuantityString(R.plurals.recap_repo_commits, it.commits, number(it.commits)) }
    val goodbye = if (recap.year == Recap.year(LocalDate.now())) context.getString(R.string.recap_goodbye, (recap.year + 1).toString()) else ""
    val made = context.getString(if (recap.own) R.string.recap_made else R.string.recap_made_other)
    val music = context.getString(R.string.recap_music, track.credit)
}

private fun android.content.res.Configuration.locales(): Locale = locales[0]
