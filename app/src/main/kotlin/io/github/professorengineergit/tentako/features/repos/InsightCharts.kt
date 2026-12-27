package io.github.professorengineergit.tentako.features.repos

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.GroupCard
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.sqrt

@Composable
internal fun dayText(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return day.format(remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) })
}

@Composable
internal fun weekText(start: LocalDate): String = "${dayText(start)} – ${dayText(start.plusDays(6))}"

@Composable
private fun number(n: Int): String = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(n)

/** a tap or a finger moving across picks one of [count] */
private fun Modifier.picks(count: Int, pick: (Int) -> Unit): Modifier = if (count == 0) this else {
    fun at(x: Float, width: Int) = (x / width * count).toInt().coerceIn(0, count - 1)
    pointerInput(count) { detectTapGestures { pick(at(it.x, size.width)) } }
        .pointerInput(count) { detectHorizontalDragGestures(onDragStart = { pick(at(it.x, size.width)) }) { change, _ -> change.consume(); pick(at(change.position.x, size.width)) } }
}

@Composable
private fun Chosen(text: String) = Text(text, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** the newest one is picked at first. [label] says when that was */
@Composable
internal fun BarChart(values: List<Int>, label: @Composable (Int) -> String) {
    if (values.isEmpty()) return
    var chosen by remember(values) { mutableIntStateOf(values.lastIndex) }
    val max = values.max().coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    Column {
        Chosen("${label(chosen)}: ${number(values[chosen])}")
        Canvas(Modifier.fillMaxWidth().height(80.dp).picks(values.size) { chosen = it }) {
            val slot = size.width / values.size
            val bar = (slot - 2.dp.toPx()).coerceIn(slot * 0.5f, 28.dp.toPx())
            values.forEachIndexed { i, v ->
                val h = (size.height * v / max).coerceAtLeast(2.dp.toPx())
                val color = if (i == chosen) colors.primary else if (v == 0) colors.surfaceContainerHighest else colors.primary.copy(alpha = 0.45f)
                drawRoundRect(color, Offset(i * slot + (slot - bar) / 2, size.height - h), Size(bar, h), CornerRadius(minOf(bar / 2, 4.dp.toPx())))
            }
        }
    }
}

@Composable
internal fun TrafficPart(name: String, traffic: Traffic) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Figure(name, traffic.count, traffic.uniques)
        BarChart(traffic.days.map { it.second }) { dayText(traffic.days[it].first) }
    }
}

/** lines added go up, lines removed go down */
@Composable
internal fun CodeCard(code: Stat<List<CodeWeek>>, soon: Boolean, onRetry: () -> Unit) {
    if (code is Stat.Known && code.value.isEmpty()) return
    Heading(R.string.repos_insights_code)
    GroupCard {
        StatBody(code, soon, R.string.repos_insights_no_commits, { it.isEmpty() }, onRetry) { weeks ->
            var chosen by remember(weeks) { mutableIntStateOf(weeks.lastIndex) }
            val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val green = if (dark) Color(0xFF3FB950) else Color(0xFF1A7F37)
            val red = if (dark) Color(0xFFF85149) else Color(0xFFCF222E)
            val line = MaterialTheme.colorScheme.outlineVariant
            val most = weeks.maxOf { it.added }
            val all = (most + weeks.maxOf { it.removed }).coerceAtLeast(1)
            Column(Modifier.padding(16.dp)) {
                val w = weeks[chosen]
                Chosen("${weekText(w.start)}: +${number(w.added)}  \u2212${number(w.removed)}")
                Canvas(Modifier.fillMaxWidth().height(120.dp).picks(weeks.size) { chosen = it }) {
                    val gap = 1.dp.toPx()
                    val scale = (size.height - 2 * gap) / all
                    val middle = gap + most * scale
                    val slot = size.width / weeks.size
                    val bar = (slot - 2.dp.toPx()).coerceIn(slot * 0.5f, 28.dp.toPx())
                    weeks.forEachIndexed { i, week ->
                        val x = i * slot + (slot - bar) / 2
                        val alpha = if (i == chosen) 1f else 0.55f
                        val up = week.added * scale
                        val down = week.removed * scale
                        val round = CornerRadius(minOf(bar / 2, 3.dp.toPx()))
                        if (up > 0) drawRoundRect(green, Offset(x, middle - gap - up), Size(bar, up), round, alpha = alpha)
                        if (down > 0) drawRoundRect(red, Offset(x, middle + gap), Size(bar, down), round, alpha = alpha)
                    }
                    drawLine(line, Offset(0f, middle), Offset(size.width, middle), 1.dp.toPx())
                }
            }
        }
    }
}

