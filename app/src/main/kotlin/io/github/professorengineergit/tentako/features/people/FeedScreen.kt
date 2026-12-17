package io.github.professorengineergit.tentako.features.people

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.ui.EmptyState
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.ScreenScaffold
import io.github.professorengineergit.tentako.ui.StaleBanner
import io.github.professorengineergit.tentako.ui.TentakoIcons
import io.github.professorengineergit.tentako.ui.grouped
import io.github.professorengineergit.tentako.ui.timeText

/** Whose activity the feed shows. */
enum class FeedSource(@StringRes val label: Int) {
    FOLLOWING(R.string.feed_source_following),
    MINE(R.string.feed_source_mine),
    ;

    fun path(login: String) = when (this) {
        FOLLOWING -> "/users/$login/received_events"
        MINE -> "/users/$login/events"
    }
}

/** GitHub keeps the last 300 events; asking past them is an error. */
private const val MAX_PAGES = 300 / 50

/**
 * The home feed of github.com: what the people and repositories you follow did, or what you
 * did yourself. Stars and pushes in a row are one entry. A tap opens the thing itself, in the
 * app where it can.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedScreen(main: MainViewModel) {
    val me by produceState(if (PeopleApi.demo) PeopleDemo.ME else null) {
        value = runCatching { PeopleApi.me(false).value.login }.getOrNull() ?: value
    }
    var source by rememberSaveable { mutableStateOf(FeedSource.FOLLOWING) }
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    val pager = rememberPager("feed", FeedParse::events, PeopleDemo::feed)
    LaunchedEffect(me, source) { me?.let { pager.show(source.path(it)) } }
    val state by pager.state.collectAsStateWithLifecycle()
    val groups = remember(state.items, filter) { FeedParse.group(state.items.filter(filter::shows)) }
    val list = rememberLazyListState()
    LoadMoreWhenNearEnd(list, state.copy(end = state.end || state.pages >= MAX_PAGES)) { pager.more() }

    ScreenScaffold(stringResource(R.string.feed_title), main) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.items.isNotEmpty(), onRefresh = { pager.refresh() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "chips") {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FeedSource.entries.forEach { s ->
                            FilterChip(source == s, onClick = { source = s }, label = { Text(stringResource(s.label)) })
                        }
                        Spacer(Modifier.width(8.dp))
                        FeedFilter.entries.forEach { f ->
                            FilterChip(filter == f, onClick = { filter = f }, label = { Text(stringResource(filterLabel(f))) })
                        }
                    }
                }
                item(key = "stale") { StaleBanner(state.stale, state.fetchedAt, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                when {
                    state.items.isEmpty() && state.problem != null -> item(key = "problem") {
                        Column(Modifier.padding(top = 32.dp)) {
                            Failure(state.problem!!, state.forbidden, "https://github.com/", main) { pager.refresh() }
                        }
                    }
                    state.items.isEmpty() && (state.loading || state.pages == 0) -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                    groups.isEmpty() -> item(key = "empty") {
                        Box(Modifier.padding(top = 32.dp)) {
                            EmptyState(TentakoIcons.Done, stringResource(R.string.feed_empty), stringResource(R.string.feed_empty_text))
                        }
                    }
                    else -> {
                        itemsIndexed(groups, key = { _, it -> it.key }) { index, group ->
                            Box(Modifier.grouped(index, groups.size)) { FeedRow(group, main) }
                        }
                        if (state.problem != null) item(key = "retry") {
                            TextButton(onClick = { pager.more() }, modifier = Modifier.padding(16.dp)) { Text(stringResource(R.string.retry)) }
                        } else if (state.loading) item(key = "more") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                        }
                    }
                }
            }
        }
    }
}

@StringRes
private fun filterLabel(filter: FeedFilter) = when (filter) {
    FeedFilter.ALL -> R.string.feed_filter_all
    FeedFilter.STARS -> R.string.feed_filter_stars
    FeedFilter.CODE -> R.string.feed_filter_code
    FeedFilter.ISSUES -> R.string.feed_filter_issues
}

@Composable
private fun FeedRow(group: FeedGroup, main: MainViewModel) {
    val event = group.first
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable { main.openLink(if (group.events.size > 1 && event.kind != FeedKind.PUSHED) "https://github.com/${event.actor}" else event.url) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Avatar(
            event.actor, event.actorAvatar, 40.dp,
            Modifier.clickable { main.navigate(PeopleFeature.screen("user", event.actor)) },
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(sentence(group), style = MaterialTheme.typography.bodyMedium)
            event.title?.let { title ->
                Text(
                    (event.number?.let { "#$it " } ?: "") + title,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (group.events.size > 1 && event.kind != FeedKind.PUSHED) {
                Text(
                    group.events.joinToString(" · ") { if (it.kind == FeedKind.FORKED) it.target ?: it.repo else it.repo },
                    style = MaterialTheme.typography.bodySmall, color = colors.primary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            event.excerpt?.let { text ->
                Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontFamily = if (event.kind == FeedKind.PUSHED || event.kind == FeedKind.COMMENTED_COMMIT) FontFamily.Monospace else null,
                    )
                }
            }
            Text(timeText(event.createdAt), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

/** "coral starred example/ink", with the person and the repository in bold. */
@Composable
private fun sentence(group: FeedGroup): AnnotatedString {
    val e = group.first
    val n = group.events.size
    val commits = group.events.sumOf { it.count.coerceAtLeast(1) }
    val target = e.target.orEmpty()
    val text = when (e.kind) {
        FeedKind.STARRED -> if (n > 1) pluralStringResource(R.plurals.feed_starred_many, n, e.actor, n) else stringResource(R.string.feed_starred, e.actor, e.repo)
        FeedKind.FORKED -> if (n > 1) pluralStringResource(R.plurals.feed_forked_many, n, e.actor, n) else stringResource(R.string.feed_forked, e.actor, e.repo)
        FeedKind.CREATED_REPO -> stringResource(R.string.feed_created_repo, e.actor, e.repo)
        FeedKind.CREATED_BRANCH -> stringResource(R.string.feed_created_branch, e.actor, e.repo, target)
        FeedKind.CREATED_TAG -> stringResource(R.string.feed_created_tag, e.actor, e.repo, target)
        FeedKind.DELETED_BRANCH -> stringResource(R.string.feed_deleted_branch, e.actor, e.repo, target)
        FeedKind.DELETED_TAG -> stringResource(R.string.feed_deleted_tag, e.actor, e.repo, target)
        FeedKind.PUSHED -> pluralStringResource(R.plurals.feed_pushed, commits, e.actor, e.repo, target.ifEmpty { "–" }, commits)
        FeedKind.OPENED_ISSUE -> stringResource(R.string.feed_opened_issue, e.actor, e.repo)
        FeedKind.CLOSED_ISSUE -> stringResource(R.string.feed_closed_issue, e.actor, e.repo)
        FeedKind.REOPENED_ISSUE -> stringResource(R.string.feed_reopened_issue, e.actor, e.repo)
        FeedKind.COMMENTED_ISSUE -> stringResource(R.string.feed_commented_issue, e.actor, e.repo)
        FeedKind.COMMENTED_PULL -> stringResource(R.string.feed_commented_pull, e.actor, e.repo)
        FeedKind.OPENED_PULL -> stringResource(R.string.feed_opened_pull, e.actor, e.repo)
        FeedKind.CLOSED_PULL -> stringResource(R.string.feed_closed_pull, e.actor, e.repo)
        FeedKind.MERGED_PULL -> stringResource(R.string.feed_merged_pull, e.actor, e.repo)
        FeedKind.REOPENED_PULL -> stringResource(R.string.feed_reopened_pull, e.actor, e.repo)
        FeedKind.REVIEWED_PULL -> stringResource(
            when (e.target) {
                "approved" -> R.string.feed_approved_pull
                "changes_requested" -> R.string.feed_changes_pull
                else -> R.string.feed_reviewed_pull
            },
            e.actor, e.repo,
        )
        FeedKind.RELEASED -> stringResource(R.string.feed_released, e.actor, e.repo)
        FeedKind.MADE_PUBLIC -> stringResource(R.string.feed_made_public, e.actor, e.repo)
        FeedKind.ADDED_MEMBER -> stringResource(R.string.feed_added_member, e.actor, e.repo, target)
        FeedKind.EDITED_WIKI -> stringResource(R.string.feed_edited_wiki, e.actor, e.repo)
        FeedKind.COMMENTED_COMMIT -> stringResource(R.string.feed_commented_commit, e.actor, e.repo, target)
        FeedKind.SPONSORED -> stringResource(R.string.feed_sponsored, e.actor, e.repo.substringBefore('/'))
        FeedKind.OTHER -> stringResource(R.string.feed_other, e.actor, e.repo)
    }
    // A review's target is its state ("approved"), which the sentence already says in words.
    val bold = if (e.kind == FeedKind.REVIEWED_PULL) listOf(e.actor, e.repo) else listOf(e.actor, e.repo, target)
    return bolden(text, bold.filter { it.isNotEmpty() })
}

private fun bolden(text: String, words: List<String>): AnnotatedString = buildAnnotatedString {
    append(text)
    for (word in words) {
        var at = text.indexOf(word)
        while (at >= 0) {
            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), at, at + word.length)
            at = text.indexOf(word, at + word.length)
        }
    }
}
