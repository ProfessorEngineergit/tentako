package io.github.professorengineergit.tentako.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.Icons
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.features.people.DiscussionSummary
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.ItemState
import io.github.professorengineergit.tentako.data.RowDensity
import io.github.professorengineergit.tentako.features.issues.Avatar
import io.github.professorengineergit.tentako.features.issues.IssueIcons
import io.github.professorengineergit.tentako.features.issues.OwnChanges
import io.github.professorengineergit.tentako.features.issues.Person
import io.github.professorengineergit.tentako.features.issues.stateOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

// what lists, inbox and thread share about issues and pull requests

private val codeSpan = Regex("(`+)(.+?)\\1(?!`)")

/** text and whether it is code. GitHub renders `code` in titles, nothing else */
internal fun titleParts(title: String): List<Pair<String, Boolean>> {
    val out = mutableListOf<Pair<String, Boolean>>()
    var at = 0
    for (m in codeSpan.findAll(title)) {
        if (m.range.first > at) out += Emoji.replace(title.substring(at, m.range.first)) to false
        out += m.groupValues[2].let { it.trim().ifEmpty { it } } to true
        at = m.range.last + 1
    }
    if (at < title.length) out += Emoji.replace(title.substring(at)) to false
    return out
}

@Composable
fun threadTitle(title: String): AnnotatedString {
    if ('`' !in title) return AnnotatedString(Emoji.replace(title))
    val shade = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    return remember(title, shade) {
        buildAnnotatedString {
            titleParts(title).forEach { (text, code) ->
                if (code) withStyle(SpanStyle(fontFamily = CodeFont, background = shade)) { append(text) } else append(text)
            }
        }
    }
}

/** widths for owner/, repository and #number. The owner gives way first, then the name, the number never */
internal fun repoLabelWidths(max: Int, owner: Int, name: Int, number: Int, least: Int): Triple<Int, Int, Int> {
    val n = number.coerceAtMost(max)
    val r = name.coerceAtMost(max - n)
    val left = max - n - r
    // a letter or two of an owner say nothing
    val o = if (left >= owner) owner else if (left >= least) left else 0
    return Triple(o, r, n)
}

