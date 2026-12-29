package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.fadingEdges
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.repos.RepoPaths
import io.github.professorengineergit.tentako.features.repos.repos
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.features.repos.ReadableWidth
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoLoader
import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.underBars
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/** the squares, and everything else GitHub knows about them after a tap. [content] gets it only once it is there: no heading over nothing while loading or on failure */
@Composable
fun ContributionSection(login: String?, main: MainViewModel, whole: Boolean = false, content: @Composable (@Composable () -> Unit) -> Unit) {
    val state by rememberContributions(login).state.collectAsStateWithLifecycle()
    val calendar = state.loaded?.value ?: return
    var open by rememberSaveable { mutableStateOf(whole) }
    // 0: the last twelve months
    var year by rememberSaveable { mutableIntStateOf(0) }
    content {
        Column(Modifier.animateContentSize()) {
            val toggle = { open = !open; if (!open) year = 0 }
            val loader = if (open) rememberLoader("stats:${login ?: "@me"}:$year") { ContributionStats.load(login, year.takeIf { it > 0 }) } else null
            val stats = loader?.state?.collectAsStateWithLifecycle()?.value
            val shown = stats?.loaded?.value
            // the years stay while another one loads
            var years by remember { mutableStateOf(emptyList<Int>()) }
            if (shown != null && shown.years.isNotEmpty()) years = shown.years
            ContributionGraph(if (year > 0 && shown != null) shown.calendar else calendar, if (whole) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = toggle), year.takeIf { it > 0 && shown != null })
            if (whole) Spacer(Modifier.height(12.dp)) else TextButton(onClick = toggle, Modifier.align(Alignment.CenterHorizontally)) {
                Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp))
                Text(stringResource(if (open) R.string.people_show_less else R.string.people_stats_show), Modifier.padding(start = 6.dp))
            }
            if (open) Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                val scroll = rememberScrollState()
                if (years.isNotEmpty()) Row(Modifier.fadingEdges(scroll).horizontalScroll(scroll), Arrangement.spacedBy(8.dp)) {
                    FilterChip(year == 0, { year = 0 }, { Text(stringResource(R.string.people_stats_last_year)) })
                    years.forEach { FilterChip(year == it, { year = it }, { Text("$it") }) }
                }
                when {
                    shown != null -> Stats(shown, now = year == 0, main)
                    stats?.problem != null -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stats.problem.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { loader.load(true) }) { Text(stringResource(R.string.retry)) }
                    }
                    else -> Box(Modifier.fillMaxWidth().height(160.dp), Alignment.Center) { TentakoLoader() }
                }
            }
        }
    }
}

/** the same as a page of its own. null login = you */
@Composable
fun ContributionStatsScreen(login: String?, main: MainViewModel) {
    ScreenScaffold(stringResource(R.string.people_contributions_title), main, subtitle = login) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding).verticalScroll(rememberScrollState()).padding(listEnd()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.widthIn(max = ReadableWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) { ContributionSection(login, main, whole = true) { it() } }
        }
    }
}

