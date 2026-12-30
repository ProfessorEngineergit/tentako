package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.ui.listEnd
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.background.WatchedRelease
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.repos.RepoIcons
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.Snack
import io.github.professorengineergit.tentako.ui.Snacks
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.timeText

/** Holding an entry offers less of its repository or person. [content] gets what goes on its row */
@Composable
internal fun WithLess(repo: String, actor: String?, onLess: () -> Unit, content: @Composable (hold: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        content { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun less(name: String, repo: String?, actor: String?) = DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_less, name)) },
                onClick = {
                    open = false
                    val back = FeedTaste.less(repo, actor)
                    onLess()
                    Snacks.show(Snack(R.string.feed_less_done, listOf(name), action = R.string.undo) { back(); onLess() })
                },
            )
            less(repo, repo, null)
            if (actor != null) less(actor, null, actor)
        }
    }
}

internal fun Modifier.feedRow(label: String, hold: (() -> Unit)?, onClick: () -> Unit) =
    if (hold == null) clickable(onClick = onClick) else combinedClickable(onLongClickLabel = label, onLongClick = hold, onClick = onClick)

/** what happened besides, in one line */
@Composable
internal fun QuietRow(quiet: FeedItem.Quiet, titles: Map<String, String>, open: Boolean, main: MainViewModel, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state = stringResource(if (open) R.string.people_show_less else R.string.people_show_more)
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = state, onClick = onToggle).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(pluralStringResource(R.plurals.feed_quiet, quiet.items.size, quiet.items.size), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (!open) Text(quiet.repos.joinToString(", ") { it.substringAfter('/') }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(RepoIcons.Down, null, Modifier.size(20.dp).rotate(if (open) 180f else 0f), tint = colors.onSurfaceVariant)
        }
        if (open) quiet.items.forEach { item ->
            when (item) {
                is FeedItem.Story -> QuietLine(sentence(item.group).text, item.group.lead.let { it.title ?: titles[it.ref] }, item.at) { main.openLink(item.group.lead.url) }
                is FeedItem.Version -> QuietLine("${item.repo} ${item.release.tag}", null, item.at) { main.openLink(item.release.url) }
                else -> Unit
            }
        }
    }
}

@Composable
private fun QuietLine(text: String, title: String?, at: Long, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
) {
    Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(listOfNotNull(title, timeText(at)).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun FeedNote(text: String, modifier: Modifier = Modifier) = Row(
    modifier.padding(horizontal = 16.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(TentakoIcons.Done, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
internal fun FindRow(find: Find, main: MainViewModel, onOpen: () -> Unit, narrow: Boolean = false, onDrop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(find.card.fullName) { FeedTaste.shown(find.card.fullName) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!narrow) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Search, null, Modifier.size(22.dp), tint = colors.primary) }
                Spacer(Modifier.width(12.dp))
            }
            Text(stringResource(R.string.feed_find_reason, find.topic), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            IconButton(onClick = onDrop) { Icon(TentakoIcons.Close, stringResource(R.string.feed_find_no), Modifier.size(18.dp), tint = colors.onSurfaceVariant) }
        }
        Box(Modifier.padding(start = if (narrow) 0.dp else 52.dp)) { RepoCard(find.card.fullName, find.card, main, onOpen = onOpen) }
    }
}

/** beside the feed on a tablet: what came out, and something to discover */
@Composable
internal fun FeedBeside(versions: List<WatchedRelease>, finds: List<Find>, main: MainViewModel, modifier: Modifier, onOpen: (String) -> Unit, onDrop: (Find) -> Unit) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(modifier, contentPadding = listEnd()) {
        if (versions.isNotEmpty()) item(key = "h:releases") { SectionHeader(stringResource(R.string.feed_new_versions)) }
        val newest = versions.distinctBy { it.repo }.take(BESIDE)
        itemsIndexed(newest, key = { _, it -> it.id }) { i, release ->
            Row(
                Modifier.fillMaxWidth().grouped(i, newest.size).clickable { onOpen(release.repo); main.openLink(release.url) }.padding(horizontal = 16.dp, vertical = 14.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Avatar(release.repo.substringBefore('/'), null, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(release.repo.substringAfter('/'), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${release.tag} · ${timeText(release.publishedAt)}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (finds.isNotEmpty()) item(key = "h:finds") { SectionHeader(stringResource(R.string.feed_discover)) }
        itemsIndexed(finds, key = { _, it -> "d:${it.card.fullName}" }) { i, find -> Box(Modifier.grouped(i, finds.size)) { FindRow(find, main, { onOpen(find.card.fullName) }, narrow = true) { onDrop(find) } } }
    }
}

private const val BESIDE = 6

/** the first of several people, with a second face behind. A tap names them all */
@Composable
internal fun Several(people: List<AccountRef>, onClick: () -> Unit) {
    val label = stringResource(R.string.feed_show_people)
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { stateDescription = people.joinToString { it.login } }) {
        Avatar(people[1].login, people[1].avatarUrl, 24.dp, Modifier.align(Alignment.BottomEnd))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) { Avatar(people[0].login, people[0].avatarUrl, 26.dp, Modifier.padding(1.dp)) }
    }
}
