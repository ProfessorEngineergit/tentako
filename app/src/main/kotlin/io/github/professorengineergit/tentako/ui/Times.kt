package io.github.professorengineergit.tentako.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.data.DateStyle
import java.util.Locale
import kotlin.math.abs

/** up to here android counts ("5 min. ago", "Yesterday"), after that it names the day */
private fun counted(millis: Long, now: Long) = abs(now - millis) < DateUtils.WEEK_IN_MILLIS

private fun justNow(millis: Long, now: Long) = now - millis in 0 until DateUtils.MINUTE_IN_MILLIS

fun formatTime(context: Context, millis: Long, style: DateStyle, now: Long = System.currentTimeMillis()): String {
    val exact = DateUtils.formatDateTime(
        context, millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )
    if (style == DateStyle.EXACT) return exact
    val relative = if (justNow(millis, now)) context.getString(R.string.time_now)
    else DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    return when {
        style == DateStyle.RELATIVE -> relative
        // the day twice says nothing more
        !counted(millis, now) -> exact
        else -> "$relative · $exact"
    }
}

/** on its own: at the start of a line, or behind a dot */
@Composable
fun timeText(millis: Long): String =
    unbroken(formatTime(LocalContext.current, millis, LocalSettings.current.dates))

/** stays on one line, "Vor 8" at the end of one looks broken. With both dates it may break between them */
internal fun unbroken(time: String): String = time.replace(' ', '\u00a0').replace("\u00a0·\u00a0", "\u00a0· ")

/** android starts "Vor 5 Min." with a capital, wrong inside a German sentence */
internal fun withinSentence(time: String, locale: Locale): String =
    if (locale.language == "de") time.replaceFirstChar { it.lowercase(locale) } else time

/** [day]: a date, which needs its "on" in a sentence: "on November 29", "am 29. November" */
internal fun sentenceTime(time: String, day: Boolean, locale: Locale): String = when (locale.language) {
    "de" -> if (day) "am $time" else withinSentence(time, locale)
    "en" -> if (day) "on $time" else time.replaceFirstChar { it.lowercase(locale) }
    else -> time
}

fun formatTimeWithin(context: Context, millis: Long, style: DateStyle, now: Long = System.currentTimeMillis()): String =
    sentenceTime(formatTime(context, millis, style, now), style == DateStyle.EXACT || !counted(millis, now), context.resources.configuration.locales[0])

/** where the sentence has its own preposition: "the copy from yesterday", "from November 29" */
fun formatTimeAfterFrom(context: Context, millis: Long, now: Long = System.currentTimeMillis()): String =
    if (counted(millis, now)) formatTimeWithin(context, millis, DateStyle.RELATIVE, now) else formatTime(context, millis, DateStyle.RELATIVE, now)

/** inside a sentence: "coral opened this yesterday", "Aktualisiert vor 5 Min." */
@Composable
fun timeWithin(millis: Long): String = formatTimeWithin(LocalContext.current, millis, LocalSettings.current.dates)

/** "Updated 5 min. ago", without "0 min. ago" */
@Composable
fun updatedText(millis: Long): String =
    if (LocalSettings.current.dates == DateStyle.RELATIVE && justNow(millis, System.currentTimeMillis())) stringResource(R.string.updated_now)
    else stringResource(R.string.updated, timeWithin(millis))