@Composable
private fun Stats(s: ContributionStats, now: Boolean, main: MainViewModel) {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    @Composable fun days(n: Int) = pluralStringResource(R.plurals.recap_days, n, number.format(n))
    val best = s.best
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            if (now) Tile(stringResource(R.string.people_stats_current), days(s.current), Modifier.weight(1f))
            Tile(stringResource(R.string.recap_streak), days(s.longest), Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.people_stats_active), days(s.activeDays), Modifier.weight(1f))
            if (best != null) Tile(
                stringResource(R.string.recap_best_day), number.format(best.second), Modifier.weight(1f),
                best.first.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
            )
        }
    }
    if (s.commits + s.pulls + s.issues + s.reviews + s.hidden > 0) Part(R.string.people_stats_activity) {
        if (s.commits + s.pulls + s.issues + s.reviews > 0) ActivityCross(s)
        if (s.hidden > 0) Text(
            pluralStringResource(R.plurals.people_stats_hidden, s.hidden, number.format(s.hidden)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (s.best == null) return
    Part(R.string.people_stats_months) {
        // the year comes first in some languages
        val named = remember(locale) { DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale) }
        Columns(s.months.map { (month, n) ->
            Triple(number.format(month.monthValue), month.format(named), n)
        }, number)
    }
    Part(R.string.people_stats_weekdays) {
        val first = WeekFields.of(locale).firstDayOfWeek
        Columns((0L..6L).map(first::plus).map { day ->
            Triple(day.getDisplayName(TextStyle.SHORT_STANDALONE, locale), day.getDisplayName(TextStyle.FULL_STANDALONE, locale), s.weekdays[day] ?: 0)
        }, number)
    }
    if (s.languages.isNotEmpty()) Part(R.string.recap_languages_other) { LanguageShares(s.languages) }
    if (s.repositories.isNotEmpty()) Part(R.string.recap_repos) {
        val most = s.repositories.first().commits.coerceAtLeast(1).toFloat()
        s.repositories.take(5).forEach { r ->
            Bar(
                r.name, pluralStringResource(R.plurals.recap_repo_commits, r.commits, number.format(r.commits)), r.commits / most,
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { main.repos(RepoPaths.repo(r.name)) },
            )
        }
    }
}

/** the shape from github.com: the further out, the more of it was that */
@Composable
internal fun ActivityCross(s: ContributionStats) {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    // clockwise from the top, where github.com has them
    val parts = listOf(s.reviews, s.issues, s.pulls, s.commits)
    val all = parts.sum().coerceAtLeast(1).toFloat()
    val most = parts.max().coerceAtLeast(1).toFloat()
    val colors = MaterialTheme.colorScheme
    @Composable fun Label(name: Int, n: Int, modifier: Modifier = Modifier) = Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(percent(n / all, locale), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(name), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        Text(number.format(n), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Label(R.string.people_stats_reviews, s.reviews)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Label(R.string.people_stats_commits, s.commits, Modifier.weight(1f))
            Canvas(Modifier.size(150.dp)) {
                val middle = center
                val reach = size.minDimension / 2 - 5.dp.toPx()
                val ways = listOf(Offset(0f, -1f), Offset(1f, 0f), Offset(0f, 1f), Offset(-1f, 0f))
                ways.forEach { drawLine(colors.outlineVariant, middle, middle + it * reach, 2.dp.toPx(), StrokeCap.Round) }
                val ends = ways.mapIndexed { i, way -> middle + way * (reach * parts[i] / most) }
                val shape = Path().apply { ends.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
                drawPath(shape, colors.primary.copy(alpha = 0.35f))
                drawPath(shape, colors.primary, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
                ends.forEach { drawCircle(colors.surface, 5.dp.toPx(), it); drawCircle(colors.primary, 3.5.dp.toPx(), it) }
            }
            Label(R.string.people_stats_issues, s.issues, Modifier.weight(1f))
        }
        Label(R.string.people_stats_pulls, s.pulls)
    }
}

@Composable
private fun Part(title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, detail: String? = null) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).semantics(mergeDescendants = true) {}.fillMaxHeight().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Bar(name: String, value: String, part: Float, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
            Box(Modifier.fillMaxWidth(part.coerceIn(0.01f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

/** short name, full name, count. a tap says how many, at first the highest one does */
@Composable
private fun Columns(values: List<Triple<String, String, Int>>, number: NumberFormat) {
    val most = values.maxOf { it.third }.coerceAtLeast(1)
    var chosen by remember(values) { mutableIntStateOf(values.indexOfFirst { it.third == most }.coerceAtLeast(0)) }
    val colors = MaterialTheme.colorScheme
    Text(
        "${values[chosen].second}: ${number.format(values[chosen].third)}", Modifier.clearAndSetSemantics {},
        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth()) {
        values.forEachIndexed { i, (short, full, n) ->
            Column(
                Modifier.weight(1f).selectable(i == chosen, remember { MutableInteractionSource() }, null) { chosen = i }
                    .clearAndSetSemantics { contentDescription = "$full: ${number.format(n)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(96.dp).padding(horizontal = 2.dp), Alignment.BottomCenter) {
                    Spacer(
                        Modifier.widthIn(max = 28.dp).fillMaxWidth().fillMaxHeight((n / most.toFloat()).coerceAtLeast(0.02f))
                            .background(if (i == chosen) colors.primary else colors.primary.copy(alpha = 0.45f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                    )
                }
                Text(short, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = if (i == chosen) colors.onSurface else colors.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageShares(languages: List<ContributionStats.Language>) {
    val locale = LocalConfiguration.current.locales[0]
    val shown = languages.filter { it.share >= 0.005f }.take(6)
    Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), Arrangement.spacedBy(2.dp)) {
        shown.forEach { Spacer(Modifier.weight(it.share).fillMaxHeight().background(languageColor(it.color, it.name))) }
        val rest = 1f - shown.sumOf { it.share.toDouble() }.toFloat()
        if (rest > 0.005f) Spacer(Modifier.weight(rest).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        shown.forEach {
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                LanguageDot(it.color, it.name)
                Text("${it.name} ${percent(it.share, locale)}", Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun percent(part: Float, locale: java.util.Locale): String = if (part > 0f && part < 0.01f) "<1\u00A0%" else NumberFormat.getPercentInstance(locale).format(part)