/** the punch card: the larger the dot, the more commits in that hour */
@Composable
internal fun HoursCard(hours: Stat<List<Int>>, soon: Boolean, onRetry: () -> Unit) {
    if (hours is Stat.Known && hours.value.isEmpty()) return
    Heading(R.string.repos_insights_hours)
    GroupCard {
        StatBody(hours, soon, R.string.repos_insights_no_commits, { it.isEmpty() }, onRetry) { all ->
            val locale = LocalConfiguration.current.locales[0]
            val context = LocalContext.current
            val max = all.max().coerceAtLeast(1)
            var chosen by remember(all) { mutableIntStateOf(all.indexOf(all.max())) }
            val colors = MaterialTheme.colorScheme
            val measurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
            // Sunday first, as GitHub counts
            val days = remember(locale) { List(7) { DayOfWeek.SUNDAY.plus(it.toLong()) } }
            val clock = remember(locale) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm"), locale) }
            Column(Modifier.padding(16.dp)) {
                val day = days[chosen / 24].getDisplayName(TextStyle.FULL_STANDALONE, locale)
                Chosen("$day, ${LocalTime.of(chosen % 24, 0).format(clock)}: ${pluralStringResource(R.plurals.recap_repo_commits, all[chosen], number(all[chosen]))}")
                Canvas(
                    Modifier.fillMaxWidth().height(168.dp).pointerInput(all) {
                        detectTapGestures { at ->
                            val left = 28.dp.toPx()
                            val row = (at.y / ((size.height - 18.dp.toPx()) / 7)).toInt().coerceIn(0, 6)
                            val column = ((at.x - left) / ((size.width - left) / 24)).toInt().coerceIn(0, 23)
                            chosen = row * 24 + column
                        }
                    },
                ) {
                    val left = 28.dp.toPx()
                    val step = (size.width - left) / 24
                    val row = (size.height - 18.dp.toPx()) / 7
                    val radius = minOf(step, row) / 2 - 1.dp.toPx()
                    days.forEachIndexed { d, name ->
                        val text = measurer.measure(name.getDisplayName(TextStyle.SHORT_STANDALONE, locale), style, softWrap = false, maxLines = 1)
                        drawText(text, topLeft = Offset(0f, d * row + (row - text.size.height) / 2))
                    }
                    all.forEachIndexed { i, n ->
                        val center = Offset(left + (i % 24 + 0.5f) * step, (i / 24 + 0.5f) * row)
                        if (n == 0) drawCircle(colors.outlineVariant, 1.dp.toPx(), center)
                        else drawCircle(if (i == chosen) colors.primary else colors.primary.copy(alpha = 0.55f), (radius * sqrt(n / max.toFloat())).coerceAtLeast(2.dp.toPx()), center)
                    }
                    listOf(0, 6, 12, 18).forEach { h ->
                        val text = measurer.measure("$h", style)
                        drawText(text, topLeft = Offset(left + (h + 0.5f) * step - text.size.width / 2, size.height - text.size.height))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PulseCard(pulse: Pulse, onOpen: (String) -> Unit) {
    Heading(R.string.repos_insights_pulse)
    GroupCard {
        Column(Modifier.padding(vertical = 4.dp)) {
            Meeting(pulse.merged, R.string.repos_insights_merged, pulse.proposed, R.string.repos_insights_proposed) { onOpen("pulls") }
            Meeting(pulse.closed, R.string.repos_insights_closed, pulse.opened, R.string.repos_insights_opened) { onOpen("issues") }
        }
    }
}

/** two numbers that belong together and the share of each */
@Composable
private fun Meeting(done: Int, doneText: Int, open: Int, openText: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Text("${number(done)} ${stringResource(doneText)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${number(open)} ${stringResource(openText)}", style = MaterialTheme.typography.bodyMedium)
        }
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val round = CornerRadius(size.height / 2)
            val gap = 2.dp.toPx()
            when {
                done + open == 0 -> drawRoundRect(colors.surfaceContainerHighest, cornerRadius = round)
                open == 0 -> drawRoundRect(colors.primary, cornerRadius = round)
                done == 0 -> drawRoundRect(colors.primary.copy(alpha = 0.4f), cornerRadius = round)
                else -> {
                    val part = (size.width - gap) * done / (done + open)
                    drawRoundRect(colors.primary, size = Size(part, size.height), cornerRadius = round)
                    drawRoundRect(colors.primary.copy(alpha = 0.4f), Offset(part + gap, 0f), Size(size.width - gap - part, size.height), round)
                }
            }
        }
    }
}

@Composable
internal fun VisitedCard(title: Int, all: List<Visited>, onOpen: (Visited) -> Unit) {
    if (all.isEmpty()) return
    val max = all.maxOf { it.count }.coerceAtLeast(1)
    val color = MaterialTheme.colorScheme.primary
    Heading(title)
    GroupCard {
        all.forEach { v ->
            Column((if (v.path == null) Modifier else Modifier.clickable { onOpen(v) }).fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(v.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${number(v.count)} · ${stringResource(R.string.repos_insights_unique, compactCount(v.uniques))}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Canvas(Modifier.fillMaxWidth().height(6.dp)) { drawRoundRect(color, size = Size(size.width * v.count / max, size.height), cornerRadius = CornerRadius(size.height / 2)) }
            }
        }
    }
}