/** "owner/repository #12" on one line with repository and number always in sight */
@Composable
fun RepoLabel(repository: String, number: Int?, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val owner = repository.substringBefore('/', "")
    val all = (repository + (number?.let { " #$it" } ?: "")).trim()
    Layout(
        content = {
            Text(if (owner.isEmpty()) "" else "$owner/", style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text(repository.substringAfter('/'), style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text(number?.let { if (repository.isEmpty()) "#$it" else " #$it" } ?: "", style = style, color = color, maxLines = 1, softWrap = false)
        },
        modifier = modifier.clearAndSetSemantics { text = AnnotatedString(all) },
    ) { parts, constraints ->
        val wide = parts.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val max = if (constraints.hasBoundedWidth) constraints.maxWidth else wide.sum()
        val (o, r, n) = repoLabelWidths(max, wide[0], wide[1], wide[2], 56.sp.roundToPx())
        val placed = parts.zip(listOf(o, r, n)).map { (part, width) -> part.measure(Constraints(maxWidth = width)) }
        layout((o + r + n).coerceIn(constraints.minWidth, max.coerceAtLeast(constraints.minWidth)), placed.maxOf { it.height }) {
            if (o > 0) placed[0].placeRelative(0, 0)
            placed[1].placeRelative(o, 0)
            placed[2].placeRelative(o + r, 0)
        }
    }
}

/** as far as some list or the thread itself has shown it, own changes included. null = not known */
@Composable
fun knownState(repository: String, number: Int?): ItemState? {
    if (number == null) return null
    val state by remember(repository, number) {
        val key = ThreadSeeds.key(repository, number)
        combine(ThreadSeeds.all, OwnChanges.flow) { seeds, own -> own.waiting.filter { it.error == null }.stateOf(repository, number) ?: seeds[key]?.state }.distinctUntilChanged()
    }.collectAsState(ThreadSeeds.of(repository, number)?.state)
    return state
}

/** an issue or pull request in any list. [repository] only where the list mixes several */
@Composable
fun ThreadRow(
    repository: String?,
    number: Int,
    title: String,
    state: ItemState,
    isPullRequest: Boolean,
    /** author, time, milestone */
    info: List<String>,
    comments: Int,
    selection: Selection,
    key: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    /** name and colour */
    labels: List<Pair<String, String>> = emptyList(),
    people: List<Person> = emptyList(),
    pinned: Boolean = false,
    locked: Boolean = false,
    below: @Composable () -> Unit = {},
) {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    val quiet = colors.onSurfaceVariant
    val selected = key in selection
    // small marks grow with the text beside them
    val mark = with(LocalDensity.current) { 14.sp.toDp() }
    Row(
        modifier.fillMaxWidth().background(if (highlighted || selected) colors.secondaryContainer else colors.surfaceContainerLow)
            .selectableRow(selection, key, onOpen)
            .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
    ) {
        if (selected) Icon(TentakoIcons.Done, null, Modifier.padding(top = 2.dp).size(20.dp), tint = colors.primary)
        else Icon(stateIcon(state, isPullRequest), stringResource(stateText(state)), Modifier.padding(top = 2.dp).size(20.dp), tint = LocalStateColors.current.of(state, isPullRequest))
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RepoLabel(repository.orEmpty(), number, MaterialTheme.typography.labelMedium, quiet, Modifier.weight(1f, fill = false))
                if (pinned) Icon(IssueIcons.Pin, stringResource(R.string.issues_pinned), Modifier.size(mark), tint = quiet)
                if (locked) Icon(IssueIcons.Lock, stringResource(R.string.issues_locked), Modifier.size(mark), tint = quiet)
            }
            Text(threadTitle(title), style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (labels.isNotEmpty() && !compact) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 2,
            ) { labels.forEach { (name, color) -> LabelChip(name, color) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    info.filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = quiet,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (comments > 0) Counted(TentakoIcons.Discussion, comments, pluralStringResource(R.plurals.repos_comments, comments, comments), mark)
                people.take(3).forEach { Spacer(Modifier.width(6.dp)); Avatar(it, mark + 4.dp) }
            }
            below()
        }
    }
}

/** a discussion in any list, built like [ThreadRow]. the tick says answered. [repository] only where the list mixes several */
@Composable
fun DiscussionRow(d: DiscussionSummary, repository: String?, pinned: Boolean = false, onOpen: () -> Unit) {
    val compact = LocalSettings.current.density == RowDensity.COMPACT
    val colors = MaterialTheme.colorScheme
    val quiet = colors.onSurfaceVariant
    val mark = with(LocalDensity.current) { 14.sp.toDp() }
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp)) {
        if (pinned) Icon(IssueIcons.Pin, stringResource(R.string.issues_pinned), Modifier.padding(top = 2.dp).size(20.dp), tint = colors.primary)
        else if (d.answered) Icon(Icons.Outlined.CheckCircle, stringResource(R.string.people_answered), Modifier.padding(top = 2.dp).size(20.dp), tint = LocalStateColors.current.open)
        else Icon(TentakoIcons.Discussion, null, Modifier.padding(top = 2.dp).size(20.dp), tint = quiet)
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            RepoLabel(repository.orEmpty(), d.number, MaterialTheme.typography.labelMedium, quiet)
            Text(threadTitle(d.title), style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (d.labels.isNotEmpty() && !compact) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), maxLines = 2,
            ) { d.labels.forEach { (name, color) -> LabelChip(name, color) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val category = d.category?.let { listOfNotNull(d.categoryEmoji?.let(Emoji::replace), it).joinToString(" ") }
                Text(
                    listOfNotNull(category, d.author, timeText(d.updatedAt)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = quiet,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (d.upvotes > 0) Counted(Icons.Outlined.KeyboardArrowUp, d.upvotes, pluralStringResource(R.plurals.people_upvotes, d.upvotes, d.upvotes), mark)
                if (d.comments > 0) Counted(TentakoIcons.Discussion, d.comments, pluralStringResource(R.plurals.repos_comments, d.comments, d.comments), mark)
            }
        }
    }
}

@Composable
fun Counted(icon: ImageVector, count: Int, said: String, mark: Dp) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(start = 10.dp).clearAndSetSemantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(mark), tint = quiet)
        Text("$count", style = MaterialTheme.typography.labelSmall, color = quiet, modifier = Modifier.padding(start = 3.dp))
    }
}

/** a list that could not be refreshed stays, with the reason */
@Composable
fun RefreshFailed(problem: Problem, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.threads_refresh_failed, problem.message()), Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
    }
}
