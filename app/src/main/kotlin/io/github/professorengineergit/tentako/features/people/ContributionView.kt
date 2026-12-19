package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ContributionCalendar

private val lightLevels = listOf(Color(0xFFEFF2F5), Color(0xFFACEEBB), Color(0xFF4AC26B), Color(0xFF2DA44E), Color(0xFF116329))
private val darkLevels = listOf(Color(0xFF151B23), Color(0xFF033A16), Color(0xFF196C2E), Color(0xFF2EA043), Color(0xFF56D364))

/** newest week on the right, scrolled into view */
@Composable
fun ContributionGraph(calendar: ContributionCalendar, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val levels = if (dark) darkLevels else lightLevels
    val scroll = rememberScrollState()
    LaunchedEffect(calendar, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val summary = pluralStringResource(R.plurals.people_contributions, calendar.total, calendar.total)
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = summary }) {
        Text(summary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 6.dp))
        val cell = 11.dp
        val gap = 3.dp
        Canvas(Modifier.horizontalScroll(scroll).size((cell + gap) * calendar.weeks.size, (cell + gap) * 7)) {
            val c = cell.toPx()
            val g = gap.toPx()
            calendar.weeks.forEachIndexed { w, week ->
                week.forEachIndexed { d, day ->
                    drawRoundRect(
                        levels[day.level.coerceIn(0, 4)], Offset(w * (c + g), d * (c + g)), Size(c, c), CornerRadius(2.dp.toPx()),
                    )
                }
            }
        }
    }
}

/** null login = you. Hidden while loading or on failure */
@Composable
fun ContributionSection(login: String?, modifier: Modifier = Modifier) {
    val loader = rememberLoader("contributions:${login ?: "@me"}") { PeopleApi.contributions(login) }
    val state by loader.state.collectAsStateWithLifecycle()
    state.loaded?.value?.let { ContributionGraph(it, modifier) }
}
