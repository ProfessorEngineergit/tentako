package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ContributionCalendar
import io.github.professorengineergit.tentako.core.ContributionDay
import io.github.professorengineergit.tentako.data.WinterEffect
import io.github.professorengineergit.tentako.ui.IceLevelsDark
import io.github.professorengineergit.tentako.ui.IceLevelsLight
import io.github.professorengineergit.tentako.ui.winterHas
import java.text.NumberFormat
import java.time.Month
import java.time.format.TextStyle

private val lightLevels = listOf(Color(0xFFEFF2F5), Color(0xFFACEEBB), Color(0xFF4AC26B), Color(0xFF2DA44E), Color(0xFF116329))
private val darkLevels = listOf(Color(0xFF151B23), Color(0xFF033A16), Color(0xFF196C2E), Color(0xFF2EA043), Color(0xFF56D364))

/** week index -> month (1..12) that starts there; a month too short for its name is left out */
internal fun monthStarts(weeks: List<List<ContributionDay>>): List<Pair<Int, Int>> {
    val starts = ArrayList<Pair<Int, Int>>()
    var last = 0
    weeks.forEachIndexed { index, week ->
        val month = week.firstOrNull()?.date?.split('-')?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return@forEachIndexed
        if (month != last) starts += index to month
        last = month
    }
    return starts.filterIndexed { i, (week, _) -> (starts.getOrNull(i + 1)?.first ?: weeks.size) - week >= 3 }
}

/** newest week on the right, scrolled into view; wide screens show the whole year at once */
@Composable
fun ContributionGraph(calendar: ContributionCalendar, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val levels = when {
        winterHas(WinterEffect.GRAPH) -> (if (dark) IceLevelsDark else IceLevelsLight).map(::Color)
        dark -> darkLevels
        else -> lightLevels
    }
    val scroll = rememberScrollState()
    LaunchedEffect(calendar, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val locale = LocalConfiguration.current.locales[0]
    val summary = pluralStringResource(R.plurals.people_contributions, calendar.total, NumberFormat.getIntegerInstance(locale).format(calendar.total))
    val months = remember(calendar, locale) { monthStarts(calendar.weeks).map { (week, month) -> week to Month.of(month).getDisplayName(TextStyle.SHORT_STANDALONE, locale) } }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val labelHeight = with(LocalDensity.current) { remember(labelStyle, this) { measurer.measure("Mg", labelStyle).size.height }.toDp() } + 4.dp
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = summary }) {
        Text(summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
        BoxWithConstraints {
            val weeks = calendar.weeks.size.coerceAtLeast(1)
            // grows into free space, never below what can be told apart
            val step = min(18.dp, maxWidth / weeks).coerceAtLeast(14.dp)
            Canvas(Modifier.horizontalScroll(scroll).size(step * weeks, step * 7 + labelHeight)) {
                val s = step.toPx()
                val c = s - 3.dp.toPx()
                val top = labelHeight.toPx()
                months.forEach { (week, name) -> drawText(measurer, name, Offset(week * s, 0f), labelStyle, softWrap = false) }
                calendar.weeks.forEachIndexed { w, week ->
                    // the first week can start in its middle
                    val offset = if (w == 0) 7 - week.size else 0
                    week.forEachIndexed { d, day ->
                        drawRoundRect(
                            levels[day.level.coerceIn(0, 4)], Offset(w * s, top + (d + offset) * s), Size(c, c), CornerRadius(2.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}

/** [content] gets the graph only once it is there: no heading over nothing while loading or on failure */
@Composable
fun ContributionSection(login: String?, content: @Composable (@Composable () -> Unit) -> Unit) {
    val state by rememberContributions(login).state.collectAsStateWithLifecycle()
    state.loaded?.value?.let { calendar -> content { ContributionGraph(calendar) } }
}

/** null login = you */
@Composable
fun rememberContributions(login: String?): Loader<ContributionCalendar> =
    rememberLoader("contributions:${login ?: "@me"}") { PeopleApi.contributions(login) }
