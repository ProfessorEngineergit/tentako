package io.github.professorengineergit.tentako.features.people

import io.github.professorengineergit.tentako.features.issues.labelColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import io.github.professorengineergit.tentako.features.repos.readable
import io.github.professorengineergit.tentako.ui.timeText
import io.github.professorengineergit.tentako.ui.threadTitle
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.features.issues.IssueIcons
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import io.github.professorengineergit.tentako.features.actions.MenuChip
import io.github.professorengineergit.tentako.features.issues.copyText
import io.github.professorengineergit.tentako.features.repos.ReposMenuItem
import io.github.professorengineergit.tentako.features.repos.WebMenu
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.professorengineergit.tentako.ui.DiscussionRow
import io.github.professorengineergit.tentako.features.repos.PagedList
import io.github.professorengineergit.tentako.features.repos.PagedModel
import io.github.professorengineergit.tentako.ui.underBars
import io.github.professorengineergit.tentako.core.Hosts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.features.people.markdown.Emoji
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** [repository] null = discussions you're part of. [slug]: category from a link */
@Composable
fun DiscussionsScreen(repository: String?, main: MainViewModel, slug: String? = null, onlyClosed: Boolean = false) {
    // open ones first, like on the website
    var closed by rememberSaveable { mutableStateOf(onlyClosed) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val categories = repository?.let { r -> rememberLoader("categories:$r") { PeopleApi.categories(r, it) } }
    val categoryState = categories?.state?.collectAsStateWithLifecycle()?.value
    var asked by rememberSaveable { mutableStateOf(slug) }
    LaunchedEffect(categoryState?.loaded) {
        val cats = categoryState?.loaded?.value ?: return@LaunchedEffect
        cats.firstOrNull { it.slug == asked }?.let { category = it.id }
        asked = null
    }
    val model: PagedModel<DiscussionSummary> = viewModel(key = "discussions:${repository ?: "@me"}:${category.orEmpty()}:$closed") {
        PagedModel { page, _ -> if (repository == null) PeopleApi.myDiscussions(page) else PeopleApi.discussions(repository, category, page, closed) }
    }
    val pinned = repository?.let { rememberPinned(it) }.orEmpty()
    val items = model.state.collectAsStateWithLifecycle().value.items
    // only where there is something else below them
    val onTop = if (category == null && !closed && items.any { it.number !in pinned.map(DiscussionSummary::number) }) pinned else emptyList()
    OnSent("discussion-create:${repository.orEmpty()}") { model.refresh() }
    OnSent("discussion-delete:") { model.refresh() }
    val deleted = pendingWith("discussion-delete:").filter { it.error == null }.map { it.tag!!.removePrefix("discussion-delete:") }.toSet()
    val webUrl = if (repository == null) "${Hosts.web}/search?q=involves%3A%40me&type=discussions" else "${Hosts.web}/$repository/discussions"
    ScreenScaffold(
        stringResource(R.string.people_discussions), main, subtitle = repository,
        actions = { WebMenu(main, webUrl, extra = { close -> ReposMenuItem(R.string.copy_link) { close(); copyText(webUrl, "link") } }) },
        floatingActionButton = {
            if (repository != null) {
                ExtendedFloatingActionButton(
                    onClick = { main.navigate(PeopleFeature.screen(repository, "discussions", "new")) },
                    icon = { Icon(Icons.Outlined.Add, stringResource(R.string.people_new_discussion)) }, text = { Text(stringResource(R.string.people_new_discussion)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().underBars(padding)) {
            val cats = categoryState?.loaded?.value.orEmpty()
            if (repository != null) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        MenuChip(
                            label = stringResource(if (closed) R.string.state_closed else R.string.state_open), selected = closed,
                            options = listOf(stringResource(R.string.state_open) to { closed = false }, stringResource(R.string.state_closed) to { closed = true }),
                        )
                    }
                    if (cats.isNotEmpty()) item { FilterChip(selected = category == null, onClick = { category = null }, label = { Text(stringResource(R.string.people_filter_all)) }) }
                    items(cats, key = { it.id }) { c ->
                        FilterChip(
                            selected = category == c.id, onClick = { category = c.id },
                            label = { Text(listOfNotNull(c.emoji?.let(Emoji::replace), c.name).joinToString(" ")) },
                        )
                    }
                }
            }
            FailedChanges("discussion-create:", Modifier.padding(horizontal = 16.dp))
            FailedChanges("discussion-delete:", Modifier.padding(horizontal = 16.dp))
            PagedList(
                model, stringResource(R.string.people_no_discussions), key = { "${it.repository}#${it.number}" }, onWeb = { main.webLink = webUrl },
                icon = TentakoIcons.Discussion, visible = { d -> "${d.repository}#${d.number}" !in deleted && onTop.none { it.number == d.number } }, listState = key(category, closed) { rememberLazyListState() }, bottom = 88.dp,
                header = {
                    val shown = onTop.filter { "${it.repository}#${it.number}" !in deleted }
                    itemsIndexed(shown, key = { _, d -> "pin:${d.number}" }) { i, d ->
                        Box(Modifier.readable().grouped(i, shown.size).pinnedBackground(d)) { DiscussionRow(d, null, pinned = true) { main.navigate(PeopleFeature.screen(d.repository, "discussions", d.number.toString())) } }
                    }
                    if (shown.isNotEmpty()) item(key = "pin:end") { Spacer(Modifier.height(12.dp)) }
                },
            ) { d ->
                DiscussionRow(d, d.repository.takeIf { repository == null }, pinned = pinned.any { it.number == d.number }) { main.navigate(PeopleFeature.screen(d.repository, "discussions", d.number.toString())) }
            }
        }
    }
}

@Composable
internal fun rememberPins(repository: String) = rememberLoader("pinned-discussions:$repository") { PeopleApi.pinnedDiscussions(repository, it) }

@Composable
private fun rememberPinned(repository: String): List<DiscussionSummary> {
    val model = rememberPins(repository)
    return model.state.collectAsStateWithLifecycle().value.loaded?.value.orEmpty()
}

/** a hint of the colors it has on the website, so it stands out from the rows around it */
@Composable
private fun Modifier.pinnedBackground(d: DiscussionSummary): Modifier {
    val colors = d.gradient.map(::labelColor).ifEmpty { listOf(MaterialTheme.colorScheme.primary) }.map { it.copy(alpha = 0.2f) }
    return background(Brush.horizontalGradient(if (colors.size > 1) colors else colors + colors))
}

/** what the maintainers want everybody to see, on the page of the repository */
@Composable
fun PinnedDiscussions(repository: String, main: MainViewModel) {
    val pinned = rememberPinned(repository).take(2)
    if (pinned.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 4.dp)) {
        pinned.forEachIndexed { i, d ->
            Row(
                Modifier.fillMaxWidth().grouped(i, pinned.size).pinnedBackground(d).clickable { main.navigate(PeopleFeature.screen(repository, "discussions", d.number.toString())) }.padding(horizontal = 20.dp, vertical = 12.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Icon(IssueIcons.Pin, stringResource(R.string.issues_pinned), Modifier.size(20.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(threadTitle(d.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(d.category?.let { listOfNotNull(d.categoryEmoji?.let(Emoji::replace), it).joinToString(" ") }, timeText(d.updatedAt)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
