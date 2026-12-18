package io.github.professorengineergit.tentako.features.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.LocalStateColors
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

/** A repository's discussions by category, or ([repository] null) the discussions you are part of. */
@Composable
fun DiscussionsScreen(repository: String?, main: MainViewModel) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val categories = repository?.let { r -> rememberLoader("categories:$r") { PeopleApi.categories(r, it) } }
    val categoryState = categories?.state?.collectAsStateWithLifecycle()?.value
    val loader = if (repository == null) rememberLoader("discussions:@me") { PeopleApi.myDiscussions(it) }
    else rememberLoader("discussions:$repository:${category.orEmpty()}") { PeopleApi.discussions(repository, category, it) }
    OnSent("discussion-create:${repository.orEmpty()}") { loader.load(true) }
    val webUrl = if (repository == null) "https://github.com/search?q=involves%3A%40me&type=discussions" else "https://github.com/$repository/discussions"
    ScreenScaffold(
        stringResource(R.string.people_discussions), main, subtitle = repository,
        actions = { IconButton(onClick = { main.webLink = webUrl }) { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) } },
        floatingActionButton = {
            if (repository != null) {
                ExtendedFloatingActionButton(
                    onClick = { main.navigate(PeopleFeature.screen(repository, "discussions", "new")) },
                    icon = { Icon(Icons.Outlined.Add, null) }, text = { Text(stringResource(R.string.people_new_discussion)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val cats = categoryState?.loaded?.value.orEmpty()
            if (cats.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = category == null, onClick = { category = null }, label = { Text(stringResource(R.string.people_filter_all)) }) }
                    items(cats, key = { it.id }) { c ->
                        FilterChip(
                            selected = category == c.id, onClick = { category = c.id },
                            label = { Text(listOfNotNull(c.emoji?.let(Emoji::replace), c.name).joinToString(" ")) },
                        )
                    }
                }
            }
            FailedChanges("discussion-create:", Modifier.padding(horizontal = 16.dp))
            LoadedBody(loader, main, webUrl) { list ->
                if (list.isEmpty()) EmptyState(TentakoIcons.Discussion, stringResource(R.string.people_no_discussions))
                else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                    itemsIndexed(list, key = { _, it -> "${it.repository}#${it.number}" }) { index, d ->
                        Column(Modifier.grouped(index, list.size)) {
                            DiscussionRow(d, showRepository = repository == null) {
                                main.navigate(PeopleFeature.screen(d.repository, "discussions", d.number.toString()))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscussionRow(d: DiscussionSummary, showRepository: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)) {
        if (d.answered) Icon(Icons.Outlined.CheckCircle, stringResource(R.string.people_answered), Modifier.padding(top = 2.dp).size(20.dp), tint = LocalStateColors.current.open)
        else Icon(TentakoIcons.Discussion, null, Modifier.padding(top = 2.dp).size(20.dp), tint = colors.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(if (showRepository) "${d.repository} #${d.number}" else "#${d.number}", d.category?.let { c -> listOfNotNull(d.categoryEmoji?.let(Emoji::replace), c).joinToString(" ") })
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(d.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (d.labels.isNotEmpty()) {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    d.labels.take(4).forEach { (name, color) -> io.github.professorengineergit.tentako.ui.LabelChip(name, color) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(d.author, timeText(d.updatedAt), d.comments.takeIf { it > 0 }?.let { "💬 $it" }, d.upvotes.takeIf { it > 0 }?.let { "▲ $it" })
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
