package io.github.professorengineergit.tentako.features.repos

import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.CodeFont
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.MainViewModel
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale

/** 1234 -> "1,234", 53100 -> "53.1k", in the reader's own way */
fun compactCount(n: Int, locale: Locale = Locale.getDefault()): String {
    if (n < 10_000) return NumberFormat.getIntegerInstance(locale).format(n)
    val (step, unit) = when (locale.language) {
        "de" -> if (n < 1_000_000) 1_000 to "\u00a0Tsd." else 1_000_000 to "\u00a0Mio."
        "zh" -> if (n < 100_000_000) 10_000 to "万" else 100_000_000 to "亿"
        else -> if (n < 1_000_000) 1_000 to "k" else 1_000_000 to "m"
    }
    // cut, not rounded: 999,950 is not yet "1000k"
    val tenths = n.toLong() * 10 / step
    return if (tenths >= 1_000) "${tenths / 10}$unit"
    else DecimalFormat("0.#", DecimalFormatSymbols.getInstance(locale)).format(tenths / 10.0) + unit
}

private val sentenceStarts = setOf("Vor", "Gestern", "Vorgestern", "Heute", "Morgen", "In", "Yesterday", "Today", "Tomorrow")

/** the repository matters more than its owner, so the owner is the part that gives way */
@Composable
fun RepoName(fullName: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge) {
    val owner = fullName.substringBefore('/', "")
    Row(modifier) {
        if (owner.isNotEmpty()) Text(owner, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text((if (owner.isEmpty()) "" else "/") + fullName.substringAfter('/'), style = style, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** private, archived, fork: the same small signs in every row */
@Composable
fun RepoMarks(isPrivate: Boolean, archived: Boolean, isFork: Boolean) {
    if (isPrivate) Mark(RepoIcons.Lock, stringResource(R.string.repos_private))
    if (archived) Mark(RepoIcons.Archive, stringResource(R.string.repos_archived))
    if (isFork) Mark(RepoIcons.Fork, stringResource(R.string.repos_is_fork))
}

@Composable
fun Mark(icon: ImageVector, description: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Icon(icon, description, Modifier.padding(start = 6.dp).size(14.dp), tint = tint)
}

/** small facts under a title. what does not fit moves to the next line, a cut date would be a wrong date */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

/** may change things here. an archive takes nothing any more */
internal fun Repo?.takesChanges() = this != null && canPush && !archived || AppGraph.session.demo

/** lists, their headers and filters share both edges on wide screens */
fun Modifier.readable(): Modifier = widthIn(max = ReadableWidth).fillMaxWidth()

/** the way to the website sits in the same place on every screen */
@Composable
fun WebMenu(main: MainViewModel, url: String, extra: @Composable (close: () -> Unit) -> Unit = {}, last: @Composable (close: () -> Unit) -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        extra { open = false }
        ReposMenuItem(R.string.open_in_web) { open = false; main.webLink = url }
        last { open = false }
    }
}

fun isBot(login: String) = login.endsWith("[bot]")
fun shownLogin(login: String) = login.removeSuffix("[bot]")

@Composable
fun BotMark(login: String?) {
    if (login != null && isBot(login)) Text(
        stringResource(R.string.repos_bot), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        modifier = Modifier.padding(start = 6.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(horizontal = 6.dp),
    )
}

/** so large that things side by side leave each other no room */
@Composable
fun largeText(): Boolean = LocalConfiguration.current.fontScale >= 1.5f

@Composable
fun ShortSha(sha: String, modifier: Modifier = Modifier) =
    Text(sha.take(7), modifier, fontFamily = CodeFont, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** "name · date" in one line, only the name may be shortened. Large text puts the date below */
@Composable
fun NameAndDate(name: String?, date: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (largeText() && !name.isNullOrEmpty()) {
        FactRow(modifier) {
            Text(shownLogin(name), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BotMark(name)
            Text(date, style = style, color = color)
        }
        return
    }
    if (name.isNullOrEmpty() || !isBot(name)) {
        Text(listOfNotNull(name?.ifEmpty { null }, date).joinToString(" · "), modifier, style = style, color = color)
    } else FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(shownLogin(name), Modifier.weight(1f, fill = false), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BotMark(name)
        }
        Text(date, style = style, color = color)
    }
}

/** star count next to [atLoad], our star when it was counted, and [now], our star as shown */
internal fun shownStars(count: Int, atLoad: Boolean?, now: Boolean?): Int = when {
    atLoad == null || now == null || atLoad == now -> count
    now -> count + 1
    else -> (count - 1).coerceAtLeast(0)
}
